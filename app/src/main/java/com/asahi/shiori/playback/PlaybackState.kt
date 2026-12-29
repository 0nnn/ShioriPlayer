package com.asahi.shiori.playback

import androidx.compose.runtime.Immutable
import androidx.media3.common.Player
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Track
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
