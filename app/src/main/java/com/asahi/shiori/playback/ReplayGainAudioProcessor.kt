package com.asahi.shiori.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.asahi.shiori.domain.model.ReplayGainMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow

/**
 * Pure ReplayGain linear gain calculator (unit-testable, Android-free).
 */
object ReplayGainCalculator {
    private const val MIN_GAIN = 0.05f
    private const val MAX_GAIN = 4.0f

    fun computeLinearGain(
        mode: ReplayGainMode,
        trackGainDb: Float?,
        trackPeak: Float?,
        albumGainDb: Float?,
        albumPeak: Float?,
        preampDb: Float,
        fallbackGainDb: Float,
        preventClipping: Boolean,
        preferAlbumInAuto: Boolean
    ): Float {
        if (mode == ReplayGainMode.OFF) return 1f

        val (selectedGainDb, selectedPeak) = when (mode) {
            ReplayGainMode.OFF -> null to null
            ReplayGainMode.TRACK -> {
                if (trackGainDb != null) trackGainDb to trackPeak else albumGainDb to albumPeak
            }
            ReplayGainMode.ALBUM -> {
                if (albumGainDb != null) albumGainDb to albumPeak else trackGainDb to trackPeak
            }
            ReplayGainMode.AUTO -> {
                if (preferAlbumInAuto) {
                    if (albumGainDb != null) albumGainDb to albumPeak else trackGainDb to trackPeak
                } else {
                    if (trackGainDb != null) trackGainDb to trackPeak else albumGainDb to albumPeak
                }
            }
        }

        val totalDb = if (selectedGainDb != null) {
            selectedGainDb + preampDb
        } else {
            fallbackGainDb
        }

        var linear = 10.0.pow(totalDb / 20.0).toFloat()
        if (preventClipping && selectedPeak != null && selectedPeak > 0f && linear * selectedPeak > 1f) {
            linear = 1f / selectedPeak
        }
        return linear.coerceIn(MIN_GAIN, MAX_GAIN)
    }
}

/**
 * Real-time ExoPlayer PCM AudioProcessor applying ReplayGain loudness normalization
 * with smooth per-sample gain ramping to avoid clicks on track transitions or preamp tweaks.
 */
@OptIn(UnstableApi::class)
@Singleton
class ReplayGainAudioProcessor @Inject constructor() : BaseAudioProcessor() {

    @Volatile
    var targetLinearGain: Float = 1f

    private var currentLinearGain: Float = 1f
    private var rampStepPerFrame: Float = 0.002f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        // ~12 ms ramp window to prevent clicks when gain jumps
        val rampFrames = (inputAudioFormat.sampleRate * 0.012f).coerceAtLeast(64f)
        rampStepPerFrame = 1f / rampFrames
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val target = targetLinearGain
        if (abs(target - 1f) < 0.0005f && abs(currentLinearGain - 1f) < 0.0005f) {
            currentLinearGain = 1f
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        val inOrder = inputBuffer.order()
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)

        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, out, channels, target)
            C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, out, channels, target)
            else -> out.put(inputBuffer)
        }

        inputBuffer.order(inOrder)
        out.flip()
    }

    private fun processPcm16(
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        target: Float
    ) {
        var gain = currentLinearGain
        val step = rampStepPerFrame
        val frameBytes = channels * 2

        while (input.remaining() >= frameBytes) {
            gain = approach(gain, target, step)
            for (c in 0 until channels) {
                val scaled = (input.short * gain).coerceIn(-32768f, 32767f)
                output.putShort(scaled.toInt().toShort())
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
        currentLinearGain = gain
    }

    private fun processPcmFloat(
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        target: Float
    ) {
        var gain = currentLinearGain
        val step = rampStepPerFrame
        val frameBytes = channels * 4

        while (input.remaining() >= frameBytes) {
            gain = approach(gain, target, step)
            for (c in 0 until channels) {
                output.putFloat((input.float * gain).coerceIn(-1f, 1f))
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
        currentLinearGain = gain
    }

    private fun approach(current: Float, target: Float, step: Float): Float {
        val diff = target - current
        return if (abs(diff) <= step) target else current + if (diff > 0f) step else -step
    }

    override fun onFlush() {
        currentLinearGain = targetLinearGain
    }

    override fun onReset() {
        targetLinearGain = 1f
        currentLinearGain = 1f
    }
}
