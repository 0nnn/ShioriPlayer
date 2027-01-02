package com.asahi.shiori.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

enum class AudioFadeState {
    IDLE_FULL,
    FADING_IN,
    FADING_OUT,
    FADED_OUT
}

/**
 * Pure multiplatform smooth audio fade envelope shared by Android and Desktop.
 *
 * Uses a raised-cosine curve (`0.5 * (1 - cos(pi * t))`) so gain slopes smoothly reach zero at both
 * ends of every fade, preventing clicks on play/pause transitions.
 *
 * Supports:
 * - Real-time frame-by-frame PCM envelope rendering (zero allocation, Desktop PCM loop & DSP tests).
 * - Monotonic-clock evaluation for host volume ramps & crossfade ducking (Android `FadeController`).
 */
class AudioFadeEnvelope(
    sampleRateHz: Int = 48_000
) {
    private var sampleRate: Int = sampleRateHz.coerceAtLeast(8_000)
    private var startGain: Float = 1f
    private var targetGain: Float = 1f
    private var totalFrames: Long = 0L
    private var elapsedFrames: Long = 0L

    var currentGain: Float = 1f
        private set

    var state: AudioFadeState = AudioFadeState.IDLE_FULL
        private set

    val isFadeOutComplete: Boolean
        get() = state == AudioFadeState.FADED_OUT

    val isFadingOut: Boolean
        get() = state == AudioFadeState.FADING_OUT

    val isUnityIdle: Boolean
        get() = state == AudioFadeState.IDLE_FULL && currentGain >= 0.9995f

    fun configure(sampleRateHz: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(8_000)
    }

    fun resetImmediate(gain: Float = 1f) {
        val clamped = if (gain.isFinite()) gain.coerceIn(0f, 1f) else 1f
        startGain = clamped
        targetGain = clamped
        currentGain = clamped
        totalFrames = 0L
        elapsedFrames = 0L
        state = if (clamped <= 0.0005f) AudioFadeState.FADED_OUT else AudioFadeState.IDLE_FULL
    }

    /**
     * Starts a smooth fade-in toward `1f` from [fromGain] (defaults to [currentGain] so reversing
     * a mid-flight fade-out never jumps discontinuously to zero).
     */
    fun startFadeIn(
        durationMs: Long = DEFAULT_PLAY_FADE_IN_MS,
        fromGain: Float = currentGain
    ) {
        val safeFrom = if (fromGain.isFinite()) fromGain.coerceIn(0f, 1f) else 0f
        if (durationMs <= 0L || safeFrom >= 0.9995f) {
            resetImmediate(1f)
            return
        }
        startGain = safeFrom
        targetGain = 1f
        currentGain = safeFrom
        totalFrames = framesForDuration(durationMs)
        elapsedFrames = 0L
        state = AudioFadeState.FADING_IN
    }

    /**
     * Starts a smooth fade-out toward `0f` from [fromGain] (defaults to [currentGain]).
     */
    fun startFadeOut(
        durationMs: Long = DEFAULT_PAUSE_FADE_OUT_MS,
        fromGain: Float = currentGain
    ) {
        val safeFrom = if (fromGain.isFinite()) fromGain.coerceIn(0f, 1f) else 1f
        if (durationMs <= 0L || safeFrom <= 0.0005f) {
            resetImmediate(0f)
            return
        }
        startGain = safeFrom
        targetGain = 0f
        currentGain = safeFrom
        totalFrames = framesForDuration(durationMs)
        elapsedFrames = 0L
        state = AudioFadeState.FADING_OUT
    }

    fun nextFrameGain(): Float {
        when (state) {
            AudioFadeState.IDLE_FULL -> {
                currentGain = 1f
                return 1f
            }
            AudioFadeState.FADED_OUT -> {
                currentGain = 0f
                return 0f
            }
            AudioFadeState.FADING_IN, AudioFadeState.FADING_OUT -> {
                elapsedFrames += 1L
                val fraction = if (totalFrames <= 0L) {
                    1f
                } else {
                    (elapsedFrames.toDouble() / totalFrames.toDouble()).toFloat().coerceIn(0f, 1f)
                }
                val curved = raisedCosine(fraction)
                currentGain = (startGain + (targetGain - startGain) * curved).coerceIn(0f, 1f)
                if (elapsedFrames >= totalFrames) {
                    currentGain = targetGain
                    state = if (state == AudioFadeState.FADING_IN) {
                        AudioFadeState.IDLE_FULL
                    } else {
                        AudioFadeState.FADED_OUT
                    }
                }
                return currentGain
            }
        }
    }

    fun applyPcm16LeInPlace(
        buffer: ByteArray,
        offset: Int,
        byteLength: Int,
        channels: Int
    ) {
        if (byteLength <= 0 || isUnityIdle) return
        val safeChannels = channels.coerceAtLeast(1)
        val frameBytes = safeChannels * 2
        val end = (offset + byteLength).coerceAtMost(buffer.size)
        var pos = offset.coerceAtLeast(0)
        while (pos + frameBytes <= end) {
            val g = nextFrameGain()
            var c = 0
            while (c < safeChannels) {
                val idx = pos + c * 2
                val lo = buffer[idx].toInt() and 0xFF
                val hi = buffer[idx + 1].toInt()
                val sample = (hi shl 8) or lo
                val scaled = (sample * g).roundToInt().coerceIn(-32768, 32767)
                buffer[idx] = (scaled and 0xFF).toByte()
                buffer[idx + 1] = ((scaled shr 8) and 0xFF).toByte()
                c++
            }
            pos += frameBytes
        }
    }

    fun applyFloat32InPlace(
        samples: FloatArray,
        offset: Int,
        sampleCount: Int,
        channels: Int
    ) {
        if (sampleCount <= 0 || isUnityIdle) return
        val safeChannels = channels.coerceAtLeast(1)
        val end = (offset + sampleCount).coerceAtMost(samples.size)
        var pos = offset.coerceAtLeast(0)
        while (pos + safeChannels <= end) {
            val g = nextFrameGain()
            var c = 0
            while (c < safeChannels) {
                samples[pos + c] = (samples[pos + c] * g).coerceIn(-1f, 1f)
                c++
            }
            pos += safeChannels
        }
    }

    private fun framesForDuration(durationMs: Long): Long =
        ((sampleRate.toLong() * durationMs.coerceAtLeast(1L)) / 1000L).coerceAtLeast(1L)

    companion object {
        const val DEFAULT_PLAY_FADE_IN_MS: Long = 140L
        const val DEFAULT_PAUSE_FADE_OUT_MS: Long = 140L
        const val DEFAULT_CROSSFADE_FLOOR_GAIN: Float = 0.08f

        fun raisedCosine(fraction: Float): Float {
            val t = fraction.coerceIn(0f, 1f)
            return (0.5 * (1.0 - cos(PI * t.toDouble()))).toFloat().coerceIn(0f, 1f)
        }

        fun evaluate(
            from: Float,
            to: Float,
            elapsedMs: Long,
            durationMs: Long
        ): Float {
            val safeFrom = if (from.isFinite()) from.coerceIn(0f, 1f) else 0f
            val safeTo = if (to.isFinite()) to.coerceIn(0f, 1f) else 1f
            if (durationMs <= 0L) return safeTo
            val fraction = (elapsedMs.coerceAtLeast(0L).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val curved = raisedCosine(fraction)
            return (safeFrom + (safeTo - safeFrom) * curved).coerceIn(0f, 1f)
        }

        fun crossfadeDuckingGain(
            remainingMs: Long,
            windowMs: Long,
            floorGain: Float = DEFAULT_CROSSFADE_FLOOR_GAIN
        ): Float {
            val safeFloor = floorGain.coerceIn(0f, 1f)
            if (windowMs <= 0L) return 1f
            val ratio = (remainingMs.coerceIn(0L, windowMs).toFloat() / windowMs.toFloat()).coerceIn(0f, 1f)
            return (safeFloor + (1f - safeFloor) * raisedCosine(ratio)).coerceIn(safeFloor, 1f)
        }
    }
}
