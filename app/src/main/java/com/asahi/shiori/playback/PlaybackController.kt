package com.asahi.shiori.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.asahi.shiori.data.repository.HistoryRepository
import com.asahi.shiori.data.repository.MusicRepository
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.di.MainDispatcher
import com.asahi.shiori.domain.adapter.toAndroidTrack
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.PlaybackQueueEntry
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val sessionStore: FilePlaybackSessionStore,
    private val trackLyricsCoordinator: PlaybackTrackLyricsCoordinator,
    private val vocalProcessor: VocalAttenuationAudioProcessor,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:MainDispatcher private val mainDispatcher: CoroutineDispatcher
) {
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _sessionRestoreResult = MutableStateFlow<SessionRestoreResult?>(null)
    val sessionRestoreResult: StateFlow<SessionRestoreResult?> = _sessionRestoreResult.asStateFlow()

    val lyriconConnected: StateFlow<Boolean> get() = trackLyricsCoordinator.lyriconConnected
    val liveAudioLevel: Float get() = vocalProcessor.liveAudioLevel

    private val started = AtomicBoolean(false)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var syncJob: Job? = null
    private var snapshotSaveJob: Job? = null

    private val historyTracker = ListeningHistoryTracker()

    private val sessionLock = Any()
    private var queueEntries: List<PlaybackQueueEntry> = emptyList()
    private var currentEntryId: String? = null
    private var sessionGeneration: Long = 0L
    @Volatile
    private var hasUserStartedPlayback: Boolean = false
    @Volatile
    private var lastProgressSaveElapsedMs: Long = 0L
    @Volatile
    private var lastLegacySnapshotKey: Triple<String?, Boolean, Int>? = null
    @Volatile
    private var restoringSessionUntilMs: Long = 0L
    @Volatile
    private var restoredPositionGuardMs: Long = 0L

    private fun isInRestoreGuard(): Boolean =
        !hasUserStartedPlayback && SystemClock.elapsedRealtime() < restoringSessionUntilMs

    private fun clearRestoreGuard() {
        restoringSessionUntilMs = 0L
        restoredPositionGuardMs = 0L
    }

    private var pendingExoSampleRateHz: Int = 0
    private var pendingExoBitrateBps: Int = 0
    private var pendingIsDolby: Boolean = false

    @Volatile
    private var seekGuardUntilMs: Long = 0L
    @Volatile
    private var seekGuardPosMs: Long = 0L

    private fun currentLyricOffsetMs(trackUri: String? = _state.value.currentTrack?.uri?.toString()): Int {
        return settingsRepository.settings.value.effectiveLyricOffsetMs(trackUri)
    }

    private fun buildQueueEntries(queue: List<Track>): List<PlaybackQueueEntry> =
        queue.map { track ->
            PlaybackQueueEntry(
                entryId = UUID.randomUUID().toString(),
                trackUri = track.uri.toString(),
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                sourceNodeId = LOCAL_SOURCE_NODE_ID
            )
        }

    fun connect() {
        if (!started.compareAndSet(false, true)) return

        val settings = settingsRepository.settings.value
        trackLyricsCoordinator.initBridges(
            initialEnabled = settings.lyriconEnabled,
            initialDisplayTranslation = settings.lyriconDisplayTranslation
        )
        observeSettings()

        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            mediaController = controller
            attachControllerListener(controller)
            _state.update {
                it.copy(
                    isConnected = true,
                    isPlaying = controller.isPlaying,
                    shuffleEnabled = controller.shuffleModeEnabled,
                    repeatMode = controller.repeatMode,
                    durationMs = controller.duration.coerceAtLeast(0L)
                )
            }
            if (controller.isPlaying) startSyncLoop()
            restoreSessionIfEmpty(controller)
        }, MoreExecutors.directExecutor())
    }

    fun currentPositionMs(): Long {
        if (SystemClock.elapsedRealtime() < seekGuardUntilMs) {
            return seekGuardPosMs
        }
        val live = mediaController?.currentPosition
        if (isInRestoreGuard() && (live == null || live <= 0L) && restoredPositionGuardMs > 0L) {
            return restoredPositionGuardMs
        }
        return if (live != null && live >= 0L) live else _positionMs.value
    }

    fun setVocalStrengthLive(strength: Float) {
        vocalProcessor.attenuationStrength = strength.coerceIn(0f, 1f)
    }

    fun playTrack(track: Track, queue: List<Track>) {
        clearRestoreGuard()
        hasUserStartedPlayback = true
        val safeQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val targetIndex = safeQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        val targetTrack = safeQueue[targetIndex]

        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            val currentQueue = _state.value.queue
            val sameQueue = currentQueue.size == safeQueue.size &&
                currentQueue.zip(safeQueue).all { (a, b) -> a.uri == b.uri }

            if (sameQueue && controller.mediaItemCount == safeQueue.size) {
                val activeEntryId = synchronized(sessionLock) {
                    if (queueEntries.size != safeQueue.size) {
                        queueEntries = buildQueueEntries(safeQueue)
                    }
                    if (sessionGeneration == 0L) sessionGeneration = 1L
                    currentEntryId = queueEntries.getOrNull(targetIndex)?.entryId
                    lastProgressSaveElapsedMs = SystemClock.elapsedRealtime()
                    currentEntryId
                }
                val sameIndex = controller.currentMediaItemIndex == targetIndex
                controller.seekToDefaultPosition(targetIndex)
                controller.prepare()
                controller.play()
                if (sameIndex) {
                    _positionMs.value = 0L
                    historyTracker.reset(
                        trackUri = targetTrack.uri.toString(),
                        nowElapsedMs = SystemClock.elapsedRealtime(),
                        entryId = activeEntryId
                    )
                    scheduleSnapshotSave()
                }
            } else {
                val newEntries = buildQueueEntries(safeQueue)
                val targetEntryId = newEntries[targetIndex].entryId
                synchronized(sessionLock) {
                    sessionGeneration += 1L
                    queueEntries = newEntries
                    currentEntryId = targetEntryId
                    lastProgressSaveElapsedMs = SystemClock.elapsedRealtime()
                }
                val items = safeQueue.map { it.toMediaItem() }
                controller.setMediaItems(items, targetIndex, 0L)
                controller.prepare()
                controller.play()
                _state.update {
                    it.copy(
                        queue = safeQueue,
                        currentTrack = targetTrack,
                        currentIndex = targetIndex,
                        playOrderIndices = computePlayOrderIndices(controller, safeQueue.size),
                        durationMs = targetTrack.durationMs,
                        lyrics = ParsedLyrics.EMPTY,
                        activeLyricIndex = -1
                    )
                }
                _positionMs.value = 0L
                historyTracker.reset(
                    trackUri = targetTrack.uri.toString(),
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                    entryId = targetEntryId
                )
                appScope.launch(ioDispatcher) {
                    musicRepository.saveQueue(safeQueue)
                }
                loadTrackExtras(targetTrack)
                scheduleSnapshotSave(immediate = true)
            }
        }
    }

    fun playQueueShuffled(queue: List<Track>) {
        if (queue.isEmpty()) return
        clearRestoreGuard()
        hasUserStartedPlayback = true
        appScope.launch(mainDispatcher) {
            mediaController?.shuffleModeEnabled = true
            val startTrack = queue.random()
            playTrack(startTrack, queue)
        }
    }

    fun playAtIndex(index: Int) {
        clearRestoreGuard()
        hasUserStartedPlayback = true
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            val q = _state.value.queue
            if (index !in q.indices) return@launch
            synchronized(sessionLock) {
                if (queueEntries.size == q.size) {
                    currentEntryId = queueEntries[index].entryId
                }
            }
            controller.seekToDefaultPosition(index)
            controller.play()
        }
    }

    /**
     * Switches to [index] in the current queue while strictly preserving the existing
     * play/pause state (never auto-plays when currently paused).
     */
    fun seekToQueueIndex(index: Int) {
        clearRestoreGuard()
        hasUserStartedPlayback = true
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            val q = _state.value.queue
            if (index !in q.indices) return@launch
            val shouldPlay = controller.isPlaying || controller.playWhenReady
            synchronized(sessionLock) {
                if (queueEntries.size == q.size) {
                    currentEntryId = queueEntries[index].entryId
                }
            }
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            controller.seekToDefaultPosition(index)
            if (shouldPlay) {
                controller.play()
            } else {
                controller.pause()
                scheduleSnapshotSave()
            }
        }
    }

    fun togglePlayPause() {
        clearRestoreGuard()
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            if (_state.value.isPlaying && controller.isPlaying) {
                _state.update { it.copy(isPlaying = false) }
                controller.pause()
            } else {
                hasUserStartedPlayback = true
                if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                    controller.prepare()
                }
                controller.play()
            }
        }
    }

    fun play() {
        clearRestoreGuard()
        hasUserStartedPlayback = true
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            controller.play()
        }
    }

    fun pause() {
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            if (_state.value.isPlaying) {
                _state.update { it.copy(isPlaying = false) }
            }
            controller.pause()
        }
    }

    fun seekTo(positionMs: Long) {
        clearRestoreGuard()
        val safePos = positionMs.coerceAtLeast(0L)
        seekGuardPosMs = safePos
        seekGuardUntilMs = SystemClock.elapsedRealtime() + 350L
        _positionMs.value = safePos
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            controller.seekTo(safePos)
            val offsetPos = (safePos + currentLyricOffsetMs()).coerceAtLeast(0L)
            updateActiveLyricIndex(offsetPos)
            trackLyricsCoordinator.seekLyricon(offsetPos)
            scheduleSnapshotSave()
        }
    }

    fun seekToNext() {
        clearRestoreGuard()
        appScope.launch(mainDispatcher) {
            mediaController?.seekToNextMediaItem()
        }
    }

    fun seekToPrevious() {
        clearRestoreGuard()
        appScope.launch(mainDispatcher) {
            mediaController?.seekToPreviousMediaItem()
        }
    }

    fun toggleShuffle() {
        clearRestoreGuard()
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            controller.shuffleModeEnabled = !controller.shuffleModeEnabled
        }
    }

    fun cycleRepeatMode() {
        clearRestoreGuard()
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            controller.repeatMode = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun reloadCurrentLyrics() {
        val track = _state.value.currentTrack ?: return
        loadTrackExtras(track, clearLyricCache = true)
    }

    fun clearAutoTranslationSession() {
        trackLyricsCoordinator.clearAutoTranslationAttempts()
    }

    fun sendLyriconDebugText(text: String) = trackLyricsCoordinator.sendLyriconDebugText(text)

    fun clearLyriconLyric() = trackLyricsCoordinator.clearLyriconLyric()

    private fun restoreSessionIfEmpty(controller: MediaController) {
        if (controller.mediaItemCount > 0) {
            hasUserStartedPlayback = true
            if (_state.value.queue.size == controller.mediaItemCount) {
                syncCurrentTrackFromController(controller)
                return
            }
            val itemPairs = (0 until controller.mediaItemCount).map { i ->
                val item = controller.getMediaItemAt(i)
                item.mediaId to item.localConfiguration?.uri?.toString()
            }
            appScope.launch(ioDispatcher) {
                val lookupTracks = musicRepository.getSavedQueue() + musicRepository.getAllTracksOnce()
                val byId = LinkedHashMap<String, Track>(lookupTracks.size * 2)
                val byUri = LinkedHashMap<String, Track>(lookupTracks.size * 2)
                for (t in lookupTracks) {
                    byId[t.id] = t
                    byUri[t.uri.toString()] = t
                }
                val rebuiltQueue = itemPairs.mapNotNull { (mid, uri) ->
                    byId[mid] ?: uri?.let { byUri[it] }
                }
                withContext(mainDispatcher) {
                    if (rebuiltQueue.size == controller.mediaItemCount && _state.value.queue.size != controller.mediaItemCount) {
                        synchronized(sessionLock) {
                            if (queueEntries.size != rebuiltQueue.size) {
                                queueEntries = buildQueueEntries(rebuiltQueue)
                            }
                            if (sessionGeneration == 0L) sessionGeneration = 1L
                        }
                        _state.update { it.copy(queue = rebuiltQueue) }
                    }
                    syncCurrentTrackFromController(controller)
                }
            }
            return
        }

        appScope.launch(ioDispatcher) {
            val loadOutcome = sessionStore.load()
            if (loadOutcome.unsupportedFutureVersion) {
                _sessionRestoreResult.value = SessionRestoreResult(
                    status = SessionRestoreStatus.UNSUPPORTED_VERSION,
                    diagnostic = "Saved playback session uses an unsupported newer schemaVersion."
                )
                return@launch
            }

            val savedQueue = musicRepository.getSavedQueue()
            val allTracks = musicRepository.getAllTracksOnce()
            val androidTracksByUri = LinkedHashMap<String, Track>((savedQueue.size + allTracks.size) * 2)
            for (track in savedQueue) {
                androidTracksByUri[track.uri.toString()] = track
            }
            for (track in allTracks) {
                androidTracksByUri[track.uri.toString()] = track
            }

            val snapshotToRestore = loadOutcome.snapshot
                ?: if (savedQueue.isNotEmpty()) settingsRepository.getPlaybackSnapshot() else null
            val mediaTracksByUri = androidTracksByUri.mapValues { (_, track) -> track.toMediaTrack() }
            val availableMediaTracks = mediaTracksByUri.values.toList()
            val legacyMediaQueue = savedQueue.map(Track::toMediaTrack)

            val result = PlaybackSessionRestorer.restore(
                snapshot = snapshotToRestore,
                legacyQueue = legacyMediaQueue
            ) { entry ->
                PlaybackSessionRestorer.defaultResolveLocalEntry(
                    entry = entry,
                    tracksByUri = mediaTracksByUri,
                    availableTracks = availableMediaTracks
                )
            }
            _sessionRestoreResult.value = result
            if (!result.isPlayableRestore || result.queue.isEmpty() || result.currentIndex !in result.queue.indices) {
                return@launch
            }

            val restoredTracks = result.queue.map { mediaTrack ->
                androidTracksByUri[mediaTrack.uri] ?: mediaTrack.toAndroidTrack()
            }
            val startTrack = restoredTracks[result.currentIndex]
            val restoredRepeatCode = result.repeatMode.code

            val applied = withContext(mainDispatcher) {
                if (controller.mediaItemCount > 0 || hasUserStartedPlayback) {
                    return@withContext false
                }
                val loadedGen = loadOutcome.snapshot?.sessionGeneration ?: 0L
                synchronized(sessionLock) {
                    sessionGeneration = if (loadedGen > 0L) loadedGen else maxOf(sessionGeneration, 1L)
                    queueEntries = result.entries
                    currentEntryId = result.currentEntryId
                    lastProgressSaveElapsedMs = SystemClock.elapsedRealtime()
                }
                restoredPositionGuardMs = result.positionMs
                restoringSessionUntilMs = SystemClock.elapsedRealtime() + 1_500L
                val initialOrder = if (
                    result.shuffleEnabled && result.playOrderIndices.size == restoredTracks.size
                ) {
                    result.playOrderIndices
                } else {
                    restoredTracks.indices.toList()
                }
                _state.update {
                    it.copy(
                        queue = restoredTracks,
                        currentTrack = startTrack,
                        currentIndex = result.currentIndex,
                        playOrderIndices = initialOrder,
                        isPlaying = false,
                        durationMs = startTrack.durationMs,
                        shuffleEnabled = result.shuffleEnabled,
                        repeatMode = restoredRepeatCode,
                        activeLyricIndex = -1
                    )
                }
                _positionMs.value = result.positionMs
                historyTracker.reset(
                    trackUri = startTrack.uri.toString(),
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                    entryId = result.currentEntryId
                )
                historyTracker.onPaused()
                lastLegacySnapshotKey = Triple(
                    startTrack.uri.toString(),
                    result.shuffleEnabled,
                    restoredRepeatCode
                )
                // Cold start always restores paused at the saved timestamp (never auto-plays).
                controller.setMediaItems(
                    restoredTracks.map { it.toMediaItem() },
                    result.currentIndex,
                    result.positionMs
                )
                controller.shuffleModeEnabled = result.shuffleEnabled
                controller.repeatMode = restoredRepeatCode
                controller.prepare()
                controller.sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_REFRESH_CUSTOM_LAYOUT, Bundle.EMPTY),
                    Bundle.EMPTY
                )
                true
            }
            if (applied) {
                loadTrackExtras(startTrack)
            }
        }
    }

    private fun attachControllerListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                trackLyricsCoordinator.clearColorOsBridge()
                syncCurrentTrackFromController(controller)
            }

            override fun onTracksChanged(tracks: Tracks) {
                var sr = 0
                var br = 0
                var isDolby = false
                for (group in tracks.groups) {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val fmt = group.getTrackFormat(i)
                        if (fmt.sampleRate > 0) sr = fmt.sampleRate
                        if (fmt.bitrate > 0) br = fmt.bitrate
                        if (fmt.sampleMimeType?.contains("-joc", ignoreCase = true) == true) {
                            isDolby = true
                        }
                        break
                    }
                }
                pendingExoSampleRateHz = sr
                pendingExoBitrateBps = br
                pendingIsDolby = isDolby
                _state.value.currentTrack?.let { loadTrackExtras(it) }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                val livePos = controller.currentPosition.coerceAtLeast(0L)
                val effectivePos = if (!isPlaying && isInRestoreGuard() && livePos <= 0L && restoredPositionGuardMs > 0L) {
                    restoredPositionGuardMs
                } else {
                    livePos
                }
                val offsetPos = (effectivePos + currentLyricOffsetMs()).coerceAtLeast(0L)
                trackLyricsCoordinator.updateLyriconPlaybackState(isPlaying, offsetPos)
                if (isPlaying) {
                    clearRestoreGuard()
                    hasUserStartedPlayback = true
                    startSyncLoop()
                } else {
                    stopSyncLoop()
                    historyTracker.onPaused()
                    _positionMs.value = effectivePos
                    if (!isInRestoreGuard()) {
                        scheduleSnapshotSave(immediate = true)
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = controller.duration
                if (dur > 0L) {
                    _state.update { it.copy(durationMs = dur) }
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                val order = computePlayOrderIndices(controller, _state.value.queue.size)
                _state.update {
                    it.copy(
                        shuffleEnabled = shuffleModeEnabled,
                        playOrderIndices = order
                    )
                }
                if (!isInRestoreGuard()) {
                    scheduleSnapshotSave()
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val order = computePlayOrderIndices(controller, _state.value.queue.size)
                _state.update { it.copy(playOrderIndices = order) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _state.update { it.copy(repeatMode = repeatMode) }
                if (!isInRestoreGuard()) {
                    scheduleSnapshotSave()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    seekGuardUntilMs = 0L
                    val pos = newPosition.positionMs.coerceAtLeast(0L)
                    _positionMs.value = pos
                    val offsetPos = (pos + currentLyricOffsetMs()).coerceAtLeast(0L)
                    updateActiveLyricIndex(offsetPos)
                    trackLyricsCoordinator.seekLyricon(offsetPos)
                    if (!isInRestoreGuard()) {
                        scheduleSnapshotSave()
                    }
                }
            }
        })
    }

    private fun syncCurrentTrackFromController(controller: MediaController) {
        val currentItem = controller.currentMediaItem ?: return
        val mediaId = currentItem.mediaId
        val itemUri = currentItem.localConfiguration?.uri?.toString()
        val queue = _state.value.queue
        val controllerIdx = controller.currentMediaItemIndex
        val indexedTrack = queue.getOrNull(controllerIdx)
        val idx = if (indexedTrack != null &&
            (indexedTrack.id == mediaId || indexedTrack.uri.toString() == itemUri)
        ) {
            controllerIdx
        } else {
            queue.indexOfFirst { it.id == mediaId || it.uri.toString() == itemUri }
                .takeIf { it >= 0 }
                ?: controllerIdx
        }
        val resolvedTrack = queue.getOrNull(idx) ?: return

        val activeEntryId = synchronized(sessionLock) {
            if (queueEntries.size != queue.size) {
                queueEntries = buildQueueEntries(queue)
            }
            if (sessionGeneration == 0L) sessionGeneration = 1L
            currentEntryId = queueEntries.getOrNull(idx)?.entryId
            lastProgressSaveElapsedMs = SystemClock.elapsedRealtime()
            currentEntryId
        }

        val dur = controller.duration.takeIf { it > 0L } ?: resolvedTrack.durationMs
        val rawPos = controller.currentPosition.coerceAtLeast(0L)
        val effectivePos = if (isInRestoreGuard() && rawPos <= 0L && restoredPositionGuardMs > 0L) {
            restoredPositionGuardMs
        } else {
            rawPos
        }
        _state.update {
            it.copy(
                currentTrack = resolvedTrack,
                currentIndex = idx,
                playOrderIndices = computePlayOrderIndices(controller, queue.size),
                durationMs = dur,
                lyrics = ParsedLyrics.EMPTY,
                activeLyricIndex = -1
            )
        }
        _positionMs.value = effectivePos
        historyTracker.reset(
            trackUri = resolvedTrack.uri.toString(),
            nowElapsedMs = SystemClock.elapsedRealtime(),
            entryId = activeEntryId
        )
        if (!controller.isPlaying) {
            historyTracker.onPaused()
        }
        pendingExoSampleRateHz = 0
        pendingExoBitrateBps = 0
        pendingIsDolby = false

        trackLyricsCoordinator.updateLyriconSong(
            track = resolvedTrack,
            lyrics = ParsedLyrics.EMPTY,
            durationMs = dur,
            positionMs = _positionMs.value,
            isPlaying = controller.isPlaying
        )
        loadTrackExtras(resolvedTrack)
        if (!isInRestoreGuard()) {
            scheduleSnapshotSave()
        }
    }

    private fun loadTrackExtras(track: Track, clearLyricCache: Boolean = false) {
        trackLyricsCoordinator.loadTrackExtras(
            track = track,
            clearLyricCache = clearLyricCache,
            exoSampleRateHz = pendingExoSampleRateHz,
            exoBitrateBps = pendingExoBitrateBps,
            isDolby = pendingIsDolby,
            isCurrentTrack = { _state.value.currentTrack?.uri == it.uri },
            onPublish = ::publishLyricsAndQuality
        )
    }

    private fun publishLyricsAndQuality(
        track: Track,
        parsedLyrics: ParsedLyrics,
        quality: AudioQuality?
    ) {
        val settings = settingsRepository.settings.value
        val pos = currentPositionMs()
        val offsetPos = (pos + settings.effectiveLyricOffsetMs(track.uri.toString())).coerceAtLeast(0L)
        val activeIdx = findActiveLyricIndex(parsedLyrics.lines, offsetPos)
        val dur = mediaController?.duration?.takeIf { it > 0L } ?: track.durationMs

        _state.update {
            it.copy(
                lyrics = parsedLyrics,
                activeLyricIndex = activeIdx,
                audioQuality = quality ?: it.audioQuality,
                durationMs = dur
            )
        }

        trackLyricsCoordinator.syncColorOsBridge(
            enabled = settings.colorOsLockscreenLyricEnabled,
            track = track,
            lyrics = parsedLyrics
        )
        sendMetadataRefresh()

        trackLyricsCoordinator.updateLyriconSong(
            track = track,
            lyrics = parsedLyrics,
            durationMs = dur,
            positionMs = offsetPos,
            isPlaying = mediaController?.isPlaying == true
        )
    }

    private fun observeSettings() {
        appScope.launch(mainDispatcher) {
            settingsRepository.settings
                .map { it.lyriconEnabled to it.lyriconDisplayTranslation }
                .distinctUntilChanged()
                .collect { (enabled, showTrans) ->
                    val s = _state.value
                    val track = s.currentTrack
                    val offsetPos = if (track != null) {
                        (currentPositionMs() + currentLyricOffsetMs(track.uri.toString())).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    trackLyricsCoordinator.updateLyriconSettings(
                        enabled = enabled,
                        displayTranslation = showTrans,
                        track = track,
                        lyrics = s.lyrics,
                        durationMs = s.durationMs,
                        offsetPosMs = offsetPos,
                        isPlaying = s.isPlaying
                    )
                }
        }

        appScope.launch(mainDispatcher) {
            settingsRepository.settings
                .map { it.colorOsLockscreenLyricEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    val s = _state.value
                    trackLyricsCoordinator.syncColorOsBridge(enabled, s.currentTrack, s.lyrics)
                    sendMetadataRefresh()
                }
        }

        appScope.launch(mainDispatcher) {
            settingsRepository.settings
                .map { Triple(it.embeddedLyricsFirst, it.lyricFilterCredits, it.lyricCleanRedundantRuby) }
                .distinctUntilChanged()
                .collect {
                    if (_state.value.currentTrack != null) {
                        reloadCurrentLyrics()
                    }
                }
        }

        appScope.launch(mainDispatcher) {
            settingsRepository.settings
                .map { Triple(it.aiAutoTranslateEnabled, it.aiApiKey.isNotBlank(), it.aiTargetLanguage) }
                .distinctUntilChanged()
                .collect {
                    trackLyricsCoordinator.clearAutoTranslationAttempts()
                    if (_state.value.currentTrack != null) {
                        reloadCurrentLyrics()
                    }
                }
        }

        appScope.launch(mainDispatcher) {
            settingsRepository.settings
                .map {
                    Triple(
                        it.onlineRubyDictEnabled,
                        it.rubyDictRepoUrl,
                        it.rubyDictApiUrl
                    )
                }
                .distinctUntilChanged()
                .collect {
                    if (_state.value.currentTrack != null) {
                        reloadCurrentLyrics()
                    }
                }
        }

        appScope.launch(mainDispatcher) {
            settingsRepository.settings
                .map { it.trackLyricOffsets }
                .distinctUntilChanged()
                .collect {
                    val offsetPos = (currentPositionMs() + currentLyricOffsetMs()).coerceAtLeast(0L)
                    updateActiveLyricIndex(offsetPos)
                    trackLyricsCoordinator.seekLyricon(offsetPos)
                }
        }
    }

    private fun startSyncLoop() {
        if (syncJob?.isActive == true) return
        historyTracker.startLoop(SystemClock.elapsedRealtime())
        syncJob = appScope.launch(mainDispatcher) {
            while (isActive) {
                val controller = mediaController
                if (controller == null || !controller.isPlaying) {
                    break
                }
                val nowElapsed = SystemClock.elapsedRealtime()

                val livePos = if (nowElapsed < seekGuardUntilMs) {
                    seekGuardPosMs
                } else {
                    controller.currentPosition.coerceAtLeast(0L)
                }
                _positionMs.value = livePos

                val settings = settingsRepository.settings.value
                val track = _state.value.currentTrack
                val offsetPos = (livePos + settings.effectiveLyricOffsetMs(track?.uri?.toString())).coerceAtLeast(0L)
                updateActiveLyricIndex(offsetPos)
                trackLyricsCoordinator.updateLyriconPosition(offsetPos)
                if (track != null && settings.listenHistoryEnabled) {
                    val uriStr = track.uri.toString()
                    val durationMs = _state.value.durationMs.takeIf { it > 0L } ?: track.durationMs
                    val activeEntryId = synchronized(sessionLock) { currentEntryId }
                    val event = historyTracker.onTickEvent(
                        trackUri = uriStr,
                        nowElapsedMs = nowElapsed,
                        playedAtWallMs = System.currentTimeMillis(),
                        durationMs = durationMs,
                        minDurationSec = settings.historyMinDurationSec,
                        minRatioPercent = settings.historyMinRatioPercent,
                        entryId = activeEntryId
                    )
                    if (event != null) {
                        appScope.launch(ioDispatcher) {
                            historyRepository.recordPlay(uriStr, event.eventId)
                        }
                    }
                }

                if (nowElapsed - lastProgressSaveElapsedMs >= PROGRESS_SAVE_INTERVAL_MS) {
                    val (gen, entryId) = synchronized(sessionLock) { sessionGeneration to currentEntryId }
                    if (entryId != null && gen > 0L) {
                        lastProgressSaveElapsedMs = nowElapsed
                        appScope.launch(ioDispatcher) {
                            sessionStore.saveProgressIfGeneration(
                                generation = gen,
                                currentEntryId = entryId,
                                positionMs = livePos
                            )
                        }
                    }
                }

                delay(70L)
            }
        }
    }

    private fun stopSyncLoop() {
        syncJob?.cancel()
        syncJob = null
    }

    private fun updateActiveLyricIndex(offsetPosMs: Long) {
        val currentState = _state.value
        val nextIdx = findActiveLyricIndex(currentState.lyrics.lines, offsetPosMs)
        if (nextIdx != currentState.activeLyricIndex) {
            _state.update { it.copy(activeLyricIndex = nextIdx) }
        }
    }

    private val snapshotWriteLock = Any()
    private val snapshotSeq = java.util.concurrent.atomic.AtomicLong(0L)

    private fun scheduleSnapshotSave(immediate: Boolean = false) {
        if (sessionStore.isReadOnlyProtected) return
        val s = _state.value
        val posMs = currentPositionMs().coerceAtLeast(0L)
        val seq = snapshotSeq.incrementAndGet()
        val snapshot = synchronized(sessionLock) {
            if (queueEntries.size != s.queue.size) {
                queueEntries = buildQueueEntries(s.queue)
            }
            if (s.queue.isNotEmpty() && sessionGeneration == 0L) {
                sessionGeneration = 1L
            }
            val resolvedEntryId = currentEntryId?.takeIf { id -> queueEntries.any { it.entryId == id } }
                ?: queueEntries.getOrNull(s.currentIndex)?.entryId
            currentEntryId = resolvedEntryId
            lastProgressSaveElapsedMs = SystemClock.elapsedRealtime()
            PlaybackSessionRestorer.createSnapshot(
                sessionGeneration = sessionGeneration,
                entries = queueEntries,
                currentEntryId = resolvedEntryId,
                positionMs = posMs,
                playOrderIndices = s.playOrderIndices,
                shuffleEnabled = s.shuffleEnabled,
                repeatMode = RepeatMode.fromCode(s.repeatMode),
                updatedAtMs = System.currentTimeMillis()
            )
        }
        val legacyKey = Triple(
            s.currentTrack?.uri?.toString(),
            s.shuffleEnabled,
            s.repeatMode
        )

        snapshotSaveJob?.cancel()
        snapshotSaveJob = appScope.launch(ioDispatcher) {
            if (!immediate) delay(300L)
            val saved = synchronized(snapshotWriteLock) {
                if (snapshotSeq.get() != seq) return@synchronized false
                sessionStore.saveSnapshot(snapshot)
            }
            if (saved && snapshotSeq.get() == seq && legacyKey != lastLegacySnapshotKey) {
                lastLegacySnapshotKey = legacyKey
                settingsRepository.savePlaybackSnapshot(
                    lastTrackUri = legacyKey.first,
                    shuffleEnabled = legacyKey.second,
                    repeatMode = legacyKey.third
                )
            }
        }
    }

    companion object {
        private const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
    }

    private fun sendMetadataRefresh() {
        mediaController?.sendCustomCommand(
            SessionCommand(PlaybackService.ACTION_REFRESH_METADATA, Bundle.EMPTY),
            Bundle.EMPTY
        )
    }

    private fun computePlayOrderIndices(controller: MediaController?, queueSize: Int): List<Int> {
        if (queueSize <= 0) return emptyList()
        if (controller == null || !controller.shuffleModeEnabled) {
            return (0 until queueSize).toList()
        }
        val timeline = controller.currentTimeline
        if (timeline.isEmpty || timeline.windowCount != queueSize) {
            return (0 until queueSize).toList()
        }
        val result = ArrayList<Int>(queueSize)
        val seen = BooleanArray(queueSize)
        var idx = timeline.getFirstWindowIndex(true)
        while (idx != C.INDEX_UNSET && idx in 0 until queueSize && !seen[idx]) {
            seen[idx] = true
            result.add(idx)
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
        }
        for (i in 0 until queueSize) {
            if (!seen[i]) result.add(i)
        }
        return result
    }
}
