package com.asahi.shiori.ui.settings

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.ui.lyrics.lyricStyle
import com.asahi.shiori.ui.lyrics.toFontWeight
import org.junit.Assert.*
import org.junit.Test

class LyricSettingsTest {
    @Test
    fun sizeAndWeightCoverAndroidRange() {
        assertEquals(18f, lyricSizeStep(17f), 0f)
        assertEquals(30.5f, lyricSizeStep(30.4f), 0f)
        assertEquals(44f, lyricSizeStep(47f), 0f)
        assertEquals((100..900 step 100).toList(), LyricWeight.entries.map {
            AppSettings(lyricWeight = it).lyricStyle().weight.toFontWeight().weight
        })
    }

    @Test
    fun previewUsesSourceAndProcessingOptions() {
        val raw = previewLyrics(embeddedFirst = true, clean = false, filterCredits = false)
        val clean = previewLyrics(embeddedFirst = true, clean = true, filterCredits = true)
        val external = previewLyrics(embeddedFirst = false, clean = true, filterCredits = true)
        assertEquals(3, raw.lines.size)
        assertEquals(2, clean.lines.size)
        assertTrue(raw.lines.first().plainText.contains("(ひかり)"))
        assertFalse(clean.lines.first().plainText.contains("(ひかり)"))
        assertTrue(clean.hasTranslation && clean.hasRuby)
        assertNotEquals(clean.lines.first().plainText, external.lines.first().plainText)
    }

    @Test
    fun orientationTransitionOnlySuppressesBlur() {
        val settings = AppSettings(lyricBlurEffect = true, lyricLineBalance = true,
            nowPlayingTranslation = false, lyricFuriganaEnabled = false)
        val style = settings.lyricStyle()
        assertTrue(style.blurEnabled && style.lineBalance)
        assertFalse(style.showFurigana || style.showTranslation)
        assertEquals(style.copy(blurEnabled = false), settings.lyricStyle(allowBlur = false))
    }
}
