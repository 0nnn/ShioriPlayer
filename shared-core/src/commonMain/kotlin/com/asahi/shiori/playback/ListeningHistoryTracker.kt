package com.asahi.shiori.playback

import kotlinx.serialization.Serializable

@Serializable
data class ListeningHistoryEvent(
    val eventId: String,
    val trackUri: String,
    val resourceId: String? = null,
    val playedAtMs: Long,
    val listenedMs: Long,
    val durationMs: Long
)

/**
 * Bounded idempotent event-ID deduplicator ensuring repeated deliveries of the same listening
 * event never double-count history.
 */
class ListeningHistoryEventDeduplicator(
    private val maxRetainedIds: Int = 512
) {
    private val lock = Any()
    private val seen = LinkedHashSet<String>()

    fun tryAccept(eventId: String): Boolean {
        val trimmed = eventId.trim()
        if (trimmed.isEmpty()) return true
        return synchronized(lock) {
            if (!seen.add(trimmed)) return@synchronized false
            while (seen.size > maxRetainedIds) {
                val oldest = seen.iterator().next()
                seen.remove(oldest)
            }
            true
        }
    }

    fun contains(eventId: String): Boolean = synchronized(lock) {
        eventId.trim() in seen
    }

    fun clear() {
        synchronized(lock) {
            seen.clear()
        }
    }
}

/**
 * Pure multiplatform stateful accumulator tracking active playback time for the current track
 * to decide when a play event should be recorded into listening history.
 *
 * Defaults match Android's canonical rules (`50%` playback ratio OR `76s` active listening time).
 */
class ListeningHistoryTracker {
    private var trackUri: String? = null
    private var entryId: String? = null
    private var resourceId: String? = null
    private var accumulatedMs: Long = 0L
    private var recorded: Boolean = false
    private var lastTickElapsedMs: Long = 0L
    private var paused: Boolean = false
    private var playSessionSeq: Long = 0L

    fun reset(
        trackUri: String,
        nowElapsedMs: Long,
        entryId: String? = null,
        resourceId: String? = null
    ) {
        this.trackUri = trackUri
        this.entryId = entryId
        this.resourceId = resourceId
        this.accumulatedMs = 0L
        this.recorded = false
        this.lastTickElapsedMs = nowElapsedMs
        this.paused = false
        this.playSessionSeq += 1L
    }

    fun onPaused() {
        paused = true
    }

    fun startLoop(nowElapsedMs: Long) {
        lastTickElapsedMs = nowElapsedMs
        paused = false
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
        minDurationSec: Int = DEFAULT_MIN_DURATION_SEC,
        minRatioPercent: Int = DEFAULT_MIN_RATIO_PERCENT
    ): Boolean = onTickEvent(
        trackUri = trackUri,
        nowElapsedMs = nowElapsedMs,
        playedAtWallMs = nowElapsedMs,
        durationMs = durationMs,
        minDurationSec = minDurationSec,
        minRatioPercent = minRatioPercent
    ) != null

    /**
     * Advances the active listening timer and emits a single [ListeningHistoryEvent] with a
     * deterministic session-unique `eventId` once either threshold is crossed.
     */
    fun onTickEvent(
        trackUri: String,
        nowElapsedMs: Long,
        playedAtWallMs: Long,
        durationMs: Long,
        minDurationSec: Int = DEFAULT_MIN_DURATION_SEC,
        minRatioPercent: Int = DEFAULT_MIN_RATIO_PERCENT,
        entryId: String? = null,
        resourceId: String? = null
    ): ListeningHistoryEvent? {
        val switchedEntry = entryId != null && this.entryId != null && entryId != this.entryId
        if (trackUri != this.trackUri || switchedEntry) {
            reset(trackUri = trackUri, nowElapsedMs = nowElapsedMs, entryId = entryId, resourceId = resourceId)
            return null
        }
        if (paused) {
            lastTickElapsedMs = nowElapsedMs
            paused = false
            return null
        }
        val deltaMs = (nowElapsedMs - lastTickElapsedMs).coerceIn(0L, 500L)
        lastTickElapsedMs = nowElapsedMs

        if (recorded) return null

        accumulatedMs += deltaMs
        val effectiveMinDurSec = minDurationSec.coerceAtLeast(1)
        val effectiveMinRatio = minRatioPercent.coerceIn(1, 100)
        val minDurMs = effectiveMinDurSec * 1000L
        val ratioMet = durationMs > 0L &&
            (accumulatedMs * 100L / durationMs) >= effectiveMinRatio
        if (accumulatedMs >= minDurMs || ratioMet) {
            recorded = true
            val effectiveEntry = entryId ?: this.entryId ?: "track"
            val effectiveResource = resourceId ?: this.resourceId
            val eventId = "play:$playSessionSeq:$effectiveEntry:$playedAtWallMs:${trackUri.hashCode()}"
            return ListeningHistoryEvent(
                eventId = eventId,
                trackUri = trackUri,
                resourceId = effectiveResource,
                playedAtMs = playedAtWallMs,
                listenedMs = accumulatedMs,
                durationMs = durationMs
            )
        }
        return null
    }

    companion object {
        const val DEFAULT_MIN_RATIO_PERCENT = 50
        const val DEFAULT_MIN_DURATION_SEC = 76
    }
}
