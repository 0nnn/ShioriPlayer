package com.asahi.shiori.desktop.data

import com.asahi.shiori.domain.LibraryAggregator
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Folder
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.port.LibraryPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Desktop local music library repository implementing [LibraryPort].
 * Scans configured local directories with [DesktopAudioScanner] and computes albums, artists,
 * folders, and search results through shared-core [LibraryAggregator].
 */
class DesktopLibraryRepository(
    private val settingsStore: DesktopSettingsStore,
    private val scanner: DesktopAudioScanner,
    scope: CoroutineScope
) : LibraryPort {

    private val _allScanned = MutableStateFlow<List<ScannedDesktopTrack>>(emptyList())
    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    val qualityByUri: StateFlow<Map<String, AudioQuality>> = _allScanned
        .map { list -> list.associate { it.track.uri to it.quality } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    override val tracks: StateFlow<List<MediaTrack>> = combine(
        _allScanned,
        settingsStore.config
    ) { scanned, cfg ->
        val hidden = cfg.hiddenFolders.toSet()
        scanned.map { it.track }.filter { it.folderPath !in hidden }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val albums: StateFlow<List<MediaAlbum>> = tracks
        .map(LibraryAggregator::aggregateAlbums)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val artists: StateFlow<List<MediaArtist>> = tracks
        .map(LibraryAggregator::aggregateArtists)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val folders: StateFlow<List<Folder>> = combine(
        _allScanned,
        settingsStore.config
    ) { scanned, cfg ->
        LibraryAggregator.aggregateFolders(
            allTracks = scanned.map { it.track },
            hiddenPaths = cfg.hiddenFolders.toSet()
        )
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val playlists: StateFlow<List<MediaPlaylist>> = MutableStateFlow(emptyList())

    override val recentlyPlayed: StateFlow<List<MediaTrack>> = combine(
        tracks,
        settingsStore.config
    ) { visibleTracks, cfg ->
        val byUri = visibleTracks.associateBy { it.uri }
        cfg.recentTrackUris.mapNotNull { byUri[it] }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override suspend fun refreshLibrary(): Int = withContext(Dispatchers.IO) {
        if (_isScanning.value) return@withContext tracks.value.size
        _isScanning.value = true
        try {
            val cfg = settingsStore.config.value
            val scanned = scanner.scanFolders(
                roots = cfg.musicFolders,
                excludeUnderOneMinute = cfg.excludeUnderOneMinute
            )
            _allScanned.value = scanned
            scanned.size
        } finally {
            _isScanning.value = false
        }
    }

    suspend fun addMusicFolder(folder: File): Int {
        if (!folder.exists() || !folder.isDirectory) return tracks.value.size
        val canonical = runCatching { folder.canonicalPath }.getOrElse { folder.absolutePath }
        settingsStore.updateConfig { cfg ->
            if (canonical in cfg.musicFolders) cfg else cfg.copy(musicFolders = cfg.musicFolders + canonical)
        }
        return refreshLibrary()
    }

    suspend fun removeMusicFolder(path: String): Int {
        settingsStore.updateConfig { cfg ->
            cfg.copy(
                musicFolders = cfg.musicFolders.filterNot { it == path },
                hiddenFolders = cfg.hiddenFolders.filterNot { it == path }
            )
        }
        return refreshLibrary()
    }

    suspend fun recordRecentPlay(trackUri: String) {
        settingsStore.updateConfig { cfg ->
            val updated = (listOf(trackUri) + cfg.recentTrackUris.filterNot { it == trackUri }).take(50)
            cfg.copy(recentTrackUris = updated)
        }
    }

    override suspend fun setFolderHidden(path: String, hidden: Boolean) {
        settingsStore.updateConfig { cfg ->
            val next = if (hidden) {
                (cfg.hiddenFolders + path).distinct()
            } else {
                cfg.hiddenFolders.filterNot { it == path }
            }
            cfg.copy(hiddenFolders = next)
        }
    }

    override fun searchTracks(query: String): List<MediaTrack> {
        return LibraryAggregator.searchTracks(tracks.value, query)
    }

    fun qualityFor(uri: String): AudioQuality = qualityByUri.value[uri] ?: AudioQuality()
}
