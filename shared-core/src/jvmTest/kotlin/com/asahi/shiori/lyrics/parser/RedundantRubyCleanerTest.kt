package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RedundantRubyCleanerTest {

    @Test
    fun `strips matching half-width and full-width parenthetical readings`() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 5000L,
            plainText = "運命(さだめ)と奇跡（きせき）",
            rubies = listOf(
                RubySpan(0, 1, "さだめ"),
                RubySpan(8, 9, "きせき")
            )
        )
        val cleaned = RedundantRubyCleaner.cleanLine(line)
        assertEquals("運命と奇跡", cleaned.plainText)
        assertEquals(
            listOf(
                RubySpan(0, 1, "さだめ"),
                RubySpan(3, 4, "きせき")
            ),
            cleaned.rubies
        )
    }

    @Test
    fun `normalizes katakana and hiragana and optional space before parens`() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 5000L,
            plainText = "本気 (マジ)で地球（ホシ）を守る",
            rubies = listOf(
                RubySpan(0, 1, "まじ"),
                RubySpan(8, 9, "ほし")
            )
        )
        val cleaned = RedundantRubyCleaner.cleanLine(line)
        assertEquals("本気で地球を守る", cleaned.plainText)
        assertEquals(
            listOf(
                RubySpan(0, 1, "まじ"),
                RubySpan(3, 4, "ほし")
            ),
            cleaned.rubies
        )
    }

    @Test
    fun `preserves non-matching parenthetical text such as English or backing vocals`() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 5000L,
            plainText = "ヤバ　まさか赤点(Red Point)!? 君(きみだよ)",
            rubies = listOf(
                RubySpan(6, 7, "あかてん"),
                RubySpan(22, 22, "きみ")
            )
        )
        val cleaned = RedundantRubyCleaner.cleanLine(line)
        assertSame(line, cleaned)
    }

    @Test
    fun `matches compound ruby spans and okurigana`() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 5000L,
            plainText = "行き先(いきさき)へ",
            rubies = listOf(
                RubySpan(0, 0, "い"),
                RubySpan(2, 2, "さき")
            )
        )
        val cleaned = RedundantRubyCleaner.cleanLine(line)
        assertEquals("行き先へ", cleaned.plainText)
        assertEquals(
            listOf(
                RubySpan(0, 0, "い"),
                RubySpan(2, 2, "さき")
            ),
            cleaned.rubies
        )
    }

    @Test
    fun `remaps word-timed LyricWord indices and drops empty paren words`() {
        // "赤点(あかてん)だ" -> "赤点だ"
        val line = LyricLine(
            startMs = 0L,
            endMs = 4000L,
            plainText = "赤点(あかてん)だ",
            rubies = listOf(RubySpan(0, 1, "あかてん")),
            words = listOf(
                LyricWord("赤", 0L, 500L, 0, 1),
                LyricWord("点", 500L, 1000L, 1, 2),
                LyricWord("(あかてん)", 1000L, 1200L, 2, 8),
                LyricWord("だ", 1200L, 2000L, 8, 9)
            ),
            isWordTimed = true
        )
        val cleaned = RedundantRubyCleaner.clean(ParsedLyrics.fromLines(listOf(line))).lines.single()
        assertEquals("赤点だ", cleaned.plainText)
        assertEquals(listOf(RubySpan(0, 1, "あかてん")), cleaned.rubies)
        assertEquals(
            listOf(
                LyricWord("赤", 0L, 500L, 0, 1),
                LyricWord("点", 500L, 1000L, 1, 2),
                LyricWord("だ", 1200L, 2000L, 2, 3)
            ),
            cleaned.words
        )
    }

    @Test
    fun `trims word that spans both kanji and trailing redundant parens`() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 3000L,
            plainText = "赤点(あかてん)!",
            rubies = listOf(RubySpan(0, 1, "あかてん")),
            words = listOf(
                LyricWord("赤点(あかてん)", 0L, 1000L, 0, 8),
                LyricWord("!", 1000L, 1500L, 8, 9)
            ),
            isWordTimed = true
        )
        val cleaned = RedundantRubyCleaner.cleanLine(line)
        assertEquals("赤点!", cleaned.plainText)
        assertEquals(
            listOf(
                LyricWord("赤点", 0L, 1000L, 0, 2),
                LyricWord("!", 1000L, 1500L, 2, 3)
            ),
            cleaned.words
        )
    }

    @Test
    fun `does not strip parentheses when no ruby annotation is present`() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 2000L,
            plainText = "好き(すき)",
            rubies = emptyList()
        )
        val cleaned = RedundantRubyCleaner.cleanLine(line)
        assertSame(line, cleaned)
    }
}
