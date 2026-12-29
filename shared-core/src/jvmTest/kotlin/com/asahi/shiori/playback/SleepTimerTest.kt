package com.asahi.shiori.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {

    @Test
    fun presets_startAtTenMinutes_withoutZeroMinuteNotch() {
        assertEquals(10, SleepTimerPresets.MINUTES.first())
        assertEquals(120, SleepTimerPresets.MINUTES.last())
        assertFalse(SleepTimerPresets.MINUTES.contains(0))
    }

    @Test
    fun countdownExpired_whilePlaying_waitsForTrackEndThenExits() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var now = 1_000L
        var shutdownCount = 0
        var isPlaying = true
        val manager = SleepTimerManager(scope = scope, clockMs = { now })
        manager.attachPlaybackHooks(
            isTrackPlaying = { isPlaying },
            onShutdown = { shutdownCount++ }
        )

        manager.start(minutes = 15)
        assertEquals(SleepTimerPhase.COUNTING, manager.state.value.phase)
        assertEquals(15 * 60_000L, manager.state.value.totalDurationMs)

        // Advance clock past deadline and trigger expiry while song is still playing
        now += 15 * 60_000L
        manager.onCountdownExpired()
        assertEquals(SleepTimerPhase.WAITING_TRACK_END, manager.state.value.phase)
        assertEquals(0L, manager.state.value.remainingMs)
        assertEquals(0, shutdownCount)

        // When current song naturally completes, playback stops and app exits
        val consumed = manager.onTrackNaturallyEnded()
        assertTrue(consumed)
        assertEquals(1, shutdownCount)
        assertEquals(SleepTimerPhase.OFF, manager.state.value.phase)

        // Subsequent track transitions do not re-trigger exit
        assertFalse(manager.onTrackNaturallyEnded())
        assertEquals(1, shutdownCount)
        scope.cancel()
    }

    @Test
    fun countdownExpired_whilePaused_shutsDownImmediately() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var now = 5_000L
        var shutdownCount = 0
        val manager = SleepTimerManager(scope = scope, clockMs = { now })
        manager.attachPlaybackHooks(
            isTrackPlaying = { false },
            onShutdown = { shutdownCount++ }
        )

        manager.start(minutes = 10)
        now += 10 * 60_000L
        manager.onCountdownExpired()

        assertEquals(1, shutdownCount)
        assertEquals(SleepTimerPhase.OFF, manager.state.value.phase)
        scope.cancel()
    }

    @Test
    fun cancel_resetsWaitingPhaseAndPreventsExit() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var now = 0L
        var shutdownCount = 0
        val manager = SleepTimerManager(scope = scope, clockMs = { now })
        manager.attachPlaybackHooks(
            isTrackPlaying = { true },
            onShutdown = { shutdownCount++ }
        )

        manager.start(minutes = 30)
        now += 30 * 60_000L
        manager.onCountdownExpired()
        assertEquals(SleepTimerPhase.WAITING_TRACK_END, manager.state.value.phase)

        manager.cancel()
        assertEquals(SleepTimerPhase.OFF, manager.state.value.phase)
        assertFalse(manager.onTrackNaturallyEnded())
        assertEquals(0, shutdownCount)
        scope.cancel()
    }
}
