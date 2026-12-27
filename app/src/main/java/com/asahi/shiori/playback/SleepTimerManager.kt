package com.asahi.shiori.playback

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

object SleepTimerPresets {
    /** Preset durations in minutes (minimum 10 min; no 0m notch). */
    val MINUTES: List<Int> = listOf(10, 15, 20, 30, 45, 60, 90, 120)
    val QUICK_CHIPS_MINUTES: List<Int> = listOf(15, 30, 45, 60)
    const val DEFAULT_MINUTES: Int = 30
}

enum class SleepTimerPhase {
    OFF,
    COUNTING,
    WAITING_TRACK_END
}

data class SleepTimerState(
    val phase: SleepTimerPhase = SleepTimerPhase.OFF,
    val totalDurationMs: Long = 0L,
    val remainingMs: Long = 0L
) {
    val isActive: Boolean get() = phase != SleepTimerPhase.OFF

    val remainingFraction: Float
        get() = when (phase) {
            SleepTimerPhase.OFF,
            SleepTimerPhase.WAITING_TRACK_END -> 0f
            SleepTimerPhase.COUNTING -> if (totalDurationMs > 0L) {
                (remainingMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        }
}

/**
 * Process-wide sleep timer controller shared between PlaybackService, NowPlaying UI, and MainActivity.
 *
 * Philosophy: When the countdown expires while a track is playing, the timer transitions into
 * [SleepTimerPhase.WAITING_TRACK_END] so the listener finishes the current song naturally before
 * playback stops and the app exits cleanly.
 */
@Singleton
class SleepTimerManager internal constructor(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long
) {
    @Inject
    constructor() : this(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        clockMs = { SystemClock.elapsedRealtime() }
    )

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private val _exitAppEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val exitAppEvents: SharedFlow<Unit> = _exitAppEvents.asSharedFlow()

    private var tickerJob: Job? = null
    private var deadlineElapsedMs: Long = 0L
    private var isTrackPlayingProvider: () -> Boolean = { false }
    private var onServiceShutdown: (() -> Unit)? = null

    fun attachPlaybackHooks(
        isTrackPlaying: () -> Boolean,
        onShutdown: () -> Unit
    ) {
        isTrackPlayingProvider = isTrackPlaying
        onServiceShutdown = onShutdown
    }

    fun detachPlaybackHooks() {
        isTrackPlayingProvider = { false }
        onServiceShutdown = null
    }

    fun start(minutes: Int) {
        val safeMinutes = minutes.coerceIn(SleepTimerPresets.MINUTES.first(), SleepTimerPresets.MINUTES.last())
        val durationMs = safeMinutes * 60_000L
        deadlineElapsedMs = clockMs() + durationMs
        _state.value = SleepTimerState(
            phase = SleepTimerPhase.COUNTING,
            totalDurationMs = durationMs,
            remainingMs = durationMs
        )
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val left = (deadlineElapsedMs - clockMs()).coerceAtLeast(0L)
                if (left <= 0L) {
                    onCountdownExpired()
                    break
                }
                _state.value = _state.value.copy(
                    phase = SleepTimerPhase.COUNTING,
                    remainingMs = left
                )
                delay(minOf(1000L, left))
            }
        }
    }

    fun cancel() {
        tickerJob?.cancel()
        tickerJob = null
        deadlineElapsedMs = 0L
        _state.value = SleepTimerState()
    }

    /**
     * Called by PlaybackService when the current track finishes naturally (auto-advance,
     * single-track repeat boundary, or queue end).
     *
     * @return true if the sleep timer consumed this track completion and initiated shutdown/exit.
     */
    fun onTrackNaturallyEnded(): Boolean {
        val current = _state.value
        val shouldExit = when (current.phase) {
            SleepTimerPhase.WAITING_TRACK_END -> true
            SleepTimerPhase.COUNTING -> deadlineElapsedMs > 0L && clockMs() >= deadlineElapsedMs
            SleepTimerPhase.OFF -> false
        }
        if (!shouldExit) return false
        triggerShutdownAndExit()
        return true
    }

    internal fun onCountdownExpired() {
        tickerJob = null
        if (isTrackPlayingProvider()) {
            _state.value = _state.value.copy(
                phase = SleepTimerPhase.WAITING_TRACK_END,
                remainingMs = 0L
            )
        } else {
            triggerShutdownAndExit()
        }
    }

    private fun triggerShutdownAndExit() {
        tickerJob?.cancel()
        tickerJob = null
        deadlineElapsedMs = 0L
        _state.value = SleepTimerState()
        onServiceShutdown?.invoke()
        _exitAppEvents.tryEmit(Unit)
    }
}
