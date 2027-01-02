package com.asahi.shiori.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class VocalAttenuationDspTest {

    @Test
    fun identicalSignalsProduceMatchingResultsOnPcm16AndFloat32() {
        val sampleRate = 48_000
        val frames = 2048

        // 1. Center-panned 1 kHz vocal tone -> strongly attenuated on both PCM16 & Float32
        val (vocal16Rms, vocalFloatRms, vocalBuf16Rms, vocalBufFloatRms) = runStereoParityCase(
            sampleRate = sampleRate,
            frames = frames,
            strength = 0.9f
        ) { t ->
            val v = (sin(2.0 * PI * 1000.0 * t) * 0.5).toFloat()
            v to v
        }
        assertTrue("Expected PCM16 vocal RMS < 0.08, got $vocal16Rms", vocal16Rms < 0.08)
        assertTrue("Expected Float32 vocal RMS < 0.08, got $vocalFloatRms", vocalFloatRms < 0.08)
        assertEquals(vocalFloatRms, vocal16Rms, 0.002)
        assertEquals(vocalFloatRms, vocalBuf16Rms, 0.002)
        assertEquals(vocalFloatRms, vocalBufFloatRms, 0.0001)

        // 2. Center-panned 60 Hz bass tone -> preserved on both PCM16 & Float32
        val (bass16Rms, bassFloatRms, bassBuf16Rms, bassBufFloatRms) = runStereoParityCase(
            sampleRate = sampleRate,
            frames = frames * 2,
            strength = 0.9f
        ) { t ->
            val v = (sin(2.0 * PI * 60.0 * t) * 0.5).toFloat()
            v to v
        }
        assertTrue("Expected PCM16 bass RMS > 0.25, got $bass16Rms", bass16Rms > 0.25)
        assertEquals(bassFloatRms, bass16Rms, 0.002)
        assertEquals(bassFloatRms, bassBuf16Rms, 0.002)
        assertEquals(bassFloatRms, bassBufFloatRms, 0.0001)

        // 3. Anti-phase side signal -> preserved and slightly boosted on both PCM16 & Float32
        val (side16Rms, sideFloatRms, sideBuf16Rms, sideBufFloatRms) = runStereoParityCase(
            sampleRate = sampleRate,
            frames = frames,
            strength = 0.9f
        ) { t ->
            val v = (sin(2.0 * PI * 1000.0 * t) * 0.4).toFloat()
            v to -v
        }
        assertTrue("Expected PCM16 side RMS > 0.28, got $side16Rms", side16Rms > 0.28)
        assertEquals(sideFloatRms, side16Rms, 0.002)
        assertEquals(sideFloatRms, sideBuf16Rms, 0.002)
        assertEquals(sideFloatRms, sideBufFloatRms, 0.0001)
    }

    @Test
    fun bypassesMonoAndSurroundSignalsBitForBit() {
        val sampleRate = 48_000
        for (channels in listOf(1, 6)) {
            val frames = 256
            val floatInput = FloatArray(frames * channels) { idx ->
                (sin(2.0 * PI * 1000.0 * (idx.toDouble() / (sampleRate * channels))) * 0.5).toFloat()
            }
            val floatCopy = floatInput.copyOf()

            val shortInput = ShortArray(floatInput.size) { idx ->
                (floatInput[idx] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            }
            val shortCopy = shortInput.copyOf()

            val byteInput = ByteArray(shortInput.size * 2)
            for (i in shortInput.indices) {
                val v = shortInput[i].toInt()
                byteInput[i * 2] = (v and 0xFF).toByte()
                byteInput[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
            }
            val byteCopy = byteInput.copyOf()

            val dsp = VocalAttenuationDsp().apply {
                configure(sampleRate, channels)
                flush(snapTargetStrength = 1f)
            }
            assertFalse("Expected channels=$channels to bypass vocal cut", dsp.shouldProcessStereo(true, true, 1f, channels))

            dsp.processFloat32InPlace(floatCopy, 0, floatCopy.size, channels, featureEnabled = true, active = true, strength = 1f, meteringEnabled = true)
            dsp.processPcm16InPlace(shortCopy, 0, shortCopy.size, channels, featureEnabled = true, active = true, strength = 1f, meteringEnabled = true)
            dsp.processPcm16LeInPlace(byteCopy, 0, byteCopy.size, channels, featureEnabled = true, active = true, strength = 1f, meteringEnabled = true)

            assertArrayEquals("Float32 channels=$channels must be untouched", floatInput, floatCopy, 0f)
            assertArrayEquals("PCM16 ShortArray channels=$channels must be untouched", shortInput, shortCopy)
            assertArrayEquals("PCM16 ByteArray channels=$channels must be untouched", byteInput, byteCopy)
            assertTrue("Metering should still run during passthrough", dsp.liveAudioLevel > 0f)
        }
    }

    @Test
    fun smoothsStrengthTransitionsWithoutDiscontinuityAndReturnsToBypass() {
        val sampleRate = 48_000
        val dsp = VocalAttenuationDsp().apply {
            configure(sampleRate, 2)
            reset()
        }

        // Toggle ON mid-stream: first frame must ramp gradually, not jump immediately to 0.9f
        dsp.processStereoFrame(0.5f, 0.5f, targetStrength = 0.9f)
        assertTrue("Expected gradual ramp on first frame, got ${dsp.activeStrength}", dsp.activeStrength in 0.0005f..0.02f)

        // After ~12 ms (600 frames at 48 kHz), strength converges smoothly to 0.9f
        repeat(600) {
            dsp.processStereoFrame(0.5f, 0.5f, targetStrength = 0.9f)
        }
        assertEquals(0.9f, dsp.activeStrength, 0.0001f)

        // Toggle OFF mid-stream: shouldProcessStereo stays true while ramping down, then enters clean bypass
        assertTrue(dsp.shouldProcessStereo(featureEnabled = true, active = false, strength = 0.9f, channels = 2))
        val samples = FloatArray(1000 * 2) { 0.4f }
        dsp.processFloat32InPlace(samples, 0, samples.size, 2, featureEnabled = true, active = false, strength = 0.9f)
        assertEquals(0f, dsp.activeStrength, 0.0001f)
        assertFalse(dsp.shouldProcessStereo(featureEnabled = true, active = false, strength = 0.9f, channels = 2))
    }

    private data class ParityRms(
        val pcm16BytesRms: Double,
        val floatArrayRms: Double,
        val pcm16BufferRms: Double,
        val floatBufferRms: Double
    )

    private fun runStereoParityCase(
        sampleRate: Int,
        frames: Int,
        strength: Float,
        generator: (Double) -> Pair<Float, Float>
    ): ParityRms {
        val floatArr = FloatArray(frames * 2)
        val pcmBytes = ByteArray(frames * 4)
        val pcmBuf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        val floatBuf = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until frames) {
            val (l, r) = generator(i.toDouble() / sampleRate)
            floatArr[i * 2] = l
            floatArr[i * 2 + 1] = r

            val sl = (l * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            val sr = (r * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            pcmBytes[i * 4] = (sl.toInt() and 0xFF).toByte()
            pcmBytes[i * 4 + 1] = ((sl.toInt() shr 8) and 0xFF).toByte()
            pcmBytes[i * 4 + 2] = (sr.toInt() and 0xFF).toByte()
            pcmBytes[i * 4 + 3] = ((sr.toInt() shr 8) and 0xFF).toByte()
            pcmBuf.putShort(sl)
            pcmBuf.putShort(sr)
            floatBuf.putFloat(l)
            floatBuf.putFloat(r)
        }
        pcmBuf.flip()
        floatBuf.flip()

        val dspFloat = VocalAttenuationDsp().apply { configure(sampleRate, 2); flush(strength) }
        val dspBytes = VocalAttenuationDsp().apply { configure(sampleRate, 2); flush(strength) }
        val dspBuf16 = VocalAttenuationDsp().apply { configure(sampleRate, 2); flush(strength) }
        val dspBufFloat = VocalAttenuationDsp().apply { configure(sampleRate, 2); flush(strength) }

        dspFloat.processFloat32InPlace(floatArr, 0, floatArr.size, 2, true, true, strength, meteringEnabled = true)
        dspBytes.processPcm16LeInPlace(pcmBytes, 0, pcmBytes.size, 2, true, true, strength, meteringEnabled = true)

        val outBuf16 = ByteBuffer.allocateDirect(pcmBuf.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        PcmByteBufferDsp.processVocalPcm16(dspBuf16, pcmBuf, outBuf16, 2, true, true, strength, meteringEnabled = true)
        outBuf16.flip()

        val outBufFloat = ByteBuffer.allocateDirect(floatBuf.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        PcmByteBufferDsp.processVocalFloat32(dspBufFloat, floatBuf, outBufFloat, 2, true, true, strength, meteringEnabled = true)
        outBufFloat.flip()

        assertTrue("Expected non-zero float metering", dspFloat.liveAudioLevel > 0f)
        assertEquals(dspFloat.liveAudioLevel, dspBytes.liveAudioLevel, 0.01f)

        return ParityRms(
            pcm16BytesRms = rmsPcm16Bytes(pcmBytes),
            floatArrayRms = rmsFloatArray(floatArr),
            pcm16BufferRms = rmsPcm16Buffer(outBuf16),
            floatBufferRms = rmsFloatBuffer(outBufFloat)
        )
    }

    private fun rmsFloatArray(arr: FloatArray): Double {
        var sumSq = 0.0
        for (v in arr) sumSq += v.toDouble() * v.toDouble()
        return sqrt(sumSq / arr.size)
    }

    private fun rmsPcm16Bytes(buf: ByteArray): Double {
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < buf.size) {
            val s = (((buf[i + 1].toInt()) shl 8) or (buf[i].toInt() and 0xFF)) / 32768.0
            sumSq += s * s
            count++
            i += 2
        }
        return sqrt(sumSq / count)
    }

    private fun rmsPcm16Buffer(buf: ByteBuffer): Double {
        var sumSq = 0.0
        var count = 0
        while (buf.remaining() >= 2) {
            val s = buf.short / 32768.0
            sumSq += s * s
            count++
        }
        return sqrt(sumSq / count)
    }

    private fun rmsFloatBuffer(buf: ByteBuffer): Double {
        var sumSq = 0.0
        var count = 0
        while (buf.remaining() >= 4) {
            val s = buf.float.toDouble()
            sumSq += s * s
            count++
        }
        return sqrt(sumSq / count)
    }
}
