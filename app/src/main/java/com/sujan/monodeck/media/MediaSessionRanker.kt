package com.sujan.monodeck.media

import android.media.session.PlaybackState

/**
 * Pure JVM-testable representation of a media session candidate used to pick
 * the best active controller without letting errored/dead background sessions
 * (e.g., YouTube STATE_ERROR with actions=0) hijack the widget.
 */
data class SessionCandidate(
    val index: Int,
    val packageName: String,
    val state: Int,
    val actions: Long,
    val hasMetadata: Boolean,
    val lastPositionUpdateTime: Long
)

object MediaSessionRanker {

    private const val CONTROLLABLE_ACTIONS_MASK =
        PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_REWIND

    fun isPlayingState(state: Int): Boolean {
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    fun isUsableCandidate(candidate: SessionCandidate): Boolean {
        if (!candidate.hasMetadata) return false
        if (isPlayingState(candidate.state)) return true

        // Reject errored, stopped, or uninitialized sessions (e.g. YouTube background premium error)
        if (candidate.state == PlaybackState.STATE_ERROR ||
            candidate.state == PlaybackState.STATE_NONE ||
            candidate.state == PlaybackState.STATE_STOPPED
        ) {
            return false
        }

        // For paused/connecting/other states, require at least one valid playback action
        return (candidate.actions and CONTROLLABLE_ACTIONS_MASK) != 0L
    }

    /**
     * Picks the index of the best media session, or null if none are usable.
     *
     * Priority:
     * 1. Actively playing / buffering (most recently updated wins)
     * 2. Sticky last-playing package if it is still a usable paused session
     * 3. Most recently updated usable paused session
     */
    fun pickBestIndex(
        candidates: List<SessionCandidate>,
        lastPlayingPackage: String?
    ): Int? {
        val usable = candidates.filter { isUsableCandidate(it) }
        if (usable.isEmpty()) return null

        val playing = usable.filter { isPlayingState(it.state) }
        if (playing.isNotEmpty()) {
            return playing.maxWithOrNull(
                compareBy<SessionCandidate> { it.lastPositionUpdateTime }
                    .thenBy { -it.index }
            )?.index
        }

        // Stick to the app that was most recently playing when the user pauses it
        if (!lastPlayingPackage.isNullOrBlank()) {
            val sticky = usable.firstOrNull { it.packageName == lastPlayingPackage }
            if (sticky != null) return sticky.index
        }

        return usable.maxWithOrNull(
            compareBy<SessionCandidate> { it.lastPositionUpdateTime }
                .thenBy { -it.index }
        )?.index
    }
}
