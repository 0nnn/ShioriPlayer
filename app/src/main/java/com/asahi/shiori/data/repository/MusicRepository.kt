package com.asahi.shiori.data.repository

import com.asahi.shiori.data.local.dao.QueueDao
import com.asahi.shiori.data.local.dao.TrackDao
import com.asahi.shiori.data.local.entity.HiddenFolderEntity
import com.asahi.shiori.data.local.entity.TrackEntity
import com.asahi.shiori.data.scanner.MediaStoreScanner
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.Album
import com.asahi.shiori.domain.model.Artist
import com.asahi.shiori.domain.model.Folder
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.Track
import com.github.promeg.pinyinhelper.Pinyin
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val queueDao: QueueDao,
    private val scanner: MediaStoreScanner,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    val tracks: StateFlow<List<Track>> = trackDao.observeVisibleTracks()
        .map { entities -> entities.map(TrackEntity::toDomain) }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    val albums: StateFlow<List<Album>> = tracks
        .map { list -> aggregateAlbums(list) }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    val artists: StateFlow<List<Artist>> = tracks
        .map { list -> aggregateArtists(list) }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    val folders: StateFlow<List<Folder>> = combine(
        trackDao.observeAllTracks().map { list -> list.map(TrackEntity::toDomain) },
        trackDao.observeHiddenFolders()
    ) { allTracks, hiddenPaths ->
        val hiddenSet = hiddenPaths.toSet()
        aggregateFolders(allTracks, hiddenSet)
    }.stateIn(appScope, SharingStarted.Eagerly, emptyList())

    fun observeTracksForAlbum(albumName: String): Flow<List<Track>> = tracks.map { list ->
        list.filter { it.album == albumName }
            .sortedWith(compareBy({ it.discNumber ?: 1 }, { it.trackNumber ?: Int.MAX_VALUE }, { it.title }))
    }

    fun observeTracksForArtist(artistName: String): Flow<List<Track>> = tracks.map { list ->
        list.filter { it.artistList.contains(artistName) }
    }

    fun observeTracksForFolder(folderPath: String): Flow<List<Track>> =
        trackDao.observeAllTracks().map { list ->
            list.asSequence()
                .filter { it.folderPath == folderPath }
                .map(TrackEntity::toDomain)
                .toList()
        }

    suspend fun getAllTracksOnce(): List<Track> = withContext(ioDispatcher) {
        trackDao.getAllTracksOnce().map(TrackEntity::toDomain)
    }

    suspend fun getSavedQueue(): List<Track> = withContext(ioDispatcher) {
        queueDao.getQueueTracks().map(TrackEntity::toDomain)
    }

    suspend fun saveQueue(trackList: List<Track>) = withContext(ioDispatcher) {
        queueDao.replaceQueue(trackList.map { it.uri.toString() })
    }

    suspend fun scanLibrary(): Int = withContext(ioDispatcher) {
        if (_isScanning.value) return@withContext tracks.value.size
        _isScanning.value = true
        try {
            val currentSettings = settingsRepository.settings.value
            val existingById = trackDao.getAllTracksOnce().associateBy { it.mediaId }
            val scannedEntities = scanner.scanTracks(
                excludeUnderOneMinute = currentSettings.excludeUnderOneMinute,
                readEmbeddedCover = currentSettings.readEmbeddedCover,
                existingById = existingById
            )
            val scannedIds = scannedEntities.mapTo(HashSet(scannedEntities.size)) { it.mediaId }
            val removedIds = existingById.keys.filter { it !in scannedIds }
            val upserts = scannedEntities.filter { existingById[it.mediaId] != it }
            if (upserts.isNotEmpty() || removedIds.isNotEmpty()) {
                trackDao.syncTracksIncremental(upserts = upserts, removedIds = removedIds)
            }
            scannedEntities.size
        } finally {
            _isScanning.value = false
        }
    }

    suspend fun setFolderHidden(path: String, hidden: Boolean) = withContext(ioDispatcher) {
        if (hidden) {
            trackDao.insertHiddenFolder(HiddenFolderEntity(path))
        } else {
            trackDao.deleteHiddenFolder(path)
        }
    }

    suspend fun getTrackCount(): Int = withContext(ioDispatcher) {
        trackDao.countTracks()
    }

    companion object {
        fun aggregateAlbums(tracks: List<Track>): List<Album> {
            return tracks.groupBy { it.album }
                .map { (name, items) ->
                    Album(
                        name = name,
                        artist = items.firstOrNull()?.albumArtist
                            ?.takeIf { it.isNotBlank() }
                            ?: items.firstOrNull()?.artist.orEmpty(),
                        artworkUri = items.firstOrNull { it.artworkUri != null }?.artworkUri,
                        trackCount = items.size,
                        totalDurationMs = items.sumOf { it.durationMs }
                    )
                }
                .sortedBy { sortKey(it.name) }
        }

        fun aggregateArtists(tracks: List<Track>): List<Artist> {
            val grouped = LinkedHashMap<String, MutableList<Track>>()
            for (track in tracks) {
                for (artist in track.artistList) {
                    grouped.getOrPut(artist) { ArrayList() }.add(track)
                }
            }
            return grouped.map { (name, items) ->
                Artist(
                    name = name,
                    artworkUri = items.firstOrNull { it.artworkUri != null }?.artworkUri,
                    trackCount = items.size
                )
            }.sortedBy { sortKey(it.name) }
        }

        fun aggregateFolders(allTracks: List<Track>, hiddenPaths: Set<String>): List<Folder> {
            return allTracks.groupBy { it.folderPath }
                .filterKeys { it.isNotBlank() }
                .map { (path, items) ->
                    Folder(
                        name = items.first().folderName.ifBlank { path.substringAfterLast('/') },
                        path = path,
                        trackCount = items.size,
                        isHidden = path in hiddenPaths
                    )
                }
                .sortedBy { it.name.lowercase(Locale.getDefault()) }
        }

        fun sortTracks(
            tracks: List<Track>,
            order: SongSortOrder,
            descending: Boolean
        ): List<Track> {
            val sorted = when (order) {
                SongSortOrder.TITLE -> tracks.sortedBy { sortKey(it.title) }
                SongSortOrder.ARTIST -> tracks.sortedBy { sortKey(it.artist) }
                SongSortOrder.DURATION -> tracks.sortedBy { it.durationMs }
                SongSortOrder.MODIFIED_DATE -> tracks.sortedBy { it.dateModifiedSec }
            }
            return if (descending) sorted.reversed() else sorted
        }

        internal fun sortKey(raw: String): String {
            if (raw.isEmpty()) return ""
            return buildString(raw.length * 2) {
                for (ch in raw) {
                    val py = runCatching { Pinyin.toPinyin(ch) }.getOrNull()
                    if (!py.isNullOrEmpty()) {
                        append(py.uppercase(Locale.US))
                    } else {
                        append(ch.uppercaseChar())
                    }
                }
            }
        }
    }
}
