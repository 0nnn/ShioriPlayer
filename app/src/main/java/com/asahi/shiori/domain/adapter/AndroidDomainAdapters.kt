package com.asahi.shiori.domain.adapter

import android.net.Uri
import com.asahi.shiori.domain.model.Album
import com.asahi.shiori.domain.model.Artist
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.domain.model.MediaArtist
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.playback.AudioOutputRepository
import com.asahi.shiori.playback.AudioOutputState
import com.asahi.shiori.playback.OutputSelection
import com.asahi.shiori.playback.PlaybackController
import com.asahi.shiori.playback.PlaybackUiState
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.playback.SharedPlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

fun Track.toMediaTrack(): MediaTrack = MediaTrack(
    id = id,
    uri = uri.toString(),
    contentPath = contentPath,
    mimeType = mimeType,
    title = title,
    artist = artist,
    artistList = artistList,
    album = album,
    albumArtist = albumArtist,
    artworkUri = artworkUri?.toString(),
    trackNumber = trackNumber,
    discNumber = discNumber,
    cdTrackNumber = cdTrackNumber,
    genre = genre,
    year = year,
    durationMs = durationMs,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    folderPath = folderPath,
    folderName = folderName,
    artistId = artistId,
    albumId = albumId,
    composer = composer,
    writer = writer,
    author = author,
    compilation = compilation,
    replayGainTrackGainDb = replayGainTrackGainDb,
    replayGainTrackPeak = replayGainTrackPeak,
    replayGainAlbumGainDb = replayGainAlbumGainDb,
    replayGainAlbumPeak = replayGainAlbumPeak
)

fun MediaTrack.toAndroidTrack(): Track = Track(
    id = id,
    uri = Uri.parse(uri),
    contentPath = contentPath,
    mimeType = mimeType,
    title = title,
    artist = artist,
    artistList = artistList,
    album = album,
    albumArtist = albumArtist,
    artworkUri = artworkUri?.takeIf { it.isNotBlank() }?.let(Uri::parse),
    trackNumber = trackNumber,
    discNumber = discNumber,
    cdTrackNumber = cdTrackNumber,
    genre = genre,
    year = year,
    durationMs = durationMs,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    folderPath = folderPath,
    folderName = folderName,
    artistId = artistId,
    albumId = albumId,
    composer = composer,
    writer = writer,
    author = author,
    compilation = compilation,
    replayGainTrackGainDb = replayGainTrackGainDb,
    replayGainTrackPeak = replayGainTrackPeak,
    replayGainAlbumGainDb = replayGainAlbumGainDb,
    replayGainAlbumPeak = replayGainAlbumPeak
)

fun Album.toMediaAlbum(): MediaAlbum = MediaAlbum(
    name = name,
    artist = artist,
    artworkUri = artworkUri?.toString(),
    trackCount = trackCount,
    totalDurationMs = totalDurationMs
)

fun Artist.toMediaArtist(): MediaArtist = MediaArtist(
    name = name,
    artworkUri = artworkUri?.toString(),
    trackCount = trackCount
)

fun Playlist.toMediaPlaylist(): MediaPlaylist = MediaPlaylist(
    id = id,
    name = name,
    coverUri = coverUri?.toString(),
    trackCount = trackCount,
    createdAtMs = createdAtMs
)

fun PlaybackUiState.toSharedPlaybackState(): SharedPlaybackState = SharedPlaybackState(
    currentTrack = currentTrack?.toMediaTrack(),
    queue = queue.map(Track::toMediaTrack),
    currentIndex = currentIndex,
    isPlaying = isPlaying,
    durationMs = durationMs,
    shuffleEnabled = shuffleEnabled,
    repeatMode = RepeatMode.fromCode(repeatMode),
    playOrderIndices = playOrderIndices,
    lyrics = lyrics,
    activeLyricIndex = activeLyricIndex,
    audioQuality = audioQuality,
    isConnected = isConnected
)

/**
 * Adapts Android's Media3 [PlaybackController] to the multiplatform [PlaybackPort] contract
 * so shared Compose UI screens can drive Android playback identically to Desktop.
 */
class AndroidPlaybackPort(
    private val controller: PlaybackController,
    scope: CoroutineScope,
    private val output: AudioOutputRepository
) : PlaybackPort {
    override val audioOutput: StateFlow<AudioOutputState> =
        MutableStateFlow(AudioOutputState(selection = OutputSelection.SYSTEM_PICKER))

    override fun openOutputPicker() = output.openSystemOutputSwitcher()

    override val state: StateFlow<SharedPlaybackState> = controller.state
        .map(PlaybackUiState::toSharedPlaybackState)
        .combine(output.volumeFraction) { playback, volume -> playback.copy(volume = volume) }
        .onStart { output.startObserving() }
        .onCompletion { output.stopObserving() }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = controller.state.value.toSharedPlaybackState().copy(volume = output.volumeFraction.value)
        )

    override val positionMs: StateFlow<Long> = controller.positionMs

    override fun playTrack(track: MediaTrack, queue: List<MediaTrack>) {
        controller.playTrack(track.toAndroidTrack(), queue.map(MediaTrack::toAndroidTrack))
    }

    override fun playQueueShuffled(queue: List<MediaTrack>) {
        controller.playQueueShuffled(queue.map(MediaTrack::toAndroidTrack))
    }

    override fun skipToQueueIndex(index: Int) {
        controller.seekToQueueIndex(index)
    }

    override fun togglePlayPause() = controller.togglePlayPause()

    override fun play() = controller.play()

    override fun pause() = controller.pause()

    override fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    override fun seekToNext() = controller.seekToNext()

    override fun seekToPrevious() = controller.seekToPrevious()

    override fun toggleShuffle() = controller.toggleShuffle()

    override fun cycleRepeatMode() = controller.cycleRepeatMode()

    override fun setVolume(volume: Float) {
        output.setVolumeFraction(volume)
    }
}
