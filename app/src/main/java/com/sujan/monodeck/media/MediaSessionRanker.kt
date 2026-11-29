package com.sujan.monodeck.media

import android.media.session.PlaybackState

/**
 * Pure JVM-testable representation of a media session candidate used to pick
 * and cycle active controllers without letting errored/dead background sessions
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

    private val SECONDS_REGEX = Regex("(\\d{1,3})")

    fun isPlayingState(state: Int): Boolean {
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    fun isUsableCandidate(
        candidate: SessionCandidate,
        ignoredPackages: Set<String> = emptySet()
    ): Boolean {
        if (candidate.packageName in ignoredPackages) return false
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
     * Returns all usable candidate indices sorted by priority:
     * 1. Actively playing / buffering (most recently updated first)
     * 2. Sticky last-playing package if usable
     * 3. Remaining usable paused sessions (most recently updated first)
     */
    fun orderedUsableIndices(
        candidates: List<SessionCandidate>,
        lastPlayingPackage: String?,
        ignoredPackages: Set<String> = emptySet()
    ): List<Int> {
        val usable = candidates.filter { isUsableCandidate(it, ignoredPackages) }
        if (usable.isEmpty()) return emptyList()

        return usable.sortedWith(
            compareByDescending<SessionCandidate> { isPlayingState(it.state) }
                .thenByDescending { !lastPlayingPackage.isNullOrBlank() && it.packageName == lastPlayingPackage }
                .thenByDescending { it.lastPositionUpdateTime }
                .thenBy { it.index }
        ).map { it.index }
    }

    fun pickBestIndex(
        candidates: List<SessionCandidate>,
        lastPlayingPackage: String?,
        ignoredPackages: Set<String> = emptySet()
    ): Int? = orderedUsableIndices(candidates, lastPlayingPackage, ignoredPackages).firstOrNull()

    /**
     * Parses a short seek label from a custom action name (e.g. "Rewind 15 seconds" -> "-15",
     * "Forward 30s" -> "+30", "Rewind" -> "↺", "Fast forward" -> "↻").
     */
    fun parseSeekLabel(actionName: String?, isForward: Boolean): String {
        val fallback = if (isForward) "↻" else "↺"
        if (actionName.isNullOrBlank()) return fallback
        val num = SECONDS_REGEX.find(actionName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return if (num != null && num in 1..120) {
            if (isForward) "+${num}s" else "-${num}s"
        } else {
            fallback
        }
    }
}
