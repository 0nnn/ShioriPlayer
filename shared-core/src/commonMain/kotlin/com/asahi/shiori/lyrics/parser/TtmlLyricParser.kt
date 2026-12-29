package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.ParsedLyrics

/**
 * Multiplatform entry point for parsing TTML2 / AMLL lyric documents.
 * Implemented per platform (DOM parser on JVM/Android).
 */
expect object TtmlLyricParser {
    fun isTtml(content: String): Boolean
    fun parse(xmlContent: String): ParsedLyrics
}
