package com.asahi.shiori.ui.lyrics

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.ui.screens.formatSharedDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedRubySegmentsTest {

    @Test
    fun splitLineIntoRubySegmentsPreservesOrderAndWrapFriendlyTokens() {
        val plain = "だって本当はcrazy"
        val spans = listOf(RubySpan(startIndex = 3, endIndex = 4, rubyText = "ほんとう"))
        val segments = splitLineIntoRubySegments(plain, spans)

        assertEquals(plain, segments.joinToString("") { it.text })
        val rubySeg = segments.first { it.rubyText != null }
        assertEquals("本当", rubySeg.text)
        assertEquals("ほんとう", rubySeg.rubyText)
        assertEquals("crazy", segments.last().text)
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
