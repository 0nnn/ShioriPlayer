package com.asahi.shiori.lyrics.model

import androidx.compose.runtime.Immutable

/**
 * Character range `[startIndex, endIndex]` (inclusive) into [LyricLine.plainText]
 * annotated with [rubyText] furigana.
 */
@Immutable
data class RubySpan(
    val startIndex: Int,
    val endIndex: Int,
    val rubyText: String
) {
    init {
        require(startIndex >= 0 && endIndex >= startIndex) {
            "Invalid RubySpan range [$startIndex, $endIndex]"
        }
    }

    val length: Int get() = endIndex - startIndex + 1
}

/**
 * Single timed syllable/word slice inside a [LyricLine].
 * `[startCharIndex, endCharIndex)` indexes into [LyricLine.plainText].
 */
@Immutable
data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val startCharIndex: Int,
    val endCharIndex: Int
)

enum class LyricAlignment {
    LEFT,
    RIGHT
}

@Immutable
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val plainText: String,
    val words: List<LyricWord> = emptyList(),
    val rubies: List<RubySpan> = emptyList(),
    val translation: String? = null,
    val alignment: LyricAlignment = LyricAlignment.LEFT,
    val isInterlude: Boolean = false,
    val isWordTimed: Boolean = false
) {
    val hasRuby: Boolean get() = rubies.isNotEmpty()
    val hasTranslation: Boolean get() = !translation.isNullOrBlank()
}

@Immutable
data class ParsedLyrics(
    val lines: List<LyricLine>,
    val hasTranslation: Boolean,
    val hasRuby: Boolean,
    val isWordTimed: Boolean
) {
    val isEmpty: Boolean get() = lines.isEmpty()

    companion object {
        val EMPTY = ParsedLyrics(
            lines = emptyList(),
            hasTranslation = false,
            hasRuby = false,
            isWordTimed = false
        )

        fun fromLines(lines: List<LyricLine>): ParsedLyrics {
            if (lines.isEmpty()) return EMPTY
            return ParsedLyrics(
                lines = lines,
                hasTranslation = lines.any { it.hasTranslation },
                hasRuby = lines.any { it.hasRuby },
                isWordTimed = lines.any { it.isWordTimed }
            )
        }
    }
}
