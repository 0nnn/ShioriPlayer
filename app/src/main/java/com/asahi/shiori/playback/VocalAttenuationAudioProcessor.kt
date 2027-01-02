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
 * Real-time ExoPlayer PCM AudioProcessor delegating to shared [VocalAttenuationDsp]:
 * 1. Bass-preserving stereo center-channel vocal attenuation (stereo only, other channel counts bypassed).
 * 2. Live normalized audio RMS level metering for the AGSL fluid background shader.
 *
 * Supports both 16-bit integer PCM and 32-bit float PCM with smooth per-frame strength ramping.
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

    private val dsp = VocalAttenuationDsp()

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        dsp.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val channels = inputAudioFormat.channelCount
        val featureOn = vocalFeatureEnabled
        val active = vocalAttenuationActive
        val strength = attenuationStrength
        val needMetering = meteringEnabled

        if (!dsp.shouldProcessStereo(featureOn, active, strength, channels) && !needMetering) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            dsp.clearLiveAudioLevel()
            liveAudioLevel = 0f
            return
        }

        val out = replaceOutputBuffer(remaining)
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> PcmByteBufferDsp.processVocalPcm16(
                dsp = dsp,
                input = inputBuffer,
                output = out,
                channels = channels,
                featureEnabled = featureOn,
                active = active,
                strength = strength,
                meteringEnabled = needMetering
            )
            C.ENCODING_PCM_FLOAT -> PcmByteBufferDsp.processVocalFloat32(
                dsp = dsp,
                input = inputBuffer,
                output = out,
                channels = channels,
                featureEnabled = featureOn,
                active = active,
                strength = strength,
                meteringEnabled = needMetering
            )
            else -> out.put(inputBuffer)
        }

        liveAudioLevel = dsp.liveAudioLevel
        out.flip()
    }

    fun resetState() {
        dsp.reset()
        liveAudioLevel = 0f
    }

    override fun onFlush() {
        val target = dsp.effectiveTargetStrength(
            featureEnabled = vocalFeatureEnabled,
            active = vocalAttenuationActive,
            strength = attenuationStrength,
            channels = dsp.configuredChannelCount
        )
        dsp.flush(snapTargetStrength = target)
    }

    override fun onReset() {
        resetState()
    }
}
