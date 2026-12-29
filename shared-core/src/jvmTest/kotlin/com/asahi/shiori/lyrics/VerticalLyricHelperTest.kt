package com.asahi.shiori.lyrics

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.lyrics.model.VerticalUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalLyricHelperTest {

    @Test
    fun `empty lyrics are not eligible for vertical CJK mode`() {
        assertFalse(VerticalLyricHelper.isCjkVerticalEligible(ParsedLyrics.EMPTY))
    }

    @Test
    fun `japanese chinese and korean lyrics are eligible`() {
        val jp = ParsedLyrics.fromLines(listOf(LyricLine(0, 2000, "青い空を見上げた")))
        val zh = ParsedLyrics.fromLines(listOf(LyricLine(0, 2000, "在蔚蓝的天空下等待着你")))
        val ko = ParsedLyrics.fromLines(listOf(LyricLine(0, 2000, "오늘도 너를 기다리고 있어")))
        assertTrue(VerticalLyricHelper.isCjkVerticalEligible(jp))
        assertTrue(VerticalLyricHelper.isCjkVerticalEligible(zh))
        assertTrue(VerticalLyricHelper.isCjkVerticalEligible(ko))
    }

    @Test
    fun `pure english lyrics are not eligible`() {
        val en = ParsedLyrics.fromLines(
            listOf(
                LyricLine(0, 2000, "Waiting beneath the blue sky"),
                LyricLine(2000, 4000, "Always listening to the rain")
            )
        )
        assertFalse(VerticalLyricHelper.isCjkVerticalEligible(en))
    }

    @Test
    fun `lyrics with ruby spans are always eligible`() {
        val mixed = ParsedLyrics.fromLines(
            listOf(
                LyricLine(
                    startMs = 0,
                    endMs = 2000,
                    plainText = "Oh baby 夜明け",
                    rubies = listOf(RubySpan(8, 10, "よあけ"))
                )
            )
        )
        assertTrue(mixed.hasRuby)
        assertTrue(VerticalLyricHelper.isCjkVerticalEligible(mixed))
    }

    @Test
    fun `mixed lyrics with 30 percent cjk pass threshold`() {
        val mixed = ParsedLyrics.fromLines(
            listOf(LyricLine(0, 2000, "Hello 世界!!")) // 5 latin + 2 cjk = 2/7 = 28.5%
        )
        assertFalse(VerticalLyricHelper.isCjkVerticalEligible(mixed))

        val mixedPass = ParsedLyrics.fromLines(
            listOf(LyricLine(0, 2000, "Hi 世界!!")) // 2 latin + 2 cjk = 50%
        )
        assertTrue(VerticalLyricHelper.isCjkVerticalEligible(mixedPass))
    }

    @Test
    fun `tokenize handles rotated punctuation corner punctuation small kana and latin runs`() {
        val units = VerticalLyricHelper.tokenizeForVertical("「青っー、24時間OK」")
        assertTrue(units[0] is VerticalUnit.RotatedChar && (units[0] as VerticalUnit.RotatedChar).ch == '「')
        assertTrue(units[1] is VerticalUnit.UprightChar && (units[1] as VerticalUnit.UprightChar).ch == '青')

        val small = units[2] as VerticalUnit.UprightChar
        assertEquals('っ', small.ch)
        assertTrue(small.opticalOffsetXRatio > 0f && small.opticalOffsetYRatio < 0f)

        assertTrue(units[3] is VerticalUnit.RotatedChar && (units[3] as VerticalUnit.RotatedChar).ch == 'ー')

        val comma = units[4] as VerticalUnit.UprightChar
        assertEquals('、', comma.ch)
        assertTrue(comma.opticalOffsetXRatio > 0.2f && comma.opticalOffsetYRatio < -0.2f)

        val num = units[5] as VerticalUnit.LatinRun
        assertEquals("24", num.text)
        assertTrue(num.isTateChuYoko)

        val ok = units[8] as VerticalUnit.LatinRun
        assertEquals("OK", ok.text)
        assertFalse(ok.isTateChuYoko)

        assertTrue(units[9] is VerticalUnit.RotatedChar && (units[9] as VerticalUnit.RotatedChar).ch == '」')
    }

    @Test
    fun `isInsideRubySpan prevents breaking inside ruby range`() {
        val text = "青空を見上げた"
        val rubies = listOf(RubySpan(0, 1, "あおぞら"))
        val units = VerticalLyricHelper.tokenizeForVertical(text, rubies)
        assertTrue(VerticalLyricHelper.isInsideRubySpan(units, 1, rubies))
        assertFalse(VerticalLyricHelper.isInsideRubySpan(units, 2, rubies))
    }

    @Test
    fun `isPureLatinText distinguishes english and cjk translations`() {
        assertTrue(VerticalLyricHelper.isPureLatinText("Waiting under the blue sky."))
        assertFalse(VerticalLyricHelper.isPureLatinText("在蔚蓝的天空下等你"))
        assertFalse(VerticalLyricHelper.isPureLatinText("Blue 空"))
    }
}
