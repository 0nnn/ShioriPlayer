package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.LyricAlignment
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure JVM W3C TTML2 & AMLL lyric parser producing [ParsedLyrics] directly.
 * Zero intermediate `{base|ruby}` re-serialization.
 */
actual object TtmlLyricParser {

    private val MULTILINE_WS_REGEX = Regex("[\\r\\n\\t]+")
    private val MULTI_SPACE_REGEX = Regex(" {2,}")

    actual fun isTtml(content: String): Boolean {
        val trimmed = content.trimStart()
        if (!trimmed.startsWith("<")) return false
        return trimmed.contains("<tt", ignoreCase = true) &&
            trimmed.contains("<p", ignoreCase = true)
    }

    actual fun parse(xmlContent: String): ParsedLyrics {
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(xmlContent.trim())))
            val itunesTranslations = extractItunesTranslations(doc)
            val pNodes = doc.getElementsByTagName("p")

            val lines = ArrayList<LyricLine>(pNodes.length)
            var firstAgent: String? = null

            for (i in 0 until pNodes.length) {
                val pElem = pNodes.item(i) as? Element ?: continue
                val beginMs = parseTimeMs(pElem.getAttribute("begin")) ?: continue
                val endMs = parseTimeMs(pElem.getAttribute("end")) ?: (beginMs + 3000L)

                val agent = getAttrAnyNamespace(pElem, "agent")
                if (!agent.isNullOrBlank() && firstAgent == null) {
                    firstAgent = agent
                }
                val alignment = if (!agent.isNullOrBlank() && firstAgent != null && agent != firstAgent) {
                    LyricAlignment.RIGHT
                } else {
                    LyricAlignment.LEFT
                }

                val accumulator = LineAccumulator(beginMs, endMs)
                collectNode(pElem, beginMs, endMs, accumulator)

                val plainText = accumulator.plainText.toString()
                if (plainText.isBlank()) continue

                val inlineTranslation = normalizeSpaces(accumulator.translation.toString()).trim()
                    .takeIf { it.isNotEmpty() }
                val lineKey = getAttrAnyNamespace(pElem, "key")?.trim()
                val translation = inlineTranslation
                    ?: lineKey?.let { itunesTranslations[it] }

                val words = accumulator.words
                val isWordTimed = words.isNotEmpty() && words.any { it.startMs != beginMs || it.endMs != endMs }
                val finalEndMs = maxOf(
                    endMs,
                    words.maxOfOrNull { it.endMs } ?: endMs,
                    beginMs
                )

                lines.add(
                    LyricLine(
                        startMs = beginMs,
                        endMs = finalEndMs,
                        plainText = plainText,
                        words = words.toList(),
                        rubies = accumulator.rubies.toList(),
                        translation = translation,
                        alignment = alignment,
                        isInterlude = false,
                        isWordTimed = isWordTimed
                    )
                )
            }

            ParsedLyrics.fromLines(LrcLyricParser.withIntroInterludeIfNeeded(lines))
        }.getOrElse {
            ParsedLyrics.EMPTY
        }
    }

    private fun extractItunesTranslations(doc: org.w3c.dom.Document): Map<String, String> {
        val result = HashMap<String, String>()
        val translationNodes = doc.getElementsByTagName("translation")
        for (i in 0 until translationNodes.length) {
            val transElem = translationNodes.item(i) as? Element ?: continue
            val textNodes = transElem.getElementsByTagName("text")
            for (j in 0 until textNodes.length) {
                val textElem = textNodes.item(j) as? Element ?: continue
                val key = getAttrAnyNamespace(textElem, "for")?.trim().orEmpty()
                val value = normalizeSpaces(textElem.textContent.orEmpty()).trim()
                if (key.isNotEmpty() && value.isNotEmpty() && !result.containsKey(key)) {
                    result[key] = value
                }
            }
        }
        return result
    }

    private class LineAccumulator(
        val lineStartMs: Long,
        val lineEndMs: Long
    ) {
        val plainText = StringBuilder()
        val words = ArrayList<LyricWord>()
        val rubies = ArrayList<RubySpan>()
        val translation = StringBuilder()

        fun appendPlain(text: String) {
            if (text.isEmpty()) return
            plainText.append(text)
        }

        fun appendTrailingWhitespace(ws: String) {
            if (ws.isEmpty()) return
            if (words.isNotEmpty()) {
                val last = words.last()
                val newText = last.text + ws
                val startIdx = last.startCharIndex
                plainText.append(ws)
                words[words.lastIndex] = last.copy(
                    text = newText,
                    endCharIndex = startIdx + newText.length
                )
            } else {
                plainText.append(ws)
            }
        }

        fun appendWord(text: String, startMs: Long, endMs: Long, inlineRubies: List<RubySpan> = emptyList()) {
            if (text.isEmpty()) return
            val charStart = plainText.length
            plainText.append(text)
            val charEnd = plainText.length
            words.add(
                LyricWord(
                    text = text,
                    startMs = startMs.coerceAtLeast(lineStartMs),
                    endMs = endMs.coerceAtLeast(startMs),
                    startCharIndex = charStart,
                    endCharIndex = charEnd
                )
            )
            for (r in inlineRubies) {
                rubies.add(RubySpan(charStart + r.startIndex, charStart + r.endIndex, r.rubyText))
            }
        }

        fun appendRuby(base: String, ruby: String, startMs: Long?, endMs: Long?) {
            if (base.isEmpty()) return
            val charStart = plainText.length
            plainText.append(base)
            val charEnd = plainText.length
            if (ruby.isNotEmpty()) {
                rubies.add(RubySpan(charStart, charEnd - 1, ruby))
            }
            if (startMs != null || endMs != null) {
                val s = (startMs ?: lineStartMs).coerceAtLeast(lineStartMs)
                val e = (endMs ?: lineEndMs).coerceAtLeast(s)
                words.add(LyricWord(base, s, e, charStart, charEnd))
            }
        }

        fun appendTranslation(text: String) {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return
            if (translation.isNotEmpty()) translation.append(' ')
            translation.append(trimmed)
        }
    }

    private fun collectNode(
        node: Node,
        parentBeginMs: Long,
        parentEndMs: Long,
        acc: LineAccumulator
    ) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val txt = child.nodeValue ?: continue
                    if (txt.isEmpty()) continue
                    if (acc.words.isNotEmpty()) {
                        if (txt.isNotBlank() || txt == " ") {
                            acc.appendTrailingWhitespace(txt)
                        }
                    } else {
                        acc.appendPlain(normalizeSpaces(txt))
                    }
                }
                Node.ELEMENT_NODE -> {
                    val elem = child as Element
                    val tag = elem.tagName.substringAfter(':').lowercase()
                    if (tag == "br") {
                        acc.appendTrailingWhitespace(" ")
                        continue
                    }
                    if (tag != "span") {
                        collectNode(elem, parentBeginMs, parentEndMs, acc)
                        continue
                    }

                    val role = getAttrAnyNamespace(elem, "role")?.lowercase()
                    if (role == "x-translation" || role == "translation") {
                        acc.appendTranslation(elem.textContent.orEmpty())
                        continue
                    }
                    if (role == "x-roman" || role == "romanization") {
                        continue
                    }

                    val rubyAttr = getAttrAnyNamespace(elem, "ruby")?.lowercase()
                    val spanBegin = parseTimeMs(elem.getAttribute("begin"))
                    val spanEnd = parseTimeMs(elem.getAttribute("end"))

                    if (rubyAttr == "container") {
                        val (base, ruby) = extractRubyContainer(elem)
                        acc.appendRuby(base, ruby, spanBegin, spanEnd)
                        continue
                    }

                    if (spanBegin != null || spanEnd != null) {
                        val effectiveBegin = spanBegin ?: parentBeginMs
                        val effectiveEnd = spanEnd ?: parentEndMs
                        val extracted = extractInlineParts(elem, acc)
                        if (extracted.text.isNotEmpty()) {
                            acc.appendWord(extracted.text, effectiveBegin, effectiveEnd, extracted.rubies)
                        } else {
                            collectNode(elem, effectiveBegin, effectiveEnd, acc)
                        }
                    } else {
                        collectNode(elem, parentBeginMs, parentEndMs, acc)
                    }
                }
            }
        }
    }

    private data class InlineExtract(val text: String, val rubies: List<RubySpan>)

    private fun extractInlineParts(elem: Element, acc: LineAccumulator): InlineExtract {
        val sb = StringBuilder()
        val rubies = ArrayList<RubySpan>()
        fun walk(node: Node) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                when (child.nodeType) {
                    Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> sb.append(child.nodeValue.orEmpty())
                    Node.ELEMENT_NODE -> {
                        val childElem = child as Element
                        val role = getAttrAnyNamespace(childElem, "role")?.lowercase()
                        if (role == "x-translation" || role == "translation") {
                            acc.appendTranslation(childElem.textContent.orEmpty())
                            continue
                        }
                        if (role == "x-roman" || role == "romanization") {
                            continue
                        }
                        val rubyAttr = getAttrAnyNamespace(childElem, "ruby")?.lowercase()
                        if (rubyAttr == "container") {
                            val (base, ruby) = extractRubyContainer(childElem)
                            if (base.isNotEmpty()) {
                                val start = sb.length
                                sb.append(base)
                                if (ruby.isNotEmpty()) {
                                    rubies.add(RubySpan(start, sb.length - 1, ruby))
                                }
                            }
                        } else {
                            walk(childElem)
                        }
                    }
                }
            }
        }
        walk(elem)
        return InlineExtract(sb.toString(), rubies)
    }

    private fun extractRubyContainer(container: Element): Pair<String, String> {
        val baseBuilder = StringBuilder()
        val rubyBuilder = StringBuilder()
        val children = container.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.ELEMENT_NODE -> {
                    val elem = child as Element
                    when (getAttrAnyNamespace(elem, "ruby")?.lowercase()) {
                        "base", "basecontainer" -> baseBuilder.append(elem.textContent.orEmpty())
                        "text", "textcontainer" -> rubyBuilder.append(elem.textContent.orEmpty())
                        else -> baseBuilder.append(elem.textContent.orEmpty())
                    }
                }
                Node.TEXT_NODE -> baseBuilder.append(child.nodeValue.orEmpty())
            }
        }
        return baseBuilder.toString() to rubyBuilder.toString().trim()
    }

    private fun getAttrAnyNamespace(elem: Element, localName: String): String? {
        val attrs = elem.attributes ?: return null
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            val name = attr.nodeName
            if (name.equals(localName, ignoreCase = true) ||
                name.substringAfter(':').equals(localName, ignoreCase = true)
            ) {
                return attr.nodeValue
            }
        }
        return null
    }

    internal fun parseTimeMs(raw: String?): Long? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty()) return null
        if (s.endsWith("ms", ignoreCase = true)) {
            return s.dropLast(2).trim().toDoubleOrNull()?.toLong()
        }
        if (s.endsWith("s", ignoreCase = true)) {
            return s.dropLast(1).trim().toDoubleOrNull()?.times(1000.0)?.toLong()
        }
        val parts = s.split(':')
        return when (parts.size) {
            1 -> parts[0].toDoubleOrNull()?.times(1000.0)?.toLong()
            2 -> {
                val m = parts[0].toIntOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                ((m * 60.0 + sec) * 1000.0).toLong()
            }
            3 -> {
                val h = parts[0].toIntOrNull() ?: return null
                val m = parts[1].toIntOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                ((h * 3600.0 + m * 60.0 + sec) * 1000.0).toLong()
            }
            else -> null
        }
    }

    private fun normalizeSpaces(text: String): String {
        return text.replace(MULTILINE_WS_REGEX, " ").replace(MULTI_SPACE_REGEX, " ")
    }
}
