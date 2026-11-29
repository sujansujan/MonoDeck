package com.sujan.monodeck

import android.media.session.PlaybackState
import com.sujan.monodeck.media.MediaSessionRanker
import com.sujan.monodeck.media.SessionCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSessionRankerTest {

    @Test
    fun ignoresYoutubeBackgroundErrorSessionAndKeepsPausedAudiobookPlayer() {
        val candidates = listOf(
            // YouTube in STATE_ERROR with actions=0 (newer timestamp)
            SessionCandidate(
                index = 0,
                packageName = "app.morphe.android.youtube",
                state = PlaybackState.STATE_ERROR,
                actions = 0L,
                hasMetadata = true,
                lastPositionUpdateTime = 2078214731L
            ),
            // Smart Audiobook Player paused with valid actions
            SessionCandidate(
                index = 1,
                packageName = "ak.alizandro.smartaudiobookplayer",
                state = PlaybackState.STATE_PAUSED,
                actions = 3590L,
                hasMetadata = true,
                lastPositionUpdateTime = 2078048015L
            ),
            // Podcastify idle STATE_NONE
            SessionCandidate(
                index = 2,
                packageName = "com.extroverteddeveloper.podcastify",
                state = PlaybackState.STATE_NONE,
                actions = 4456447L,
                hasMetadata = true,
                lastPositionUpdateTime = 2037025478L
            )
        )

        assertFalse(MediaSessionRanker.isUsableCandidate(candidates[0]))
        assertFalse(MediaSessionRanker.isUsableCandidate(candidates[2]))

        val picked = MediaSessionRanker.pickBestIndex(
            candidates = candidates,
            lastPlayingPackage = "ak.alizandro.smartaudiobookplayer"
        )
        assertEquals(1, picked)
    }

    @Test
    fun stickyLastPlayingAppStaysSelectedWhenPaused() {
        val candidates = listOf(
            SessionCandidate(
                index = 0,
                packageName = "com.spotify.music",
                state = PlaybackState.STATE_PAUSED,
                actions = PlaybackState.ACTION_PLAY,
                hasMetadata = true,
                lastPositionUpdateTime = 5000L
            ),
            SessionCandidate(
                index = 1,
                packageName = "ak.alizandro.smartaudiobookplayer",
                state = PlaybackState.STATE_PAUSED,
                actions = PlaybackState.ACTION_PLAY,
                hasMetadata = true,
                lastPositionUpdateTime = 4000L
            )
        )

        val picked = MediaSessionRanker.pickBestIndex(
            candidates = candidates,
            lastPlayingPackage = "ak.alizandro.smartaudiobookplayer"
        )
        assertEquals(1, picked)
    }

    @Test
    fun returnsNullWhenOnlyDeadErrorOrNoneSessionsExist() {
        val candidates = listOf(
            SessionCandidate(0, "com.youtube", PlaybackState.STATE_ERROR, 0L, true, 100L),
            SessionCandidate(1, "com.podcast", PlaybackState.STATE_NONE, PlaybackState.ACTION_PLAY, true, 200L),
            SessionCandidate(2, "com.dead", PlaybackState.STATE_PAUSED, 0L, true, 300L)
        )

        assertNull(MediaSessionRanker.pickBestIndex(candidates, null))
    }

    @Test
    fun orderedUsableIndicesSupportsMultiSessionCyclingAndSeekLabelParsing() {
        val candidates = listOf(
            SessionCandidate(0, "app.ytm", PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PLAY, true, 500L),
            SessionCandidate(1, "app.audiobook", PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PAUSE, true, 400L),
            SessionCandidate(2, "app.dead", PlaybackState.STATE_ERROR, 0L, true, 900L)
        )
        assertEquals(listOf(1, 0), MediaSessionRanker.orderedUsableIndices(candidates, null))
        assertEquals(listOf(0), MediaSessionRanker.orderedUsableIndices(candidates, null, setOf("app.audiobook")))
        assertEquals("-15s", MediaSessionRanker.parseSeekLabel("Rewind 15 seconds", isForward = false))
        assertEquals("+30s", MediaSessionRanker.parseSeekLabel("Forward 30s", isForward = true))
        assertEquals("↺", MediaSessionRanker.parseSeekLabel("Rewind", isForward = false))
        assertEquals("↻", MediaSessionRanker.parseSeekLabel("Fast forward", isForward = true))
    }
}
