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
    fun previewFollowsThemeAndKeepsTheTranslatedName() {
        for (dark in listOf(false, true)) {
            val raw = previewLyrics(dark, clean = false, filterCredits = false)
            val clean = previewLyrics(dark, clean = true, filterCredits = true)
            assertEquals(3, raw.lines.size)
            assertEquals("作曲：Shiori", raw.lines.first().plainText)
            assertTrue(raw.lines[1].plainText.contains(if (dark) "(かぜ)" else "(ひかり)"))
            assertEquals(2, clean.lines.size)
            assertEquals(if (dark) "夜の風がページをめくる" else "朝の光をページに挟む",
                clean.lines.first().plainText)
            assertEquals(if (dark) "夜风翻过书页" else "把晨光夹进书页里", clean.lines.first().translation)
            assertEquals("栞はここに", clean.lines.last().plainText)
            assertEquals("栞(Shiori)就在这里", clean.lines.last().translation)
            assertTrue(clean.lines.all { it.hasRuby && it.hasTranslation })
        }
    }

    @Test
    fun previewSelectionSurvivesThemeAndCreditChanges() {
        val full = previewLyrics(isDark = false, clean = true, filterCredits = false)
        val filtered = previewLyrics(isDark = true, clean = true, filterCredits = true)
        assertEquals(1, previewLineIndex(full))
        assertEquals(0, previewLineIndex(filtered))
        val last = full.lines.last().startMs
        assertEquals(1, previewLineIndex(filtered, last))
        assertEquals(2, previewLineIndex(full, filtered.lines.last().startMs))
        val fallback = filtered.lines[previewLineIndex(filtered, full.lines.first().startMs)]
        assertEquals(full.lines[1].startMs, fallback.startMs)
        assertEquals(1, previewLineIndex(full, fallback.startMs))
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
