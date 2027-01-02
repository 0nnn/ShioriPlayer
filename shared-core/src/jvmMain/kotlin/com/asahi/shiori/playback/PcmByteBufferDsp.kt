package com.asahi.shiori.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Zero-allocation `java.nio.ByteBuffer` adapters for [GainRampProcessor] and [VocalAttenuationDsp],
 * shared between Android's Media3 `AudioProcessor` pipeline and JVM unit tests.
 */
object PcmByteBufferDsp {

    fun processGainPcm16(
        ramp: GainRampProcessor,
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        targetLinearGain: Float
    ) {
        val safeChannels = channels.coerceAtLeast(1)
        val frameBytes = safeChannels * 2
        val inOrder = input.order()
        input.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)

        while (input.remaining() >= frameBytes) {
            val gain = ramp.stepFrameGain(targetLinearGain)
            var c = 0
            while (c < safeChannels) {
                val scaled = (input.short * gain).roundToInt().coerceIn(-32768, 32767)
                output.putShort(scaled.toShort())
                c++
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
        input.order(inOrder)
    }

    fun processGainFloat32(
        ramp: GainRampProcessor,
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        targetLinearGain: Float
    ) {
        val safeChannels = channels.coerceAtLeast(1)
        val frameBytes = safeChannels * 4
        val inOrder = input.order()
        input.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)

        while (input.remaining() >= frameBytes) {
            val gain = ramp.stepFrameGain(targetLinearGain)
            var c = 0
            while (c < safeChannels) {
                output.putFloat((input.float * gain).coerceIn(-1f, 1f))
                c++
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
        input.order(inOrder)
    }

    fun processVocalPcm16(
        dsp: VocalAttenuationDsp,
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        meteringEnabled: Boolean
    ) {
        val safeChannels = channels.coerceAtLeast(1)
        val applyVocalCut = dsp.shouldProcessStereo(featureEnabled, active, strength, safeChannels)
        if (!applyVocalCut && !meteringEnabled) {
            output.put(input)
            dsp.clearLiveAudioLevel()
            return
        }

        val inOrder = input.order()
        input.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)

        if (applyVocalCut) {
            val target = dsp.effectiveTargetStrength(featureEnabled, active, strength, safeChannels)
            var sumSq = 0.0
            var frames = 0
            while (input.remaining() >= 4) {
                val left = input.short.toFloat()
                val right = input.short.toFloat()
                dsp.processStereoFrame(left, right, target)
                val newL = dsp.lastOutLeft.roundToInt().coerceIn(-32768, 32767)
                val newR = dsp.lastOutRight.roundToInt().coerceIn(-32768, 32767)
                output.putShort(newL.toShort())
                output.putShort(newR.toShort())
                if (meteringEnabled) {
                    val nL = newL / 32768f
                    val nR = newR / 32768f
                    sumSq += ((nL * nL + nR * nR) * 0.5f).toDouble()
                    frames++
                }
            }
            while (input.hasRemaining()) {
                output.put(input.get())
            }
            if (meteringEnabled) dsp.updateAudioLevel(sumSq, frames, gain = 3.2f) else dsp.clearLiveAudioLevel()
        } else {
            var sumSq = 0.0
            var samples = 0
            val strideBytes = (safeChannels * 2 * 4).coerceAtLeast(8)
            val limit = input.limit()
            var p = input.position()
            while (p + 2 <= limit) {
                val sample = input.getShort(p) / 32768f
                sumSq += (sample * sample).toDouble()
                samples++
                p += strideBytes
            }
            output.put(input)
            dsp.updateAudioLevel(sumSq, samples, gain = 3.0f)
        }

        input.order(inOrder)
    }

    fun processVocalFloat32(
        dsp: VocalAttenuationDsp,
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float,
        meteringEnabled: Boolean
    ) {
        val safeChannels = channels.coerceAtLeast(1)
        val applyVocalCut = dsp.shouldProcessStereo(featureEnabled, active, strength, safeChannels)
        if (!applyVocalCut && !meteringEnabled) {
            output.put(input)
            dsp.clearLiveAudioLevel()
            return
        }

        val inOrder = input.order()
        input.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)

        if (applyVocalCut) {
            val target = dsp.effectiveTargetStrength(featureEnabled, active, strength, safeChannels)
            var sumSq = 0.0
            var frames = 0
            while (input.remaining() >= 8) {
                val left = input.float
                val right = input.float
                dsp.processStereoFrame(left, right, target)
                val newL = dsp.lastOutLeft.coerceIn(-1f, 1f)
                val newR = dsp.lastOutRight.coerceIn(-1f, 1f)
                output.putFloat(newL)
                output.putFloat(newR)
                if (meteringEnabled) {
                    sumSq += ((newL * newL + newR * newR) * 0.5f).toDouble()
                    frames++
                }
            }
            while (input.hasRemaining()) {
                output.put(input.get())
            }
            if (meteringEnabled) dsp.updateAudioLevel(sumSq, frames, gain = 3.2f) else dsp.clearLiveAudioLevel()
        } else {
            var sumSq = 0.0
            var samples = 0
            val strideBytes = (safeChannels * 4 * 4).coerceAtLeast(16)
            val limit = input.limit()
            var p = input.position()
            while (p + 4 <= limit) {
                val sample = input.getFloat(p).coerceIn(-1f, 1f)
                sumSq += (sample * sample).toDouble()
                samples++
                p += strideBytes
            }
            output.put(input)
            dsp.updateAudioLevel(sumSq, samples, gain = 3.0f)
        }

        input.order(inOrder)
    }
}
