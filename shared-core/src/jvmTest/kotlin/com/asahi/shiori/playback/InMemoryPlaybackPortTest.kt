package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.lyrics.parser.LyricParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryPlaybackPortTest {

    private val trackA = MediaTrack(
        id = "a",
        uri = "file:///a.flac",
        title = "Track A",
        artist = "Artist A",
        durationMs = 10_000L
    )
    private val trackB = MediaTrack(
        id = "b",
        uri = "file:///b.flac",
        title = "Track B",
        artist = "Artist B",
        durationMs = 12_000L
    )

    @Test
    fun playSeekAndLyricSyncOperateAcrossQueue() {
        val lyrics = LyricParser.parse(
            """
            [00:01.00]Line One
            [00:05.00]Line Two
            """.trimIndent()
        )
        val port = InMemoryPlaybackPort { if (it.id == "a") lyrics else LyricParser.parse("") }

        port.playTrack(trackA, listOf(trackA, trackB))
        assertTrue(port.state.value.isPlaying)
        assertEquals("a", port.state.value.currentTrack?.id)

        port.seekTo(5_500L)
        assertEquals(5_500L, port.positionMs.value)
        assertEquals("Line Two", port.state.value.lyrics.lines[port.state.value.activeLyricIndex].plainText)

        port.seekToNext()
        assertEquals("b", port.state.value.currentTrack?.id)

        port.advanceBy(12_500L)
        assertFalse(port.state.value.isPlaying)
    }

    @Test
    fun repeatModeCyclesAndWrapsQueue() {
        val port = InMemoryPlaybackPort()
        port.playTrack(trackB, listOf(trackA, trackB))
        assertEquals(RepeatMode.OFF, port.state.value.repeatMode)
        port.cycleRepeatMode()
        assertEquals(RepeatMode.ALL, port.state.value.repeatMode)
        port.seekToNext()
        assertEquals("a", port.state.value.currentTrack?.id)
    }
}
