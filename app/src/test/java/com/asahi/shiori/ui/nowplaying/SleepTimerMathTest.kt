package com.asahi.shiori.ui.nowplaying

import com.asahi.shiori.playback.SleepTimerPhase
import com.asahi.shiori.playback.SleepTimerPresets
import com.asahi.shiori.playback.SleepTimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerMathTest {

    @Test
    fun resolveRulerSelection_insideCoverReturnsCancelZone() {
        val res = SleepTimerMath.resolveRulerSelection(
            fingerX = 240f,
            cancelBoundaryX = 260f,
            railStartX = 290f,
            railEndX = 990f
        )
        assertTrue(res.inCancelZone)
        assertNull(res.minutes)
        assertEquals(-1, res.presetIndex)
    }

    @Test
    fun resolveRulerSelection_mapsStartMidAndEndToPresets() {
        val start = SleepTimerMath.resolveRulerSelection(
            fingerX = 290f,
            cancelBoundaryX = 260f,
            railStartX = 290f,
            railEndX = 990f
        )
        assertFalse(start.inCancelZone)
        assertEquals(SleepTimerPresets.MINUTES.first(), start.minutes)
        assertEquals(0, start.presetIndex)

        val end = SleepTimerMath.resolveRulerSelection(
            fingerX = 990f,
            cancelBoundaryX = 260f,
            railStartX = 290f,
            railEndX = 990f
        )
        assertFalse(end.inCancelZone)
        assertEquals(SleepTimerPresets.MINUTES.last(), end.minutes)
        assertEquals(SleepTimerPresets.MINUTES.lastIndex, end.presetIndex)
        assertEquals(1f, end.normalizedFraction, 0.001f)
    }

    @Test
    fun formatRemainingCompact_handlesMinutesAndHours() {
        assertEquals("00:00", SleepTimerMath.formatRemainingCompact(0L))
        assertEquals("09:05", SleepTimerMath.formatRemainingCompact(9 * 60_000L + 5_000L))
        assertEquals("1:00:00", SleepTimerMath.formatRemainingCompact(60 * 60_000L))
        assertEquals("1:29:48", SleepTimerMath.formatRemainingCompact(89 * 60_000L + 48_000L))
    }

    @Test
    fun formatStateLabel_returnsNullWhenOffAndShortLabelWhenWaiting() {
        assertNull(SleepTimerMath.formatStateLabel(SleepTimerState(), "After track"))
        assertEquals(
            "After track",
            SleepTimerMath.formatStateLabel(
                SleepTimerState(phase = SleepTimerPhase.WAITING_TRACK_END),
                "After track"
            )
        )
        assertEquals(
            "29:48",
            SleepTimerMath.formatStateLabel(
                SleepTimerState(
                    phase = SleepTimerPhase.COUNTING,
                    totalDurationMs = 30 * 60_000L,
                    remainingMs = 29 * 60_000L + 48_000L
                ),
                "After track"
            )
        )
    }
}
