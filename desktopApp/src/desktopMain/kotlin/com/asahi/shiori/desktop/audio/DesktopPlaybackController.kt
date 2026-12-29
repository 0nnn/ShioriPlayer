package com.asahi.shiori.desktop.audio

import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.ListeningHistoryTracker
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.playback.findActiveLyricIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Full Desktop [PlaybackPort] bridging [DesktopAudioEngine], [DesktopAudioScanner] lyrics,
 * [ListeningHistoryTracker], ReplayGain, and persisted volume settings.
 */
class DesktopPlaybackController(
    private val engine: DesktopAudioEngine,
    private val scanner: DesktopAudioScanner,
    private val libraryRepository: DesktopLibraryRepository,
    private val settingsStore: DesktopSettingsStore,
    private val scope: CoroutineScope
) : PlaybackPort, AutoCloseable {

    private val historyTracker = ListeningHistoryTracker()

    private val _state = MutableStateFlow(
        SharedPlaybackState(
            volume = settingsStore.config.value.volume.coerceIn(0f, 1f),
            isConnected = true
        )
    )
    override val state: StateFlow<SharedPlaybackState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    override val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    val backendLabel: String get() = engine.backendLabel

    init {
        applyEffectiveGain(_state.value.currentTrack, _state.value.volume)
        scope.launch {
            settingsStore.settings.collect {
                applyEffectiveGain(_state.value.currentTrack, _state.value.volume)
                updateLyricIndex(_positionMs.value)
            }
        }
    }

    override fun playTrack(track: MediaTrack, queue: List<MediaTrack>) {
        val safeQueue = queue.ifEmpty { listOf(track) }
        val targetIndex = safeQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        val activeTrack = safeQueue[targetIndex]
        val order = buildPlayOrder(safeQueue.size, targetIndex, _state.value.shuffleEnabled)
        startTrackAt(
            track = activeTrack,
            queue = safeQueue,
            index = targetIndex,
            order = order,
            startMs = 0L
        )
    }

    override fun playQueueShuffled(queue: List<MediaTrack>) {
        if (queue.isEmpty()) return
        val order = queue.indices.shuffled()
        val firstIndex = order.first()
        _state.update { it.copy(shuffleEnabled = true) }
        startTrackAt(
            track = queue[firstIndex],
            queue = queue,
            index = firstIndex,
            order = order,
            startMs = 0L
        )
    }

    override fun skipToQueueIndex(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        startTrackAt(
            track = current.queue[index],
            queue = current.queue,
            index = index,
            order = current.playOrderIndices.ifEmpty { current.queue.indices.toList() },
            startMs = 0L
        )
    }

    override fun togglePlayPause() {
        val current = _state.value
        if (current.currentTrack == null) return
        if (current.isPlaying) pause() else play()
    }

    override fun play() {
        val current = _state.value
        val track = current.currentTrack ?: return
        if (current.isPlaying) return
        _lastError.value = null
        historyTracker.startLoop(System.currentTimeMillis())
        engine.resume()
        _state.update { it.copy(isPlaying = true) }
        // If track had finished and was stopped at the end, restart from 0
        if (_positionMs.value >= current.durationMs && current.durationMs > 0L) {
            startTrackAt(
                track = track,
                queue = current.queue,
                index = current.currentIndex,
                order = current.playOrderIndices,
                startMs = 0L
            )
        }
    }

    override fun pause() {
        engine.pause()
        _state.update { it.copy(isPlaying = false) }
    }

    override fun seekTo(positionMs: Long) {
        val current = _state.value
        val track = current.currentTrack ?: return
        val maxDur = current.durationMs.coerceAtLeast(0L)
        val targetMs = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        _positionMs.value = targetMs
        updateLyricIndex(targetMs)
        if (current.isPlaying) {
            launchAudioStream(track, targetMs)
        } else {
            // Re-open stream from seek position and immediately pause so resume picks up there
            launchAudioStream(track, targetMs)
            engine.pause()
        }
    }

    override fun seekToNext() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val order = current.playOrderIndices.ifEmpty { current.queue.indices.toList() }
        val orderPos = order.indexOf(current.currentIndex).coerceAtLeast(0)
        val nextOrderPos = when {
            orderPos + 1 < order.size -> orderPos + 1
            current.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
        skipToQueueIndex(order[nextOrderPos])
    }

    override fun seekToPrevious() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        if (_positionMs.value > 3_000L) {
            seekTo(0L)
            return
        }
        val order = current.playOrderIndices.ifEmpty { current.queue.indices.toList() }
        val orderPos = order.indexOf(current.currentIndex).coerceAtLeast(0)
        val prevOrderPos = when {
            orderPos > 0 -> orderPos - 1
            current.repeatMode == RepeatMode.ALL -> order.lastIndex
            else -> {
                seekTo(0L)
                return
            }
        }
        skipToQueueIndex(order[prevOrderPos])
    }

    override fun toggleShuffle() {
        _state.update { prev ->
            val nextShuffle = !prev.shuffleEnabled
            prev.copy(
                shuffleEnabled = nextShuffle,
                playOrderIndices = buildPlayOrder(prev.queue.size, prev.currentIndex, nextShuffle)
            )
        }
    }

    override fun cycleRepeatMode() {
        _state.update { prev -> prev.copy(repeatMode = prev.repeatMode.next()) }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { it.copy(volume = clamped) }
        applyEffectiveGain(_state.value.currentTrack, clamped)
        scope.launch {
            settingsStore.updateConfig { it.copy(volume = clamped) }
        }
    }

    override fun enqueueNext(track: MediaTrack) {
        val current = _state.value
        if (current.queue.isEmpty() || current.currentTrack == null) {
            playTrack(track, listOf(track))
            return
        }
        val insertIdx = (current.currentIndex + 1).coerceIn(0, current.queue.size)
        val nextQueue = current.queue.toMutableList().apply { add(insertIdx, track) }
        val shifted = current.playOrderIndices.map { if (it >= insertIdx) it + 1 else it }.toMutableList()
        val nextOrder = if (!current.shuffleEnabled) {
            nextQueue.indices.toList()
        } else {
            val curPos = shifted.indexOf(current.currentIndex)
            if (curPos >= 0) shifted.add(curPos + 1, insertIdx) else shifted.add(insertIdx)
            shifted
        }
        _state.update { it.copy(queue = nextQueue, playOrderIndices = nextOrder) }
    }

    override fun addToQueue(track: MediaTrack) {
        val current = _state.value
        if (current.queue.isEmpty() || current.currentTrack == null) {
            playTrack(track, listOf(track))
            return
        }
        val insertIdx = current.queue.size
        val nextQueue = current.queue + track
        val nextOrder = (current.playOrderIndices.ifEmpty { current.queue.indices.toList() }) + insertIdx
        _state.update { it.copy(queue = nextQueue, playOrderIndices = nextOrder) }
    }

    override fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        if (current.queue.size == 1) {
            engine.stop()
            _positionMs.value = 0L
            _state.update {
                it.copy(
                    currentTrack = null,
                    queue = emptyList(),
                    currentIndex = 0,
                    isPlaying = false,
                    durationMs = 0L,
                    playOrderIndices = emptyList(),
                    lyrics = ParsedLyrics.EMPTY,
                    activeLyricIndex = -1
                )
            }
            return
        }
        val nextQueue = current.queue.toMutableList().apply { removeAt(index) }
        val adjustedCurrent = when {
            index < current.currentIndex -> current.currentIndex - 1
            index == current.currentIndex -> current.currentIndex.coerceAtMost(nextQueue.lastIndex)
            else -> current.currentIndex
        }
        val nextOrder = current.playOrderIndices
            .filter { it != index }
            .map { if (it > index) it - 1 else it }
            .ifEmpty { nextQueue.indices.toList() }
        if (index == current.currentIndex) {
            startTrackAt(
                track = nextQueue[adjustedCurrent],
                queue = nextQueue,
                index = adjustedCurrent,
                order = nextOrder,
                startMs = 0L
            )
        } else {
            _state.update {
                it.copy(queue = nextQueue, currentIndex = adjustedCurrent, playOrderIndices = nextOrder)
            }
        }
    }

    override fun close() {
        engine.close()
    }

    private fun startTrackAt(
        track: MediaTrack,
        queue: List<MediaTrack>,
        index: Int,
        order: List<Int>,
        startMs: Long
    ) {
        _lastError.value = null
        _positionMs.value = startMs
        historyTracker.reset(track.uri, System.currentTimeMillis())
        applyEffectiveGain(track, _state.value.volume)

        _state.update { prev ->
            prev.copy(
                currentTrack = track,
                queue = queue,
                currentIndex = index,
                isPlaying = true,
                durationMs = track.durationMs.coerceAtLeast(0L),
                playOrderIndices = order,
                lyrics = ParsedLyrics.EMPTY,
                activeLyricIndex = -1,
                audioQuality = libraryRepository.qualityFor(track.uri)
            )
        }

        launchAudioStream(track, startMs)

        // Load sidecar / embedded lyrics off the UI thread
        scope.launch(Dispatchers.IO) {
            val loaded = scanner.loadLyrics(track, settingsStore.settings.value)
            if (_state.value.currentTrack?.uri == track.uri) {
                val activeIdx = findActiveLyricIndex(loaded.lines, _positionMs.value)
                _state.update { it.copy(lyrics = loaded, activeLyricIndex = activeIdx) }
            }
        }
    }

    private fun launchAudioStream(track: MediaTrack, startMs: Long) {
        val path = track.contentPath
        if (path.isNullOrBlank()) {
            _lastError.value = "Track has no local file path"
            _state.update { it.copy(isPlaying = false) }
            return
        }
        val file = File(path)
        engine.playFile(
            file = file,
            startMs = startMs,
            onPositionMs = { pos ->
                _positionMs.value = pos
                updateLyricIndex(pos)
                val settings = settingsStore.settings.value
                if (settings.listenHistoryEnabled) {
                    val recorded = historyTracker.onTick(
                        trackUri = track.uri,
                        nowElapsedMs = System.currentTimeMillis(),
                        durationMs = track.durationMs,
                        minDurationSec = settings.historyMinDurationSec,
                        minRatioPercent = settings.historyMinRatioPercent
                    )
                    if (recorded) {
                        scope.launch { libraryRepository.recordRecentPlay(track.uri) }
                    }
                }
            },
            onCompleted = {
                scope.launch {
                    handleTrackCompleted()
                }
            },
            onError = { message ->
                _lastError.value = message
                _state.update { it.copy(isPlaying = false) }
            }
        )
    }

    private fun handleTrackCompleted() {
        val current = _state.value
        val track = current.currentTrack ?: return
        when (current.repeatMode) {
            RepeatMode.ONE -> startTrackAt(
                track = track,
                queue = current.queue,
                index = current.currentIndex,
                order = current.playOrderIndices,
                startMs = 0L
            )
            RepeatMode.ALL -> seekToNext()
            RepeatMode.OFF -> {
                val order = current.playOrderIndices.ifEmpty { current.queue.indices.toList() }
                val orderPos = order.indexOf(current.currentIndex)
                if (orderPos >= 0 && orderPos + 1 < order.size) {
                    seekToNext()
                } else {
                    _positionMs.value = current.durationMs
                    _state.update { it.copy(isPlaying = false) }
                }
            }
        }
    }

    private fun updateLyricIndex(positionMs: Long) {
        val current = _state.value
        if (current.lyrics.isEmpty) return
        val offsetMs = settingsStore.settings.value.effectiveLyricOffsetMs(current.currentTrack?.uri)
        val nextIdx = findActiveLyricIndex(current.lyrics.lines, positionMs + offsetMs)
        if (nextIdx != current.activeLyricIndex) {
            _state.update { it.copy(activeLyricIndex = nextIdx) }
        }
    }

    private fun applyEffectiveGain(track: MediaTrack?, volume: Float) {
        val rgLinear = DesktopAudioMath.computeReplayGainLinear(track, settingsStore.settings.value)
        engine.setLinearGain((volume * rgLinear).coerceIn(0f, 2f))
    }

    private fun buildPlayOrder(size: Int, anchorIndex: Int, shuffled: Boolean): List<Int> {
        if (size <= 0) return emptyList()
        if (!shuffled) return (0 until size).toList()
        val remaining = (0 until size).filter { it != anchorIndex }.shuffled()
        return if (anchorIndex in 0 until size) listOf(anchorIndex) + remaining else remaining
    }
}
