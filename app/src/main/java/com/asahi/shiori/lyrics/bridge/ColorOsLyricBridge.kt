package com.asahi.shiori.lyrics.bridge

import com.asahi.shiori.domain.model.DisplayDefaults
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Formats strongly-typed [ParsedLyrics] into ColorOS SystemUI lockscreen `lyricInfo` JSON.
 * Consumes clean `plainText` & `words` directly (zero furigana re-parsing) and uses
 * `kotlinx.serialization.json` so formatting is 100% pure-JVM testable.
 */
@Singleton
class ColorOsLyricBridge @Inject constructor() {

    private val _currentLyricInfoJson = MutableStateFlow<String?>(null)
    val currentLyricInfoJson: StateFlow<String?> = _currentLyricInfoJson.asStateFlow()

    fun clear() {
        _currentLyricInfoJson.value = null
    }

    fun updateSong(track: Track?, lyrics: ParsedLyrics): String? {
        val json = if (track == null || lyrics.isEmpty) {
            null
        } else {
            buildLyricInfoJson(
                songId = track.id.ifBlank { track.uri.toString() },
                title = track.title.ifBlank { DisplayDefaults.UNKNOWN_TITLE },
                artist = track.artist.ifBlank { DisplayDefaults.UNKNOWN_ARTIST },
                lyrics = lyrics
            )
        }
        _currentLyricInfoJson.value = json
        return json
    }

    internal fun buildLyricInfoJson(
        songId: String,
        title: String,
        artist: String,
        lyrics: ParsedLyrics
    ): String? {
        val plainLrc = StringBuilder()
        val rawWordLrc = StringBuilder()
        val transLrc = StringBuilder()
        var hasWordByWord = false

        for (line in lyrics.lines) {
            if (line.isInterlude) continue
            val plainLine = line.plainText.trim()
            if (plainLine.isEmpty()) continue

            val startMs = line.startMs.coerceAtLeast(0L)
            val ts = formatLrcTimestamp(startMs)
            plainLrc.append(ts).append(plainLine).append('\n')

            if (line.isWordTimed && line.words.isNotEmpty()) {
                hasWordByWord = true
                rawWordLrc.append(ts)
                for (word in line.words) {
                    if (word.text.isNotEmpty()) {
                        rawWordLrc.append(formatAngleTimestamp(word.startMs.coerceAtLeast(0L)))
                            .append(word.text)
                    }
                }
                rawWordLrc.append('\n')
            } else {
                rawWordLrc.append(ts).append(plainLine).append('\n')
            }

            val trans = line.translation?.trim()
            if (!trans.isNullOrEmpty()) {
                transLrc.append(ts).append(trans).append('\n')
            }
        }

        if (plainLrc.isEmpty()) return null

        return buildJsonObject {
            put("songName", title.ifBlank { DisplayDefaults.UNKNOWN_TITLE })
            put("artist", artist.ifBlank { DisplayDefaults.UNKNOWN_ARTIST })
            put("songId", songId)
            put("lyricType", 0)
            put("lyric", plainLrc.toString())
            if (hasWordByWord) {
                put("rawLyric", rawWordLrc.toString())
            }
            if (transLrc.isNotEmpty()) {
                put("translationLyric", transLrc.toString())
            }
        }.toString()
    }

    private fun formatLrcTimestamp(ms: Long): String {
        val totalSec = ms / 1000
        return String.format(Locale.US, "[%02d:%02d.%03d]", totalSec / 60, totalSec % 60, ms % 1000)
    }

    private fun formatAngleTimestamp(ms: Long): String {
        val totalSec = ms / 1000
        return String.format(Locale.US, "<%02d:%02d.%03d>", totalSec / 60, totalSec % 60, ms % 1000)
    }
}
