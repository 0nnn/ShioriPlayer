package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan

/**
 * Removes redundant parenthetical readings such as `運命(さだめ)` or `本気（マジ）`
 * when the immediately preceding text already carries matching [RubySpan] annotations,
 * while remapping remaining [RubySpan] and [LyricWord] character indices.
 */
object RedundantRubyCleaner {

    fun clean(lyrics: ParsedLyrics): ParsedLyrics {
        if (lyrics.isEmpty || !lyrics.hasRuby) return lyrics
        var changed = false
        val cleanedLines = ArrayList<LyricLine>(lyrics.lines.size)
        for (line in lyrics.lines) {
            val cleaned = cleanLine(line)
            if (cleaned !== line) changed = true
            cleanedLines.add(cleaned)
        }
        return if (changed) ParsedLyrics.fromLines(cleanedLines) else lyrics
    }

    fun cleanLine(line: LyricLine): LyricLine {
        if (line.isInterlude || line.rubies.isEmpty() || line.plainText.isEmpty()) return line
        val text = line.plainText
        if ('(' !in text && '（' !in text) return line

        val spanByEnd = HashMap<Int, RubySpan>(line.rubies.size * 2)
        for (span in line.rubies) {
            spanByEnd[span.endIndex] = span
        }

        val removals = ArrayList<IntRange>()
        var i = 0
        while (i < text.length) {
            val open = text[i]
            val close = when (open) {
                '(' -> ')'
                '（' -> '）'
                else -> {
                    i++
                    continue
                }
            }
            val closeIdx = findMatchingClose(text, i, open, close)
            if (closeIdx < 0) {
                i++
                continue
            }

            val target = normalizeReading(text.substring(i + 1, closeIdx))
            if (target.isNotEmpty()) {
                var anchorEnd = i - 1
                while (anchorEnd >= 0 && isIgnorableSpace(text[anchorEnd])) {
                    anchorEnd--
                }
                val removeStart = anchorEnd + 1
                val removeEnd = closeIdx + 1
                val overlapsRuby = line.rubies.any { it.startIndex < removeEnd && it.endIndex >= removeStart }
                if (!overlapsRuby && anchorEnd >= 0 && matchesPrecedingReading(text, anchorEnd, target, spanByEnd, line.rubies)) {
                    removals.add(removeStart until removeEnd)
                    i = removeEnd
                    continue
                }
            }
            i = closeIdx + 1
        }

        if (removals.isEmpty()) return line
        return applyRemovals(line, removals)
    }

    private fun findMatchingClose(text: String, openIdx: Int, open: Char, close: Char): Int {
        for (j in openIdx + 1 until text.length) {
            val ch = text[j]
            if (ch == close) return j
            if (ch == open || ch == '(' || ch == '（' || ch == ')' || ch == '）') return -1
        }
        return -1
    }

    private fun matchesPrecedingReading(
        text: String,
        anchorEnd: Int,
        target: String,
        spanByEnd: Map<Int, RubySpan>,
        allSpans: List<RubySpan>
    ): Boolean {
        val parts = ArrayList<String>()
        var accLen = 0
        var hasRuby = false
        var pos = anchorEnd

        while (pos >= 0) {
            val span = spanByEnd[pos]
            if (span != null) {
                val norm = normalizeReading(span.rubyText)
                if (norm.isEmpty()) break
                parts.add(norm)
                accLen += norm.length
                hasRuby = true
                pos = span.startIndex - 1
            } else {
                if (allSpans.any { pos in it.startIndex..it.endIndex }) break
                val ch = text[pos]
                if (!isKana(ch)) break
                val norm = normalizeChar(ch).toString()
                parts.add(norm)
                accLen += 1
                pos--
            }

            if (hasRuby && accLen == target.length) {
                val combined = buildString(accLen) {
                    for (idx in parts.lastIndex downTo 0) {
                        append(parts[idx])
                    }
                }
                if (combined == target) return true
            }
            if (accLen > target.length) break
        }
        return false
    }

    private fun applyRemovals(line: LyricLine, removals: List<IntRange>): LyricLine {
        val oldText = line.plainText
        val removed = BooleanArray(oldText.length)
        for (range in removals) {
            for (idx in range) {
                removed[idx] = true
            }
        }

        val indexMap = IntArray(oldText.length + 1)
        val sb = StringBuilder(oldText.length)
        var newIdx = 0
        for (oldIdx in oldText.indices) {
            indexMap[oldIdx] = newIdx
            if (!removed[oldIdx]) {
                sb.append(oldText[oldIdx])
                newIdx++
            }
        }
        indexMap[oldText.length] = newIdx
        val newText = sb.toString()

        val newRubies = line.rubies.map { span ->
            val ns = indexMap[span.startIndex]
            val ne = indexMap[span.endIndex + 1] - 1
            span.copy(startIndex = ns, endIndex = ne)
        }

        val newWords = if (line.words.isEmpty()) {
            emptyList()
        } else {
            val out = ArrayList<LyricWord>(line.words.size)
            for (w in line.words) {
                val ns = indexMap[w.startCharIndex.coerceIn(0, oldText.length)]
                val ne = indexMap[w.endCharIndex.coerceIn(0, oldText.length)]
                if (ne > ns) {
                    out.add(
                        w.copy(
                            text = newText.substring(ns, ne),
                            startCharIndex = ns,
                            endCharIndex = ne
                        )
                    )
                }
            }
            out
        }

        return line.copy(
            plainText = newText,
            rubies = newRubies,
            words = newWords
        )
    }

    private fun isIgnorableSpace(ch: Char): Boolean = ch == ' ' || ch == '\u3000' || ch == '\t'

    private fun isKana(ch: Char): Boolean {
        return ch in '\u3041'..'\u3096' ||
            ch in '\u30A1'..'\u30F6' ||
            ch == '\u30FC'
    }

    private fun normalizeChar(ch: Char): Char {
        return when {
            ch in '\u30A1'..'\u30F6' -> (ch.code - 0x60).toChar()
            ch in 'A'..'Z' -> (ch.code + 0x20).toChar()
            else -> ch
        }
    }

    private fun normalizeReading(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (isIgnorableSpace(ch)) continue
            sb.append(normalizeChar(ch))
        }
        return sb.toString()
    }
}
