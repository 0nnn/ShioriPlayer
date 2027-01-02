package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ReplayGainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

class ReplayGainCalculatorTest {

    @Test
    fun coversAllModesPreampRangeFallbackAndAntiClipping() {
        // OFF always returns unity
        assertEquals(
            1f,
            ReplayGainCalculator.computeLinearGain(
                mode = ReplayGainMode.OFF,
                trackGainDb = -9f,
                trackPeak = 1f,
                albumGainDb = -5f,
                albumPeak = 1f,
                preampDb = 12f,
                fallbackGainDb = -12f,
                preventClipping = true,
                preferAlbumInAuto = true
            ),
            0.0001f
        )

        // +12 dB preamp on 0 dB track (no peak limit)
        val plus12 = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 0f,
            trackPeak = null,
            albumGainDb = null,
            albumPeak = null,
            preampDb = 12f,
            fallbackGainDb = 0f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(10.0.pow(12.0 / 20.0).toFloat(), plus12, 0.001f)

        // Out-of-range preamp (+20 dB) clamps to +12 dB
        val clampedPreamp = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 0f,
            trackPeak = null,
            albumGainDb = null,
            albumPeak = null,
            preampDb = 20f,
            fallbackGainDb = 0f,
            preventClipping = false,
            preferAlbumInAuto = false
        )
        assertEquals(plus12, clampedPreamp, 0.001f)

        // -12 dB preamp on 0 dB track
        val minus12 = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 0f,
            trackPeak = null,
            albumGainDb = null,
            albumPeak = null,
            preampDb = -12f,
            fallbackGainDb = 0f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(10.0.pow(-12.0 / 20.0).toFloat(), minus12, 0.001f)

        // Anti-clipping caps linear gain at 1 / peak when preventClipping = true
        val clipped = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.ALBUM,
            trackGainDb = -2f,
            trackPeak = 0.5f,
            albumGainDb = 4f,
            albumPeak = 0.8f,
            preampDb = 6f,
            fallbackGainDb = 0f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(1.25f, clipped, 0.001f)

        // Fallback gain (-12 dB..+12 dB) is used directly when both track & album tags are absent
        val fallbackGain = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = null,
            trackPeak = null,
            albumGainDb = null,
            albumPeak = null,
            preampDb = 6f,
            fallbackGainDb = -12f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(10.0.pow(-12.0 / 20.0).toFloat(), fallbackGain, 0.001f)

        // Non-finite inputs never produce NaN/Infinity
        val safeGain = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = Float.NaN,
            trackPeak = Float.POSITIVE_INFINITY,
            albumGainDb = Float.NEGATIVE_INFINITY,
            albumPeak = Float.NaN,
            preampDb = Float.NaN,
            fallbackGainDb = Float.POSITIVE_INFINITY,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(1f, safeGain, 0.0001f)
    }

    @Test
    fun autoModeRespectsSequentialAlbumAdjacencyAndShuffle() {
        val albums = listOf("Album A", "Album A", "Album B")
        assertTrue(ReplayGainCalculator.shouldPreferAlbumInAuto(albums, currentIndex = 0, shuffleEnabled = false))
        assertTrue(ReplayGainCalculator.shouldPreferAlbumInAuto(albums, currentIndex = 1, shuffleEnabled = false))
        assertFalse(ReplayGainCalculator.shouldPreferAlbumInAuto(albums, currentIndex = 2, shuffleEnabled = false))
        assertFalse(ReplayGainCalculator.shouldPreferAlbumInAuto(albums, currentIndex = 0, shuffleEnabled = true))

        val track = MediaTrack(
            id = "t1",
            uri = "file:///t1.flac",
            title = "Track 1",
            artist = "Artist",
            album = "Album A",
            replayGainTrackGainDb = -3f,
            replayGainAlbumGainDb = -9f
        )
        val settings = AppSettings(replayGainMode = ReplayGainMode.AUTO)
        val albumLinear = ReplayGainCalculator.computeLinearGain(track, settings, preferAlbumInAuto = true)
        val trackLinear = ReplayGainCalculator.computeLinearGain(track, settings, preferAlbumInAuto = false)
        assertEquals(10.0.pow(-9.0 / 20.0).toFloat(), albumLinear, 0.001f)
        assertEquals(10.0.pow(-3.0 / 20.0).toFloat(), trackLinear, 0.001f)
    }

    @Test
    fun gainRampMatchesBetweenPcm16AndFloat32WithSmoothTransition() {
        val sampleRate = 48_000
        val frames = 1024 // ~21.3 ms (> 12 ms ramp)
        val channels = 2
        val targetGain = 0.5f

        val baseFloat = FloatArray(frames * channels)
        val pcm16Le = ByteArray(frames * channels * 2)
        val pcm16Shorts = ShortArray(frames * channels)
        val pcm16Buf = ByteBuffer.allocateDirect(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        val floatBuf = ByteBuffer.allocateDirect(frames * channels * 4).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until frames) {
            val t = i.toDouble() / sampleRate
            val l = (sin(2.0 * PI * 440.0 * t) * 0.6).toFloat()
            val r = (sin(2.0 * PI * 660.0 * t) * 0.6).toFloat()
            baseFloat[i * 2] = l
            baseFloat[i * 2 + 1] = r

            val sl = (l * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            val sr = (r * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            pcm16Shorts[i * 2] = sl
            pcm16Shorts[i * 2 + 1] = sr
            writeShortLe(pcm16Le, i * 4, sl)
            writeShortLe(pcm16Le, i * 4 + 2, sr)
            pcm16Buf.putShort(sl)
            pcm16Buf.putShort(sr)
            floatBuf.putFloat(l)
            floatBuf.putFloat(r)
        }
        pcm16Buf.flip()
        floatBuf.flip()

        val rampFloat = GainRampProcessor().apply { configure(sampleRate); flush(1f) }
        val rampBytes = GainRampProcessor().apply { configure(sampleRate); flush(1f) }
        val rampShorts = GainRampProcessor().apply { configure(sampleRate); flush(1f) }
        val rampBuf16 = GainRampProcessor().apply { configure(sampleRate); flush(1f) }
        val rampBufFloat = GainRampProcessor().apply { configure(sampleRate); flush(1f) }

        val floatCopy = baseFloat.copyOf()
        rampFloat.processFloat32InPlace(floatCopy, 0, floatCopy.size, channels, targetGain)
        rampBytes.processPcm16LeInPlace(pcm16Le, 0, pcm16Le.size, channels, targetGain)
        rampShorts.processPcm16InPlace(pcm16Shorts, 0, pcm16Shorts.size, channels, targetGain)

        val outPcm16Buf = ByteBuffer.allocateDirect(pcm16Buf.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        PcmByteBufferDsp.processGainPcm16(rampBuf16, pcm16Buf, outPcm16Buf, channels, targetGain)
        outPcm16Buf.flip()

        val outFloatBuf = ByteBuffer.allocateDirect(floatBuf.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        PcmByteBufferDsp.processGainFloat32(rampBufFloat, floatBuf, outFloatBuf, channels, targetGain)
        outFloatBuf.flip()

        // Smooth ramp: reaches target gain by the end of 1024 frames
        assertEquals(targetGain, rampFloat.currentLinearGain, 0.0001f)
        assertEquals(targetGain, rampBytes.currentLinearGain, 0.0001f)

        // First few frames must still be near unity (ramping smoothly, no step jump to 0.5f)
        val probeIdx = 10 * 2 // non-zero sine sample early in ramp
        val ratioEarly = abs(floatCopy[probeIdx] / baseFloat[probeIdx])
        assertTrue("Expected smooth early ramp near 1.0, got $ratioEarly", ratioEarly > 0.90f)

        // Compare PCM16 paths vs Float32 path sample-for-sample
        for (i in 0 until frames * channels) {
            val fromBytes = readShortLe(pcm16Le, i * 2) / 32767f
            val fromShorts = pcm16Shorts[i] / 32767f
            val fromBuf16 = outPcm16Buf.short / 32767f
            val fromBufFloat = outFloatBuf.float

            assertEquals("FloatArray vs Float ByteBuffer mismatch at $i", floatCopy[i], fromBufFloat, 0.00001f)
            assertEquals("PCM16 LE ByteArray vs Float32 mismatch at $i", floatCopy[i], fromBytes, 0.001f)
            assertEquals("PCM16 ShortArray vs Float32 mismatch at $i", floatCopy[i], fromShorts, 0.001f)
            assertEquals("PCM16 ByteBuffer vs Float32 mismatch at $i", floatCopy[i], fromBuf16, 0.001f)
        }
    }

    private fun writeShortLe(buf: ByteArray, offset: Int, value: Short) {
        val v = value.toInt()
        buf[offset] = (v and 0xFF).toByte()
        buf[offset + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun readShortLe(buf: ByteArray, offset: Int): Short {
        val lo = buf[offset].toInt() and 0xFF
        val hi = buf[offset + 1].toInt()
        return ((hi shl 8) or lo).toShort()
    }
}
