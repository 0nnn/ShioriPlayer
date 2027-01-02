package com.asahi.shiori.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asahi.shiori.data.repository.HistoryRepository
import com.asahi.shiori.data.repository.MusicRepository
import com.asahi.shiori.data.repository.PlaylistRepository
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.domain.model.Album
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Artist
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.playback.PlaybackController
import com.asahi.shiori.playback.resolvePlaybackQueueForSelection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    historyRepository: HistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackController: PlaybackController
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings

    val sortedTracks: StateFlow<List<Track>> = combine(
        musicRepository.tracks,
        settingsRepository.settings.map { it.songSortOrder to it.sortDescending }
    ) { tracks, (order, desc) ->
        MusicRepository.sortTracks(tracks, order, desc)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val albums: StateFlow<List<Album>> = musicRepository.albums
    val artists: StateFlow<List<Artist>> = musicRepository.artists
    val playlists: StateFlow<List<Playlist>> = playlistRepository.playlists
    val favoriteTracks: StateFlow<List<Track>> = playlistRepository.favoriteTracks
    val recentTracks: StateFlow<List<Track>> = historyRepository.recentTracks

    val currentTrackUri: StateFlow<String?> = playbackController.state
        .map { it.currentTrack?.uri?.toString() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun observeAlbumTracks(albumName: String): Flow<List<Track>> =
        musicRepository.observeTracksForAlbum(albumName)

    fun observeArtistTracks(artistName: String): Flow<List<Track>> =
        musicRepository.observeTracksForArtist(artistName)

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        playlistRepository.observePlaylistTracks(playlistId)

    fun observeFolderTracks(folderPath: String): Flow<List<Track>> =
        musicRepository.observeTracksForFolder(folderPath)

    fun playTrack(
        track: Track,
        queue: List<Track>,
        allTracks: List<Track> = queue,
        fromSearch: Boolean = false
    ) {
        val effectiveQueue = resolvePlaybackQueueForSelection(
            selectedTrack = track,
            visibleQueue = queue,
            allTracks = allTracks,
            fromSearch = fromSearch,
            searchResultNotAsPlaylist = settings.value.searchResultNotAsPlaylist
        )
        playbackController.playTrack(track, effectiveQueue)
    }

    fun playShuffled(tracks: List<Track>) {
        playbackController.playQueueShuffled(tracks)
    }

    fun setSortOrder(order: SongSortOrder) {
        viewModelScope.launch { settingsRepository.setSongSortOrder(order) }
    }

    fun setSortDescending(descending: Boolean) {
        viewModelScope.launch { settingsRepository.setSortDescending(descending) }
    }

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { playlistRepository.createPlaylist(trimmed) }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { playlistRepository.renamePlaylist(playlistId, trimmed) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.deletePlaylist(playlistId) }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackUri: String) {
        viewModelScope.launch { playlistRepository.removeTrackFromPlaylist(playlistId, trackUri) }
    }

    fun toggleFavorite(trackUri: String) {
        viewModelScope.launch { playlistRepository.toggleFavorite(trackUri) }
    }
}
