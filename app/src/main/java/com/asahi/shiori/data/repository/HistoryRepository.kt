package com.asahi.shiori.data.repository

import com.asahi.shiori.data.local.dao.HistoryDao
import com.asahi.shiori.data.local.entity.TrackEntity
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.playback.ListeningHistoryEventDeduplicator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HistoryRepository @Inject constructor(
    private val historyDao: HistoryDao,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val eventDeduplicator = ListeningHistoryEventDeduplicator()

    val recentTracks: StateFlow<List<Track>> = historyDao.observeRecentTracks(MAX_HISTORY_ENTRIES)
        .map { entities -> entities.map(TrackEntity::toDomain) }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    suspend fun recordPlay(trackUri: String, eventId: String? = null) = withContext(ioDispatcher) {
        if (!settingsRepository.settings.value.listenHistoryEnabled) return@withContext
        if (eventId != null && !eventDeduplicator.tryAccept(eventId)) return@withContext
        historyDao.recordAndTrim(
            trackUri = trackUri,
            playedAtMs = System.currentTimeMillis(),
            limit = MAX_HISTORY_ENTRIES
        )
    }

    suspend fun clearHistory() = withContext(ioDispatcher) {
        eventDeduplicator.clear()
        historyDao.clearHistory()
    }

    companion object {
        const val MAX_HISTORY_ENTRIES = 100
    }
}
