package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.lyrics.ruby.CjkVariantFolder

data class RawRubyTagLine(
    val timestampMs: Long?, // null means song-wide `*`
    val payload: String
)

data class ParsedRubyText(
    val plainText: String,
    val rubies: List<RubySpan>
)

data class TimedTextSegment(
    val timeMs: Long,
    val text: String
)

data class ParsedTimedRubyText(
    val cleanSegments: List<TimedTextSegment>,
    val plainText: String,
    val rubies: List<RubySpan>
)

/**
 * Pure JVM furigana/ruby parser supporting:
 * 1. Zero-impact LRC metadata lines:
 *    - `[ruby:00:12.34:青=あお;空=そら;今日@2=こんにち]`
 *    - `[ruby:00:12.34:{青|あお}い{空|そら}を見上げた]`
 *    - `[ruby:*:運命=さだめ;地球=ほし]`
 *    (Also accepts `[furi:...]`, `[#ruby:...]`, `[#furi:...]`)
 * 2. HTML `<ruby>` / `<rb>` / `<rt>` / `<rp>` blocks.
 * 3. Curly-brace syntax `{漢字|かんじ}` or `{漢字｜かんじ}`.
 * 4. Aozora Bunko syntax `｜漢字《かんじ》`, `|漢字《かんじ》`, or implicit Kanji `漢字《かんじ》`.
 */
object FuriganaParser {

    private val HTML_RUBY_BLOCK_REGEX = Regex(
        "<ruby\\b[^>]*>(.*?)</ruby>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val HTML_TAG_REGEX = Regex("</?(rb|rt|rp)\\b[^>]*>", RegexOption.IGNORE_CASE)

    fun parseLrcRubyTagLine(rawLine: String): RawRubyTagLine? {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return null
        val inner = trimmed.substring(1, trimmed.length - 1).trim()
        if (inner.isEmpty()) return null

        val prefixLen = when {
            inner.startsWith("#ruby:", ignoreCase = true) -> 6
            inner.startsWith("#furi:", ignoreCase = true) -> 6
            inner.startsWith("ruby:", ignoreCase = true) -> 5
            inner.startsWith("furi:", ignoreCase = true) -> 5
            else -> return null
        }

        val rest = inner.substring(prefixLen).trim()
        if (rest.isEmpty()) return null

        if (rest.startsWith("*:")) {
            val payload = rest.substring(2).trim()
            return if (payload.isNotEmpty()) RawRubyTagLine(null, payload) else null
        }

        val firstColon = rest.indexOf(':')
        if (firstColon <= 0) return null
        val minutes = rest.substring(0, firstColon).trim().toIntOrNull() ?: return null
        val afterMin = rest.substring(firstColon + 1)
        val secondColon = afterMin.indexOf(':')
        if (secondColon <= 0) return null
        val seconds = afterMin.substring(0, secondColon).trim().toDoubleOrNull() ?: return null
        val payload = afterMin.substring(secondColon + 1).trim()
        if (payload.isEmpty()) return null

        val timeMs = ((minutes * 60.0 + seconds) * 1000.0).toLong().coerceAtLeast(0L)
        return RawRubyTagLine(timeMs, payload)
    }

    fun containsFurigana(text: String): Boolean {
        if (text.isEmpty()) return false
        return text.contains("<ruby", ignoreCase = true) ||
            (text.contains('{') && text.contains('}') && (text.contains('|') || text.contains('｜'))) ||
            (text.contains('《') && text.contains('》'))
    }

    fun stripFurigana(text: String): String {
        if (!containsFurigana(text)) return text
        return parse(text).plainText
    }

    fun parse(rawText: String): ParsedRubyText {
        if (!containsFurigana(rawText)) {
            return ParsedRubyText(rawText, emptyList())
        }
        val result = parseInternal(rawText, null)
        return ParsedRubyText(result.plainText, result.rubies)
    }

    /**
     * Parses inline furigana across timed segments while retaining exact character-to-segment
     * timing mapping even when karaoke timestamps split a ruby block.
     */
    fun parseTimedSegments(segments: List<TimedTextSegment>): ParsedTimedRubyText {
        if (segments.isEmpty()) {
            return ParsedTimedRubyText(emptyList(), "", emptyList())
        }
        var totalLen = 0
        for (seg in segments) totalLen += seg.text.length

        val rawBuilder = StringBuilder(totalLen)
        val charToSegment = IntArray(totalLen)
        var cursor = 0
        segments.forEachIndexed { segIndex, seg ->
            rawBuilder.append(seg.text)
            for (k in seg.text.indices) {
                charToSegment[cursor++] = segIndex
            }
        }
        val rawFull = rawBuilder.toString()
        if (!containsFurigana(rawFull)) {
            return ParsedTimedRubyText(segments, rawFull, emptyList())
        }

        val parsed = parseInternal(rawFull, charToSegment)
        val builders = Array(segments.size) { StringBuilder() }
        val keptIndices = parsed.keptSegmentIndices
        val plain = parsed.plainText
        for (i in plain.indices) {
            val segIdx = keptIndices[i]
            if (segIdx in builders.indices) {
                builders[segIdx].append(plain[i])
            }
        }

        val cleanSegments = segments.mapIndexed { idx, seg ->
            TimedTextSegment(seg.timeMs, builders[idx].toString())
        }
        return ParsedTimedRubyText(cleanSegments, plain, parsed.rubies)
    }

    fun resolveRubyTagPayload(
        plainText: String,
        payload: String,
        occupied: List<RubySpan> = emptyList()
    ): List<RubySpan> {
        if (plainText.isEmpty() || payload.isBlank()) return emptyList()
        val normPlain = normalizeWhitespaceWithMap(plainText)

        // 1. Annotated mirror line (e.g. `{青|あお}い{空|そら}`)
        if (containsFurigana(payload)) {
            val parsedMirror = parse(payload)
            if (parsedMirror.rubies.isNotEmpty()) {
                if (parsedMirror.plainText == plainText) {
                    return filterNonOverlapping(parsedMirror.rubies, occupied)
                }
                val normMirror = normalizeWhitespaceWithMap(parsedMirror.plainText)
                if (normPlain.text.isNotEmpty() && normPlain.text == normMirror.text) {
                    val mapped = parsedMirror.rubies.mapNotNull { span ->
                        var ns = -1
                        var ne = -1
                        val excl = span.endIndex + 1
                        for (idx in normMirror.text.indices) {
                            if (normMirror.origEnds[idx] > span.startIndex && normMirror.origStarts[idx] < excl) {
                                if (ns == -1) ns = idx
                                ne = idx
                            }
                        }
                        if (ns >= 0 && ne >= ns && ne < normPlain.text.length) {
                            val s = normPlain.origStarts[ns]
                            val eExcl = normPlain.origEnds[ne]
                            if (s >= 0 && eExcl <= plainText.length && eExcl > s) {
                                RubySpan(s, eExcl - 1, span.rubyText)
                            } else null
                        } else null
                    }
                    return filterNonOverlapping(mapped, occupied)
                }
            }
        }

        // 2. Key=Value pairs: `青=あお;空=そら;今日@2=こんにち;(この)生物(は)=せいぶつ`
        val results = ArrayList<RubySpan>()
        val used = ArrayList<RubySpan>(occupied)
        val foldedSingle = CjkVariantFolder.foldLengthPreserving(normPlain.text, allowAmbiguousMultiChar = false)
        val foldedMulti = CjkVariantFolder.foldLengthPreserving(normPlain.text, allowAmbiguousMultiChar = true)
        val tokens = payload.split(';', '；', ',', '，')
        for (rawToken in tokens) {
            val token = rawToken.trim()
            if (token.isEmpty()) continue
            val eqIdx = token.indexOfFirst { it == '=' || it == '＝' }
            if (eqIdx <= 0 || eqIdx >= token.lastIndex) continue
            val leftPart = token.substring(0, eqIdx).trim()
            val rubyStr = token.substring(eqIdx + 1).trim()
            if (leftPart.isEmpty() || rubyStr.isEmpty()) continue

            var rawPattern = leftPart
            var requestedOccurrence: Int? = null
            val atIdx = leftPart.lastIndexOfAny(charArrayOf('@', '＠'))
            if (atIdx > 0 && atIdx < leftPart.lastIndex) {
                val occ = leftPart.substring(atIdx + 1).toIntOrNull()
                if (occ != null && occ >= 1) {
                    rawPattern = leftPart.substring(0, atIdx)
                    requestedOccurrence = occ
                }
            }
            val parsedKey = parseContextAnchoredKey(rawPattern) ?: continue
            val fullPattern = parsedKey.prefix + parsedKey.target + parsedKey.suffix
            val allowMulti = fullPattern.length >= 2
            val foldedFull = CjkVariantFolder.foldLengthPreserving(fullPattern, allowAmbiguousMultiChar = allowMulti)
            val haystack = if (allowMulti) foldedMulti else foldedSingle
            if (foldedFull.length > haystack.length) continue

            if (requestedOccurrence != null) {
                var searchFrom = 0
                var count = 0
                while (searchFrom <= haystack.length - foldedFull.length) {
                    val found = haystack.indexOf(foldedFull, searchFrom)
                    if (found == -1) break
                    count++
                    if (count == requestedOccurrence) {
                        val tStart = found + parsedKey.prefix.length
                        val tEnd = tStart + parsedKey.target.length - 1
                        val s = normPlain.origStarts[tStart]
                        val eExcl = normPlain.origEnds[tEnd]
                        if (eExcl > s) {
                            val candidate = RubySpan(s, eExcl - 1, rubyStr)
                            if (!overlapsAny(candidate, used)) {
                                results.add(candidate)
                                used.add(candidate)
                            }
                        }
                        break
                    }
                    searchFrom = found + 1
                }
            } else {
                var searchFrom = 0
                while (searchFrom <= haystack.length - foldedFull.length) {
                    val found = haystack.indexOf(foldedFull, searchFrom)
                    if (found == -1) break
                    val tStart = found + parsedKey.prefix.length
                    val tEnd = tStart + parsedKey.target.length - 1
                    val s = normPlain.origStarts[tStart]
                    val eExcl = normPlain.origEnds[tEnd]
                    if (eExcl > s) {
                        val candidate = RubySpan(s, eExcl - 1, rubyStr)
                        if (!overlapsAny(candidate, used)) {
                            results.add(candidate)
                            used.add(candidate)
                            break
                        }
                    }
                    searchFrom = found + 1
                }
            }
        }
        return results.sortedBy { it.startIndex }
    }

    internal data class ParsedAnchoredKey(
        val prefix: String,
        val target: String,
        val suffix: String
    ) {
        val hasContext: Boolean get() = prefix.isNotEmpty() || suffix.isNotEmpty()
        val fullLength: Int get() = prefix.length + target.length + suffix.length
    }

    internal fun parseContextAnchoredKey(rawKey: String): ParsedAnchoredKey? {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return null

        var prefixRaw = ""
        var middleRaw = trimmed
        var suffixRaw = ""

        // Parse optional leading unescaped `(...)`
        if (middleRaw.startsWith('(')) {
            val closeIdx = findUnescapedChar(middleRaw, ')', startIndex = 1)
            if (closeIdx > 1 && closeIdx < middleRaw.lastIndex) {
                prefixRaw = middleRaw.substring(1, closeIdx)
                middleRaw = middleRaw.substring(closeIdx + 1)
            }
        }

        // Parse optional trailing unescaped `(...)`
        if (middleRaw.endsWith(')') && !isEscapedAt(middleRaw, middleRaw.lastIndex)) {
            val openIdx = findLastUnescapedChar(middleRaw, '(', endIndex = middleRaw.lastIndex - 1)
            if (openIdx > 0 && openIdx < middleRaw.lastIndex - 1) {
                suffixRaw = middleRaw.substring(openIdx + 1, middleRaw.lastIndex)
                middleRaw = middleRaw.substring(0, openIdx)
            }
        }

        val prefix = normalizeWhitespaceWithMap(unescapeAnchorParens(prefixRaw)).text
        val target = normalizeWhitespaceWithMap(unescapeAnchorParens(middleRaw)).text
        val suffix = normalizeWhitespaceWithMap(unescapeAnchorParens(suffixRaw)).text

        if (target.isEmpty()) {
            val fallback = normalizeWhitespaceWithMap(unescapeAnchorParens(trimmed)).text
            return if (fallback.isNotEmpty()) ParsedAnchoredKey("", fallback, "") else null
        }
        return ParsedAnchoredKey(prefix = prefix, target = target, suffix = suffix)
    }

    private fun isEscapedAt(s: String, index: Int): Boolean {
        var backslashes = 0
        var i = index - 1
        while (i >= 0 && s[i] == '\\') {
            backslashes++
            i--
        }
        return (backslashes and 1) == 1
    }

    private fun findUnescapedChar(s: String, ch: Char, startIndex: Int): Int {
        for (i in startIndex until s.length) {
            if (s[i] == ch && !isEscapedAt(s, i)) return i
        }
        return -1
    }

    private fun findLastUnescapedChar(s: String, ch: Char, endIndex: Int): Int {
        for (i in endIndex downTo 0) {
            if (s[i] == ch && !isEscapedAt(s, i)) return i
        }
        return -1
    }

    private fun unescapeAnchorParens(s: String): String {
        if (!s.contains('\\')) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                val next = s[i + 1]
                if (next == '(' || next == ')' || next == '\\') {
                    sb.append(next)
                    i += 2
                    continue
                }
            }
            sb.append(s[i])
            i++
        }
        return sb.toString()
    }

    internal data class GlobalRubyWordRule(
        val prefix: String,
        val target: String,
        val suffix: String,
        val foldedFull: String,
        val useMultiCharFold: Boolean,
        val ruleKey: String,
        val indexedReadings: Map<Int, String>,
        val defaultReading: String?
    ) {
        val hasContext: Boolean get() = prefix.isNotEmpty() || suffix.isNotEmpty()
    }

    /**
     * Stateful song-level resolver for `[ruby:*:...]` and centralized dictionary rules.
     * Supports:
     * - Explicit context anchors `(prefix)target(suffix)=reading` (only `target` receives furigana)
     * - 1-based cross-line `@N` occurrence selectors (e.g. `生物@1=せいぶつ;生物@2=いきもの`)
     * - Length-preserving 1:1 CJK Simplified/Traditional -> Shinjitai folding
     */
    class GlobalRubyResolver internal constructor(
        private val rules: List<GlobalRubyWordRule>
    ) {
        private val occurrenceCounts = HashMap<String, Int>(rules.size)
        val matchedRuleKeys = HashSet<String>()

        fun resolveForLine(
            plainText: String,
            occupied: List<RubySpan> = emptyList(),
            applyAnnotations: Boolean = true
        ): List<RubySpan> {
            if (plainText.isEmpty() || rules.isEmpty()) return emptyList()
            val normPlain = normalizeWhitespaceWithMap(plainText)
            if (normPlain.text.isEmpty()) return emptyList()

            val foldedSingle = CjkVariantFolder.foldLengthPreserving(normPlain.text, allowAmbiguousMultiChar = false)
            val foldedMulti = CjkVariantFolder.foldLengthPreserving(normPlain.text, allowAmbiguousMultiChar = true)

            val results = ArrayList<RubySpan>()
            val used = if (applyAnnotations) ArrayList<RubySpan>(occupied) else null

            for (rule in rules) {
                val haystack = if (rule.useMultiCharFold) foldedMulti else foldedSingle
                val needle = rule.foldedFull
                if (needle.length > haystack.length) continue

                var searchFrom = 0
                while (searchFrom <= haystack.length - needle.length) {
                    val found = haystack.indexOf(needle, searchFrom)
                    if (found == -1) break

                    val nextOccurrence = (occurrenceCounts[rule.ruleKey] ?: 0) + 1
                    occurrenceCounts[rule.ruleKey] = nextOccurrence
                    matchedRuleKeys.add(rule.ruleKey)

                    if (applyAnnotations && used != null) {
                        val rubyStr = rule.indexedReadings[nextOccurrence] ?: rule.defaultReading
                        if (rubyStr != null) {
                            val tStart = found + rule.prefix.length
                            val tEnd = tStart + rule.target.length - 1
                            val s = normPlain.origStarts[tStart]
                            val eExcl = normPlain.origEnds[tEnd]
                            if (eExcl > s) {
                                val candidate = RubySpan(s, eExcl - 1, rubyStr)
                                if (!overlapsAny(candidate, used)) {
                                    results.add(candidate)
                                    used.add(candidate)
                                }
                            }
                        }
                    }
                    searchFrom = found + rule.prefix.length + rule.target.length.coerceAtLeast(1)
                }
            }
            return results.sortedBy { it.startIndex }
        }
    }

    private class MutableGlobalWordRule(val key: ParsedAnchoredKey) {
        val indexedReadings = LinkedHashMap<Int, String>()
        var defaultReading: String? = null
    }

    fun createGlobalRubyResolver(payloads: List<String>): GlobalRubyResolver? {
        if (payloads.isEmpty()) return null
        val byKey = LinkedHashMap<String, MutableGlobalWordRule>()
        for (payload in payloads) {
            if (payload.isBlank()) continue
            val tokens = payload.split(';', '；', ',', '，', '\n')
            for (rawToken in tokens) {
                val token = rawToken.trim()
                if (token.isEmpty() || token.startsWith('#')) continue
                val eqIdx = token.indexOfFirst { it == '=' || it == '＝' }
                if (eqIdx <= 0 || eqIdx >= token.lastIndex) continue
                val leftPart = token.substring(0, eqIdx).trim()
                val rubyStr = token.substring(eqIdx + 1).trim()
                if (leftPart.isEmpty() || rubyStr.isEmpty()) continue

                var rawPattern = leftPart
                var requestedOccurrence: Int? = null
                val atIdx = leftPart.lastIndexOfAny(charArrayOf('@', '＠'))
                if (atIdx > 0 && atIdx < leftPart.lastIndex) {
                    val occ = leftPart.substring(atIdx + 1).toIntOrNull()
                    if (occ != null && occ >= 1) {
                        rawPattern = leftPart.substring(0, atIdx)
                        requestedOccurrence = occ
                    }
                }
                val parsedKey = parseContextAnchoredKey(rawPattern) ?: continue
                val fullPattern = parsedKey.prefix + parsedKey.target + parsedKey.suffix
                val allowMulti = fullPattern.length >= 2
                val foldedPrefix = CjkVariantFolder.foldLengthPreserving(parsedKey.prefix, allowMulti)
                val foldedTarget = CjkVariantFolder.foldLengthPreserving(parsedKey.target, allowMulti)
                val foldedSuffix = CjkVariantFolder.foldLengthPreserving(parsedKey.suffix, allowMulti)
                val canonicalKey = "$foldedPrefix|$foldedTarget|$foldedSuffix"

                val rule = byKey.getOrPut(canonicalKey) { MutableGlobalWordRule(parsedKey) }
                if (requestedOccurrence != null) {
                    rule.indexedReadings.putIfAbsent(requestedOccurrence, rubyStr)
                } else if (rule.defaultReading == null) {
                    rule.defaultReading = rubyStr
                }
            }
        }
        if (byKey.isEmpty()) return null
        val compiled = byKey.entries.map { (canonicalKey, r) ->
            val fullPattern = r.key.prefix + r.key.target + r.key.suffix
            val allowMulti = fullPattern.length >= 2
            GlobalRubyWordRule(
                prefix = r.key.prefix,
                target = r.key.target,
                suffix = r.key.suffix,
                foldedFull = CjkVariantFolder.foldLengthPreserving(fullPattern, allowMulti),
                useMultiCharFold = allowMulti,
                ruleKey = canonicalKey,
                indexedReadings = r.indexedReadings,
                defaultReading = r.defaultReading
            )
        }.sortedWith(
            compareByDescending<GlobalRubyWordRule> { it.hasContext }
                .thenByDescending { it.foldedFull.length }
                .thenByDescending { it.target.length }
        )
        return GlobalRubyResolver(compiled)
    }

    fun resolveGlobalRubyPayload(
        plainText: String,
        payload: String,
        occupied: List<RubySpan> = emptyList()
    ): List<RubySpan> {
        if (plainText.isEmpty() || payload.isBlank()) return emptyList()
        return createGlobalRubyResolver(listOf(payload))
            ?.resolveForLine(plainText = plainText, occupied = occupied)
            ?: emptyList()
    }

    private fun overlapsAny(candidate: RubySpan, existing: List<RubySpan>): Boolean {
        return existing.any { it.startIndex <= candidate.endIndex && candidate.startIndex <= it.endIndex }
    }

    private fun filterNonOverlapping(
        candidates: List<RubySpan>,
        occupied: List<RubySpan>
    ): List<RubySpan> {
        if (occupied.isEmpty()) return candidates
        val out = ArrayList<RubySpan>(candidates.size)
        val used = ArrayList<RubySpan>(occupied)
        for (c in candidates) {
            if (!overlapsAny(c, used)) {
                out.add(c)
                used.add(c)
            }
        }
        return out
    }

    private class NormalizedTextMap(
        val text: String,
        val origStarts: IntArray,
        val origEnds: IntArray
    )

    private fun isFlexWhitespace(ch: Char): Boolean {
        return ch.isWhitespace() || ch == '\u3000' || ch == '\u00A0' || ch == '\u200B' || ch == '\uFEFF'
    }

    private fun normalizeWhitespaceWithMap(source: String): NormalizedTextMap {
        val sb = StringBuilder(source.length)
        val starts = IntArray(source.length)
        val ends = IntArray(source.length)
        var outLen = 0
        var i = 0
        val n = source.length

        while (i < n && isFlexWhitespace(source[i])) i++
        while (i < n) {
            if (isFlexWhitespace(source[i])) {
                val runStart = i
                while (i < n && isFlexWhitespace(source[i])) i++
                if (i < n) {
                    sb.append(' ')
                    starts[outLen] = runStart
                    ends[outLen] = i
                    outLen++
                }
            } else {
                sb.append(source[i])
                starts[outLen] = i
                ends[outLen] = i + 1
                outLen++
                i++
            }
        }
        return NormalizedTextMap(
            text = sb.toString(),
            origStarts = starts.copyOf(outLen),
            origEnds = ends.copyOf(outLen)
        )
    }

    private data class InternalResult(
        val plainText: String,
        val keptSegmentIndices: IntArray,
        val rubies: List<RubySpan>
    )

    private fun parseInternal(raw: String, charToSegment: IntArray?): InternalResult {
        val outChars = StringBuilder(raw.length)
        val outSegs = ArrayList<Int>(raw.length)
        val rubies = ArrayList<RubySpan>()

        fun appendRawSlice(start: Int, end: Int) {
            for (idx in start until end) {
                outChars.append(raw[idx])
                if (charToSegment != null) outSegs.add(charToSegment[idx])
            }
        }

        var i = 0
        val n = raw.length
        while (i < n) {
            // 1. HTML <ruby>...</ruby>
            if (raw[i] == '<' && raw.regionMatches(i, "<ruby", 0, 5, ignoreCase = true)) {
                val match = HTML_RUBY_BLOCK_REGEX.matchAt(raw, i)
                if (match != null) {
                    val innerStart = match.groups[1]!!.range.first
                    val innerEnd = match.groups[1]!!.range.last + 1
                    parseHtmlRubyInner(raw, innerStart, innerEnd, charToSegment, outChars, outSegs, rubies)
                    i = match.range.last + 1
                    continue
                }
            }

            // 2. Curly brace {base|ruby} or {base｜ruby}
            if (raw[i] == '{') {
                val closeIdx = raw.indexOf('}', i + 1)
                if (closeIdx != -1) {
                    val inside = raw.substring(i + 1, closeIdx)
                    if (!inside.contains('{') && !inside.contains('\n')) {
                        val pipeIdx = inside.indexOfFirst { it == '|' || it == '｜' }
                        if (pipeIdx > 0 && pipeIdx < inside.length - 1) {
                            val rubyStr = inside.substring(pipeIdx + 1).trim()
                            if (rubyStr.isNotEmpty()) {
                                val start = outChars.length
                                appendRawSlice(i + 1, i + 1 + pipeIdx)
                                val endExcl = outChars.length
                                if (endExcl > start) {
                                    rubies.add(RubySpan(start, endExcl - 1, rubyStr))
                                }
                                i = closeIdx + 1
                                continue
                            }
                        }
                    }
                }
            }

            // 3. Explicit Aozora ｜base《ruby》 or |base《ruby》
            if (raw[i] == '｜' || raw[i] == '|') {
                val openRuby = raw.indexOf('《', i + 1)
                if (openRuby > i + 1) {
                    val closeRuby = raw.indexOf('》', openRuby + 1)
                    if (closeRuby > openRuby + 1) {
                        val candidateBase = raw.substring(i + 1, openRuby)
                        val candidateRuby = raw.substring(openRuby + 1, closeRuby).trim()
                        if (candidateRuby.isNotEmpty() &&
                            !candidateBase.contains('\n') &&
                            !candidateBase.contains('》') &&
                            !candidateBase.contains('｜') &&
                            !candidateBase.contains('|') &&
                            !candidateBase.contains('<')
                        ) {
                            val start = outChars.length
                            appendRawSlice(i + 1, openRuby)
                            val endExcl = outChars.length
                            if (endExcl > start) {
                                rubies.add(RubySpan(start, endExcl - 1, candidateRuby))
                            }
                            i = closeRuby + 1
                            continue
                        }
                    }
                }
            }

            // 4. Implicit Aozora Kanji《ruby》
            if (raw[i] == '《') {
                val closeRuby = raw.indexOf('》', i + 1)
                if (closeRuby > i + 1) {
                    val candidateRuby = raw.substring(i + 1, closeRuby).trim()
                    if (candidateRuby.isNotEmpty() && !candidateRuby.contains('\n') && !candidateRuby.contains('《')) {
                        var kanjiStart = outChars.length
                        while (kanjiStart > 0 && isKanjiLike(outChars[kanjiStart - 1])) {
                            kanjiStart--
                        }
                        if (kanjiStart < outChars.length) {
                            val alreadyAnnotated = rubies.any { it.endIndex >= kanjiStart }
                            val effectiveStart = if (alreadyAnnotated) {
                                (rubies.maxOf { it.endIndex } + 1).coerceAtMost(outChars.length)
                            } else {
                                kanjiStart
                            }
                            if (effectiveStart < outChars.length) {
                                rubies.add(RubySpan(effectiveStart, outChars.length - 1, candidateRuby))
                                i = closeRuby + 1
                                continue
                            }
                        }
                    }
                }
            }

            outChars.append(raw[i])
            if (charToSegment != null) outSegs.add(charToSegment[i])
            i++
        }

        return InternalResult(
            plainText = outChars.toString(),
            keptSegmentIndices = outSegs.toIntArray(),
            rubies = rubies
        )
    }

    private fun parseHtmlRubyInner(
        raw: String,
        innerStart: Int,
        innerEnd: Int,
        charToSegment: IntArray?,
        outChars: StringBuilder,
        outSegs: MutableList<Int>,
        rubies: MutableList<RubySpan>
    ) {
        val inner = raw.substring(innerStart, innerEnd)
        val matches = HTML_TAG_REGEX.findAll(inner).toList()

        var mode = 0 // 0 = base, 1 = rt, 2 = rp
        var baseStart = outChars.length
        val currentRt = StringBuilder()
        var cursor = 0

        fun flushBase(startInInner: Int, endInInner: Int) {
            for (k in startInInner until endInInner) {
                val rawPos = innerStart + k
                outChars.append(raw[rawPos])
                if (charToSegment != null) outSegs.add(charToSegment[rawPos])
            }
        }

        fun commitAnnotation() {
            val rubyStr = currentRt.toString().trim()
            if (rubyStr.isNotEmpty() && outChars.length > baseStart) {
                rubies.add(RubySpan(baseStart, outChars.length - 1, rubyStr))
            }
            currentRt.setLength(0)
            baseStart = outChars.length
        }

        for (tagMatch in matches) {
            val tagStart = tagMatch.range.first
            if (tagStart > cursor) {
                when (mode) {
                    0 -> flushBase(cursor, tagStart)
                    1 -> currentRt.append(inner, cursor, tagStart)
                }
            }

            val fullTag = tagMatch.value
            val isClosing = fullTag.startsWith("</")
            val tagName = tagMatch.groupValues[1].lowercase()
            when (tagName) {
                "rt" -> {
                    if (!isClosing) {
                        if (mode == 1) commitAnnotation()
                        mode = 1
                    } else {
                        commitAnnotation()
                        mode = 0
                    }
                }
                "rp" -> mode = if (!isClosing) 2 else 0
                "rb" -> {
                    if (!isClosing) {
                        if (mode == 1) commitAnnotation()
                        mode = 0
                        baseStart = outChars.length
                    } else {
                        mode = 0
                    }
                }
            }
            cursor = tagMatch.range.last + 1
        }

        if (cursor < inner.length) {
            when (mode) {
                0 -> flushBase(cursor, inner.length)
                1 -> currentRt.append(inner, cursor, inner.length)
            }
        }
        if (currentRt.isNotEmpty()) commitAnnotation()
    }

    private fun isKanjiLike(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x4E00..0x9FFF) ||
            (code in 0x3400..0x4DBF) ||
            (code in 0xF900..0xFAFF) ||
            ch == '々' || ch == 'ヶ' || ch == '〆' || ch == '〇'
    }
}
