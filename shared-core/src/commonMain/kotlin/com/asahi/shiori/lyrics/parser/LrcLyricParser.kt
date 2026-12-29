package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.LyricAlignment
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import kotlin.math.abs

/**
 * Pure stateless LRC / Enhanced-LRC parser producing strongly-typed [ParsedLyrics].
 * - Zero global mutable side effects.
 * - Pre-compiled Regex constants.
 * - Supports zero-impact `[ruby:...]` / `[furi:...]` / `[#ruby:...]` / `[ruby:*:...]` tags.
 * - Preserves duet alignments, translations, word-level timing (including pause gaps),
 *   and intro waiting-dot interludes.
 */
object LrcLyricParser {

    private const val INTRO_INTERLUDE_THRESHOLD_MS = 3500L
    private const val BLANK_LINE_IGNORE_GAP_MS = 4200L
    private const val RUBY_TIMESTAMP_TOLERANCE_MS = 15L
    private const val TRANSLATION_TIMESTAMP_TOLERANCE_MS = 15L
    private const val DEFAULT_TAIL_WORD_MS = 400L

    private val DUPLICATE_BRACKET_REGEX = Regex("([\\[\\]]){2,}")
    private val ANGLE_TIMESTAMP_REGEX = Regex("<(\\d{1,3}:\\d{1,2}(?:\\.\\d{1,3})?)>")
    private val DUPLICATE_TIMESTAMP_REGEX = Regex("(\\[\\d{1,3}:\\d{1,2}(?:\\.\\d{1,3})?])\\1+")
    private val INLINE_WS_REGEX = Regex("(?!\\n)\\s+")
    private val SINGER_PREFIX_REGEX = Regex(".+\\s*:\\s*")

    private data class RawLrcLine(
        val startMs: Long,
        val segments: List<TimedTextSegment>,
        val translation: String? = null
    )

    fun parse(lrcText: String): ParsedLyrics {
        if (lrcText.isBlank()) return ParsedLyrics.EMPTY

        val sourceLines = lrcText.lines()
        val groupedLines = ArrayList<RawLrcLine>()
        val lineRubyTags = ArrayList<RawRubyTagLine>()
        val globalRubyPayloads = ArrayList<String>()

        sourceLines.forEachIndexed { index, rawLine ->
            val rubyTag = FuriganaParser.parseLrcRubyTagLine(rawLine)
            if (rubyTag != null) {
                if (rubyTag.timestampMs == null) {
                    globalRubyPayloads.add(rubyTag.payload)
                } else {
                    lineRubyTags.add(rubyTag)
                }
                return@forEachIndexed
            }

            val parsedSegments = parseRawLineSegments(sourceLines, index, rawLine) ?: return@forEachIndexed
            if (parsedSegments.isEmpty()) return@forEachIndexed

            val lineStartMs = parsedSegments.first().timeMs
            val candidateText = parsedSegments.joinToString("") { it.text }.trim()
            var existingIdx = groupedLines.indexOfFirst { it.startMs == lineStartMs }
            if (existingIdx < 0 && candidateText.isNotEmpty()) {
                existingIdx = groupedLines.indexOfFirst {
                    it.translation == null && abs(it.startMs - lineStartMs) <= TRANSLATION_TIMESTAMP_TOLERANCE_MS
                }
            }
            if (existingIdx >= 0) {
                val existing = groupedLines[existingIdx]
                if (candidateText.isNotEmpty()) {
                    val existingPlain = FuriganaParser.stripFurigana(
                        existing.segments.joinToString("") { it.text }
                    ).trim()
                    val shouldReplaceEcho = existing.translation != null &&
                        existing.translation.equals(existingPlain, ignoreCase = true) &&
                        !candidateText.equals(existingPlain, ignoreCase = true)
                    if (existing.translation == null || shouldReplaceEcho) {
                        groupedLines[existingIdx] = existing.copy(translation = candidateText)
                    }
                }
            } else {
                groupedLines.add(RawLrcLine(startMs = lineStartMs, segments = parsedSegments))
            }
        }

        if (groupedLines.isEmpty()) return ParsedLyrics.EMPTY
        val orderedLines = groupedLines.sortedBy { it.startMs }

        // Build typed LyricLines with duet alignment, ruby annotations, and word timings
        val builtLines = ArrayList<LyricLine>(orderedLines.size)
        val globalRubyResolver = FuriganaParser.createGlobalRubyResolver(globalRubyPayloads)
        var currentAlignment = LyricAlignment.LEFT
        var lastSinger: String? = null
        var sawFirstSinger = false

        for (idx in orderedLines.indices) {
            val raw = orderedLines[idx]
            val nextStartMs = orderedLines.getOrNull(idx + 1)?.startMs
            var mainSegments = raw.segments

            // Detect duet singer prefix / colon markers before ruby mapping
            val strippedPreview = FuriganaParser.stripFurigana(
                mainSegments.joinToString("") { it.text }
            ).trim()

            if (strippedPreview.endsWith(":") || strippedPreview.endsWith("：")) {
                currentAlignment = currentAlignment.toggle()
            } else if (mainSegments.size > 1 && SINGER_PREFIX_REGEX.matches(mainSegments[1].text)) {
                val currentSinger = mainSegments[1].text
                if (lastSinger == null || lastSinger != currentSinger) {
                    if (sawFirstSinger) {
                        currentAlignment = currentAlignment.toggle()
                    } else {
                        sawFirstSinger = true
                    }
                }
                lastSinger = currentSinger
                mainSegments = mainSegments.filterIndexed { segIdx, _ -> segIdx != 1 }
            }

            // Parse inline furigana across segments
            val parsedInline = FuriganaParser.parseTimedSegments(mainSegments)
            val cleanSegments = parsedInline.cleanSegments
            var plainText = parsedInline.plainText
            val rubies = ArrayList<RubySpan>(parsedInline.rubies)
            val hadInlineRubies = rubies.isNotEmpty()
            var useDirectReplacement = false

            // Apply zero-impact `[ruby:...]` tags only when line has no inline furigana
            if (plainText.isNotBlank() && !hadInlineRubies && lineRubyTags.isNotEmpty()) {
                for (tag in lineRubyTags) {
                    val tagMs = tag.timestampMs ?: continue
                    if (abs(tagMs - raw.startMs) <= RUBY_TIMESTAMP_TOLERANCE_MS) {
                        if (FuriganaParser.containsFurigana(tag.payload)) {
                            val visibleSegCount = cleanSegments.count { it.text.isNotEmpty() }
                            if (visibleSegCount <= 1) {
                                val direct = FuriganaParser.parse(tag.payload)
                                plainText = direct.plainText
                                rubies.clear()
                                rubies.addAll(direct.rubies)
                                useDirectReplacement = true
                                break
                            } else {
                                val resolved = FuriganaParser.resolveRubyTagPayload(plainText, tag.payload, rubies)
                                if (resolved.isNotEmpty()) {
                                    rubies.addAll(resolved)
                                } else {
                                    val direct = FuriganaParser.parse(tag.payload)
                                    plainText = direct.plainText
                                    rubies.clear()
                                    rubies.addAll(direct.rubies)
                                    useDirectReplacement = true
                                    break
                                }
                            }
                        } else {
                            rubies.addAll(FuriganaParser.resolveRubyTagPayload(plainText, tag.payload, rubies))
                        }
                    }
                }
            }

            if (plainText.isNotBlank() && globalRubyResolver != null) {
                rubies.addAll(
                    globalRubyResolver.resolveForLine(
                        plainText = plainText,
                        occupied = rubies,
                        applyAnnotations = !hadInlineRubies && !useDirectReplacement
                    )
                )
            }

            val isBlankLine = plainText.isBlank()
            val translation = raw.translation?.let { FuriganaParser.stripFurigana(it).trim() }
                ?.takeIf { it.isNotEmpty() }

            val words = if (useDirectReplacement || isBlankLine) {
                emptyList()
            } else {
                buildWords(raw.startMs, cleanSegments, nextStartMs)
            }
            val isWordTimed = !useDirectReplacement && isWordTimedSegments(cleanSegments)
            val lineEndMs = when {
                words.isNotEmpty() -> maxOf(words.last().endMs, nextStartMs ?: words.last().endMs, raw.startMs)
                nextStartMs != null && nextStartMs >= raw.startMs -> nextStartMs
                else -> raw.startMs + 5000L
            }

            builtLines.add(
                LyricLine(
                    startMs = raw.startMs,
                    endMs = lineEndMs,
                    plainText = plainText,
                    words = words,
                    rubies = rubies.sortedBy { it.startIndex },
                    translation = translation,
                    alignment = currentAlignment,
                    isInterlude = isBlankLine,
                    isWordTimed = isWordTimed
                )
            )
        }

        return ParsedLyrics.fromLines(withIntroInterludeIfNeeded(builtLines))
    }

    internal fun withIntroInterludeIfNeeded(lines: List<LyricLine>): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val first = lines.first()
        if (!first.isInterlude && first.plainText.isNotBlank() && first.startMs >= INTRO_INTERLUDE_THRESHOLD_MS) {
            val interlude = LyricLine(
                startMs = 0L,
                endMs = first.startMs,
                plainText = "",
                isInterlude = true,
                alignment = LyricAlignment.LEFT
            )
            return listOf(interlude) + lines
        }
        return lines
    }

    private fun findNextTimestampBracket(text: String): Triple<Int, Int, Long>? {
        var searchFrom = 0
        while (searchFrom < text.length) {
            val openIdx = text.indexOf('[', searchFrom)
            if (openIdx == -1) return null
            val closeIdx = text.indexOf(']', openIdx + 1)
            if (closeIdx == -1) return null
            val ms = parseLrcTimestampMs(text.substring(openIdx + 1, closeIdx))
            if (ms != null) {
                return Triple(openIdx, closeIdx, ms)
            }
            searchFrom = openIdx + 1
        }
        return null
    }

    private fun parseRawLineSegments(
        allLines: List<String>,
        lineIndex: Int,
        rawLine: String
    ): List<TimedTextSegment>? {
        var remaining = rawLine
            .replace(DUPLICATE_BRACKET_REGEX, "$1")
            .replace(ANGLE_TIMESTAMP_REGEX, "[$1]")
            .replace(DUPLICATE_TIMESTAMP_REGEX, "$1")

        val segments = ArrayList<TimedTextSegment>()
        var hasVisibleContent = false

        while (remaining.isNotEmpty()) {
            val found = findNextTimestampBracket(remaining) ?: break
            val (openIdx, closeIdx, timeMs) = found

            val textBefore = remaining.substring(0, openIdx)
            val textAfter = remaining.substring(closeIdx + 1)

            // Skip short blank separator lines
            if (textBefore.isBlank() && textAfter.isBlank()) {
                val nextMs = findNextLineTimestampMs(allLines, lineIndex + 1)
                if (nextMs == null || nextMs - timeMs <= BLANK_LINE_IGNORE_GAP_MS) {
                    break
                }
            }

            val hasMoreTimestamps = findNextTimestampBracket(textAfter) != null

            if (textBefore.isEmpty()) {
                segments.add(TimedTextSegment(timeMs, ""))
            } else if (textBefore.trim() != "//") {
                val normalized = normalizeSegmentText(textBefore, stripLeading = !hasVisibleContent)
                if (normalized.isNotEmpty()) {
                    hasVisibleContent = true
                    segments.add(TimedTextSegment(timeMs, normalized))
                } else if (!hasVisibleContent) {
                    segments.add(TimedTextSegment(timeMs, ""))
                }
            }

            remaining = textAfter
            if (!hasMoreTimestamps) {
                val cleanedTail = normalizeSegmentText(
                    remaining.replace("//", ""),
                    stripLeading = !hasVisibleContent
                )
                if (textBefore.isEmpty()) {
                    if (cleanedTail.isNotEmpty()) hasVisibleContent = true
                    segments.add(TimedTextSegment(timeMs, cleanedTail))
                } else if (cleanedTail.isNotEmpty()) {
                    hasVisibleContent = true
                    segments.add(TimedTextSegment(timeMs + DEFAULT_TAIL_WORD_MS, cleanedTail))
                }
                remaining = ""
            }
        }
        return segments.takeIf { it.isNotEmpty() }
    }

    private fun normalizeSegmentText(raw: String, stripLeading: Boolean): String {
        val collapsed = raw.replace(INLINE_WS_REGEX, " ")
        return if (stripLeading) {
            collapsed.trimStart(' ', '\t', '\u3000', '\u00A0', '\uFEFF')
        } else {
            collapsed
        }
    }

    private fun isWordTimedSegments(segments: List<TimedTextSegment>): Boolean {
        val firstTime = segments.firstOrNull()?.timeMs ?: return false
        return segments.any { it.timeMs != firstTime }
    }

    private fun buildWords(
        lineStartMs: Long,
        cleanSegments: List<TimedTextSegment>,
        nextLineStartMs: Long?
    ): List<LyricWord> {
        if (cleanSegments.isEmpty()) return emptyList()
        val words = ArrayList<LyricWord>(cleanSegments.size)
        var prevEndMs = lineStartMs
        var charOffset = 0
        val isWordTimed = isWordTimedSegments(cleanSegments)

        for (seg in cleanSegments) {
            val segEndMs = seg.timeMs.coerceAtLeast(prevEndMs)
            val text = seg.text
            if (text.isNotEmpty()) {
                val effectiveEnd = if (!isWordTimed && nextLineStartMs != null && nextLineStartMs > prevEndMs) {
                    nextLineStartMs
                } else {
                    segEndMs
                }
                words.add(
                    LyricWord(
                        text = text,
                        startMs = prevEndMs,
                        endMs = effectiveEnd,
                        startCharIndex = charOffset,
                        endCharIndex = charOffset + text.length
                    )
                )
                charOffset += text.length
            }
            // Advance prevEndMs even for empty pause anchor segments so ruby after pauses never stays gray!
            prevEndMs = segEndMs
        }
        return words
    }

    private fun findNextLineTimestampMs(allLines: List<String>, startIndex: Int): Long? {
        if (startIndex >= allLines.size) return null
        val nextLine = allLines[startIndex]
        val openIdx = nextLine.indexOf('[')
        val closeIdx = nextLine.indexOf(']')
        if (openIdx == -1 || closeIdx <= openIdx) return null
        return parseLrcTimestampMs(nextLine.substring(openIdx + 1, closeIdx))
    }

    internal fun parseLrcTimestampMs(raw: String): Long? {
        val parts = raw.trim().split(':')
        if (parts.size != 2) return null
        val minutes = parts[0].toIntOrNull() ?: return null
        val seconds = parts[1].toDoubleOrNull() ?: return null
        return ((minutes * 60.0 + seconds) * 1000.0).toLong().coerceAtLeast(0L)
    }

    private fun LyricAlignment.toggle(): LyricAlignment {
        return if (this == LyricAlignment.LEFT) LyricAlignment.RIGHT else LyricAlignment.LEFT
    }
}
