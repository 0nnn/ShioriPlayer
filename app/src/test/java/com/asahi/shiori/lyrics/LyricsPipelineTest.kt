package com.asahi.shiori.lyrics

import android.net.Uri
import com.asahi.shiori.data.scanner.AudioMetadataReader
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.bridge.ColorOsLyricBridge
import com.asahi.shiori.lyrics.bridge.LyriconBridge
import com.asahi.shiori.lyrics.model.LyricAlignment
import com.asahi.shiori.lyrics.parser.FuriganaParser
import com.asahi.shiori.lyrics.parser.JapaneseLineBreakHelper
import com.asahi.shiori.lyrics.parser.LrcLyricParser
import com.asahi.shiori.lyrics.parser.LyricParser
import com.asahi.shiori.lyrics.parser.TimedTextSegment
import com.asahi.shiori.lyrics.parser.TtmlLyricParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPipelineTest {

    @Test
    fun furiganaParser_handlesAllInlineSyntaxes() {
        val curly = FuriganaParser.parse("{青|あお}い{空|そら}")
        assertEquals("青い空", curly.plainText)
        assertEquals(2, curly.rubies.size)
        assertEquals("あお", curly.rubies[0].rubyText)
        assertEquals(0, curly.rubies[0].startIndex)
        assertEquals(0, curly.rubies[0].endIndex)
        assertEquals("そら", curly.rubies[1].rubyText)
        assertEquals(2, curly.rubies[1].startIndex)
        assertEquals(2, curly.rubies[1].endIndex)

        val html = FuriganaParser.parse("<ruby><rb>東京</rb><rp>(</rp><rt>とうきょう</rt><rp>)</rp></ruby>")
        assertEquals("東京", html.plainText)
        assertEquals(1, html.rubies.size)
        assertEquals("とうきょう", html.rubies[0].rubyText)
        assertEquals(0, html.rubies[0].startIndex)
        assertEquals(1, html.rubies[0].endIndex)

        val aozora = FuriganaParser.parse("｜明日《あした》の風《かぜ》")
        assertEquals("明日の風", aozora.plainText)
        assertEquals(2, aozora.rubies.size)
        assertEquals("あした", aozora.rubies[0].rubyText)
        assertEquals("かぜ", aozora.rubies[1].rubyText)
    }

    @Test
    fun furiganaParser_timedSegmentsSplitRubyBlock() {
        val parsed = FuriganaParser.parseTimedSegments(
            listOf(
                TimedTextSegment(1000L, "{漢"),
                TimedTextSegment(1400L, "字|かんじ}")
            )
        )
        assertEquals("漢字", parsed.plainText)
        assertEquals("漢", parsed.cleanSegments[0].text)
        assertEquals("字", parsed.cleanSegments[1].text)
        assertEquals(1, parsed.rubies.size)
        assertEquals(0, parsed.rubies[0].startIndex)
        assertEquals(1, parsed.rubies[0].endIndex)
        assertEquals("かんじ", parsed.rubies[0].rubyText)
    }

    @Test
    fun furiganaParser_zeroImpactTagsAndWhitespaceNormalization() {
        val tag = FuriganaParser.parseLrcRubyTagLine("[ruby:00:12.34:青=あお;空=そら;今日@2=こんにち]")
        assertNotNull(tag)
        assertEquals(12340L, tag!!.timestampMs)

        val globalTag = FuriganaParser.parseLrcRubyTagLine("[#ruby:*:運命=さだめ]")
        assertNotNull(globalTag)
        assertEquals(null, globalTag!!.timestampMs)

        val resolved = FuriganaParser.resolveRubyTagPayload(
            plainText = "今日\u3000と   今日",
            payload = "今日@2=こんにち"
        )
        assertEquals(1, resolved.size)
        assertEquals("こんにち", resolved[0].rubyText)
        assertEquals("今日", "今日\u3000と   今日".substring(resolved[0].startIndex, resolved[0].endIndex + 1))
    }

    @Test
    fun lrcParser_handlesInterludeRubyTagsTranslationAndWordTiming() {
        val lrc = """
            [ruby:*:運命=さだめ]
            [ruby:00:05.00:青=あお;空=そら]
            [00:05.00]<00:05.00>青<00:05.50>い<00:06.00>空<00:06.50>と運命
            [00:05.00]蓝天与命运
            [00:09.00]おしまい
        """.trimIndent()

        val parsed = LrcLyricParser.parse(lrc)
        assertTrue(parsed.hasRuby)
        assertTrue(parsed.hasTranslation)
        assertTrue(parsed.isWordTimed)

        // Intro interlude added because first line starts at 5000ms >= 3500ms
        assertTrue(parsed.lines[0].isInterlude)
        assertEquals(0L, parsed.lines[0].startMs)

        val firstLyric = parsed.lines[1]
        assertEquals("青い空と運命", firstLyric.plainText)
        assertEquals("蓝天与命运", firstLyric.translation)
        assertEquals(3, firstLyric.rubies.size)
        assertEquals("あお", firstLyric.rubies[0].rubyText)
        assertEquals("そら", firstLyric.rubies[1].rubyText)
        assertEquals("さだめ", firstLyric.rubies[2].rubyText)
    }

    @Test
    fun lrcParser_directRubyLineReplacementWithoutValidation() {
        val lrc = """
            [ruby:00:01.00:{夢|ゆめ}を{見|み}る]
            [00:01.00]夢 を見る
        """.trimIndent()
        val parsed = LrcLyricParser.parse(lrc)
        assertEquals(1, parsed.lines.size)
        assertEquals("夢を見る", parsed.lines[0].plainText)
        assertEquals(2, parsed.lines[0].rubies.size)
        assertEquals("ゆめ", parsed.lines[0].rubies[0].rubyText)
    }

    @Test
    fun ttmlParser_handlesRubyWordsDuetAndTranslation() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:tts="http://www.w3.org/ns/ttml#styling">
              <body><div>
                <p begin="00:01.000" end="00:03.000" ttm:agent="v1">
                  <span tts:ruby="container" begin="00:01.000" end="00:02.000"><span tts:ruby="base">星</span><span tts:ruby="text">ほし</span></span>
                  <span begin="00:02.000" end="00:03.000">の夜</span>
                  <span ttm:role="x-roman">hoshi no yoru</span>
                  <span ttm:role="x-translation">星光之夜</span>
                </p>
                <p begin="00:04.000" end="00:06.000" ttm:agent="v2">風になる</p>
              </div></body>
            </tt>
        """.trimIndent()

        val parsed = LyricParser.parse(ttml)
        assertTrue(TtmlLyricParser.isTtml(ttml))
        assertTrue(parsed.hasRuby)
        assertTrue(parsed.hasTranslation)
        assertTrue(parsed.isWordTimed)
        assertEquals(2, parsed.lines.size)

        val line1 = parsed.lines[0]
        assertEquals(LyricAlignment.LEFT, line1.alignment)
        assertTrue(line1.plainText.contains("星"))
        assertFalse(line1.plainText.contains("hoshi"))
        assertEquals("星光之夜", line1.translation)
        assertEquals("ほし", line1.rubies[0].rubyText)

        assertEquals(LyricAlignment.RIGHT, parsed.lines[1].alignment)
    }

    @Test
    fun japaneseLineBreakHelper_joinsRubyAndKanjiCompounds() {
        val parsed = FuriganaParser.parse("{約束|やくそく}の満天の星。")
        val prepared = JapaneseLineBreakHelper.prepareDisplayText(parsed.plainText, parsed.rubies)
        assertTrue(prepared.displayText.contains("約\u2060束"))
        assertTrue(prepared.displayText.contains("満\u2060天"))
        assertTrue(prepared.displayText.contains("星\u2060。"))
        assertEquals(prepared.displayText[prepared.toDisplayIndex(2)], 'の')
    }

    @Test
    fun metadataReader_extractsRubyOverStandardAndDecodesUtf8Bom() {
        val map = mapOf(
            "LYRICS" to arrayOf("[00:01.00]plain"),
            "LYRICS_RUBY" to arrayOf("[00:01.00]{星|ほし}")
        )
        assertEquals("[00:01.00]{星|ほし}", AudioMetadataReader.extractLyricsFromPropertyMap(map, onlyRubyKeys = true))
        assertEquals("[00:01.00]{星|ほし}", AudioMetadataReader.extractLyricsFromPropertyMap(map, onlyRubyKeys = false))

        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "青い空".toByteArray(Charsets.UTF_8)
        assertEquals("青い空", AudioMetadataReader.decodeTextBytes(bomBytes))
    }

    @Test
    fun lyriconAndColorOsBridges_consumeParsedLyricsWithoutReparsing() {
        val parsed = LrcLyricParser.parse(
            """
            [00:05.00]<00:05.00>{星|ほし}<00:05.60>が<00:06.20>降る
            [00:05.00]星辰坠落
            """.trimIndent()
        )

        val lyriconSong = LyriconBridge().buildLyriconSong(
            songId = "track-1",
            title = "Star",
            artist = "Artist",
            lyrics = parsed,
            durationMs = 180_000L
        )
        assertEquals("track-1", lyriconSong.id)
        assertEquals(1, lyriconSong.lyrics?.size)
        assertEquals("星が降る", lyriconSong.lyrics?.first()?.text)
        assertEquals("星辰坠落", lyriconSong.lyrics?.first()?.translation)
        assertFalse(lyriconSong.lyrics?.first()?.text?.contains("{") == true)

        val colorOsJson = ColorOsLyricBridge().buildLyricInfoJson(
            songId = "track-1",
            title = "Star",
            artist = "Artist",
            lyrics = parsed
        )
        assertNotNull(colorOsJson)
        assertTrue(colorOsJson!!.contains("星が降る"))
        assertTrue(colorOsJson.contains("星辰坠落"))
        assertTrue(colorOsJson.contains("rawLyric"))
        assertFalse(colorOsJson.contains("ほし"))
    }

    @Test
    fun lrcParser_preservesTranslationOnEnglishLineWithOffsetWordTimingEchoAndBrackets() {
        val lrc = """
            [00:10.00]<00:10.00>青<00:10.50>い<00:11.00>空
            [00:10.00]蔚蓝的天空
            [00:15.00]<00:15.20>Never <00:15.60>gonna <00:16.00>give <00:16.40>you <00:16.80>up
            [00:15.00]绝不会放弃你
            [00:20.00]Don't stop believing
            [00:20.00]Don't stop believing
            [00:20.00]不要停止相信
            [00:25.00]Hold on [x2]
            [00:25.01]坚持住 [x2]
        """.trimIndent()

        val parsed = LrcLyricParser.parse(lrc)
        val en1 = parsed.lines.first { it.plainText.startsWith("Never gonna") }
        assertEquals("绝不会放弃你", en1.translation)
        assertTrue(en1.isWordTimed)

        val en2 = parsed.lines.first { it.plainText == "Don't stop believing" }
        assertEquals("不要停止相信", en2.translation)

        val en3 = parsed.lines.first { it.plainText == "Hold on [x2]" }
        assertEquals("坚持住 [x2]", en3.translation)
    }

    @Test
    fun ttmlParser_preservesNestedAndItunesMetadataTranslationsOnEnglishLine() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <head>
                <metadata>
                  <iTunesMetadata>
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L2">不要放开我的手</text>
                      </translation>
                    </translations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body><div>
                <p begin="00:05.000" end="00:08.000" itunes:key="L1">
                  <span begin="00:05.000" end="00:08.000">
                    <span>Take me away</span>
                    <span ttm:role="x-translation">带我离开</span>
                  </span>
                </p>
                <p begin="00:09.000" end="00:12.000" itunes:key="L2">
                  <span begin="00:09.000" end="00:10.000">Don't</span>
                  <span begin="00:10.000" end="00:12.000">let go</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()

        val parsed = TtmlLyricParser.parse(ttml)
        val line1 = parsed.lines.first { it.plainText.contains("Take me away") }
        assertEquals("带我离开", line1.translation)

        val line2 = parsed.lines.first { it.plainText.contains("Don't") }
        assertEquals("不要放开我的手", line2.translation)
    }

    @Test
    fun lrcParser_globalRubyDictionarySupportsCrossLineOccurrenceIndexAndDefaultFallback() {
        val lrc = """
            [ruby:*:生物=いきもの;生物@1=せいぶつ;生物@3=せいぶつ]
            [ruby:*:地球@2=ほし]
            [00:01.00]未知の生物と地球
            [00:05.00]全ての生物は地球に生きる
            [00:09.00]生物と生物
        """.trimIndent()

        val parsed = LrcLyricParser.parse(lrc)
        assertEquals(3, parsed.lines.size)

        // Line 1: 生物 #1 -> @1 (せいぶつ); 地球 #1 -> no default & no @1 -> unannotated
        assertEquals(listOf("せいぶつ"), parsed.lines[0].rubies.map { it.rubyText })

        // Line 2: 生物 #2 -> default (いきもの); 地球 #2 -> @2 (ほし)
        assertEquals(listOf("いきもの", "ほし"), parsed.lines[1].rubies.map { it.rubyText })

        // Line 3: 生物 #3 -> @3 (せいぶつ); 生物 #4 -> default (いきもの)
        assertEquals(listOf("せいぶつ", "いきもの"), parsed.lines[2].rubies.map { it.rubyText })
    }
}
