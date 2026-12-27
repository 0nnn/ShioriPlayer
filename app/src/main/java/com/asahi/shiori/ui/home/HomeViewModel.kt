package com.asahi.shiori.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asahi.shiori.data.repository.HistoryRepository
import com.asahi.shiori.data.repository.MusicRepository
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val historyRepository: HistoryRepository,
    settingsRepository: SettingsRepository,
    private val playbackController: PlaybackController
) : ViewModel() {

    private val _recommendations = MutableStateFlow<List<Track>>(emptyList())
    val recommendations: StateFlow<List<Track>> = _recommendations.asStateFlow()

    val recentTracks: StateFlow<List<Track>> = historyRepository.recentTracks
    val isScanning: StateFlow<Boolean> = musicRepository.isScanning
    val hasTracks: StateFlow<Boolean> = musicRepository.tracks
        .map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, musicRepository.tracks.value.isNotEmpty())

    val listenHistoryEnabled: StateFlow<Boolean> = settingsRepository.settings
        .map { it.listenHistoryEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.settings.value.listenHistoryEnabled)

    init {
        viewModelScope.launch {
            musicRepository.tracks.collect { allTracks ->
                if (allTracks.isEmpty()) {
                    _recommendations.value = emptyList()
                } else {
                    val existingUris = allTracks.mapTo(HashSet(allTracks.size)) { it.uri }
                    val validCurrent = _recommendations.value.filter { it.uri in existingUris }
                    val targetCount = minOf(5, allTracks.size)
                    if (validCurrent.size < targetCount) {
                        val existingRecUris = validCurrent.mapTo(HashSet()) { it.uri }
                        val extras = allTracks
                            .filter { it.uri !in existingRecUris }
                            .shuffled()
                            .take(targetCount - validCurrent.size)
                        _recommendations.value = validCurrent + extras
                    } else if (validCurrent.size != _recommendations.value.size) {
                        _recommendations.value = validCurrent
                    }
                }
            }
        }
    }

    fun refreshRecommendations() {
        val current = musicRepository.tracks.value
        if (current.isNotEmpty()) {
            _recommendations.value = current.shuffled().take(5)
        }
    }

    fun playTrack(track: Track, queue: List<Track>) {
        playbackController.playTrack(track, queue)
    }
}
