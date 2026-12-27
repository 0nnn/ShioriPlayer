package com.asahi.shiori.data.repository

import android.net.Uri
import com.asahi.shiori.data.local.dao.FavoriteDao
import com.asahi.shiori.data.local.dao.PlaylistDao
import com.asahi.shiori.data.local.entity.FavoriteEntity
import com.asahi.shiori.data.local.entity.PlaylistEntity
import com.asahi.shiori.data.local.entity.TrackEntity
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.Track
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepository @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val favoriteDao: FavoriteDao,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    val playlists: StateFlow<List<Playlist>> = playlistDao.observePlaylistsWithMeta()
        .map { rows ->
            rows.map { row ->
                Playlist(
                    id = row.id,
                    name = row.name,
                    coverUri = row.coverUri?.takeIf { it.isNotBlank() }?.let(Uri::parse),
                    trackCount = row.trackCount,
                    createdAtMs = row.createdAtMs
                )
            }
        }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    val favoriteUris: StateFlow<Set<String>> = favoriteDao.observeFavoriteUriList()
        .map { it.toSet() }
        .stateIn(appScope, SharingStarted.Eagerly, emptySet())

    val favoriteTracks: StateFlow<List<Track>> = favoriteDao.observeFavoriteTracks()
        .map { entities -> entities.map(TrackEntity::toDomain) }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        playlistDao.observeTracksForPlaylist(playlistId)
            .map { entities -> entities.map(TrackEntity::toDomain) }

    suspend fun createPlaylist(name: String): Long = withContext(ioDispatcher) {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Playlist name cannot be blank" }
        playlistDao.createPlaylist(PlaylistEntity(name = clean, createdAtMs = System.currentTimeMillis()))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) = withContext(ioDispatcher) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            playlistDao.renamePlaylist(playlistId, clean)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(ioDispatcher) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackUri: String) = withContext(ioDispatcher) {
        playlistDao.addTrackToPlaylist(playlistId, trackUri, System.currentTimeMillis())
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackUri: String) = withContext(ioDispatcher) {
        playlistDao.removeTrackFromPlaylist(playlistId, trackUri)
    }

    suspend fun toggleFavorite(trackUri: String): Boolean = withContext(ioDispatcher) {
        val exists = favoriteDao.isFavorite(trackUri)
        if (exists) {
            favoriteDao.removeFavorite(trackUri)
            false
        } else {
            favoriteDao.addFavorite(FavoriteEntity(trackUri, System.currentTimeMillis()))
            true
        }
    }

    fun isFavoriteNow(trackUri: String): Boolean = favoriteUris.value.contains(trackUri)
}
