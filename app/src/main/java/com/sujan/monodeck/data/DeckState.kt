package com.sujan.monodeck.data

import android.graphics.Bitmap

data class MediaSnapshot(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val albumArt: Bitmap? = null,
    val lastPausedAtMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val playbackSpeed: Float = 1.0f,
    val isSeekOnlyControls: Boolean = false,
    val rewindLabel: String = "↺",
    val forwardLabel: String = "↻",
    val sessionCount: Int = 1,
    val eqPhase: Int = 0
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

data class MusicAppInfo(
    val packageName: String,
    val label: String,
    val isDetectedAudioApp: Boolean = false
)

data class AudioDeviceState(
    val isExternalAudioConnected: Boolean = false,
    val deviceLabel: String = "AUDIO",
    val batteryLevel: Int? = null
)

enum class ResolvedDeckMode {
    NOW_PLAYING,
    MUSIC_APPS,
    IDLE_MINIMAL,
    IDLE_STEALTH
}

object DeckStateResolver {
    fun resolve(
        config: DeckConfig,
        media: MediaSnapshot?,
        audioDevice: AudioDeviceState,
        manualAppsOverride: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): ResolvedDeckMode {
        val hasFreshMedia = isMediaActive(media, config.pauseTimeout, nowMs)

        if (manualAppsOverride) {
            return ResolvedDeckMode.MUSIC_APPS
        }

        if (hasFreshMedia) {
            return ResolvedDeckMode.NOW_PLAYING
        }

        if (config.autoSurfaceOnHeadphones && audioDevice.isExternalAudioConnected) {
            return ResolvedDeckMode.MUSIC_APPS
        }

        return when (config.idleMode) {
            IdleMode.ALWAYS_APPS -> ResolvedDeckMode.MUSIC_APPS
            IdleMode.MINIMAL_IDLE -> ResolvedDeckMode.IDLE_MINIMAL
            IdleMode.STEALTH -> ResolvedDeckMode.IDLE_STEALTH
        }
    }

    fun isMediaActive(
        media: MediaSnapshot?,
        pauseTimeout: PauseTimeout,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (media == null) return false
        if (media.isPlaying) return true
        if (pauseTimeout == PauseTimeout.KEEP) return true
        if (pauseTimeout == PauseTimeout.IMMEDIATE) return false
        val pausedAt = if (media.lastPausedAtMs > 0L) media.lastPausedAtMs else media.updatedAtMs
        return (nowMs - pausedAt) < pauseTimeout.millis
    }

    fun isCompactLayout(layoutMode: LayoutMode, heightDp: Int): Boolean {
        return when (layoutMode) {
            LayoutMode.COMPACT -> true
            LayoutMode.FULL -> false
            LayoutMode.AUTO -> heightDp < 105
        }
    }

    fun shouldShowPlayingDock(
        config: DeckConfig,
        audioDevice: AudioDeviceState,
        compact: Boolean,
        hasApps: Boolean,
        inlineDockExpanded: Boolean = false
    ): Boolean {
        if (compact || !hasApps) return false
        if (inlineDockExpanded && config.inlineDockOnTap) return true
        return when (config.playingDockMode) {
            PlayingDockMode.ALWAYS -> true
            PlayingDockMode.ON_HEADPHONES -> audioDevice.isExternalAudioConnected
            PlayingDockMode.SEPARATE -> false
        }
    }
}

object DeckRuntimeStore {
    @Volatile
    var currentMedia: MediaSnapshot? = null

    @Volatile
    var audioDevice: AudioDeviceState = AudioDeviceState()

    @Volatile
    var manualAppsOverride: Boolean = false

    @Volatile
    var inlineDockExpanded: Boolean = false

    @Volatile
    var isListenerConnected: Boolean = false
}
