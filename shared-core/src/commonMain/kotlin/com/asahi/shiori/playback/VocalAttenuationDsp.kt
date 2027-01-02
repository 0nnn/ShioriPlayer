package com.asahi.shiori.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure multiplatform bass-preserving stereo vocal attenuation DSP and RMS audio level meter.
 *
 * Design guarantees:
 * - Processes stereo (`channelCount == 2`) signals only; mono and surround (>2 ch) are strictly
 *   bypassed without modifying audio samples.
 * - Smooths vocal attenuation strength per frame (~12 ms ramp) to avoid clicks/zipper noise when
 *   toggling vocal cut or dragging strength sliders mid-stream.
 * - Zero heap allocations inside audio hot loops; supports PCM16 (LE bytes / ShortArray) and
 *   Float32 (FloatArray) with identical mathematical transfer characteristics.
 */
class VocalAttenuationDsp {
    private var sampleRateHz: Int = 48_000
    private var channelCount: Int = 2
    private var lowPassAlpha: Float = 0.02427f
    private var lowPassState: Float = 0f
    private var currentStrength: Float = 0f
    private var strengthRampStep: Float = 0.00174f

    var liveAudioLevel: Float = 0f
        private set

    val activeStrength: Float
        get() = currentStrength

    val configuredChannelCount: Int
        get() = channelCount

    // Primitive scratch fields used by zero-allocation frame callers (e.g. ByteBuffer adapters).
    var lastOutLeft: Float = 0f
        private set
    var lastOutRight: Float = 0f
        private set

    fun configure(sampleRateHz: Int, channelCount: Int) {
        this.sampleRateHz = sampleRateHz.coerceAtLeast(8_000)
        this.channelCount = channelCount.coerceAtLeast(1)
        val sr = this.sampleRateHz.toFloat()
        // 1-pole low-pass cutoff at ~190 Hz to preserve kick drum & bass in center channel.
        val rc = 1f / (2f * PI.toFloat() * BASS_CUTOFF_HZ)
        val dt = 1f / sr
        lowPassAlpha = (dt / (rc + dt)).coerceIn(0.001f, 0.5f)
        val rampFrames = (sr * (STRENGTH_RAMP_MS / 1000f)).coerceAtLeast(64f)
        strengthRampStep = 1f / rampFrames
        lowPassState = 0f
    }

    fun effectiveTargetStrength(
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        channels: Int = channelCount
    ): Float {
        if (!featureEnabled || !active || channels != 2) return 0f
        val safe = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 0f
        return if (safe > MIN_ACTIVE_STRENGTH) safe else 0f
    }

    fun shouldProcessStereo(
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        channels: Int = channelCount
    ): Boolean {
        if (channels != 2) return false
        val target = effectiveTargetStrength(featureEnabled, active, strength, channels)
        if (target > 0f) return true
        if (currentStrength > STRENGTH_BYPASS_EPSILON) return true
        currentStrength = 0f
        return false
    }

    /**
     * Advances the stereo vocal attenuation filter by a single frame.
     * Results are stored in [lastOutLeft] and [lastOutRight] with zero heap allocation.
     */
    fun processStereoFrame(left: Float, right: Float, targetStrength: Float) {
        val strength = stepStrength(targetStrength)
        val vocalGain = 1f - strength
        val sideBoost = 1f + SIDE_BOOST_FACTOR * strength

        val mid = (left + right) * 0.5f
        val side = (left - right) * 0.5f

        val lp = lowPassState + lowPassAlpha * (mid - lowPassState)
        lowPassState = lp
        val processedMid = lp + (mid - lp) * vocalGain

        lastOutLeft = processedMid + side * sideBoost
        lastOutRight = processedMid - side * sideBoost
    }

    fun processPcm16LeInPlace(
        buffer: ByteArray,
        offset: Int,
        byteLength: Int,
        channels: Int,
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        meteringEnabled: Boolean = false
    ) {
        if (byteLength <= 0) return
        val safeChannels = channels.coerceAtLeast(1)
        val applyVocalCut = shouldProcessStereo(featureEnabled, active, strength, safeChannels)
        if (!applyVocalCut && !meteringEnabled) {
            liveAudioLevel = 0f
            return
        }

        val end = (offset + byteLength).coerceAtMost(buffer.size)
        val start = offset.coerceAtLeast(0)
        if (applyVocalCut) {
            val target = effectiveTargetStrength(featureEnabled, active, strength, safeChannels)
            var pos = start
            var sumSq = 0.0
            var frames = 0
            while (pos + 4 <= end) {
                val left = (((buffer[pos + 1].toInt()) shl 8) or (buffer[pos].toInt() and 0xFF)).toFloat()
                val right = (((buffer[pos + 3].toInt()) shl 8) or (buffer[pos + 2].toInt() and 0xFF)).toFloat()

                processStereoFrame(left, right, target)

                val newL = lastOutLeft.roundToInt().coerceIn(-32768, 32767)
                val newR = lastOutRight.roundToInt().coerceIn(-32768, 32767)
                buffer[pos] = (newL and 0xFF).toByte()
                buffer[pos + 1] = ((newL shr 8) and 0xFF).toByte()
                buffer[pos + 2] = (newR and 0xFF).toByte()
                buffer[pos + 3] = ((newR shr 8) and 0xFF).toByte()

                if (meteringEnabled) {
                    val nL = newL / 32768f
                    val nR = newR / 32768f
                    sumSq += ((nL * nL + nR * nR) * 0.5f).toDouble()
                    frames++
                }
                pos += 4
            }
            if (meteringEnabled) updateAudioLevel(sumSq, frames, gain = 3.2f) else liveAudioLevel = 0f
        } else {
            var sumSq = 0.0
            var samples = 0
            val strideBytes = (safeChannels * 2 * 4).coerceAtLeast(8)
            var pos = start
            while (pos + 2 <= end) {
                val raw = ((buffer[pos + 1].toInt()) shl 8) or (buffer[pos].toInt() and 0xFF)
                val sample = raw / 32768f
                sumSq += (sample * sample).toDouble()
                samples++
                pos += strideBytes
            }
            updateAudioLevel(sumSq, samples, gain = 3.0f)
        }
    }

    fun processPcm16InPlace(
        samples: ShortArray,
        offset: Int,
        sampleCount: Int,
        channels: Int,
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        meteringEnabled: Boolean = false
    ) {
        if (sampleCount <= 0) return
        val safeChannels = channels.coerceAtLeast(1)
        val applyVocalCut = shouldProcessStereo(featureEnabled, active, strength, safeChannels)
        if (!applyVocalCut && !meteringEnabled) {
            liveAudioLevel = 0f
            return
        }

        val end = (offset + sampleCount).coerceAtMost(samples.size)
        val start = offset.coerceAtLeast(0)
        if (applyVocalCut) {
            val target = effectiveTargetStrength(featureEnabled, active, strength, safeChannels)
            var pos = start
            var sumSq = 0.0
            var frames = 0
            while (pos + 2 <= end) {
                processStereoFrame(samples[pos].toFloat(), samples[pos + 1].toFloat(), target)
                val newL = lastOutLeft.roundToInt().coerceIn(-32768, 32767)
                val newR = lastOutRight.roundToInt().coerceIn(-32768, 32767)
                samples[pos] = newL.toShort()
                samples[pos + 1] = newR.toShort()
                if (meteringEnabled) {
                    val nL = newL / 32768f
                    val nR = newR / 32768f
                    sumSq += ((nL * nL + nR * nR) * 0.5f).toDouble()
                    frames++
                }
                pos += 2
            }
            if (meteringEnabled) updateAudioLevel(sumSq, frames, gain = 3.2f) else liveAudioLevel = 0f
        } else {
            var sumSq = 0.0
            var count = 0
            val stride = (safeChannels * 4).coerceAtLeast(4)
            var pos = start
            while (pos < end) {
                val sample = samples[pos] / 32768f
                sumSq += (sample * sample).toDouble()
                count++
                pos += stride
            }
            updateAudioLevel(sumSq, count, gain = 3.0f)
        }
    }

    fun processFloat32InPlace(
        samples: FloatArray,
        offset: Int,
        sampleCount: Int,
        channels: Int,
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        meteringEnabled: Boolean = false
    ) {
        if (sampleCount <= 0) return
        val safeChannels = channels.coerceAtLeast(1)
        val applyVocalCut = shouldProcessStereo(featureEnabled, active, strength, safeChannels)
        if (!applyVocalCut && !meteringEnabled) {
            liveAudioLevel = 0f
            return
        }

        val end = (offset + sampleCount).coerceAtMost(samples.size)
        val start = offset.coerceAtLeast(0)
        if (applyVocalCut) {
            val target = effectiveTargetStrength(featureEnabled, active, strength, safeChannels)
            var pos = start
            var sumSq = 0.0
            var frames = 0
            while (pos + 2 <= end) {
                processStereoFrame(samples[pos], samples[pos + 1], target)
                val newL = lastOutLeft.coerceIn(-1f, 1f)
                val newR = lastOutRight.coerceIn(-1f, 1f)
                samples[pos] = newL
                samples[pos + 1] = newR
                if (meteringEnabled) {
                    sumSq += ((newL * newL + newR * newR) * 0.5f).toDouble()
                    frames++
                }
                pos += 2
            }
            if (meteringEnabled) updateAudioLevel(sumSq, frames, gain = 3.2f) else liveAudioLevel = 0f
        } else {
            var sumSq = 0.0
            var count = 0
            val stride = (safeChannels * 4).coerceAtLeast(4)
            var pos = start
            while (pos < end) {
                val sample = samples[pos].coerceIn(-1f, 1f)
                sumSq += (sample * sample).toDouble()
                count++
                pos += stride
            }
            updateAudioLevel(sumSq, count, gain = 3.0f)
        }
    }

    fun updateAudioLevel(sumSq: Double, count: Int, gain: Float) {
        if (count > 0) {
            val rms = sqrt(sumSq / count).toFloat()
            val normalized = (rms * gain).coerceIn(0f, 1f)
            liveAudioLevel = liveAudioLevel * 0.72f + normalized * 0.28f
        }
    }

    fun clearLiveAudioLevel() {
        liveAudioLevel = 0f
    }

    fun flush(snapTargetStrength: Float? = null) {
        lowPassState = 0f
        if (snapTargetStrength != null) {
            currentStrength = if (snapTargetStrength.isFinite()) snapTargetStrength.coerceIn(0f, 1f) else 0f
        }
    }

    fun reset() {
        lowPassState = 0f
        currentStrength = 0f
        liveAudioLevel = 0f
        lastOutLeft = 0f
        lastOutRight = 0f
    }

    private fun stepStrength(targetStrength: Float): Float {
        val diff = targetStrength - currentStrength
        currentStrength = if (abs(diff) <= strengthRampStep) {
            targetStrength
        } else if (diff > 0f) {
            currentStrength + strengthRampStep
        } else {
            currentStrength - strengthRampStep
        }
        return currentStrength
    }

    companion object {
        const val BASS_CUTOFF_HZ: Float = 190f
        const val SIDE_BOOST_FACTOR: Float = 0.18f
        const val MIN_ACTIVE_STRENGTH: Float = 0.01f
        const val STRENGTH_BYPASS_EPSILON: Float = 0.0005f
        const val STRENGTH_RAMP_MS: Float = 12f
    }
}
