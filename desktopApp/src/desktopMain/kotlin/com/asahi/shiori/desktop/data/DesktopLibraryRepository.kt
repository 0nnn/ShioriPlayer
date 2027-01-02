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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class DesktopLibraryCacheSnapshot(
    val version: Int = 1,
    val folders: List<String> = emptyList(),
    val excludeUnderOneMinute: Boolean = false,
    val readEmbeddedCover: Boolean = true,
    val tracks: List<ScannedDesktopTrack> = emptyList()
)

/**
 * Desktop local music library repository implementing [LibraryPort].
 * Hydrates instantly from a local JSON index cache on startup, then reconciles configured
 * directories asynchronously with [DesktopAudioScanner] and shared-core [LibraryAggregator].
 */
class DesktopLibraryRepository(
    private val settingsStore: DesktopSettingsStore,
    private val scanner: DesktopAudioScanner,
    scope: CoroutineScope,
    private val indexCacheFile: File? = null
) : LibraryPort {

    private val cacheJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _allScanned = MutableStateFlow<List<ScannedDesktopTrack>>(emptyList())
    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val scanMutex = Mutex()
    private val historyEventDeduplicator = com.asahi.shiori.playback.ListeningHistoryEventDeduplicator()

    suspend fun initializeLibrary() = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val cached = indexCacheFile?.let(::loadCacheIntoState) == true
            if (!cached || settingsStore.settings.value.refreshEveryTime) scan()
        }
    }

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

    override val favoriteUris: StateFlow<Set<String>> = settingsStore.config
        .map { it.favoriteTrackUris.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, settingsStore.config.value.favoriteTrackUris.toSet())

    override val playlists: StateFlow<List<MediaPlaylist>> = combine(
        tracks,
        settingsStore.config
    ) { visibleTracks, cfg ->
        val byUri = visibleTracks.associateBy { it.uri }
        cfg.playlists.map { record ->
            val resolved = record.trackUris.mapNotNull { byUri[it] }
            MediaPlaylist(
                id = record.id,
                name = record.name,
                coverUri = resolved.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                trackCount = resolved.size,
                createdAtMs = record.createdAtMs
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val recentlyPlayed: StateFlow<List<MediaTrack>> = combine(
        tracks,
        settingsStore.config
    ) { visibleTracks, cfg ->
        val byUri = visibleTracks.associateBy { it.uri }
        cfg.recentTrackUris.mapNotNull { byUri[it] }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override suspend fun refreshLibrary(): Int = withContext(Dispatchers.IO) {
        scanMutex.withLock { scan() }
    }

    private fun scan(): Int {
        _isScanning.value = true
        try {
            val cfg = settingsStore.config.value
            val scanned = scanner.scanFolders(
                roots = cfg.musicFolders,
                readEmbeddedCover = cfg.appSettings.readEmbeddedCover,
                excludeUnderOneMinute = cfg.appSettings.excludeUnderOneMinute
            )
            _allScanned.value = scanned
            indexCacheFile?.let { file ->
                saveCacheSnapshot(
                    file = file,
                    snapshot = DesktopLibraryCacheSnapshot(
                        folders = cfg.musicFolders,
                        readEmbeddedCover = cfg.appSettings.readEmbeddedCover,
                        excludeUnderOneMinute = cfg.appSettings.excludeUnderOneMinute,
                        tracks = scanned
                    )
                )
            }
            return scanned.size
        } finally {
            _isScanning.value = false
        }
    }

    private fun loadCacheIntoState(file: File): Boolean {
        if (!file.isFile) return false
        val snapshot = runCatching {
            cacheJson.decodeFromString<DesktopLibraryCacheSnapshot>(file.readText())
        }.getOrNull() ?: return false
        val cfg = settingsStore.config.value
        if (snapshot.folders != cfg.musicFolders ||
            snapshot.excludeUnderOneMinute != cfg.appSettings.excludeUnderOneMinute ||
            snapshot.readEmbeddedCover != cfg.appSettings.readEmbeddedCover
        ) return false
        _allScanned.value = snapshot.tracks
        return true
    }

    private fun saveCacheSnapshot(file: File, snapshot: DesktopLibraryCacheSnapshot) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(cacheJson.encodeToString(snapshot), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(cacheJson.encodeToString(snapshot), Charsets.UTF_8)
                tmp.delete()
            }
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

    suspend fun recordRecentPlay(
        trackUri: String,
        event: com.asahi.shiori.playback.ListeningHistoryEvent? = null
    ) {
        if (!settingsStore.settings.value.listenHistoryEnabled) return
        if (event != null && !historyEventDeduplicator.tryAccept(event.eventId)) return
        settingsStore.updateConfig { cfg ->
            val updated = (listOf(trackUri) + cfg.recentTrackUris.filterNot { it == trackUri })
                .take(MAX_HISTORY_ENTRIES)
            cfg.copy(recentTrackUris = updated)
        }
    }

    override suspend fun clearHistory() {
        historyEventDeduplicator.clear()
        settingsStore.updateConfig { cfg ->
            if (cfg.recentTrackUris.isEmpty()) cfg else cfg.copy(recentTrackUris = emptyList())
        }
    }

    override suspend fun toggleFavorite(trackUri: String) {
        settingsStore.updateConfig { cfg ->
            val next = if (trackUri in cfg.favoriteTrackUris) {
                cfg.favoriteTrackUris.filterNot { it == trackUri }
            } else {
                listOf(trackUri) + cfg.favoriteTrackUris
            }
            cfg.copy(favoriteTrackUris = next)
        }
    }

    override suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return -1L
        var createdId = -1L
        settingsStore.updateConfig { cfg ->
            val nextId = ((cfg.playlists.maxOfOrNull { it.id } ?: 0L) + 1L).coerceAtLeast(1L)
            createdId = nextId
            cfg.copy(
                playlists = cfg.playlists + DesktopPlaylistRecord(
                    id = nextId,
                    name = trimmed,
                    trackUris = emptyList(),
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
        return createdId
    }

    override suspend fun renamePlaylist(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        settingsStore.updateConfig { cfg ->
            cfg.copy(
                playlists = cfg.playlists.map { p ->
                    if (p.id == id) p.copy(name = trimmed) else p
                }
            )
        }
    }

    override suspend fun deletePlaylist(id: Long) {
        settingsStore.updateConfig { cfg ->
            cfg.copy(playlists = cfg.playlists.filterNot { it.id == id })
        }
    }

    override suspend fun addTrackToPlaylist(playlistId: Long, trackUri: String) {
        settingsStore.updateConfig { cfg ->
            cfg.copy(
                playlists = cfg.playlists.map { p ->
                    if (p.id == playlistId && trackUri !in p.trackUris) {
                        p.copy(trackUris = p.trackUris + trackUri)
                    } else {
                        p
                    }
                }
            )
        }
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackUri: String) {
        settingsStore.updateConfig { cfg ->
            cfg.copy(
                playlists = cfg.playlists.map { p ->
                    if (p.id == playlistId) {
                        p.copy(trackUris = p.trackUris.filterNot { it == trackUri })
                    } else {
                        p
                    }
                }
            )
        }
    }

    override fun tracksForPlaylist(playlistId: Long): List<MediaTrack> {
        val record = settingsStore.config.value.playlists.firstOrNull { it.id == playlistId } ?: return emptyList()
        val byUri = tracks.value.associateBy { it.uri }
        return record.trackUris.mapNotNull { byUri[it] }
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

    companion object {
        const val MAX_HISTORY_ENTRIES = 100
    }
}
