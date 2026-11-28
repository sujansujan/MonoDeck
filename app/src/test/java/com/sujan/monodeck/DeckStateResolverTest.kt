package com.sujan.monodeck

import com.sujan.monodeck.data.AudioDeviceState
import com.sujan.monodeck.data.DeckConfig
import com.sujan.monodeck.data.DeckStateResolver
import com.sujan.monodeck.data.IdleMode
import com.sujan.monodeck.data.LayoutMode
import com.sujan.monodeck.data.MediaSnapshot
import com.sujan.monodeck.data.PauseTimeout
import com.sujan.monodeck.data.ResolvedDeckMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckStateResolverTest {

    private fun playingMedia() = MediaSnapshot(
        packageName = "com.spotify.music",
        appLabel = "Spotify",
        title = "Midnight City",
        artist = "M83",
        isPlaying = true,
        positionMs = 60_000L,
        durationMs = 240_000L,
        lastPausedAtMs = 0L,
        updatedAtMs = 1_000L
    )

    @Test
    fun activePlaybackAlwaysShowsNowPlayingUnlessManualAppsOverride() {
        val config = DeckConfig(idleMode = IdleMode.STEALTH)
        val mode = DeckStateResolver.resolve(
            config = config,
            media = playingMedia(),
            audioDevice = AudioDeviceState(),
            manualAppsOverride = false,
            nowMs = 2_000L
        )
        assertEquals(ResolvedDeckMode.NOW_PLAYING, mode)

        val overridden = DeckStateResolver.resolve(
            config = config,
            media = playingMedia(),
            audioDevice = AudioDeviceState(),
            manualAppsOverride = true,
            nowMs = 2_000L
        )
        assertEquals(ResolvedDeckMode.MUSIC_APPS, overridden)
    }

    @Test
    fun headphonesSurfaceMusicAppsEvenInStealthIdleMode() {
        val config = DeckConfig(
            idleMode = IdleMode.STEALTH,
            autoSurfaceOnHeadphones = true
        )
        val idle = DeckStateResolver.resolve(
            config = config,
            media = null,
            audioDevice = AudioDeviceState(isExternalAudioConnected = false),
            manualAppsOverride = false
        )
        assertEquals(ResolvedDeckMode.IDLE_STEALTH, idle)

        val plugged = DeckStateResolver.resolve(
            config = config,
            media = null,
            audioDevice = AudioDeviceState(isExternalAudioConnected = true, deviceLabel = "HEADPHONES"),
            manualAppsOverride = false
        )
        assertEquals(ResolvedDeckMode.MUSIC_APPS, plugged)
    }

    @Test
    fun pausedMediaRespectsTimeout() {
        val paused = playingMedia().copy(isPlaying = false, lastPausedAtMs = 10_000L)
        val config = DeckConfig(
            idleMode = IdleMode.MINIMAL_IDLE,
            pauseTimeout = PauseTimeout.ONE_MINUTE
        )

        val withinWindow = DeckStateResolver.resolve(
            config = config,
            media = paused,
            audioDevice = AudioDeviceState(),
            manualAppsOverride = false,
            nowMs = 45_000L
        )
        assertEquals(ResolvedDeckMode.NOW_PLAYING, withinWindow)

        val expired = DeckStateResolver.resolve(
            config = config,
            media = paused,
            audioDevice = AudioDeviceState(),
            manualAppsOverride = false,
            nowMs = 80_000L
        )
        assertEquals(ResolvedDeckMode.IDLE_MINIMAL, expired)
    }

    @Test
    fun responsiveLayoutSwitchesBasedOnHeight() {
        assertTrue(DeckStateResolver.isCompactLayout(LayoutMode.AUTO, 64))
        assertFalse(DeckStateResolver.isCompactLayout(LayoutMode.AUTO, 140))
        assertTrue(DeckStateResolver.isCompactLayout(LayoutMode.COMPACT, 180))
        assertFalse(DeckStateResolver.isCompactLayout(LayoutMode.FULL, 52))
    }

    @Test
    fun playingDockShowsAutomaticallyOnBluetoothOrWhenAlwaysEnabled() {
        val btConnected = AudioDeviceState(isExternalAudioConnected = true, deviceLabel = "BT AUDIO")
        val noBt = AudioDeviceState(isExternalAudioConnected = false)

        val defaultCfg = DeckConfig()
        assertTrue(DeckStateResolver.shouldShowPlayingDock(defaultCfg, btConnected, compact = false, hasApps = true))
        assertFalse(DeckStateResolver.shouldShowPlayingDock(defaultCfg, noBt, compact = false, hasApps = true))
        assertFalse(DeckStateResolver.shouldShowPlayingDock(defaultCfg, btConnected, compact = true, hasApps = true))

        val alwaysCfg = DeckConfig(playingDockMode = com.sujan.monodeck.data.PlayingDockMode.ALWAYS)
        assertTrue(DeckStateResolver.shouldShowPlayingDock(alwaysCfg, noBt, compact = false, hasApps = true))

        val separateCfg = DeckConfig(playingDockMode = com.sujan.monodeck.data.PlayingDockMode.SEPARATE)
        assertFalse(DeckStateResolver.shouldShowPlayingDock(separateCfg, btConnected, compact = false, hasApps = true))
    }
}
