package com.asahi.shiori.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningHistoryTrackerTest {

    @Test
    fun recordsOnceWhenDurationThresholdReached() {
        val tracker = ListeningHistoryTracker()
        tracker.reset("content://track/1", nowElapsedMs = 1_000L)

        // 10 ticks of 200ms = 2,000ms (< 3s threshold, < 50% of 200s)
        var now = 1_000L
        repeat(10) {
            now += 200L
            assertFalse(
                tracker.onTick(
                    trackUri = "content://track/1",
                    nowElapsedMs = now,
                    durationMs = 200_000L,
                    minDurationSec = 3,
                    minRatioPercent = 50
                )
            )
        }

        // 5 more ticks of 200ms -> hits 3,000ms on the 5th tick
        var recordedCount = 0
        repeat(8) {
            now += 200L
            if (tracker.onTick("content://track/1", now, 200_000L, 3, 50)) {
                recordedCount++
            }
        }
        assertTrue("Expected exactly one record trigger, got $recordedCount", recordedCount == 1)
    }

    @Test
    fun recordsOnceWhenRatioThresholdReachedAndClampsLargeJumps() {
        val tracker = ListeningHistoryTracker()
        tracker.reset("content://track/short", nowElapsedMs = 0L)

        // Huge thread jump of 60s should clamp to 500ms, not immediately pass 50% of 2s
        assertFalse(tracker.onTick("content://track/short", 60_000L, 2_000L, 76, 50))
        // Next 500ms reaches 1,000ms = 50% of 2,000ms
        assertTrue(tracker.onTick("content://track/short", 60_500L, 2_000L, 76, 50))
        // Subsequent ticks stay false
        assertFalse(tracker.onTick("content://track/short", 61_000L, 2_000L, 76, 50))
    }

    @Test
    fun resetsAutomaticallyWhenTrackUriChanges() {
        val tracker = ListeningHistoryTracker()
        tracker.reset("content://track/a", nowElapsedMs = 0L)
        assertTrue(tracker.onTick("content://track/a", 500L, 1_000L, 76, 50))

        // Switching to a new track URI resets state and does not trigger on the first tick
        assertFalse(tracker.onTick("content://track/b", 1_000L, 1_000L, 76, 50))
        assertTrue(tracker.onTick("content://track/b", 1_500L, 1_000L, 76, 50))
    }
}
