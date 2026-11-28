package com.sujan.monodeck.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import android.media.AudioManager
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
    private var activeController: MediaController? = null

    private val pauseTimeoutRunnable = Runnable {
        MonoDeckWidgetProvider.updateAllWidgets(this)
    }

    private val progressTickRunnable = object : Runnable {
        override fun run() {
            val controller = activeController
            val state = controller?.playbackState
            if (controller != null && isPlayingState(state?.state)) {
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
            // When headphones newly connect, clear manual override so contextual flow kicks in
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

        for (controller in controllers) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    selectBestController(controllers)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    if (controller == activeController) {
                        publishControllerSnapshot(controller)
                    } else {
                        selectBestController(controllers)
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
        val best = controllers.firstOrNull { isPlayingState(it.playbackState?.state) }
            ?: controllers.firstOrNull { hasTrackMetadata(it) && it.playbackState?.state != PlaybackState.STATE_NONE }
            ?: controllers.firstOrNull { hasTrackMetadata(it) }

        activeController = best
        if (best == null) {
            DeckRuntimeStore.currentMedia = null
            mainHandler.removeCallbacks(progressTickRunnable)
            mainHandler.removeCallbacks(pauseTimeoutRunnable)
            MonoDeckWidgetProvider.updateAllWidgets(this)
            return
        }

        if (isPlayingState(best.playbackState?.state)) {
            // Auto-return from manual apps view when playback starts
            DeckRuntimeStore.manualAppsOverride = false
        }

        publishControllerSnapshot(best)
    }

    private fun publishControllerSnapshot(controller: MediaController) {
        val metadata = controller.metadata
        val state = controller.playbackState
        val playing = isPlayingState(state?.state)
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

        val rawArt: Bitmap? = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        // Downscale album art cleanly so we never hold giant bitmaps in memory
        val scaledArt = rawArt?.let { downscaleArt(it, 128) }

        val prev = DeckRuntimeStore.currentMedia
        val now = System.currentTimeMillis()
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
            updatedAtMs = now
        )

        // Schedule gentle progress bar updates while playing, or pause timeout when paused
        mainHandler.removeCallbacks(progressTickRunnable)
        mainHandler.removeCallbacks(pauseTimeoutRunnable)
        val config = prefs.load()
        if (playing && config.showProgressBar && durationMs > 0L) {
            mainHandler.postDelayed(progressTickRunnable, PROGRESS_TICK_MS)
        } else if (!playing && config.pauseTimeout != PauseTimeout.KEEP) {
            val remaining = (config.pauseTimeout.millis - (now - lastPausedAt)).coerceAtLeast(500L)
            mainHandler.postDelayed(pauseTimeoutRunnable, remaining)
        }

        MonoDeckWidgetProvider.updateAllWidgets(this)
    }

    private fun computeEstimatedPosition(state: PlaybackState?, durationMs: Long): Long {
        if (state == null || state.position < 0L) return 0L
        if (!isPlayingState(state.state)) return state.position.coerceAtLeast(0L)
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

    private fun isPlayingState(state: Int?): Boolean {
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    fun refreshSessionsNow() {
        val manager = sessionManager ?: return
        val component = ComponentName(this, MediaMonitorService::class.java)
        runCatching { syncControllers(manager.getActiveSessions(component)) }
    }

    fun handlePlayPause() {
        val controller = activeController
        if (controller != null) {
            if (isPlayingState(controller.playbackState?.state)) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
            return
        }
        // Fallback: dispatch system media key
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }

    fun handleNext() {
        activeController?.transportControls?.skipToNext()
    }

    fun handlePrevious() {
        activeController?.transportControls?.skipToPrevious()
    }

    fun handleOpenActiveApp() {
        val controller = activeController
        val pendingIntent = controller?.sessionActivity
        if (pendingIntent != null) {
            val sent = runCatching { pendingIntent.send() }.isSuccess
            if (sent) return
        }
        val pkg = controller?.packageName ?: DeckRuntimeStore.currentMedia?.packageName ?: return
        launchPackage(this, pkg)
    }

    companion object {
        private const val PROGRESS_TICK_MS = 10_000L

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

        fun launchPackage(context: Context, packageName: String) {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: return
            runCatching { context.startActivity(intent) }
        }
    }
}
