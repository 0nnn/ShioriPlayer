package com.asahi.shiori.ui.nowplaying

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asahi.shiori.data.repository.PlaylistRepository
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.data.scanner.AudioMetadataReader
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.playback.AudioOutputRepository
import com.asahi.shiori.playback.PlaybackController
import com.asahi.shiori.playback.PlaybackUiState
import com.asahi.shiori.playback.SleepTimerManager
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.playback.TrackActionsHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    private val settingsRepository: SettingsRepository,
    private val playlistRepository: PlaylistRepository,
    private val audioOutputRepository: AudioOutputRepository,
    private val audioMetadataReader: AudioMetadataReader,
    private val trackActionsHelper: TrackActionsHelper,
    private val sleepTimerManager: SleepTimerManager,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val positionMs: StateFlow<Long> = playbackController.positionMs
    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val favoriteUris: StateFlow<Set<String>> = playlistRepository.favoriteUris
    val playlists: StateFlow<List<Playlist>> = playlistRepository.playlists
    val volumeFraction: StateFlow<Float> = audioOutputRepository.volumeFraction
    val activeOutputDevice: StateFlow<String?> = audioOutputRepository.activeExternalDeviceName
    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimerManager.state

    fun startSleepTimer(minutes: Int) = sleepTimerManager.start(minutes)

    fun cancelSleepTimer() = sleepTimerManager.cancel()

    fun currentPositionMs(): Long = playbackController.currentPositionMs()

    fun liveAudioLevel(): Float = playbackController.liveAudioLevel

    fun startOutputObserving() = audioOutputRepository.startObserving()

    fun stopOutputObserving() = audioOutputRepository.stopObserving()

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

    fun seekToNext() = playbackController.seekToNext()

    fun seekToPrevious() = playbackController.seekToPrevious()

    fun playAtIndex(index: Int) = playbackController.playAtIndex(index)

    fun seekToQueueIndex(index: Int) = playbackController.seekToQueueIndex(index)

    fun toggleShuffle() = playbackController.toggleShuffle()

    fun cycleRepeatMode() = playbackController.cycleRepeatMode()

    fun toggleTranslation() {
        viewModelScope.launch {
            settingsRepository.setNowPlayingTranslation(!settings.value.nowPlayingTranslation)
        }
    }

    fun toggleFurigana() {
        viewModelScope.launch {
            settingsRepository.setLyricFuriganaEnabled(!settings.value.lyricFuriganaEnabled)
        }
    }

    fun setVocalActive(active: Boolean) {
        viewModelScope.launch {
            settingsRepository.setVocalSeparationActive(active)
        }
    }

    fun setVocalStrengthLive(strength: Float) = playbackController.setVocalStrengthLive(strength)

    fun commitVocalStrength(strength: Float) {
        val clamped = strength.coerceIn(0f, 1f)
        playbackController.setVocalStrengthLive(clamped)
        viewModelScope.launch {
            settingsRepository.setVocalSeparationStrength(clamped)
        }
    }

    fun adjustLyricOffset(trackUri: String, deltaMs: Int) {
        viewModelScope.launch {
            settingsRepository.adjustTrackLyricOffsetMs(trackUri, deltaMs)
        }
    }

    fun resetLyricOffset(trackUri: String) {
        viewModelScope.launch {
            settingsRepository.setTrackLyricOffsetMs(trackUri, 0)
        }
    }

    fun setVolumeFraction(fraction: Float) = audioOutputRepository.setVolumeFraction(fraction)

    fun openSystemOutputSwitcher() = audioOutputRepository.openSystemOutputSwitcher()

    fun toggleFavorite(trackUri: String) {
        viewModelScope.launch {
            playlistRepository.toggleFavorite(trackUri)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackUri: String) {
        viewModelScope.launch {
            playlistRepository.addTrackToPlaylist(playlistId, trackUri)
        }
    }

    fun saveCoverWithFeedback(track: Track, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = trackActionsHelper.saveCoverToGallery(track)
            onResult(ok)
        }
    }

    fun shareTrack(track: Track, chooserTitle: String): Boolean =
        trackActionsHelper.shareTrack(track, chooserTitle)

    fun copyToClipboard(label: String, text: String) =
        trackActionsHelper.copyToClipboard(label, text)

    suspend fun loadTrackTagDetails(context: Context, track: Track): TrackTagDetails? =
        withContext(ioDispatcher) {
            audioMetadataReader.readTrackTagDetails(context, track)
        }
}
