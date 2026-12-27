package com.asahi.shiori.domain.model

import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

object DisplayDefaults {
    const val UNKNOWN_ARTIST = "Unknown Artist"
    const val UNKNOWN_TITLE = "Unknown Work"
    const val UNKNOWN_ALBUM = "Unknown Album"
}

@Immutable
data class Track(
    val id: String,
    val uri: Uri,
    val contentPath: String? = null,
    val mimeType: String? = null,
    val title: String,
    val artist: String,
    val artistList: List<String>,
    val album: String,
    val albumArtist: String? = null,
    val artworkUri: Uri? = null,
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
) {
    fun toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            artistId?.let { putLong(EXTRA_ARTIST_ID, it) }
            albumId?.let { putLong(EXTRA_ALBUM_ID, it) }
            author?.let { putString(EXTRA_AUTHOR, it) }
            putLong(EXTRA_DURATION_MS, durationMs)
            putLong(EXTRA_ADD_DATE_SEC, dateAddedSec)
            putLong(EXTRA_MODIFIED_DATE_SEC, dateModifiedSec)
            cdTrackNumber?.let { putInt(EXTRA_CD_TRACK_NUMBER, it) }
            contentPath?.let { putString(EXTRA_CONTENT_PATH, it) }
            putString(EXTRA_FOLDER_PATH, folderPath)
            putString(EXTRA_FOLDER_NAME, folderName)
            replayGainTrackGainDb?.let { putFloat(EXTRA_RG_TRACK_GAIN, it) }
            replayGainTrackPeak?.let { putFloat(EXTRA_RG_TRACK_PEAK, it) }
            replayGainAlbumGainDb?.let { putFloat(EXTRA_RG_ALBUM_GAIN, it) }
            replayGainAlbumPeak?.let { putFloat(EXTRA_RG_ALBUM_PEAK, it) }
        }
        return MediaItem.Builder()
            .setMediaId(id.ifBlank { uri.toString() })
            .setUri(uri)
            .setMimeType(mimeType)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist)
                    .setArtworkUri(artworkUri)
                    .setTrackNumber(trackNumber)
                    .setDiscNumber(discNumber)
                    .setGenre(genre)
                    .setReleaseYear(year)
                    .setComposer(composer)
                    .setWriter(writer)
                    .setCompilation(compilation)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    companion object {
        const val EXTRA_ARTIST_ID = "ArtistId"
        const val EXTRA_ALBUM_ID = "AlbumId"
        const val EXTRA_AUTHOR = "Author"
        const val EXTRA_DURATION_MS = "Duration"
        const val EXTRA_ADD_DATE_SEC = "AddDate"
        const val EXTRA_MODIFIED_DATE_SEC = "ModifiedDate"
        const val EXTRA_CD_TRACK_NUMBER = "CdTrackNumber"
        const val EXTRA_CONTENT_PATH = "ContentPath"
        const val EXTRA_FOLDER_PATH = "FolderPath"
        const val EXTRA_FOLDER_NAME = "FolderName"
        const val EXTRA_RG_TRACK_GAIN = "RgTrackGainDb"
        const val EXTRA_RG_TRACK_PEAK = "RgTrackPeak"
        const val EXTRA_RG_ALBUM_GAIN = "RgAlbumGainDb"
        const val EXTRA_RG_ALBUM_PEAK = "RgAlbumPeak"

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
}
