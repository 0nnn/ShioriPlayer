package com.asahi.shiori.lyrics.model

import androidx.compose.runtime.Immutable

/**
 * Single vertical layout unit inside a CJK tategaki lyric line.
 * All char indices refer directly to `[startCharIndex, endCharIndex)` in `LyricLine.plainText`.
 */
@Immutable
sealed interface VerticalUnit {
    val startCharIndex: Int
    val endCharIndex: Int

    @Immutable
    data class UprightChar(
        val ch: Char,
        val charIndex: Int,
        val opticalOffsetXRatio: Float = 0f,
        val opticalOffsetYRatio: Float = 0f
    ) : VerticalUnit {
        override val startCharIndex: Int get() = charIndex
        override val endCharIndex: Int get() = charIndex + 1
    }

    @Immutable
    data class RotatedChar(
        val ch: Char,
        val charIndex: Int
    ) : VerticalUnit {
        override val startCharIndex: Int get() = charIndex
        override val endCharIndex: Int get() = charIndex + 1
    }

    @Immutable
    data class LatinRun(
        val text: String,
        override val startCharIndex: Int,
        override val endCharIndex: Int,
        val isTateChuYoko: Boolean
    ) : VerticalUnit

    @Immutable
    data class SpaceUnit(
        val charIndex: Int
    ) : VerticalUnit {
        override val startCharIndex: Int get() = charIndex
        override val endCharIndex: Int get() = charIndex + 1
    }
}

object VerticalLyricHelper {

    private val ROTATED_CHARS: Set<Char> = hashSetOf(
        'ー', '−', '—', '–', '―', '〜', '～', '…', '‥',
        '「', '」', '『', '』', '（', '）', '(', ')',
        '【', '】', '《', '》', '〈', '〉', '[', ']',
        '〔', '〕', '｛', '｝', '{', '}',
        ':', '：', ';', '；', '=', '-', '~', '‐', '‑', '–'
    )

    private val CORNER_PUNCTUATION: Set<Char> = hashSetOf('、', '。', '，', '．')

    private val SMALL_KANA: Set<Char> = hashSetOf(
        'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ', 'ゎ',
        'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ', 'ヮ', 'ヵ', 'ヶ'
    )

    private const val CJK_RATIO_THRESHOLD = 0.30f

    fun isCjkVerticalEligible(lyrics: ParsedLyrics): Boolean {
        if (lyrics.isEmpty) return false
        if (lyrics.hasRuby) return true

        var cjkCount = 0
        var totalLetters = 0
        for (line in lyrics.lines) {
            if (line.isInterlude) continue
            val text = line.plainText
            for (i in text.indices) {
                val ch = text[i]
                if (ch.isWhitespace() || isPunctuationOrSymbol(ch)) continue
                if (isCjkChar(ch)) {
                    cjkCount++
                    totalLetters++
                } else if (ch.isLetterOrDigit()) {
                    totalLetters++
                }
            }
        }
        if (totalLetters == 0 || cjkCount < 2) return false
        return (cjkCount.toFloat() / totalLetters.toFloat()) >= CJK_RATIO_THRESHOLD
    }

    fun isPureLatinText(text: String): Boolean {
        var latinCount = 0
        for (i in text.indices) {
            val ch = text[i]
            if (ch.isWhitespace() || isPunctuationOrSymbol(ch)) continue
            if (isCjkChar(ch)) return false
            if (ch.isLetter()) latinCount++
        }
        return latinCount > 0
    }

    fun isCjkChar(ch: Char): Boolean {
        return ch in '\u4E00'..'\u9FFF' ||
            ch in '\u3400'..'\u4DBF' ||
            ch in '\uF900'..'\uFAFF' ||
            ch in '\u3040'..'\u309F' ||
            ch in '\u30A0'..'\u30FF' ||
            ch in '\u31F0'..'\u31FF' ||
            ch in '\uAC00'..'\uD7AF' ||
            ch in '\u1100'..'\u11FF' ||
            ch in '\u3130'..'\u318F' ||
            ch == '々' || ch == '〆' || ch == '〇' || ch == 'ー'
    }

    private fun isLatinRunChar(ch: Char): Boolean {
        return ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '\'' || ch == '’'
    }

    private fun isPunctuationOrSymbol(ch: Char): Boolean {
        if (ch == '々' || ch == '〆' || ch == '〇' || ch == 'ー') return false
        val type = Character.getType(ch)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
            type == Character.DASH_PUNCTUATION.toInt() ||
            type == Character.START_PUNCTUATION.toInt() ||
            type == Character.END_PUNCTUATION.toInt() ||
            type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.OTHER_PUNCTUATION.toInt() ||
            type == Character.MATH_SYMBOL.toInt() ||
            type == Character.CURRENCY_SYMBOL.toInt() ||
            type == Character.MODIFIER_SYMBOL.toInt() ||
            type == Character.OTHER_SYMBOL.toInt()
    }

    fun tokenizeForVertical(
        plainText: String,
        @Suppress("UNUSED_PARAMETER") rubies: List<RubySpan> = emptyList()
    ): List<VerticalUnit> {
        if (plainText.isEmpty()) return emptyList()
        val result = ArrayList<VerticalUnit>(plainText.length)
        var i = 0
        val n = plainText.length
        while (i < n) {
            val ch = plainText[i]
            when {
                ch.isWhitespace() -> {
                    result.add(VerticalUnit.SpaceUnit(i))
                    i++
                }
                isLatinRunChar(ch) -> {
                    val start = i
                    while (i < n && isLatinRunChar(plainText[i])) {
                        i++
                    }
                    val run = plainText.substring(start, i)
                    val isTcy = run.length in 1..2 && run.all { it in '0'..'9' }
                    result.add(
                        VerticalUnit.LatinRun(
                            text = run,
                            startCharIndex = start,
                            endCharIndex = i,
                            isTateChuYoko = isTcy
                        )
                    )
                }
                ch in ROTATED_CHARS -> {
                    result.add(VerticalUnit.RotatedChar(ch, i))
                    i++
                }
                ch in CORNER_PUNCTUATION -> {
                    result.add(
                        VerticalUnit.UprightChar(
                            ch = ch,
                            charIndex = i,
                            opticalOffsetXRatio = 0.26f,
                            opticalOffsetYRatio = -0.26f
                        )
                    )
                    i++
                }
                ch in SMALL_KANA -> {
                    result.add(
                        VerticalUnit.UprightChar(
                            ch = ch,
                            charIndex = i,
                            opticalOffsetXRatio = 0.08f,
                            opticalOffsetYRatio = -0.04f
                        )
                    )
                    i++
                }
                else -> {
                    result.add(VerticalUnit.UprightChar(ch, i))
                    i++
                }
            }
        }
        return result
    }

    /**
     * Checks whether splitting immediately before [unitIndex] would cut through a [RubySpan].
     */
    fun isInsideRubySpan(
        units: List<VerticalUnit>,
        unitIndex: Int,
        rubies: List<RubySpan>
    ): Boolean {
        if (unitIndex <= 0 || unitIndex >= units.size || rubies.isEmpty()) return false
        val prevEnd = units[unitIndex - 1].endCharIndex - 1
        val nextStart = units[unitIndex].startCharIndex
        return rubies.any { span -> prevEnd >= span.startIndex && nextStart <= span.endIndex }
    }
}
