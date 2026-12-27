package com.asahi.shiori.ui.lyrics

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalWordTimingTest {

    @Test
    fun wordTimedLinePopulatesCharAndWordTimingsAcrossMultiCharWords() {
        val line = LyricLine(
            startMs = 1000L,
            endMs = 4000L,
            plainText = "笑顔に君",
            words = listOf(
                LyricWord("笑顔", startMs = 1000L, endMs = 2000L, startCharIndex = 0, endCharIndex = 2),
                LyricWord("に", startMs = 2000L, endMs = 2500L, startCharIndex = 2, endCharIndex = 3),
                LyricWord("君", startMs = 2500L, endMs = 3500L, startCharIndex = 3, endCharIndex = 4)
            ),
            isWordTimed = true
        )

        val table = buildVerticalCharTimings(line, smartWordByWord = false, nextLineStartMs = 4200L)

        // Word 1: 笑顔 [1000, 2000] split into 2 chars -> [1000, 1500], [1500, 2000]
        assertEquals(1000f, table.charStartMs[0], 1e-3f)
        assertEquals(1500f, table.charEndMs[0], 1e-3f)
        assertEquals(1500f, table.charStartMs[1], 1e-3f)
        assertEquals(2000f, table.charEndMs[1], 1e-3f)
        assertEquals(1000f, table.wordStartMs[0], 1e-3f)
        assertEquals(2000f, table.wordEndMs[0], 1e-3f)
        assertEquals(1000f, table.wordStartMs[1], 1e-3f)
        assertEquals(2000f, table.wordEndMs[1], 1e-3f)

        // Word 2: に [2000, 2500]
        assertEquals(2000f, table.charStartMs[2], 1e-3f)
        assertEquals(2500f, table.charEndMs[2], 1e-3f)

        // Word 3: 君 [2500, 3500]
        assertEquals(2500f, table.charStartMs[3], 1e-3f)
        assertEquals(3500f, table.charEndMs[3], 1e-3f)
    }

    @Test
    fun uncoveredRangesBeforeBetweenAndAfterWordsAreFilledCleanly() {
        val line = LyricLine(
            startMs = 1000L,
            endMs = 5000L,
            plainText = "あいうえお",
            words = listOf(
                LyricWord("い", startMs = 1400L, endMs = 1800L, startCharIndex = 1, endCharIndex = 2),
                LyricWord("え", startMs = 2600L, endMs = 3000L, startCharIndex = 3, endCharIndex = 4)
            ),
            isWordTimed = true
        )

        val table = buildVerticalCharTimings(line, smartWordByWord = false, nextLineStartMs = 4000L)

        // Leading gap "あ" -> [1000, 1400]
        assertEquals(1000f, table.charStartMs[0], 1e-3f)
        assertEquals(1400f, table.charEndMs[0], 1e-3f)
        // Middle gap "う" -> [1800, 2600]
        assertEquals(1800f, table.charStartMs[2], 1e-3f)
        assertEquals(2600f, table.charEndMs[2], 1e-3f)
        // Trailing gap "お" -> [3000, 3850] (nextLineStartMs - 150)
        assertEquals(3000f, table.charStartMs[4], 1e-3f)
        assertEquals(3850f, table.charEndMs[4], 1e-3f)
    }

    @Test
    fun finalWordWithZeroDurationExtendsGracefully() {
        val line = LyricLine(
            startMs = 1000L,
            endMs = 3000L,
            plainText = "光る空",
            words = listOf(
                LyricWord("光る", startMs = 1000L, endMs = 2000L, startCharIndex = 0, endCharIndex = 2),
                LyricWord("空", startMs = 2000L, endMs = 2000L, startCharIndex = 2, endCharIndex = 3)
            ),
            isWordTimed = true
        )

        val table = buildVerticalCharTimings(line, smartWordByWord = false, nextLineStartMs = 3100L)

        // Last word extended toward nextLineStartMs - 150 = 2950L
        assertEquals(2000f, table.charStartMs[2], 1e-3f)
        assertEquals(2950f, table.charEndMs[2], 1e-3f)
        assertTrue(table.wordEndMs[2] - table.wordStartMs[2] >= 900f)

        // Fallback when nextLineStartMs is unavailable
        val fallback = buildVerticalCharTimings(line, smartWordByWord = false, nextLineStartMs = 0L)
        assertEquals(2160f, fallback.charEndMs[2], 1e-3f)
    }

    @Test
    fun smartWordByWordDistributesEvenlyUntilNextLine() {
        val line = LyricLine(
            startMs = 2000L,
            endMs = 6000L,
            plainText = "abcd",
            words = emptyList(),
            isWordTimed = false
        )

        val table = buildVerticalCharTimings(line, smartWordByWord = true, nextLineStartMs = 4150L)

        // Total span = (4150 - 150) - 2000 = 2000ms -> 500ms per char
        for (i in 0 until 4) {
            val expectedStart = 2000f + i * 500f
            val expectedEnd = expectedStart + 500f
            assertEquals(expectedStart, table.charStartMs[i], 1e-3f)
            assertEquals(expectedEnd, table.charEndMs[i], 1e-3f)
            assertEquals(expectedStart, table.wordStartMs[i], 1e-3f)
            assertEquals(expectedEnd, table.wordEndMs[i], 1e-3f)
        }
    }
}
