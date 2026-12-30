package com.asahi.shiori.ui.nowplaying

import com.asahi.shiori.playback.SleepTimerPhase
import com.asahi.shiori.playback.SleepTimerPresets
import com.asahi.shiori.playback.SleepTimerState
import kotlin.math.abs
import kotlin.math.roundToInt

data class SleepTimerRulerSelection(
    val inCancelZone: Boolean,
    val presetIndex: Int,
    val minutes: Int?,
    val normalizedFraction: Float
)

object SleepTimerMath {

    /**
     * Maps horizontal pointer coordinate [fingerX] on the Scheme-B landscape tension ruler
     * to cancel zone vs discrete preset notch with smooth magnetic detent fraction.
     */
    fun resolveRulerSelection(
        fingerX: Float,
        cancelBoundaryX: Float,
        railStartX: Float,
        railEndX: Float,
        presets: List<Int> = SleepTimerPresets.MINUTES
    ): SleepTimerRulerSelection {
        if (presets.isEmpty() || fingerX <= cancelBoundaryX) {
            return SleepTimerRulerSelection(
                inCancelZone = true,
                presetIndex = -1,
                minutes = null,
                normalizedFraction = 0f
            )
        }
        val span = (railEndX - railStartX).coerceAtLeast(1f)
        val rawT = ((fingerX - railStartX) / span).coerceIn(0f, 1f)
        val lastIdx = (presets.size - 1).coerceAtLeast(1)
        val exactPos = rawT * lastIdx
        val idx = exactPos.roundToInt().coerceIn(0, presets.lastIndex)
        val snappedT = idx.toFloat() / lastIdx.toFloat()
        // Subtle ratchet magnetism: pull 72% toward discrete notch while keeping continuous tension feel
        val magneticT = rawT * 0.28f + snappedT * 0.72f
        return SleepTimerRulerSelection(
            inCancelZone = false,
            presetIndex = idx,
            minutes = presets[idx],
            normalizedFraction = magneticT.coerceIn(0f, 1f)
        )
    }

    fun nearestPresetIndex(
        minutes: Int,
        presets: List<Int> = SleepTimerPresets.MINUTES
    ): Int {
        if (presets.isEmpty()) return 0
        var bestIdx = 0
        var bestDiff = Int.MAX_VALUE
        for (i in presets.indices) {
            val diff = abs(presets[i] - minutes)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return bestIdx
    }

    /** Formats remaining duration compactly as MM:SS or H:MM:SS for minimal displays. */
    fun formatRemainingCompact(remainingMs: Long): String {
        val totalSec = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        val minStr = if (mins < 10L) "0$mins" else "$mins"
        val secStr = if (secs < 10L) "0$secs" else "$secs"
        return if (hours > 0L) {
            "$hours:$minStr:$secStr"
        } else {
            "$minStr:$secStr"
        }
    }

    fun formatStateLabel(state: SleepTimerState, waitTrackEndLabel: String): String? {
        return when (state.phase) {
            SleepTimerPhase.OFF -> null
            SleepTimerPhase.COUNTING -> formatRemainingCompact(state.remainingMs)
            SleepTimerPhase.WAITING_TRACK_END -> waitTrackEndLabel
        }
    }
}
