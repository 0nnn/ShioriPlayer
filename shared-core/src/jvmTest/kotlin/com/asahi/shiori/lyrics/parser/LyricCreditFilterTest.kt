package com.asahi.shiori.lyrics.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricCreditFilterTest {

    @Test
    fun detectsChineseJapaneseEnglishAndKoreanCreditLines() {
        val creditSamples = listOf(
            "作词：林夕",
            "作曲: 周杰伦",
            "词/曲：陈奕迅",
            "编曲 / 混音：张三",
            "【制作人】李四",
            "OP：Universal Music",
            "SP: Warner Chappell",
            "未经著作权人许可，不得翻唱、翻录或使用",
            "—— 制作人员 ——",
            "作詞・作曲：米津玄師",
            "歌：Aimer",
            "ボーカル：花譜",
            "ミキシング：Studio A",
            "Lyrics & Music: Kenshi Yonezu",
            "Written and Produced by Porter Robinson",
            "Mixed by John Doe",
            "© 2025 Shiori Records All Rights Reserved",
            "작사: 아이유",
            "작곡/편곡: 이종훈"
        )

        for (sample in creditSamples) {
            assertTrue("Expected credit line to be detected: $sample", LyricCreditFilter.isCreditLine(sample))
        }
    }

    @Test
    fun preservesGenuineLyricLinesWithoutFalsePositives() {
        val lyricSamples = listOf(
            "歌を歌いながら夜道を歩く",
            "词不达意的告别总让人难过",
            "窗外下着雨，听完这一首歌",
            "Music plays softly in the quiet room",
            "Love is written in the stars tonight",
            "Words cannot say what I feel right now",
            "钢琴声停在最后一小节",
            "鼓点敲响心跳的节拍"
        )

        for (sample in lyricSamples) {
            assertFalse("Genuine lyric line must not be filtered: $sample", LyricCreditFilter.isCreditLine(sample))
        }
    }

    @Test
    fun filtersLeadingAndTrailingCreditsAndResynthesizesIntroInterlude() {
        val lrc = """
            [00:00.00]作词：测试词人
            [00:01.00]作曲：测试曲人
            [00:02.00]编曲：测试编曲
            [00:03.00]未经著作权人许可不得使用
            [00:12.00]第一句真正的歌词
            [00:18.00]第二句真正的歌词
            [00:24.00]混音：测试混音师
        """.trimIndent()

        val unfiltered = LyricParser.parse(lrc, filterCredits = false)
        assertEquals(7, unfiltered.lines.size)

        val filtered = LyricParser.parse(lrc, filterCredits = true)
        assertEquals(3, filtered.lines.size)
        assertTrue(filtered.lines[0].isInterlude)
        assertEquals(0L, filtered.lines[0].startMs)
        assertEquals(12_000L, filtered.lines[0].endMs)
        assertEquals("第一句真正的歌词", filtered.lines[1].plainText)
        assertEquals("第二句真正的歌词", filtered.lines[2].plainText)
    }

    @Test
    fun filtersCreditsInTtmlLyrics() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="00:00.000" end="00:02.000">作詞・作曲：テスト</p>
                  <p begin="00:08.000" end="00:12.000">夜空に光る星</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val filtered = LyricParser.parse(ttml, filterCredits = true)
        assertEquals(2, filtered.lines.size)
        assertTrue(filtered.lines[0].isInterlude)
        assertEquals("夜空に光る星", filtered.lines[1].plainText)
    }
}
