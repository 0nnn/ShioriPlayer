package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.ParsedLyrics

/**
 * Single entry point for parsing lyric payloads (TTML2/AMLL or LRC/Enhanced-LRC).
 */
object LyricParser {
    fun parse(rawContent: String, filterCredits: Boolean = false): ParsedLyrics {
        if (rawContent.isBlank()) return ParsedLyrics.EMPTY
        val parsed = if (TtmlLyricParser.isTtml(rawContent)) {
            val ttml = TtmlLyricParser.parse(rawContent)
            if (!ttml.isEmpty) ttml else LrcLyricParser.parse(rawContent)
        } else {
            LrcLyricParser.parse(rawContent)
        }
        return if (filterCredits) LyricCreditFilter.filter(parsed) else parsed
    }
}
