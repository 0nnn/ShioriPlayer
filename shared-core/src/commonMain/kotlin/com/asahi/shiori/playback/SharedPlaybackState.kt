package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics

/**
 * Platform-agnostic repeat mode matching Media3's `Player.REPEAT_MODE_*` numeric values (`0`, `1`, `2`).
 */
enum class RepeatMode(val code: Int) {
    OFF(0),
    ONE(1),
    ALL(2);

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        fun fromCode(code: Int): RepeatMode = entries.firstOrNull { it.code == code } ?: OFF
    }
}

/**
 * Platform-agnostic playback state snapshot consumed by shared UI across Desktop and Android.
 */
data class SharedPlaybackState(
    val currentTrack: MediaTrack? = null,
    val queue: List<MediaTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playOrderIndices: List<Int> = emptyList(),
    val lyrics: ParsedLyrics = ParsedLyrics.EMPTY,
    val activeLyricIndex: Int = -1,
    val audioQuality: AudioQuality = AudioQuality(),
    val volume: Float = 1f,
    val isConnected: Boolean = false
)

/**
 * Finds the active lyric line index for [positionMs] using O(log N) binary search.
 * Returns `-1` when [lines] is empty or [positionMs] precedes the first line.
 */
fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    if (positionMs < lines[0].startMs) return -1

    var low = 0
    var high = lines.lastIndex
    var result = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].startMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}
