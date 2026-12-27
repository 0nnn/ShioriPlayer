package com.asahi.shiori.playback

import com.asahi.shiori.data.scanner.AudioMetadataReader
import com.asahi.shiori.domain.model.ReplayGainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.pow

class ReplayGainTest {

    @Test
    fun parseStandardReplayGainTags() {
        val map = mapOf(
            "REPLAYGAIN_TRACK_GAIN" to arrayOf("-6.50 dB"),
            "REPLAYGAIN_TRACK_PEAK" to arrayOf("0.985412"),
            "REPLAYGAIN_ALBUM_GAIN" to arrayOf("-7.25 dB"),
            "REPLAYGAIN_ALBUM_PEAK" to arrayOf("1.000000")
        )
        val info = AudioMetadataReader.parseReplayGainFromPropertyMap(map)
        assertEquals(-6.50f, info.trackGainDb!!, 0.001f)
        assertEquals(0.985412f, info.trackPeak!!, 0.0001f)
        assertEquals(-7.25f, info.albumGainDb!!, 0.001f)
        assertEquals(1.0f, info.albumPeak!!, 0.0001f)
    }

    @Test
    fun parseOpusR128GainShiftsToReplayGainReference() {
        val map = mapOf(
            "R128_TRACK_GAIN" to arrayOf("-1280"), // -5.0 dB relative to -23 LUFS -> 0.0 dB at -18 LUFS
            "R128_ALBUM_GAIN" to arrayOf("-2560")  // -10.0 dB relative to -23 LUFS -> -5.0 dB at -18 LUFS
        )
        val info = AudioMetadataReader.parseReplayGainFromPropertyMap(map)
        assertEquals(0.0f, info.trackGainDb!!, 0.001f)
        assertEquals(-5.0f, info.albumGainDb!!, 0.001f)
        assertNull(info.trackPeak)
    }

    @Test
    fun calculatorOffReturnsUnity() {
        val gain = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.OFF,
            trackGainDb = -8f,
            trackPeak = 1f,
            albumGainDb = -6f,
            albumPeak = 1f,
            preampDb = 3f,
            fallbackGainDb = -2f,
            preventClipping = true,
            preferAlbumInAuto = true
        )
        assertEquals(1f, gain, 0.0001f)
    }

    @Test
    fun calculatorAppliesPreampAndPreventClipping() {
        // +6 dB gain -> linear ~1.995, with peak 0.8 -> clipped to 1 / 0.8 = 1.25
        val clamped = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 3f,
            trackPeak = 0.8f,
            albumGainDb = null,
            albumPeak = null,
            preampDb = 3f,
            fallbackGainDb = 0f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(1.25f, clamped, 0.001f)

        // Without clipping prevention -> full +6 dB
        val unclamped = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = 3f,
            trackPeak = 0.8f,
            albumGainDb = null,
            albumPeak = null,
            preampDb = 3f,
            fallbackGainDb = 0f,
            preventClipping = false,
            preferAlbumInAuto = false
        )
        assertEquals(10.0.pow(6.0 / 20.0).toFloat(), unclamped, 0.001f)
    }

    @Test
    fun calculatorAutoSwitchesBetweenAlbumAndTrack() {
        val expectedAlbum = 10.0.pow(-8.0 / 20.0).toFloat()
        val expectedTrack = 10.0.pow(-4.0 / 20.0).toFloat()

        val autoAlbum = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.AUTO,
            trackGainDb = -4f,
            trackPeak = null,
            albumGainDb = -8f,
            albumPeak = null,
            preampDb = 0f,
            fallbackGainDb = 0f,
            preventClipping = true,
            preferAlbumInAuto = true
        )
        val autoTrack = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.AUTO,
            trackGainDb = -4f,
            trackPeak = null,
            albumGainDb = -8f,
            albumPeak = null,
            preampDb = 0f,
            fallbackGainDb = 0f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(expectedAlbum, autoAlbum, 0.001f)
        assertEquals(expectedTrack, autoTrack, 0.001f)
    }

    @Test
    fun calculatorUsesFallbackWhenNoTagsExist() {
        val expected = 10.0.pow(-3.0 / 20.0).toFloat()
        val gain = ReplayGainCalculator.computeLinearGain(
            mode = ReplayGainMode.TRACK,
            trackGainDb = null,
            trackPeak = null,
            albumGainDb = null,
            albumPeak = null,
            preampDb = 2f,
            fallbackGainDb = -3f,
            preventClipping = true,
            preferAlbumInAuto = false
        )
        assertEquals(expected, gain, 0.001f)
    }
}
