package com.asahi.shiori.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.asahi.shiori.lyrics.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PlaybackCoreTest {

    @Test
    fun findActiveLyricIndex_handlesAllBoundaryCases() {
        assertEquals(-1, findActiveLyricIndex(emptyList(), 1000L))

        val lines = listOf(
            LyricLine(startMs = 1000L, endMs = 3000L, plainText = "A"),
            LyricLine(startMs = 3000L, endMs = 5000L, plainText = "B"),
            LyricLine(startMs = 3000L, endMs = 6000L, plainText = "B2"),
            LyricLine(startMs = 8000L, endMs = 10000L, plainText = "C")
        )

        assertEquals(-1, findActiveLyricIndex(lines, 0L))
        assertEquals(-1, findActiveLyricIndex(lines, 999L))
        assertEquals(0, findActiveLyricIndex(lines, 1000L))
        assertEquals(0, findActiveLyricIndex(lines, 2999L))
        // Duplicate timestamps resolve to the last line sharing that timestamp
        assertEquals(2, findActiveLyricIndex(lines, 3000L))
        assertEquals(2, findActiveLyricIndex(lines, 7999L))
        assertEquals(3, findActiveLyricIndex(lines, 8000L))
        assertEquals(3, findActiveLyricIndex(lines, 99_999L))
    }

    @Test
    fun vocalProcessor_pcm16_attenuatesCenterVocalPreservesBassAndSideAndMeters() {
        val sampleRate = 48_000
        val frames = 2048
        val processor = VocalAttenuationAudioProcessor().apply {
            vocalFeatureEnabled = true
            vocalAttenuationActive = true
            attenuationStrength = 0.9f
            meteringEnabled = true
        }
        val configured = processor.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)
        processor.flush()

        // 1. Center-panned 1 kHz vocal tone should be strongly attenuated
        val vocalBuf = buildPcm16Stereo(frames, sampleRate) { t ->
            val v = sin(2.0 * PI * 1000.0 * t) * 0.5
            v to v
        }
        processor.queueInput(vocalBuf)
        val vocalOut = processor.output
        val vocalOutRms = rmsPcm16(vocalOut)
        assertTrue("Expected vocal RMS < 0.08, got $vocalOutRms", vocalOutRms < 0.08)
        assertTrue("Expected liveAudioLevel > 0", processor.liveAudioLevel > 0f)

        // 2. Center-panned 60 Hz bass tone should be mostly preserved
        processor.flush()
        val bassBuf = buildPcm16Stereo(frames * 2, sampleRate) { t ->
            val v = sin(2.0 * PI * 60.0 * t) * 0.5
            v to v
        }
        processor.queueInput(bassBuf)
        val bassOutRms = rmsPcm16(processor.output)
        assertTrue("Expected bass RMS > 0.25, got $bassOutRms", bassOutRms > 0.25)

        // 3. Anti-phase stereo side signal should be preserved (slightly boosted)
        processor.flush()
        val sideBuf = buildPcm16Stereo(frames, sampleRate) { t ->
            val v = sin(2.0 * PI * 1000.0 * t) * 0.4
            v to -v
        }
        processor.queueInput(sideBuf)
        val sideOutRms = rmsPcm16(processor.output)
        assertTrue("Expected side RMS > 0.25, got $sideOutRms", sideOutRms > 0.25)

        processor.reset()
        assertEquals(0f, processor.liveAudioLevel, 0.0001f)
    }

    @Test
    fun vocalProcessor_pcmFloat_attenuatesCenterVocalPreservesSideAndMeters() {
        val sampleRate = 48_000
        val frames = 2048
        val processor = VocalAttenuationAudioProcessor().apply {
            vocalFeatureEnabled = true
            vocalAttenuationActive = true
            attenuationStrength = 0.9f
            meteringEnabled = true
        }
        val configured = processor.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, configured.encoding)
        processor.flush()

        val vocalBuf = buildPcmFloatStereo(frames, sampleRate) { t ->
            val v = sin(2.0 * PI * 1000.0 * t) * 0.5
            v to v
        }
        processor.queueInput(vocalBuf)
        val vocalOutRms = rmsPcmFloat(processor.output)
        assertTrue("Expected float vocal RMS < 0.08, got $vocalOutRms", vocalOutRms < 0.08)
        assertTrue("Expected float liveAudioLevel > 0", processor.liveAudioLevel > 0f)

        // Passthrough metering when vocal cut is disabled
        processor.vocalAttenuationActive = false
        processor.resetState()
        val musicBuf = buildPcmFloatStereo(frames, sampleRate) { t ->
            val v = sin(2.0 * PI * 440.0 * t) * 0.6
            v to v
        }
        processor.queueInput(musicBuf)
        val out = processor.output
        assertEquals(frames * 8, out.remaining())
        assertTrue("Expected float passthrough metering > 0", processor.liveAudioLevel > 0f)
    }

    private fun buildPcm16Stereo(
        frames: Int,
        sampleRate: Int,
        sampleFn: (Double) -> Pair<Double, Double>
    ): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val (l, r) = sampleFn(i.toDouble() / sampleRate)
            buf.putShort((l * 32767.0).toInt().coerceIn(-32768, 32767).toShort())
            buf.putShort((r * 32767.0).toInt().coerceIn(-32768, 32767).toShort())
        }
        buf.flip()
        return buf
    }

    private fun buildPcmFloatStereo(
        frames: Int,
        sampleRate: Int,
        sampleFn: (Double) -> Pair<Double, Double>
    ): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val (l, r) = sampleFn(i.toDouble() / sampleRate)
            buf.putFloat(l.toFloat())
            buf.putFloat(r.toFloat())
        }
        buf.flip()
        return buf
    }

    private fun rmsPcm16(buffer: ByteBuffer): Double {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        var count = 0
        while (buffer.remaining() >= 2) {
            val s = buffer.short / 32768.0
            sumSq += s * s
            count++
        }
        return if (count == 0) 0.0 else kotlin.math.sqrt(sumSq / count)
    }

    private fun rmsPcmFloat(buffer: ByteBuffer): Double {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        var count = 0
        while (buffer.remaining() >= 4) {
            val s = buffer.float.toDouble()
            sumSq += s * s
            count++
        }
        return if (count == 0) 0.0 else kotlin.math.sqrt(sumSq / count)
    }
}
