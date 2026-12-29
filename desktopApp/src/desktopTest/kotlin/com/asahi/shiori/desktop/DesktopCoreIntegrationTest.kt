package com.asahi.shiori.desktop

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.lyrics.parser.LyricParser
import com.asahi.shiori.lyrics.parser.TtmlLyricParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopCoreIntegrationTest {

    @Test
    fun sharedCoreParsesRubyLrcAndTtmlOnDesktopJvm() {
        val lrc = """
            [00:01.00]{白鳥|はくちょう}たちはそう
            [00:01.00]就像天鹅一样
        """.trimIndent()
        val parsedLrc = LyricParser.parse(lrc)
        assertTrue(parsedLrc.hasRuby)
        assertTrue(parsedLrc.hasTranslation)
        assertTrue(VerticalLyricHelper.isCjkVerticalEligible(parsedLrc))

        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="00:00:01.000" end="00:00:04.000">夜に駆ける</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        assertTrue(TtmlLyricParser.isTtml(ttml))
        val parsedTtml = LyricParser.parse(ttml)
        assertEquals(1, parsedTtml.lines.count { !it.isInterlude })
        assertTrue(AppSettings().lyricFuriganaEnabled)
    }
}
