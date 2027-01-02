package com.asahi.shiori.domain.port

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Folder
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.playback.AudioOutputState
import com.asahi.shiori.playback.OutputResult
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.playback.SleepTimerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform-agnostic playback control contract implemented by Android's Media3 PlaybackController
 * and Desktop's native audio backend.
 */
interface PlaybackPort {
    val state: StateFlow<SharedPlaybackState>
    val positionMs: StateFlow<Long>
    val sleepTimerState: StateFlow<SleepTimerState>
        get() = DefaultSleepTimerState

    fun playTrack(track: MediaTrack, queue: List<MediaTrack> = listOf(track))
    fun playQueueShuffled(queue: List<MediaTrack>)
    fun skipToQueueIndex(index: Int)
    fun togglePlayPause()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekToNext()
    fun seekToPrevious()
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun setVolume(volume: Float)
    val audioOutput: StateFlow<AudioOutputState>
        get() = DefaultAudioOutput

    /** For DIRECT backends, null requests the system default. Report success only after confirmation. */
    suspend fun selectOutput(id: String?): OutputResult = OutputResult.UNSUPPORTED

    /** Request the OS picker without claiming a route change. */
    fun openOutputPicker() {}
    fun enqueueNext(track: MediaTrack) {}
    fun addToQueue(track: MediaTrack) {}
    fun removeFromQueue(index: Int) {}
    fun startSleepTimer(minutes: Int) {}
    fun cancelSleepTimer() {}
    suspend fun loadTrackTagDetails(track: MediaTrack): TrackTagDetails? = null

    companion object {
        private val DefaultAudioOutput: StateFlow<AudioOutputState> = MutableStateFlow(AudioOutputState())
        private val DefaultSleepTimerState: StateFlow<SleepTimerState> = MutableStateFlow(SleepTimerState())
    }
}

/**
 * Platform-agnostic music library contract implemented by Android Room/MediaStore repositories
 * and Desktop local folder scanners.
 */
interface LibraryPort {
    val tracks: StateFlow<List<MediaTrack>>
    val albums: StateFlow<List<MediaAlbum>>
    val artists: StateFlow<List<MediaArtist>>
    val folders: StateFlow<List<Folder>>
    val playlists: StateFlow<List<MediaPlaylist>>
    val favoriteUris: StateFlow<Set<String>>
    val recentlyPlayed: StateFlow<List<MediaTrack>>
    val isScanning: StateFlow<Boolean>

    suspend fun refreshLibrary(): Int
    suspend fun setFolderHidden(path: String, hidden: Boolean)
    fun searchTracks(query: String): List<MediaTrack>

    suspend fun toggleFavorite(trackUri: String) {}
    suspend fun createPlaylist(name: String): Long = -1L
    suspend fun renamePlaylist(id: Long, name: String) {}
    suspend fun deletePlaylist(id: Long) {}
    suspend fun addTrackToPlaylist(playlistId: Long, trackUri: String) {}
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackUri: String) {}
    fun tracksForPlaylist(playlistId: Long): List<MediaTrack> = emptyList()
    suspend fun clearHistory() {}
}

/**
 * Platform-agnostic settings contract implemented by Android DataStore and Desktop JSON/Preferences.
 */
interface SettingsPort {
    val settings: StateFlow<AppSettings>

    suspend fun update(transform: (AppSettings) -> AppSettings)
}
