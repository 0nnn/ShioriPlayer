package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.lyrics.model.ParsedLyrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Pure Kotlin state-machine implementation of [PlaybackPort].
 * Useful for multiplatform unit tests, UI previews, and as the base queue/state coordinator
 * before wiring a native audio sink.
 */
class InMemoryPlaybackPort(
    private val lyricsProvider: (MediaTrack) -> ParsedLyrics = { ParsedLyrics.EMPTY }
) : PlaybackPort {

    private val _state = MutableStateFlow(SharedPlaybackState(isConnected = true))
    override val state: StateFlow<SharedPlaybackState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    override val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    override fun playTrack(track: MediaTrack, queue: List<MediaTrack>) {
        val safeQueue = queue.ifEmpty { listOf(track) }
        val targetIndex = safeQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        val activeTrack = safeQueue[targetIndex]
        val lyrics = lyricsProvider(activeTrack)
        _positionMs.value = 0L
        _state.update { prev ->
            val order = buildPlayOrder(safeQueue.size, targetIndex, prev.shuffleEnabled)
            prev.copy(
                currentTrack = activeTrack,
                queue = safeQueue,
                currentIndex = targetIndex,
                isPlaying = true,
                durationMs = activeTrack.durationMs.coerceAtLeast(0L),
                playOrderIndices = order,
                lyrics = lyrics,
                activeLyricIndex = findActiveLyricIndex(lyrics.lines, 0L)
            )
        }
    }

    override fun playQueueShuffled(queue: List<MediaTrack>) {
        if (queue.isEmpty()) return
        val order = queue.indices.shuffled()
        val firstIndex = order.first()
        val activeTrack = queue[firstIndex]
        val lyrics = lyricsProvider(activeTrack)
        _positionMs.value = 0L
        _state.update { prev ->
            prev.copy(
                currentTrack = activeTrack,
                queue = queue,
                currentIndex = firstIndex,
                isPlaying = true,
                durationMs = activeTrack.durationMs.coerceAtLeast(0L),
                shuffleEnabled = true,
                playOrderIndices = order,
                lyrics = lyrics,
                activeLyricIndex = findActiveLyricIndex(lyrics.lines, 0L)
            )
        }
    }

    override fun skipToQueueIndex(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val activeTrack = current.queue[index]
        val lyrics = lyricsProvider(activeTrack)
        _positionMs.value = 0L
        _state.update { prev ->
            prev.copy(
                currentTrack = activeTrack,
                currentIndex = index,
                isPlaying = true,
                durationMs = activeTrack.durationMs.coerceAtLeast(0L),
                lyrics = lyrics,
                activeLyricIndex = findActiveLyricIndex(lyrics.lines, 0L)
            )
        }
    }

    override fun togglePlayPause() {
        _state.update { prev ->
            if (prev.currentTrack == null) prev else prev.copy(isPlaying = !prev.isPlaying)
        }
    }

    override fun play() {
        _state.update { prev ->
            if (prev.currentTrack == null) prev else prev.copy(isPlaying = true)
        }
    }

    override fun pause() {
        _state.update { it.copy(isPlaying = false) }
    }

    override fun seekTo(positionMs: Long) {
        val current = _state.value
        val maxDur = current.durationMs.coerceAtLeast(0L)
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        _positionMs.value = clamped
        val activeIdx = findActiveLyricIndex(current.lyrics.lines, clamped)
        if (activeIdx != current.activeLyricIndex) {
            _state.update { it.copy(activeLyricIndex = activeIdx) }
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
        if (!volume.isFinite()) return
        _state.update { it.copy(volume = volume.coerceIn(0f, 1f)) }
    }

    override fun enqueueNext(track: MediaTrack) {
        val current = _state.value
        if (current.queue.isEmpty() || current.currentTrack == null) {
            playTrack(track, listOf(track))
            return
        }
        val insertIdx = (current.currentIndex + 1).coerceIn(0, current.queue.size)
        val nextQueue = current.queue.toMutableList().apply { add(insertIdx, track) }
        val nextOrder = buildPlayOrderAfterInsert(current.playOrderIndices, current.currentIndex, insertIdx, current.shuffleEnabled)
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
            val active = nextQueue[adjustedCurrent]
            val lyrics = lyricsProvider(active)
            _positionMs.value = 0L
            _state.update {
                it.copy(
                    currentTrack = active,
                    queue = nextQueue,
                    currentIndex = adjustedCurrent,
                    durationMs = active.durationMs.coerceAtLeast(0L),
                    playOrderIndices = nextOrder,
                    lyrics = lyrics,
                    activeLyricIndex = findActiveLyricIndex(lyrics.lines, 0L)
                )
            }
        } else {
            _state.update {
                it.copy(queue = nextQueue, currentIndex = adjustedCurrent, playOrderIndices = nextOrder)
            }
        }
    }

    private fun buildPlayOrderAfterInsert(
        existingOrder: List<Int>,
        currentIndex: Int,
        insertIdx: Int,
        shuffled: Boolean
    ): List<Int> {
        val shifted = existingOrder.map { if (it >= insertIdx) it + 1 else it }.toMutableList()
        if (!shuffled) return (0..shifted.size).toList()
        val curOrderPos = shifted.indexOf(currentIndex)
        if (curOrderPos >= 0) {
            shifted.add(curOrderPos + 1, insertIdx)
        } else {
            shifted.add(insertIdx)
        }
        return shifted
    }

    /** Advances simulated playback clock by [deltaMs] while playing (used by tests & desktop preview). */
    fun advanceBy(deltaMs: Long) {
        val current = _state.value
        if (!current.isPlaying || current.currentTrack == null || deltaMs <= 0L) return
        val nextPos = _positionMs.value + deltaMs
        if (current.durationMs > 0L && nextPos >= current.durationMs) {
            when (current.repeatMode) {
                RepeatMode.ONE -> seekTo(0L)
                RepeatMode.ALL -> seekToNext()
                RepeatMode.OFF -> {
                    val order = current.playOrderIndices.ifEmpty { current.queue.indices.toList() }
                    val orderPos = order.indexOf(current.currentIndex)
                    if (orderPos >= 0 && orderPos + 1 < order.size) {
                        seekToNext()
                    } else {
                        seekTo(current.durationMs)
                        pause()
                    }
                }
            }
        } else {
            seekTo(nextPos)
        }
    }

    private fun buildPlayOrder(size: Int, anchorIndex: Int, shuffled: Boolean): List<Int> {
        if (size <= 0) return emptyList()
        if (!shuffled) return (0 until size).toList()
        val remaining = (0 until size).filter { it != anchorIndex }.shuffled()
        return if (anchorIndex in 0 until size) listOf(anchorIndex) + remaining else remaining
    }
}
