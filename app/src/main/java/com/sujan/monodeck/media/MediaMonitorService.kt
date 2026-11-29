package com.sujan.monodeck.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import com.sujan.monodeck.data.DeckPreferences
import com.sujan.monodeck.data.DeckRuntimeStore
import com.sujan.monodeck.data.MediaSnapshot
import com.sujan.monodeck.data.MusicAppRepository
import com.sujan.monodeck.data.PauseTimeout
import com.sujan.monodeck.widget.MonoDeckWidgetProvider

class MediaMonitorService : NotificationListenerService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var sessionManager: MediaSessionManager? = null
    private var audioOutputMonitor: AudioOutputMonitor? = null
    private lateinit var appRepo: MusicAppRepository
    private lateinit var prefs: DeckPreferences

    private val registeredCallbacks = LinkedHashMap<MediaController, MediaController.Callback>()
    private var currentControllers: List<MediaController> = emptyList()
    private var usableControllers: List<MediaController> = emptyList()
    private var activeController: MediaController? = null
    private var lastPlayingPackage: String? = null
    private var manuallyPinnedPackage: String? = null
    private var optimisticTargetPlaying: Boolean? = null
    private var optimisticUntilMs: Long = 0L
    private var eqTickCounter: Int = 0

    private val pauseTimeoutRunnable = Runnable {
        MonoDeckWidgetProvider.updateAllWidgets(this)
    }

    private val progressTickRunnable = object : Runnable {
        override fun run() {
            val controller = activeController
            val state = controller?.playbackState
            if (controller != null && MediaSessionRanker.isPlayingState(state?.state ?: PlaybackState.STATE_NONE)) {
                eqTickCounter = (eqTickCounter + 1) % 6
                publishControllerSnapshot(controller)
                mainHandler.postDelayed(this, PROGRESS_TICK_MS)
            }
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncControllers(controllers.orEmpty())
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        appRepo = MusicAppRepository(this)
        prefs = DeckPreferences(this)
        audioOutputMonitor = AudioOutputMonitor(this) { audioState ->
            val prev = DeckRuntimeStore.audioDevice
            DeckRuntimeStore.audioDevice = audioState
            if (!prev.isExternalAudioConnected && audioState.isExternalAudioConnected) {
                DeckRuntimeStore.manualAppsOverride = false
            }
            MonoDeckWidgetProvider.updateAllWidgets(this)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        DeckRuntimeStore.isListenerConnected = true
        audioOutputMonitor?.start()
        startSessionListening()
        MonoDeckWidgetProvider.updateAllWidgets(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        DeckRuntimeStore.isListenerConnected = false
        stopSessionListening()
        audioOutputMonitor?.stop()
        MonoDeckWidgetProvider.updateAllWidgets(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopSessionListening()
        audioOutputMonitor?.stop()
        mainHandler.removeCallbacksAndMessages(null)
        if (instance === this) {
            instance = null
        }
    }

    private fun startSessionListening() {
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        sessionManager = manager
        val component = ComponentName(this, MediaMonitorService::class.java)
        runCatching {
            manager.removeOnActiveSessionsChangedListener(sessionsListener)
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, mainHandler)
            syncControllers(manager.getActiveSessions(component))
        }
    }

    private fun stopSessionListening() {
        clearControllerCallbacks()
        runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        currentControllers = emptyList()
        usableControllers = emptyList()
        activeController = null
    }

    private fun clearControllerCallbacks() {
        registeredCallbacks.forEach { (controller, cb) ->
            runCatching { controller.unregisterCallback(cb) }
        }
        registeredCallbacks.clear()
    }

    private fun syncControllers(controllers: List<MediaController>) {
        clearControllerCallbacks()
        currentControllers = controllers

        for (controller in controllers) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (MediaSessionRanker.isPlayingState(state?.state ?: PlaybackState.STATE_NONE)) {
                        lastPlayingPackage = controller.packageName
                        manuallyPinnedPackage = null
                        prefs.recordAppUsed(controller.packageName)
                    }
                    selectBestController(currentControllers)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    if (controller == activeController) {
                        publishControllerSnapshot(controller)
                    } else {
                        selectBestController(currentControllers)
                    }
                }

                override fun onSessionDestroyed() {
                    refreshSessionsNow()
                }
            }
            registeredCallbacks[controller] = cb
            runCatching { controller.registerCallback(cb, mainHandler) }
        }

        selectBestController(controllers)
    }

    private fun selectBestController(controllers: List<MediaController>) {
        val candidates = controllers.mapIndexed { idx, controller ->
            val pb = controller.playbackState
            SessionCandidate(
                index = idx,
                packageName = controller.packageName,
                state = pb?.state ?: PlaybackState.STATE_NONE,
                actions = pb?.actions ?: 0L,
                hasMetadata = hasTrackMetadata(controller),
                lastPositionUpdateTime = pb?.lastPositionUpdateTime ?: 0L
            )
        }

        val ignoredPackages = prefs.load().ignoredPackages
        val orderedIndices = MediaSessionRanker.orderedUsableIndices(candidates, lastPlayingPackage, ignoredPackages)
        usableControllers = orderedIndices.mapNotNull { controllers.getOrNull(it) }

        val pinned = manuallyPinnedPackage?.let { pkg ->
            usableControllers.firstOrNull { it.packageName == pkg }
        }
        val best = pinned ?: usableControllers.firstOrNull()

        activeController = best
        if (best == null) {
            manuallyPinnedPackage = null
            DeckRuntimeStore.currentMedia = null
            mainHandler.removeCallbacks(progressTickRunnable)
            mainHandler.removeCallbacks(pauseTimeoutRunnable)
            MonoDeckWidgetProvider.updateAllWidgets(this)
            return
        }

        val bestPlaying = MediaSessionRanker.isPlayingState(best.playbackState?.state ?: PlaybackState.STATE_NONE)
        if (bestPlaying) {
            lastPlayingPackage = best.packageName
            prefs.recordAppUsed(best.packageName)
            DeckRuntimeStore.manualAppsOverride = false
        }

        publishControllerSnapshot(best)
    }

    fun cycleNextSession() {
        val list = usableControllers
        if (list.size <= 1) return
        val currentPkg = activeController?.packageName
        val currentIdx = list.indexOfFirst { it.packageName == currentPkg }
        val next = list[(currentIdx + 1) % list.size]
        manuallyPinnedPackage = next.packageName
        lastPlayingPackage = next.packageName
        activeController = next
        DeckRuntimeStore.manualAppsOverride = false
        optimisticTargetPlaying = null
        publishControllerSnapshot(next)
    }

    private fun publishControllerSnapshot(controller: MediaController) {
        val metadata = controller.metadata
        val state = controller.playbackState
        val rawPlaying = MediaSessionRanker.isPlayingState(state?.state ?: PlaybackState.STATE_NONE)
        val now = System.currentTimeMillis()
        val playing = if (optimisticTargetPlaying != null && now < optimisticUntilMs) {
            if (rawPlaying == optimisticTargetPlaying) {
                optimisticTargetPlaying = null
                rawPlaying
            } else {
                optimisticTargetPlaying!!
            }
        } else {
            optimisticTargetPlaying = null
            rawPlaying
        }
        val pkg = controller.packageName
        val appLabel = appRepo.resolveAppLabel(pkg)

        val title = metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: appLabel

        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: ""

        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val positionMs = computeEstimatedPosition(state, durationMs)
        val speed = (state?.playbackSpeed ?: 1.0f).let { if (it > 0.1f) it else 1.0f }

        // Detect audiobook / podcast seek-only sessions (no track skip, uses rewind/fast-forward)
        val actions = state?.actions ?: 0L
        val supportsSkip = (actions and (PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)) != 0L
        val customRewind = findRewindCustomAction(state)
        val customForward = findForwardCustomAction(state)
        val supportsSeek = (actions and (PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD)) != 0L ||
            customRewind != null || customForward != null
        val isSeekOnly = !supportsSkip && supportsSeek

        val rewindLabel = MediaSessionRanker.parseSeekLabel(customRewind?.name?.toString(), isForward = false)
        val forwardLabel = MediaSessionRanker.parseSeekLabel(customForward?.name?.toString(), isForward = true)

        val rawArt: Bitmap? = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        val scaledArt = rawArt?.let { downscaleArt(it, 320) }

        val prev = DeckRuntimeStore.currentMedia
        val lastPausedAt = when {
            playing -> 0L
            prev != null && prev.packageName == pkg && !prev.isPlaying && prev.lastPausedAtMs > 0L -> prev.lastPausedAtMs
            else -> now
        }

        DeckRuntimeStore.currentMedia = MediaSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            title = title.trim().ifEmpty { appLabel },
            artist = artist.trim(),
            isPlaying = playing,
            positionMs = positionMs,
            durationMs = durationMs,
            albumArt = scaledArt,
            lastPausedAtMs = lastPausedAt,
            updatedAtMs = now,
            playbackSpeed = speed,
            isSeekOnlyControls = isSeekOnly,
            rewindLabel = rewindLabel,
            forwardLabel = forwardLabel,
            sessionCount = usableControllers.size.coerceAtLeast(1),
            eqPhase = eqTickCounter
        )

        mainHandler.removeCallbacks(progressTickRunnable)
        mainHandler.removeCallbacks(pauseTimeoutRunnable)
        val config = prefs.load()
        if (playing && (config.showProgressBar || config.showEqualizer)) {
            mainHandler.postDelayed(progressTickRunnable, PROGRESS_TICK_MS)
        } else if (!playing && config.pauseTimeout != PauseTimeout.KEEP) {
            val remaining = (config.pauseTimeout.millis - (now - lastPausedAt)).coerceAtLeast(500L)
            mainHandler.postDelayed(pauseTimeoutRunnable, remaining)
        }

        MonoDeckWidgetProvider.updateAllWidgets(this)
    }

    private fun computeEstimatedPosition(state: PlaybackState?, durationMs: Long): Long {
        if (state == null || state.position < 0L) return 0L
        if (!MediaSessionRanker.isPlayingState(state.state)) return state.position.coerceAtLeast(0L)
        val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
        val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1f
        val est = state.position + (elapsed * speed).toLong()
        return if (durationMs > 0L) est.coerceIn(0L, durationMs) else est.coerceAtLeast(0L)
    }

    private fun downscaleArt(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(src, nw, nh, true) }.getOrDefault(src)
    }

    private fun hasTrackMetadata(controller: MediaController): Boolean {
        val md = controller.metadata ?: return false
        return !md.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() ||
            !md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).isNullOrBlank()
    }

    private fun findForwardCustomAction(pb: PlaybackState?): PlaybackState.CustomAction? {
        return pb?.customActions?.firstOrNull { action ->
            val name = action.name?.toString()?.lowercase().orEmpty()
            name.contains("forward") || name.contains("next") || name.contains("skip")
        }
    }

    private fun findRewindCustomAction(pb: PlaybackState?): PlaybackState.CustomAction? {
        return pb?.customActions?.firstOrNull { action ->
            val name = action.name?.toString()?.lowercase().orEmpty()
            name.contains("rewind") || name.contains("prev") || name.contains("back")
        }
    }

    fun refreshSessionsNow() {
        val manager = sessionManager ?: return
        val component = ComponentName(this, MediaMonitorService::class.java)
        runCatching { syncControllers(manager.getActiveSessions(component)) }
    }

    fun handlePlayPause() {
        val controller = activeController
        if (controller != null) {
            val state = controller.playbackState?.state ?: PlaybackState.STATE_NONE
            val currentSnapshot = DeckRuntimeStore.currentMedia
            val currentlyPlaying = if (optimisticTargetPlaying != null && System.currentTimeMillis() < optimisticUntilMs) {
                optimisticTargetPlaying!!
            } else {
                currentSnapshot?.isPlaying ?: MediaSessionRanker.isPlayingState(state)
            }
            val targetPlaying = !currentlyPlaying
            val now = System.currentTimeMillis()
            optimisticTargetPlaying = targetPlaying
            optimisticUntilMs = now + 450L

            if (currentSnapshot != null) {
                DeckRuntimeStore.currentMedia = currentSnapshot.copy(
                    isPlaying = targetPlaying,
                    lastPausedAtMs = if (targetPlaying) 0L else now,
                    updatedAtMs = now
                )
                MonoDeckWidgetProvider.updateAllWidgets(this)
            }

            if (currentlyPlaying) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
            return
        }
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }

    fun handleNext() {
        val controller = activeController ?: return
        val pb = controller.playbackState
        val actions = pb?.actions ?: 0L
        when {
            (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L -> controller.transportControls.skipToNext()
            (actions and PlaybackState.ACTION_FAST_FORWARD) != 0L -> controller.transportControls.fastForward()
            else -> {
                val custom = findForwardCustomAction(pb)
                if (custom != null) {
                    controller.transportControls.sendCustomAction(custom, custom.extras)
                } else {
                    controller.transportControls.skipToNext()
                }
            }
        }
    }

    fun handlePrevious() {
        val controller = activeController ?: return
        val pb = controller.playbackState
        val actions = pb?.actions ?: 0L
        when {
            (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L -> controller.transportControls.skipToPrevious()
            (actions and PlaybackState.ACTION_REWIND) != 0L -> controller.transportControls.rewind()
            else -> {
                val custom = findRewindCustomAction(pb)
                if (custom != null) {
                    controller.transportControls.sendCustomAction(custom, custom.extras)
                } else {
                    controller.transportControls.skipToPrevious()
                }
            }
        }
    }

    companion object {
        private const val PROGRESS_TICK_MS = 8_000L

        @Volatile
        var instance: MediaMonitorService? = null
            private set

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, MediaMonitorService::class.java).flattenToString()
            return enabled.split(":").any {
                it.equals(target, ignoreCase = true) || it.contains(context.packageName)
            }
        }
    }
}
