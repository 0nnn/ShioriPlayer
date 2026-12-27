package com.asahi.shiori.playback

import androidx.compose.runtime.Immutable
import androidx.media3.common.Player
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics

@Immutable
data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val playOrderIndices: List<Int> = emptyList(),
    val lyrics: ParsedLyrics = ParsedLyrics.EMPTY,
    val activeLyricIndex: Int = -1,
    val audioQuality: AudioQuality = AudioQuality(),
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
