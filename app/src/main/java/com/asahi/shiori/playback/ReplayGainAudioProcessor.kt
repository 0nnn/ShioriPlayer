package com.asahi.shiori.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real-time ExoPlayer PCM AudioProcessor applying ReplayGain loudness normalization
 * via the shared [GainRampProcessor] with smooth per-frame gain ramping to avoid clicks
 * on track transitions or preamp tweaks.
 */
@OptIn(UnstableApi::class)
@Singleton
class ReplayGainAudioProcessor @Inject constructor() : BaseAudioProcessor() {

    @Volatile
    var targetLinearGain: Float = 1f

    private val gainRamp = GainRampProcessor()

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        gainRamp.configure(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val target = targetLinearGain
        if (gainRamp.isBypassed(target)) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> PcmByteBufferDsp.processGainPcm16(gainRamp, inputBuffer, out, channels, target)
            C.ENCODING_PCM_FLOAT -> PcmByteBufferDsp.processGainFloat32(gainRamp, inputBuffer, out, channels, target)
            else -> out.put(inputBuffer)
        }
        out.flip()
    }

    override fun onFlush() {
        gainRamp.flush(targetLinearGain)
    }

    override fun onReset() {
        targetLinearGain = 1f
        gainRamp.reset()
    }
}
