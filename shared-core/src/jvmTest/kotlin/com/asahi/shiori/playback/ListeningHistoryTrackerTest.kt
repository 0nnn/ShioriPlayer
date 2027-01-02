package com.asahi.shiori.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun defaultThresholdsMatchFiftyPercentOrSeventySixSeconds() {
        // Long track (5 min): triggers at exactly 76s, not before.
        val longTracker = ListeningHistoryTracker()
        longTracker.reset("file:///long.flac", nowElapsedMs = 0L)
        var now = 0L
        repeat(151) { // 151 * 500ms = 75,500ms
            now += 500L
            assertFalse(longTracker.onTick("file:///long.flac", now, durationMs = 300_000L))
        }
        now += 500L // 76,000ms
        assertTrue(longTracker.onTick("file:///long.flac", now, durationMs = 300_000L))

        // Short track (40s): triggers at 50% (20s).
        val shortTracker = ListeningHistoryTracker()
        shortTracker.reset("file:///short.flac", nowElapsedMs = 0L)
        var sNow = 0L
        repeat(39) { // 19,500ms
            sNow += 500L
            assertFalse(shortTracker.onTick("file:///short.flac", sNow, durationMs = 40_000L))
        }
        sNow += 500L // 20,000ms = 50%
        assertTrue(shortTracker.onTick("file:///short.flac", sNow, durationMs = 40_000L))
    }

    @Test
    fun rapidTrackSkipsNeverRecordHistory() {
        val tracker = ListeningHistoryTracker()
        var now = 0L
        for (i in 1..10) {
            val uri = "file:///track-$i.flac"
            tracker.reset(uri, nowElapsedMs = now, entryId = "e$i")
            repeat(2) {
                now += 500L
                val event = tracker.onTickEvent(
                    trackUri = uri,
                    nowElapsedMs = now,
                    playedAtWallMs = 1_700_000_000_000L + now,
                    durationMs = 180_000L,
                    entryId = "e$i"
                )
                assertNull("Rapid skip should never record history", event)
            }
        }
    }

    @Test
    fun pauseGapDoesNotCountTowardListenedDuration() {
        val tracker = ListeningHistoryTracker()
        tracker.reset("file:///pause.flac", nowElapsedMs = 0L, entryId = "e1")

        // Active listening: 1,000ms (25% of 4,000ms track -> threshold is 2,000ms)
        assertNull(tracker.onTickEvent("file:///pause.flac", 500L, 1_000L, 4_000L, entryId = "e1"))
        assertNull(tracker.onTickEvent("file:///pause.flac", 1_000L, 1_500L, 4_000L, entryId = "e1"))

        // Pause for 60s
        tracker.onPaused()

        // First tick after resume only re-anchors clock, does not add pause gap
        assertNull(tracker.onTickEvent("file:///pause.flac", 61_000L, 61_500L, 4_000L, entryId = "e1"))
        // 500ms more active listening -> 1,500ms total (< 2,000ms)
        assertNull(tracker.onTickEvent("file:///pause.flac", 61_500L, 62_000L, 4_000L, entryId = "e1"))
        // Next 500ms -> 2,000ms total (50%) -> emits event
        val event = tracker.onTickEvent("file:///pause.flac", 62_000L, 62_500L, 4_000L, entryId = "e1")
        assertNotNull(event)
        assertEquals(2_000L, event?.listenedMs)
    }

    @Test
    fun onTickEventEmitsUniqueEventIdAndDeduplicatorDropsRepeats() {
        val tracker = ListeningHistoryTracker()
        val dedup = ListeningHistoryEventDeduplicator(maxRetainedIds = 4)

        tracker.reset("file:///song.flac", nowElapsedMs = 0L, entryId = "e1", resourceId = "res-1")
        val firstEvent = tracker.onTickEvent("file:///song.flac", 500L, 10_000L, 1_000L, entryId = "e1", resourceId = "res-1")
        assertNotNull(firstEvent)
        assertEquals("res-1", firstEvent!!.resourceId)
        assertNull(tracker.onTickEvent("file:///song.flac", 1_000L, 10_500L, 1_000L, entryId = "e1", resourceId = "res-1"))

        assertTrue(dedup.tryAccept(firstEvent.eventId))
        assertFalse("Duplicate delivery of same eventId must be dropped", dedup.tryAccept(firstEvent.eventId))

        // Replaying the same track in a new play session emits a distinct eventId
        tracker.reset("file:///song.flac", nowElapsedMs = 2_000L, entryId = "e2", resourceId = "res-1")
        val secondEvent = tracker.onTickEvent("file:///song.flac", 2_500L, 12_000L, 1_000L, entryId = "e2", resourceId = "res-1")
        assertNotNull(secondEvent)
        assertNotEquals(firstEvent.eventId, secondEvent!!.eventId)
        assertTrue(dedup.tryAccept(secondEvent.eventId))
    }
}
