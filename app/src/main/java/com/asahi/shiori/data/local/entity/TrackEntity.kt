package com.asahi.shiori.data.local.entity

import android.net.Uri
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.asahi.shiori.domain.model.DisplayDefaults
import com.asahi.shiori.domain.model.Track

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["album"]),
        Index(value = ["folderPath"])
    ]
)
data class TrackEntity(
    @PrimaryKey val mediaId: String,
    val uri: String,
    val contentPath: String?,
    val mimeType: String?,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String?,
    val artworkUri: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val cdTrackNumber: Int?,
    val genre: String?,
    val year: Int?,
    val durationMs: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val folderPath: String,
    val folderName: String,
    val artistId: Long?,
    val albumId: Long?,
    val composer: String?,
    val writer: String?,
    val author: String?,
    val compilation: String?,
    val replayGainTrackGainDb: Float? = null,
    val replayGainTrackPeak: Float? = null,
    val replayGainAlbumGainDb: Float? = null,
    val replayGainAlbumPeak: Float? = null,
    val tagMetadataScanned: Boolean = false
) {
    fun toDomain(): Track {
        val artistList = Track.splitArtists(artist)
        return Track(
            id = mediaId,
            uri = Uri.parse(uri),
            contentPath = contentPath,
            mimeType = mimeType,
            title = title.ifBlank { DisplayDefaults.UNKNOWN_TITLE },
            artist = Track.formatArtists(artistList),
            artistList = artistList,
            album = album.ifBlank { DisplayDefaults.UNKNOWN_ALBUM },
            albumArtist = albumArtist,
            artworkUri = artworkUri?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            trackNumber = trackNumber,
            discNumber = discNumber,
            cdTrackNumber = cdTrackNumber,
            genre = genre,
            year = year,
            durationMs = durationMs,
            dateAddedSec = dateAddedSec,
            dateModifiedSec = dateModifiedSec,
            folderPath = folderPath,
            folderName = folderName,
            artistId = artistId,
            albumId = albumId,
            composer = composer,
            writer = writer,
            author = author,
            compilation = compilation,
            replayGainTrackGainDb = replayGainTrackGainDb,
            replayGainTrackPeak = replayGainTrackPeak,
            replayGainAlbumGainDb = replayGainAlbumGainDb,
            replayGainAlbumPeak = replayGainAlbumPeak
        )
    }

    companion object {
        fun fromDomain(track: Track, tagMetadataScanned: Boolean = false): TrackEntity = TrackEntity(
            mediaId = track.id.ifBlank { track.uri.toString() },
            uri = track.uri.toString(),
            contentPath = track.contentPath,
            mimeType = track.mimeType,
            title = track.title,
            artist = track.artist,
            album = track.album,
            albumArtist = track.albumArtist,
            artworkUri = track.artworkUri?.toString(),
            trackNumber = track.trackNumber,
            discNumber = track.discNumber,
            cdTrackNumber = track.cdTrackNumber,
            genre = track.genre,
            year = track.year,
            durationMs = track.durationMs,
            dateAddedSec = track.dateAddedSec,
            dateModifiedSec = track.dateModifiedSec,
            folderPath = track.folderPath,
            folderName = track.folderName,
            artistId = track.artistId,
            albumId = track.albumId,
            composer = track.composer,
            writer = track.writer,
            author = track.author,
            compilation = track.compilation,
            replayGainTrackGainDb = track.replayGainTrackGainDb,
            replayGainTrackPeak = track.replayGainTrackPeak,
            replayGainAlbumGainDb = track.replayGainAlbumGainDb,
            replayGainAlbumPeak = track.replayGainAlbumPeak,
            tagMetadataScanned = tagMetadataScanned
        )
    }
}
