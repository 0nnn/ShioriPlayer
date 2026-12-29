package com.asahi.shiori.domain.model

import kotlinx.serialization.Serializable

object DisplayDefaults {
    const val UNKNOWN_ARTIST = "Unknown Artist"
    const val UNKNOWN_TITLE = "Unknown Work"
    const val UNKNOWN_ALBUM = "Unknown Album"
}

object TrackArtists {
    private val ARTIST_DELIMITERS = listOf("、", "/", "&", ";", "；", ",")

    fun splitArtists(rawArtist: String?): List<String> {
        val trimmed = rawArtist?.trim().orEmpty()
        if (trimmed.isEmpty()) return listOf(DisplayDefaults.UNKNOWN_ARTIST)

        var bestDelimiter: String? = null
        var maxCount = 0
        for (delimiter in ARTIST_DELIMITERS) {
            val count = trimmed.split(delimiter).size - 1
            if (count > maxCount) {
                maxCount = count
                bestDelimiter = delimiter
            }
        }
        val parsed = if (bestDelimiter != null) {
            trimmed.split(bestDelimiter).map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            listOf(trimmed)
        }
        return parsed.ifEmpty { listOf(DisplayDefaults.UNKNOWN_ARTIST) }
    }

    fun formatArtists(artists: List<String>): String {
        return if (artists.isEmpty()) DisplayDefaults.UNKNOWN_ARTIST else artists.joinToString("、")
    }
}

/**
 * Platform-agnostic canonical track representation shared across Android (via adapter)
 * and Desktop (Windows / Linux). URIs are stored as normalized string identifiers
 * (`content://...` on Android, `file:///...` or absolute paths on Desktop).
 */
@Serializable
data class MediaTrack(
    val id: String,
    val uri: String,
    val contentPath: String? = null,
    val mimeType: String? = null,
    val title: String,
    val artist: String,
    val artistList: List<String> = TrackArtists.splitArtists(artist),
    val album: String = DisplayDefaults.UNKNOWN_ALBUM,
    val albumArtist: String? = null,
    val artworkUri: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val cdTrackNumber: Int? = null,
    val genre: String? = null,
    val year: Int? = null,
    val durationMs: Long = 0L,
    val dateAddedSec: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val folderPath: String = "",
    val folderName: String = "",
    val artistId: Long? = null,
    val albumId: Long? = null,
    val composer: String? = null,
    val writer: String? = null,
    val author: String? = null,
    val compilation: String? = null,
    val replayGainTrackGainDb: Float? = null,
    val replayGainTrackPeak: Float? = null,
    val replayGainAlbumGainDb: Float? = null,
    val replayGainAlbumPeak: Float? = null
)

data class MediaAlbum(
    val name: String,
    val artist: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L
)

data class MediaArtist(
    val name: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0
)

data class MediaPlaylist(
    val id: Long,
    val name: String,
    val coverUri: String? = null,
    val trackCount: Int = 0,
    val createdAtMs: Long = 0L
)

data class Folder(
    val name: String,
    val path: String,
    val trackCount: Int = 0,
    val isHidden: Boolean = false
)

data class PlayHistoryEntry(
    val trackUri: String,
    val playedAtMs: Long
)

@Serializable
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

data class TrackTagDetails(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: String? = null,
    val genre: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null
)
