package com.asahi.shiori.domain

import com.asahi.shiori.domain.model.Folder
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.SongSortOrder

/**
 * Pure Kotlin library grouping, sorting, and search algorithms shared identically across
 * Android and Desktop (Windows / Linux).
 */
object LibraryAggregator {

    fun aggregateAlbums(tracks: List<MediaTrack>): List<MediaAlbum> {
        return tracks.groupBy { it.album }
            .map { (name, items) ->
                MediaAlbum(
                    name = name,
                    artist = items.firstOrNull()?.albumArtist
                        ?.takeIf { it.isNotBlank() }
                        ?: items.firstOrNull()?.artist.orEmpty(),
                    artworkUri = items.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                    trackCount = items.size,
                    totalDurationMs = items.sumOf { it.durationMs }
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun aggregateArtists(tracks: List<MediaTrack>): List<MediaArtist> {
        val grouped = LinkedHashMap<String, MutableList<MediaTrack>>()
        for (track in tracks) {
            for (artist in track.artistList) {
                grouped.getOrPut(artist) { ArrayList() }.add(track)
            }
        }
        return grouped.map { (name, items) ->
            MediaArtist(
                name = name,
                artworkUri = items.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                trackCount = items.size
            )
        }.sortedBy { it.name.lowercase() }
    }

    fun aggregateFolders(
        allTracks: List<MediaTrack>,
        hiddenPaths: Set<String> = emptySet()
    ): List<Folder> {
        return allTracks.groupBy { it.folderPath }
            .filterKeys { it.isNotBlank() }
            .map { (path, items) ->
                val normalizedName = items.first().folderName.ifBlank {
                    path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
                }
                Folder(
                    name = normalizedName,
                    path = path,
                    trackCount = items.size,
                    isHidden = path in hiddenPaths
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun sortTracks(
        tracks: List<MediaTrack>,
        order: SongSortOrder,
        descending: Boolean = false
    ): List<MediaTrack> {
        val sorted = when (order) {
            SongSortOrder.TITLE -> tracks.sortedWith(
                compareBy<MediaTrack> { it.title.lowercase() }.thenBy { it.artist.lowercase() }
            )
            SongSortOrder.DURATION -> tracks.sortedWith(
                compareBy<MediaTrack> { it.durationMs }.thenBy { it.title.lowercase() }
            )
            SongSortOrder.ARTIST -> tracks.sortedWith(
                compareBy<MediaTrack> { it.artist.lowercase() }
                    .thenBy { it.album.lowercase() }
                    .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            )
            SongSortOrder.MODIFIED_DATE -> tracks.sortedWith(
                compareBy<MediaTrack> { it.dateModifiedSec }.thenBy { it.title.lowercase() }
            )
        }
        return if (descending) sorted.asReversed() else sorted
    }

    fun searchTracks(tracks: List<MediaTrack>, rawQuery: String): List<MediaTrack> {
        val tokens = rawQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return tracks
        return tracks.filter { track ->
            val haystack = buildString {
                append(track.title.lowercase())
                append(' ')
                append(track.artist.lowercase())
                append(' ')
                append(track.album.lowercase())
                if (!track.albumArtist.isNullOrBlank()) {
                    append(' ')
                    append(track.albumArtist.lowercase())
                }
            }
            tokens.all { token -> haystack.contains(token) }
        }
    }

    fun tracksForAlbum(tracks: List<MediaTrack>, albumName: String): List<MediaTrack> {
        return tracks.filter { it.album == albumName }
            .sortedWith(
                compareBy<MediaTrack> { it.discNumber ?: 1 }
                    .thenBy { it.trackNumber ?: Int.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )
    }

    fun tracksForArtist(tracks: List<MediaTrack>, artistName: String): List<MediaTrack> {
        return tracks.filter { artistName in it.artistList || it.artist == artistName }
            .sortedWith(
                compareBy<MediaTrack> { it.album.lowercase() }
                    .thenBy { it.discNumber ?: 1 }
                    .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            )
    }

    fun tracksForFolder(tracks: List<MediaTrack>, folderPath: String): List<MediaTrack> {
        return tracks.filter { it.folderPath == folderPath }
            .sortedBy { it.title.lowercase() }
    }
}
