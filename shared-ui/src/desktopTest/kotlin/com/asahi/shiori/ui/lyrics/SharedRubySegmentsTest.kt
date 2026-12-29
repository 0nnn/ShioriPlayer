package com.asahi.shiori.ui.lyrics

import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.ui.screens.formatSharedDurationMs
import org.junit.Assert.assertEquals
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
    fun formatSharedDurationMsFormatsMinutesAndSeconds() {
        assertEquals("0:00", formatSharedDurationMs(0L))
        assertEquals("4:05", formatSharedDurationMs(245_000L))
    }
}
