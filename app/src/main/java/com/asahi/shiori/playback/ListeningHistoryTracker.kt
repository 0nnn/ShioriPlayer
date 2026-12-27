package com.asahi.shiori.playback

/**
 * Pure JVM stateful accumulator tracking active playback time for the current track
 * to decide when a play event should be recorded into listening history.
 */
internal class ListeningHistoryTracker {
    private var trackUri: String? = null
    private var accumulatedMs: Long = 0L
    private var recorded: Boolean = false
    private var lastTickElapsedMs: Long = 0L

    fun reset(trackUri: String, nowElapsedMs: Long) {
        this.trackUri = trackUri
        this.accumulatedMs = 0L
        this.recorded = false
        this.lastTickElapsedMs = nowElapsedMs
    }

    fun startLoop(nowElapsedMs: Long) {
        lastTickElapsedMs = nowElapsedMs
    }

    /**
     * Advances the active listening timer by the elapsed interval since the previous tick
     * (clamped to [0, 500] ms to ignore suspended-thread jumps).
     *
     * @return `true` once when the track crosses either the duration or playback-ratio threshold.
     */
    fun onTick(
        trackUri: String,
        nowElapsedMs: Long,
        durationMs: Long,
        minDurationSec: Int,
        minRatioPercent: Int
    ): Boolean {
        val deltaMs = (nowElapsedMs - lastTickElapsedMs).coerceIn(0L, 500L)
        lastTickElapsedMs = nowElapsedMs

        if (trackUri != this.trackUri) {
            reset(trackUri, nowElapsedMs)
            return false
        }
        if (recorded) return false

        accumulatedMs += deltaMs
        val minDurMs = minDurationSec * 1000L
        val ratioMet = durationMs > 0L &&
            (accumulatedMs * 100L / durationMs) >= minRatioPercent
        if (accumulatedMs >= minDurMs || ratioMet) {
            recorded = true
            return true
        }
        return false
    }
}
