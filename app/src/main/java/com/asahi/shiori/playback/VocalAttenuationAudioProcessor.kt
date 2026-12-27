package com.asahi.shiori.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Real-time ExoPlayer PCM AudioProcessor providing:
 * 1. Bass-preserving stereo center-channel vocal attenuation (Karaoke mode).
 * 2. Live normalized audio RMS level metering for the AGSL fluid background shader.
 *
 * Supports both 16-bit integer PCM and 32-bit float PCM so enabling Float Output
 * preserves vocal cut and audio-reactive shader behavior.
 */
@OptIn(UnstableApi::class)
@Singleton
class VocalAttenuationAudioProcessor @Inject constructor() : BaseAudioProcessor() {

    @Volatile
    var vocalFeatureEnabled: Boolean = true

    @Volatile
    var vocalAttenuationActive: Boolean = false

    @Volatile
    var attenuationStrength: Float = 0.85f

    @Volatile
    var meteringEnabled: Boolean = false

    @Volatile
    var liveAudioLevel: Float = 0f
        private set

    private var lowPassAlpha: Float = 0.03f
    private var lowPassState: Float = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000).toFloat()
        // 1-pole low-pass cutoff at ~190 Hz to preserve kick drum & bass in center channel
        val rc = 1f / (2f * PI.toFloat() * 190f)
        val dt = 1f / sr
        lowPassAlpha = (dt / (rc + dt)).coerceIn(0.001f, 0.5f)
        lowPassState = 0f
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding
        val applyVocalCut = vocalFeatureEnabled &&
            vocalAttenuationActive &&
            channels == 2 &&
            attenuationStrength > 0.01f
        val needMetering = meteringEnabled

        if (!applyVocalCut && !needMetering) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            liveAudioLevel = 0f
            return
        }

        val out = replaceOutputBuffer(remaining)
        val inOrder = inputBuffer.order()
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)

        when (encoding) {
            C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, out, channels, applyVocalCut, needMetering)
            C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, out, channels, applyVocalCut, needMetering)
            else -> out.put(inputBuffer)
        }

        inputBuffer.order(inOrder)
        out.flip()
    }

    private fun processPcm16(
        inputBuffer: ByteBuffer,
        out: ByteBuffer,
        channels: Int,
        applyVocalCut: Boolean,
        needMetering: Boolean
    ) {
        if (applyVocalCut) {
            val strength = attenuationStrength.coerceIn(0f, 1f)
            val vocalGain = 1f - strength
            val sideBoost = 1f + 0.18f * strength
            val alpha = lowPassAlpha
            var lp = lowPassState
            var sumSq = 0.0
            var frames = 0

            while (inputBuffer.remaining() >= 4) {
                val left = inputBuffer.short.toFloat()
                val right = inputBuffer.short.toFloat()

                val mid = (left + right) * 0.5f
                val side = (left - right) * 0.5f

                lp += alpha * (mid - lp)
                val processedMid = lp + (mid - lp) * vocalGain

                val newL = (processedMid + side * sideBoost).coerceIn(-32768f, 32767f)
                val newR = (processedMid - side * sideBoost).coerceIn(-32768f, 32767f)

                out.putShort(newL.toInt().toShort())
                out.putShort(newR.toInt().toShort())

                if (needMetering) {
                    val mono = (newL + newR) * (0.5f / 32768f)
                    sumSq += (mono * mono).toDouble()
                    frames++
                }
            }
            while (inputBuffer.hasRemaining()) {
                out.put(inputBuffer.get())
            }
            lowPassState = lp
            updateAudioLevel(sumSq, frames, gain = 3.2f)
        } else {
            var sumSq = 0.0
            var samples = 0
            val strideBytes = (channels.coerceAtLeast(1) * 2 * 4).coerceAtLeast(8)
            val limit = inputBuffer.limit()
            var p = inputBuffer.position()
            while (p + 2 <= limit) {
                val sample = inputBuffer.getShort(p) / 32768f
                sumSq += (sample * sample).toDouble()
                samples++
                p += strideBytes
            }
            out.put(inputBuffer)
            updateAudioLevel(sumSq, samples, gain = 3.0f)
        }
    }

    private fun processPcmFloat(
        inputBuffer: ByteBuffer,
        out: ByteBuffer,
        channels: Int,
        applyVocalCut: Boolean,
        needMetering: Boolean
    ) {
        if (applyVocalCut) {
            val strength = attenuationStrength.coerceIn(0f, 1f)
            val vocalGain = 1f - strength
            val sideBoost = 1f + 0.18f * strength
            val alpha = lowPassAlpha
            var lp = lowPassState
            var sumSq = 0.0
            var frames = 0

            while (inputBuffer.remaining() >= 8) {
                val left = inputBuffer.float
                val right = inputBuffer.float

                val mid = (left + right) * 0.5f
                val side = (left - right) * 0.5f

                lp += alpha * (mid - lp)
                val processedMid = lp + (mid - lp) * vocalGain

                val newL = (processedMid + side * sideBoost).coerceIn(-1f, 1f)
                val newR = (processedMid - side * sideBoost).coerceIn(-1f, 1f)

                out.putFloat(newL)
                out.putFloat(newR)

                if (needMetering) {
                    val mono = (newL + newR) * 0.5f
                    sumSq += (mono * mono).toDouble()
                    frames++
                }
            }
            while (inputBuffer.hasRemaining()) {
                out.put(inputBuffer.get())
            }
            lowPassState = lp
            updateAudioLevel(sumSq, frames, gain = 3.2f)
        } else {
            var sumSq = 0.0
            var samples = 0
            val strideBytes = (channels.coerceAtLeast(1) * 4 * 4).coerceAtLeast(16)
            val limit = inputBuffer.limit()
            var p = inputBuffer.position()
            while (p + 4 <= limit) {
                val sample = inputBuffer.getFloat(p).coerceIn(-1f, 1f)
                sumSq += (sample * sample).toDouble()
                samples++
                p += strideBytes
            }
            out.put(inputBuffer)
            updateAudioLevel(sumSq, samples, gain = 3.0f)
        }
    }

    private fun updateAudioLevel(sumSq: Double, count: Int, gain: Float) {
        if (count > 0) {
            val rms = sqrt(sumSq / count).toFloat()
            val normalized = (rms * gain).coerceIn(0f, 1f)
            liveAudioLevel = liveAudioLevel * 0.72f + normalized * 0.28f
        }
    }

    fun resetState() {
        lowPassState = 0f
        liveAudioLevel = 0f
    }

    override fun onFlush() {
        lowPassState = 0f
    }

    override fun onReset() {
        resetState()
    }
}
