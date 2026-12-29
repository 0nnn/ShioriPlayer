package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.RubySpan

data class PreparedBreakText(
    val displayText: String,
    val origToDisplay: IntArray
) {
    fun toDisplayIndex(origIndex: Int): Int {
        if (origToDisplay.isEmpty()) return 0
        return origToDisplay[origIndex.coerceIn(0, origToDisplay.lastIndex)]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedBreakText) return false
        return displayText == other.displayText && origToDisplay.contentEquals(other.origToDisplay)
    }

    override fun hashCode(): Int {
        return 31 * displayText.hashCode() + origToDisplay.contentHashCode()
    }
}

/**
 * Pure Kotlin CJK / Japanese lyric line-breaking helper.
 * Inserts invisible Word Joiner (`\u2060`) characters with exact original-to-display index mapping so:
 * - Ruby-annotated spans are never split across wrapped lines.
 * - Kanji compounds (熟語) and Katakana words stay intact.
 * - Basic Kinsoku rules keep small kana/closing punctuation off line starts and opening brackets off line ends.
 */
object JapaneseLineBreakHelper {

    const val WORD_JOINER: Char = '\u2060'

    private const val MAX_JOINED_KANJI_RUN = 6
    private const val MAX_JOINED_KATAKANA_RUN = 8

    private val LINE_START_FORBIDDEN = setOf(
        'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ', 'ゎ',
        'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ', 'ヮ', 'ヵ', 'ヶ',
        'ー', '々', 'ゝ', 'ゞ', 'ヽ', 'ヾ',
        '、', '。', '，', '．', '！', '？', '：', '；',
        '）', '」', '』', '】', '〉', '》', '〕', '］', '｝',
        ')', ']', '}', ',', '.', '!', '?', ':', ';',
        '…', '‥', '・', '～', '〜'
    )

    private val LINE_END_FORBIDDEN = setOf(
        '（', '「', '『', '【', '〈', '《', '〔', '［', '｛',
        '(', '[', '{'
    )

    fun containsJapaneseKana(text: String): Boolean {
        for (c in text) {
            if (isHiragana(c) || isKatakana(c)) return true
        }
        return false
    }

    fun isHiragana(c: Char): Boolean = c in '\u3040'..'\u309F'

    fun isKatakana(c: Char): Boolean =
        c in '\u30A0'..'\u30FF' || c in '\u31F0'..'\u31FF' || c in '\uFF66'..'\uFF9F'

    fun isKanji(c: Char): Boolean =
        c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF' || c == '々' || c == 'ヶ'

    fun prepareDisplayText(
        plainText: String,
        rubies: List<RubySpan>
    ): PreparedBreakText {
        val n = plainText.length
        if (n <= 1) {
            return PreparedBreakText(plainText, IntArray(n) { it })
        }

        val joinAfter = BooleanArray(n)
        val isJapanese = containsJapaneseKana(plainText)

        // 1. Keep multi-character ruby spans indivisible across line wraps
        for (span in rubies) {
            val start = span.startIndex.coerceIn(0, n - 1)
            val end = span.endIndex.coerceIn(start, n - 1)
            for (i in start until end) {
                if (!plainText[i].isWhitespace() && !plainText[i + 1].isWhitespace()) {
                    joinAfter[i] = true
                }
            }
        }

        // 2. Keep Japanese Kanji compounds and Katakana words intact
        if (isJapanese) {
            var kanjiRun = 0
            var katakanaRun = 0
            for (i in 0 until n - 1) {
                val cur = plainText[i]
                val next = plainText[i + 1]

                if (isKanji(cur)) {
                    kanjiRun++
                    if (isKanji(next) && kanjiRun < MAX_JOINED_KANJI_RUN) {
                        joinAfter[i] = true
                    }
                } else {
                    kanjiRun = 0
                }

                if (isKatakana(cur) && cur != '・') {
                    katakanaRun++
                    if (isKatakana(next) && next != '・' && katakanaRun < MAX_JOINED_KATAKANA_RUN) {
                        joinAfter[i] = true
                    }
                } else {
                    katakanaRun = 0
                }
            }
        }

        // 3. Kinsoku rules
        for (i in 0 until n - 1) {
            val cur = plainText[i]
            val next = plainText[i + 1]
            if (cur.isWhitespace() || next.isWhitespace()) continue
            if (next in LINE_START_FORBIDDEN || cur in LINE_END_FORBIDDEN) {
                joinAfter[i] = true
            }
        }

        val sb = StringBuilder(n + 16)
        val map = IntArray(n)
        for (i in 0 until n) {
            map[i] = sb.length
            sb.append(plainText[i])
            if (joinAfter[i]) {
                sb.append(WORD_JOINER)
            }
        }
        return PreparedBreakText(sb.toString(), map)
    }
}
