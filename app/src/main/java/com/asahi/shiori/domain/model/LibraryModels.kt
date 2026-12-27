package com.asahi.shiori.domain.model

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Album(
    val name: String,
    val artist: String,
    val artworkUri: Uri? = null,
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L
)

@Immutable
data class Artist(
    val name: String,
    val artworkUri: Uri? = null,
    val trackCount: Int = 0
)

@Immutable
data class Folder(
    val name: String,
    val path: String,
    val trackCount: Int = 0,
    val isHidden: Boolean = false
)

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val coverUri: Uri? = null,
    val trackCount: Int = 0,
    val createdAtMs: Long = 0L
)

@Immutable
data class PlayHistoryEntry(
    val trackUri: String,
    val playedAtMs: Long
)

@Immutable
data class AudioQuality(
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val isDolby: Boolean = false,
    val mimeType: String? = null
) {
    val isHiRes: Boolean
        get() = sampleRateHz > 48_000 || bitrateKbps >= 1411

    val isLossless: Boolean
        get() = mimeType?.contains("flac", ignoreCase = true) == true ||
            mimeType?.contains("alac", ignoreCase = true) == true ||
            mimeType?.contains("wav", ignoreCase = true) == true ||
            mimeType?.contains("x-wav", ignoreCase = true) == true ||
            mimeType?.contains("aiff", ignoreCase = true) == true ||
            bitrateKbps >= 700
}

@Immutable
data class TrackTagDetails(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: String? = null,
    val genre: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null
)
