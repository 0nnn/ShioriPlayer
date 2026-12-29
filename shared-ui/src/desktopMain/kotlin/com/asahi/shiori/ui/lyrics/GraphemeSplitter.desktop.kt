package com.asahi.shiori.ui.lyrics

import java.text.BreakIterator

actual fun splitGraphemeRanges(text: String): List<IntRange> {
    if (text.isEmpty()) return emptyList()
    val breaker = BreakIterator.getCharacterInstance()
    breaker.setText(text)
    val result = ArrayList<IntRange>(text.length)
    var start = breaker.first()
    var end = breaker.next()
    while (end != BreakIterator.DONE) {
        result.add(start until end)
        start = end
        end = breaker.next()
    }
    return result
}
