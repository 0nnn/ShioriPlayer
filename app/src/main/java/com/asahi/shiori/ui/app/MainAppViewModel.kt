package com.asahi.shiori.ui.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asahi.shiori.data.repository.MusicRepository
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.playback.PlaybackController
import com.asahi.shiori.playback.PlaybackUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainAppViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val musicRepository: MusicRepository,
    private val playbackController: PlaybackController
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val isSettingsLoaded: StateFlow<Boolean> = settingsRepository.isLoaded
    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val isScanning: StateFlow<Boolean> = musicRepository.isScanning

    private var hasCheckedStartupScan = false

    fun onPermissionsGranted(forceScan: Boolean = false) {
        if (!forceScan && hasCheckedStartupScan) return
        hasCheckedStartupScan = true
        viewModelScope.launch {
            val loadedSettings = settingsRepository.readSettingsOnce()
            val shouldScan = forceScan ||
                musicRepository.getTrackCount() == 0 ||
                loadedSettings.refreshEveryTime
            if (shouldScan) {
                musicRepository.scanLibrary()
            }
        }
    }

    fun saveScreenCorner(cornerDp: Int) {
        viewModelScope.launch {
            settingsRepository.setScreenCornerDp(cornerDp.coerceIn(0, 130))
            settingsRepository.setScreenCornerSet(true)
        }
    }

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun seekToNext() = playbackController.seekToNext()
}
