package com.asahi.shiori.ui.lyrics

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.ui.components.DesktopCoverArtLoader
import com.asahi.shiori.ui.screens.formatSharedDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedRubySegmentsTest {

    @Test
    fun desktopCoverArtLoaderNormalizesWindowsAndUnixFileUris() {
        assertEquals(
            "C:/Users/Asahi/AppData/Local/Shiori/covers/abc.jpg",
            DesktopCoverArtLoader.normalizeFileUriPath("/C:/Users/Asahi/AppData/Local/Shiori/covers/abc.jpg")
        )
        assertEquals(
            "D:/Music/夜に駆ける/cover.png",
            DesktopCoverArtLoader.normalizeFileUriPath("///D:/Music/夜に駆ける/cover.png")
        )
        assertEquals(
            "/home/user/Music/cover.jpg",
            DesktopCoverArtLoader.normalizeFileUriPath("///home/user/Music/cover.jpg")
        )
        val resolved = DesktopCoverArtLoader.resolveFile("file:///tmp/shiori%20test/cover.jpg")
        assertNotNull(resolved)
        assertTrue(resolved!!.path.endsWith("cover.jpg"))
    }

    @Test
    fun splitGraphemeRangesPreservesCjkAndSurrogatePairs() {
        val text = "夜に駆ける🌸"
        val ranges = splitGraphemeRanges(text)
        assertEquals(6, ranges.size)
        assertEquals("夜", text.substring(ranges[0]))
        assertEquals("🌸", text.substring(ranges.last()))
    }

    @Test
    fun buildVerticalCharTimingsMapsWordsAcrossFullLine() {
        val plain = "夜に駆ける"
        val line = LyricLine(
            startMs = 1000L,
            endMs = 2400L,
            plainText = plain,
            isWordTimed = true,
            words = listOf(
                LyricWord(text = "夜に", startMs = 1000L, endMs = 1500L, startCharIndex = 0, endCharIndex = 2),
                LyricWord(text = "駆ける", startMs = 1500L, endMs = 2400L, startCharIndex = 2, endCharIndex = 5)
            )
        )
        val table = buildVerticalCharTimings(line = line, smartWordByWord = false, nextLineStartMs = 3000L)
        assertEquals(plain.length, table.charStartMs.size)
        assertEquals(1000f, table.charStartMs[0], 0.5f)
        assertTrue(table.charEndMs[1] <= 1501f)
        assertEquals(1500f, table.charStartMs[2], 0.5f)
        assertEquals(2400f, table.charEndMs[4], 0.5f)
    }

    @Test
    fun formatSharedDurationMsFormatsMinutesAndSeconds() {
        assertEquals("0:00", formatSharedDurationMs(0L))
        assertEquals("4:05", formatSharedDurationMs(245_000L))
    }
}
