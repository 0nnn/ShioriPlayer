package com.asahi.shiori.desktop.audio

import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopResourceRegistry
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.PlaybackQueueEntry
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiParsedTranslateResult
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.RedundantRubyCleaner
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.asahi.shiori.playback.AudioOutputState
import com.asahi.shiori.playback.FilePlaybackSessionStore
import com.asahi.shiori.playback.LOCAL_SOURCE_NODE_ID
import com.asahi.shiori.playback.ListeningHistoryEvent
import com.asahi.shiori.playback.ListeningHistoryTracker
import com.asahi.shiori.playback.OutputSelection
import com.asahi.shiori.playback.PlaybackSessionRestorer
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.playback.ReplayGainCalculator
import com.asahi.shiori.playback.SessionRestoreResult
import com.asahi.shiori.playback.SessionRestoreStatus
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.playback.SleepTimerManager
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.playback.findActiveLyricIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Full Desktop [PlaybackPort] bridging [DesktopAudioEngine], [DesktopAudioScanner] lyrics,
 * shared [RubyDictRepository], [AiTranslationService]/[AiTranslationCache], [SleepTimerManager],
 * [ListeningHistoryTracker], [FilePlaybackSessionStore], ReplayGain, and persisted volume settings.
 */
class DesktopPlaybackController(
    private val engine: DesktopAudioEngine,
    private val scanner: DesktopAudioScanner,
    private val libraryRepository: DesktopLibraryRepository,
    private val settingsStore: DesktopSettingsStore,
    private val scope: CoroutineScope,
    private val rubyDictRepository: RubyDictRepository? = null,
    private val aiTranslationService: AiTranslationService? = null,
    private val aiTranslationCache: AiTranslationCache? = null,
    private val sleepTimerManager: SleepTimerManager? = null,
    private val sessionStore: FilePlaybackSessionStore? = null,
    private val resourceRegistry: DesktopResourceRegistry? = null,
    private val elapsedClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val outputCatalog: DesktopAudioOutputCatalog = DesktopAudioOutputCatalog()
) : PlaybackPort, AutoCloseable {

    private val historyTracker = ListeningHistoryTracker()
    private val fallbackSleepTimerState = MutableStateFlow(SleepTimerState())

    private val sessionLock = Any()
    private val snapshotWriteLock = Any()
    private val volumePersistLock = Any()
    private val snapshotSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private var snapshotSaveJob: Job? = null
    private var pendingVolumePersist: Float? = null
    private var volumePersistJob: Job? = null
    private var queueEntries: List<PlaybackQueueEntry> = emptyList()
    private var currentEntryId: String? = null
    private var sessionGeneration: Long = 0L
    private var activeStreamRequestId: Long = 0L
    private var hasActiveEngineStream: Boolean = false
    private var streamNaturallyEnded: Boolean = false
    private var preferredOutputDeviceId: String? = null
    private var confirmedOutputDeviceId: String? = null
    @Volatile
    private var hasUserStartedPlayback: Boolean = false
    @Volatile
    private var lastProgressSaveElapsedMs: Long = 0L

    internal fun currentStreamRequestIdForTest(): Long = synchronized(sessionLock) { activeStreamRequestId }

    private var lyricsLoadJob: Job? = null
    private var rubyOverlayJob: Job? = null
    private var autoTranslateJob: Job? = null
    private val autoTranslateAttemptedKeys = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    fun clearAutoTranslationSession() {
        autoTranslateAttemptedKeys.clear()
    }

    private val _state = MutableStateFlow(
        SharedPlaybackState(
            volume = settingsStore.config.value.volume.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0.85f },
            isConnected = true
        )
    )
    override val state: StateFlow<SharedPlaybackState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    override val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _audioOutput = MutableStateFlow(
        AudioOutputState(selection = OutputSelection.UNSUPPORTED)
    )
    override val audioOutput: StateFlow<AudioOutputState> = _audioOutput.asStateFlow()

    val preferredOutputId: String?
        get() = synchronized(sessionLock) { preferredOutputDeviceId }

    val lastOutputQueryError: String?
        get() = outputCatalog.snapshot.queryError

    private val _sessionRestoreResult = MutableStateFlow<SessionRestoreResult?>(null)
    val sessionRestoreResult: StateFlow<SessionRestoreResult?> = _sessionRestoreResult.asStateFlow()

    override val sleepTimerState: StateFlow<SleepTimerState>
        get() = sleepTimerManager?.state ?: fallbackSleepTimerState

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    val backendLabel: String get() = engine.backendLabel

    init {
        refreshAudioOutputs()
        syncDspSettings(settingsStore.settings.value)
        applyEffectiveGain(_state.value.currentTrack, _state.value.volume)
        sleepTimerManager?.attachPlaybackHooks(
            isTrackPlaying = { _state.value.isPlaying },
            onShutdown = {
                synchronized(sessionLock) {
                    activeStreamRequestId += 1L
                    hasActiveEngineStream = false
                    streamNaturallyEnded = false
                }
                pause()
                engine.stop()
            }
        )
        scope.launch {
            settingsStore.settings.collect { settings ->
                syncDspSettings(settings)
                applyEffectiveGain(_state.value.currentTrack, _state.value.volume)
                updateLyricIndex(_positionMs.value)
            }
        }
    }

    /**
     * Refreshes the enumerated desktop audio outputs without opening any audio line or altering playback.
     * Selection capability remains [OutputSelection.UNSUPPORTED] until H007 implements verified switching.
     */
    fun refreshAudioOutputs(): AudioOutputState {
        val snap = outputCatalog.refresh()
        val confirmedActive = synchronized(sessionLock) { confirmedOutputDeviceId }
        val next = AudioOutputState(
            selection = OutputSelection.UNSUPPORTED,
            devices = snap.devices,
            activeDeviceId = confirmedActive,
            isSwitching = false
        )
        _audioOutput.value = next
        return next
    }

    private fun syncDspSettings(settings: com.asahi.shiori.domain.model.AppSettings) {
        engine.configureVocalAttenuation(
            featureEnabled = settings.vocalSeparationEnabled,
            active = settings.vocalSeparationActive,
            strength = settings.vocalSeparationStrength
        )
    }

    /**
     * Restores the previously saved playback session paused at its saved entry and timestamp
     * without auto-playing audio or recording listening history. Never overwrites active playback
     * if the user already started playing a track before disk restoration completes.
     */
    suspend fun restoreSavedSession(): SessionRestoreResult {
        if (hasUserStartedPlayback || _state.value.currentTrack != null) {
            return SessionRestoreResult(
                status = SessionRestoreStatus.EMPTY,
                diagnostic = "Skipped session restore because playback is already active."
            )
        }
        val loadOutcome = withContext(Dispatchers.IO) {
            sessionStore?.load()
        }
        if (hasUserStartedPlayback || _state.value.currentTrack != null) {
            return SessionRestoreResult(
                status = SessionRestoreStatus.EMPTY,
                diagnostic = "Skipped session restore because user started playback during disk load."
            )
        }

        if (loadOutcome?.unsupportedFutureVersion == true) {
            val unsupported = SessionRestoreResult(
                status = SessionRestoreStatus.UNSUPPORTED_VERSION,
                diagnostic = "Saved playback session uses an unsupported newer schemaVersion."
            )
            _sessionRestoreResult.value = unsupported
            return unsupported
        }

        val snapshot = loadOutcome?.snapshot
            ?: settingsStore.config.value.lastSession.takeIf {
                it.entries.isNotEmpty() || !it.lastTrackUri.isNullOrBlank()
            }
        val currentTracks = libraryRepository.tracks.value
        val tracksByUri = currentTracks.associateBy { it.uri }
        val resourcesById = withContext(Dispatchers.IO) {
            resourceRegistry?.snapshotRecordsById().orEmpty()
        }
        val legacyQueue = if (snapshot != null && snapshot.entries.isEmpty() && !snapshot.lastTrackUri.isNullOrBlank()) {
            tracksByUri[snapshot.lastTrackUri]?.let { listOf(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val result = PlaybackSessionRestorer.restore(
            snapshot = snapshot,
            legacyQueue = legacyQueue,
            resolveEntry = { entry ->
                PlaybackSessionRestorer.defaultResolveLocalEntry(
                    entry = entry,
                    tracksByUri = tracksByUri,
                    resourcesById = resourcesById,
                    availableTracks = currentTracks
                )
            }
        )

        if (hasUserStartedPlayback || _state.value.currentTrack != null) {
            return SessionRestoreResult(
                status = SessionRestoreStatus.EMPTY,
                diagnostic = "Skipped session restore because user started playback before apply."
            )
        }

        _sessionRestoreResult.value = result
        if (result.isPlayableRestore && result.currentIndex in result.queue.indices) {
            val activeTrack = result.queue[result.currentIndex]
            val restoredGeneration = ((snapshot?.sessionGeneration ?: 0L) + 1L).coerceAtLeast(1L)
            synchronized(sessionLock) {
                queueEntries = result.entries
                currentEntryId = result.currentEntryId
                sessionGeneration = restoredGeneration
                hasActiveEngineStream = false
                streamNaturallyEnded = false
                _positionMs.value = result.positionMs
            }
            historyTracker.reset(
                trackUri = activeTrack.uri,
                nowElapsedMs = elapsedClockMs(),
                entryId = result.currentEntryId,
                resourceId = result.entries.getOrNull(result.currentIndex)?.resourceId
            )
            historyTracker.onPaused()
            applyEffectiveGain(
                track = activeTrack,
                volume = _state.value.volume,
                queue = result.queue,
                currentIndex = result.currentIndex,
                shuffleEnabled = result.shuffleEnabled
            )
            _state.update { prev ->
                prev.copy(
                    currentTrack = activeTrack,
                    queue = result.queue,
                    currentIndex = result.currentIndex,
                    isPlaying = false,
                    durationMs = activeTrack.durationMs.coerceAtLeast(0L),
                    shuffleEnabled = result.shuffleEnabled,
                    repeatMode = result.repeatMode,
                    playOrderIndices = result.playOrderIndices,
                    lyrics = ParsedLyrics.EMPTY,
                    activeLyricIndex = -1,
                    audioQuality = libraryRepository.qualityFor(activeTrack.uri)
                )
            }
            loadLyricsForTrack(activeTrack)
        }
        return result
    }

    override fun playTrack(track: MediaTrack, queue: List<MediaTrack>) {
        val safeQueue = queue.ifEmpty { listOf(track) }
        val targetIndex = safeQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        val activeTrack = safeQueue[targetIndex]
        val order = buildPlayOrder(safeQueue.size, targetIndex, _state.value.shuffleEnabled)
        val entries = safeQueue.map(::createQueueEntry)
        startTrackAt(
            track = activeTrack,
            queue = safeQueue,
            entries = entries,
            index = targetIndex,
            order = order,
            startMs = 0L
        )
    }

    override fun playQueueShuffled(queue: List<MediaTrack>) {
        if (queue.isEmpty()) return
        val order = queue.indices.shuffled()
        val firstIndex = order.first()
        val entries = queue.map(::createQueueEntry)
        _state.update { it.copy(shuffleEnabled = true) }
        startTrackAt(
            track = queue[firstIndex],
            queue = queue,
            entries = entries,
            index = firstIndex,
            order = order,
            startMs = 0L
        )
    }

    override fun skipToQueueIndex(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val entries = synchronized(sessionLock) {
            if (queueEntries.size == current.queue.size) queueEntries else current.queue.map(::createQueueEntry)
        }
        startTrackAt(
            track = current.queue[index],
            queue = current.queue,
            entries = entries,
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
        val fadeEnabled = settingsStore.settings.value.fadePlayEnabled
        val nowElapsed = elapsedClockMs()
        val launchTarget = synchronized(sessionLock) {
            val current = _state.value
            val track = current.currentTrack ?: return
            if (current.isPlaying) return
            hasUserStartedPlayback = true
            _lastError.value = null
            val restartAtZero = streamNaturallyEnded ||
                (_positionMs.value >= current.durationMs && current.durationMs > 0L)
            val startPos = if (restartAtZero) 0L else _positionMs.value.coerceAtLeast(0L)
            val launchNeeded = !hasActiveEngineStream || !engine.hasActiveSession || restartAtZero
            if (launchNeeded) {
                sessionGeneration += 1L
                activeStreamRequestId += 1L
                hasActiveEngineStream = true
                streamNaturallyEnded = false
                _positionMs.value = startPos
                updateLyricIndex(startPos)
            }
            historyTracker.startLoop(nowElapsed)
            _state.update { it.copy(isPlaying = true) }
            val entry = queueEntries.getOrNull(current.currentIndex)
            track to PlayLaunchInfo(
                needsLaunch = launchNeeded,
                generation = sessionGeneration,
                requestId = activeStreamRequestId,
                entryId = entry?.entryId ?: currentEntryId,
                resourceId = entry?.resourceId,
                startMs = startPos
            )
        }
        val (track, launchInfo) = launchTarget
        if (launchInfo.needsLaunch) {
            launchAudioStream(
                track = track,
                startMs = launchInfo.startMs,
                activeGeneration = launchInfo.generation,
                requestId = launchInfo.requestId,
                activeEntryId = launchInfo.entryId,
                activeResourceId = launchInfo.resourceId,
                fadeIn = fadeEnabled
            )
            commitSessionSnapshot(async = true)
        } else {
            engine.resume(fadeIn = fadeEnabled)
        }
    }

    override fun pause() {
        val fadeEnabled = settingsStore.settings.value.fadePlayEnabled
        synchronized(sessionLock) {
            _state.update { it.copy(isPlaying = false) }
            historyTracker.onPaused()
        }
        engine.pause(fadeOut = fadeEnabled)
        commitSessionSnapshot(async = true)
    }

    override fun seekTo(positionMs: Long) {
        val launchTarget = synchronized(sessionLock) {
            val current = _state.value
            val track = current.currentTrack ?: return
            val maxDur = current.durationMs.coerceAtLeast(0L)
            val targetMs = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
            val entry = queueEntries.getOrNull(current.currentIndex)
            activeStreamRequestId += 1L
            streamNaturallyEnded = false
            hasActiveEngineStream = current.isPlaying
            _positionMs.value = targetMs
            updateLyricIndex(targetMs)
            if (current.isPlaying) {
                _lastError.value = null
            }
            track to PlayLaunchInfo(
                needsLaunch = current.isPlaying,
                generation = sessionGeneration,
                requestId = activeStreamRequestId,
                entryId = entry?.entryId ?: currentEntryId,
                resourceId = entry?.resourceId,
                startMs = targetMs
            )
        }
        val (track, launchInfo) = launchTarget
        if (!launchInfo.needsLaunch) {
            engine.stop()
        } else {
            launchAudioStream(
                track = track,
                startMs = launchInfo.startMs,
                activeGeneration = launchInfo.generation,
                requestId = launchInfo.requestId,
                activeEntryId = launchInfo.entryId,
                activeResourceId = launchInfo.resourceId,
                fadeIn = false
            )
        }
        commitSessionSnapshot(async = true)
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
        synchronized(sessionLock) {
            sessionGeneration += 1L
        }
        _state.update { prev ->
            val nextShuffle = !prev.shuffleEnabled
            prev.copy(
                shuffleEnabled = nextShuffle,
                playOrderIndices = buildPlayOrder(prev.queue.size, prev.currentIndex, nextShuffle)
            )
        }
        applyEffectiveGain(_state.value.currentTrack, _state.value.volume)
        commitSessionSnapshot(async = true)
    }

    override fun cycleRepeatMode() {
        synchronized(sessionLock) {
            sessionGeneration += 1L
        }
        _state.update { prev -> prev.copy(repeatMode = prev.repeatMode.next()) }
        commitSessionSnapshot(async = true)
    }

    override fun setVolume(volume: Float) {
        if (!volume.isFinite()) return
        val clamped = volume.coerceIn(0f, 1f).let { if (it == 0f) 0f else it }
        _state.update { it.copy(volume = clamped) }
        applyEffectiveGain(_state.value.currentTrack, clamped)
        enqueueVolumePersist(clamped)
    }

    private fun enqueueVolumePersist(volume: Float) {
        val jobToStart: Job? = synchronized(volumePersistLock) {
            pendingVolumePersist = volume
            if (volumePersistJob?.isActive == true) {
                null
            } else {
                val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    while (true) {
                        val target = synchronized(volumePersistLock) {
                            val next = pendingVolumePersist
                            pendingVolumePersist = null
                            if (next == null) {
                                volumePersistJob = null
                            }
                            next
                        } ?: break
                        settingsStore.updateConfig { it.copy(volume = target) }
                    }
                }
                volumePersistJob = job
                job
            }
        }
        jobToStart?.start()
    }

    internal suspend fun awaitVolumePersistenceForTest() {
        while (true) {
            val job = synchronized(volumePersistLock) { volumePersistJob } ?: return
            job.join()
            val stillPending = synchronized(volumePersistLock) {
                pendingVolumePersist != null || volumePersistJob?.isActive == true
            }
            if (!stillPending) return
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
        val insertedEntry = createQueueEntry(track)
        synchronized(sessionLock) {
            val base = if (queueEntries.size == current.queue.size) {
                queueEntries.toMutableList()
            } else {
                current.queue.map(::createQueueEntry).toMutableList()
            }
            base.add(insertIdx, insertedEntry)
            queueEntries = base
            currentEntryId = base.getOrNull(current.currentIndex)?.entryId
            sessionGeneration += 1L
        }
        _state.update { it.copy(queue = nextQueue, playOrderIndices = nextOrder) }
        commitSessionSnapshot(async = true)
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
        val appendedEntry = createQueueEntry(track)
        synchronized(sessionLock) {
            val base = if (queueEntries.size == current.queue.size) {
                queueEntries
            } else {
                current.queue.map(::createQueueEntry)
            }
            queueEntries = base + appendedEntry
            currentEntryId = queueEntries.getOrNull(current.currentIndex)?.entryId
            sessionGeneration += 1L
        }
        _state.update { it.copy(queue = nextQueue, playOrderIndices = nextOrder) }
        commitSessionSnapshot(async = true)
    }

    override fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        if (current.queue.size == 1) {
            synchronized(sessionLock) {
                queueEntries = emptyList()
                currentEntryId = null
                sessionGeneration += 1L
                activeStreamRequestId += 1L
                hasActiveEngineStream = false
                streamNaturallyEnded = false
                historyTracker.onPaused()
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
            }
            engine.stop()
            commitSessionSnapshot(async = true)
            return
        }
        val nextQueue = current.queue.toMutableList().apply { removeAt(index) }
        val nextEntries = synchronized(sessionLock) {
            val base = if (queueEntries.size == current.queue.size) {
                queueEntries.toMutableList()
            } else {
                current.queue.map(::createQueueEntry).toMutableList()
            }
            base.removeAt(index)
            base
        }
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
                entries = nextEntries,
                index = adjustedCurrent,
                order = nextOrder,
                startMs = 0L
            )
        } else {
            synchronized(sessionLock) {
                queueEntries = nextEntries
                currentEntryId = nextEntries.getOrNull(adjustedCurrent)?.entryId
                sessionGeneration += 1L
            }
            _state.update {
                it.copy(queue = nextQueue, currentIndex = adjustedCurrent, playOrderIndices = nextOrder)
            }
            commitSessionSnapshot(async = true)
        }
    }

    override fun startSleepTimer(minutes: Int) {
        sleepTimerManager?.start(minutes)
    }

    override fun cancelSleepTimer() {
        sleepTimerManager?.cancel()
    }

    override suspend fun loadTrackTagDetails(track: MediaTrack): TrackTagDetails = withContext(Dispatchers.IO) {
        val quality = libraryRepository.qualityFor(track.uri)
        TrackTagDetails(
            title = track.title,
            artist = track.artist,
            album = track.album,
            year = track.year?.takeIf { it > 0 }?.toString(),
            genre = track.genre,
            bitrateKbps = quality.bitrateKbps.takeIf { it > 0 },
            sampleRateHz = quality.sampleRateHz.takeIf { it > 0 }
        )
    }

    override fun close() {
        synchronized(sessionLock) {
            activeStreamRequestId += 1L
            hasActiveEngineStream = false
            streamNaturallyEnded = false
        }
        if (hasUserStartedPlayback || _state.value.currentTrack != null) {
            commitSessionSnapshot(async = false)
        }
        lyricsLoadJob?.cancel()
        rubyOverlayJob?.cancel()
        autoTranslateJob?.cancel()
        sleepTimerManager?.detachPlaybackHooks()
        engine.close()
    }

    private data class PlayLaunchInfo(
        val needsLaunch: Boolean,
        val generation: Long,
        val requestId: Long,
        val entryId: String?,
        val resourceId: String?,
        val startMs: Long = 0L
    )

    private fun createQueueEntry(track: MediaTrack): PlaybackQueueEntry = PlaybackQueueEntry(
        entryId = "e-${UUID.randomUUID()}",
        trackUri = track.uri,
        resourceId = resourceRegistry?.getOrAssignResourceId(track),
        sourceNodeId = LOCAL_SOURCE_NODE_ID,
        title = track.title,
        artist = track.artist,
        album = track.album,
        durationMs = track.durationMs
    )

    private fun commitSessionSnapshot(async: Boolean) {
        val store = sessionStore ?: return
        if (store.isReadOnlyProtected) return
        val currentState = _state.value
        val seq = snapshotSeq.incrementAndGet()
        val snapshot = synchronized(sessionLock) {
            val entries = if (queueEntries.size == currentState.queue.size) {
                queueEntries
            } else {
                currentState.queue.map(::createQueueEntry).also { queueEntries = it }
            }
            val entryId = currentEntryId?.takeIf { id -> entries.any { it.entryId == id } }
                ?: entries.getOrNull(currentState.currentIndex)?.entryId
            currentEntryId = entryId
            PlaybackSessionRestorer.createSnapshot(
                sessionGeneration = sessionGeneration,
                entries = entries,
                currentEntryId = entryId,
                positionMs = _positionMs.value,
                playOrderIndices = currentState.playOrderIndices,
                shuffleEnabled = currentState.shuffleEnabled,
                repeatMode = currentState.repeatMode,
                updatedAtMs = System.currentTimeMillis()
            )
        }
        snapshotSaveJob?.cancel()
        if (async) {
            snapshotSaveJob = scope.launch(Dispatchers.IO) {
                synchronized(snapshotWriteLock) {
                    if (snapshotSeq.get() == seq) {
                        store.saveSnapshot(snapshot)
                    }
                }
            }
        } else {
            synchronized(snapshotWriteLock) {
                if (snapshotSeq.get() == seq) {
                    runCatching { store.saveSnapshot(snapshot) }
                }
            }
        }
    }

    private fun startTrackAt(
        track: MediaTrack,
        queue: List<MediaTrack>,
        entries: List<PlaybackQueueEntry>,
        index: Int,
        order: List<Int>,
        startMs: Long
    ) {
        hasUserStartedPlayback = true
        val nowElapsed = elapsedClockMs()
        val quality = libraryRepository.qualityFor(track.uri)
        val activeEntry = entries.getOrNull(index) ?: createQueueEntry(track)

        lyricsLoadJob?.cancel()
        rubyOverlayJob?.cancel()
        autoTranslateJob?.cancel()

        val (activeGeneration, requestId) = synchronized(sessionLock) {
            queueEntries = entries
            currentEntryId = activeEntry.entryId
            sessionGeneration += 1L
            activeStreamRequestId += 1L
            hasActiveEngineStream = true
            streamNaturallyEnded = false
            _lastError.value = null
            _positionMs.value = startMs
            historyTracker.reset(
                trackUri = track.uri,
                nowElapsedMs = nowElapsed,
                entryId = activeEntry.entryId,
                resourceId = activeEntry.resourceId
            )
            lastProgressSaveElapsedMs = nowElapsed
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
                    audioQuality = quality
                )
            }
            sessionGeneration to activeStreamRequestId
        }

        applyEffectiveGain(
            track = track,
            volume = _state.value.volume,
            queue = queue,
            currentIndex = index,
            shuffleEnabled = _state.value.shuffleEnabled
        )

        launchAudioStream(
            track = track,
            startMs = startMs,
            activeGeneration = activeGeneration,
            requestId = requestId,
            activeEntryId = activeEntry.entryId,
            activeResourceId = activeEntry.resourceId,
            fadeIn = settingsStore.settings.value.fadePlayEnabled
        )
        commitSessionSnapshot(async = true)
        loadLyricsForTrack(track)
    }

    private fun loadLyricsForTrack(track: MediaTrack) {
        lyricsLoadJob?.cancel()
        rubyOverlayJob?.cancel()
        autoTranslateJob?.cancel()
        lyricsLoadJob = scope.launch(Dispatchers.IO) {
            val settings = settingsStore.settings.value
            val loaded = scanner.loadLyrics(track, settings)
            if (loaded.isEmpty) return@launch

            val fingerprint = AiTranslationService.computeLyricsFingerprint(loaded)
            val cachedTranslations = if (settings.aiAutoTranslateEnabled) {
                aiTranslationCache?.get(track.uri, settings.aiTargetLanguage, fingerprint)
            } else {
                null
            }
            val initialLyrics = if (!cachedTranslations.isNullOrEmpty()) {
                mergeTranslations(loaded, cachedTranslations)
            } else {
                loaded
            }

            publishLyricsIfCurrent(track.uri, initialLyrics)

            if (rubyDictRepository != null && settings.onlineRubyDictEnabled) {
                launchRubyDictOverlay(track, loaded, settings)
            }

            if (aiTranslationService != null &&
                settings.aiAutoTranslateEnabled &&
                settings.aiApiKey.isNotBlank() &&
                cachedTranslations == null
            ) {
                launchAutoTranslate(track, loaded, fingerprint, settings)
            }
        }
    }

    private fun launchRubyDictOverlay(
        track: MediaTrack,
        baseLyrics: ParsedLyrics,
        settings: AppSettings
    ) {
        val repo = rubyDictRepository ?: return
        rubyOverlayJob?.cancel()
        rubyOverlayJob = scope.launch(Dispatchers.IO) {
            try {
                val overlaid = repo.resolveOverlay(
                    track = track,
                    lyrics = baseLyrics,
                    settings = settings
                ) ?: return@launch
                val cleaned = if (settings.lyricCleanRedundantRuby) {
                    RedundantRubyCleaner.clean(overlaid)
                } else {
                    overlaid
                }
                if (_state.value.currentTrack?.uri != track.uri) return@launch
                val current = _state.value.lyrics
                val merged = if (!current.isEmpty && current.lines.size == cleaned.lines.size) {
                    ParsedLyrics.fromLines(
                        cleaned.lines.mapIndexed { idx, newLine ->
                            val tr = current.lines[idx].translation
                            if (!tr.isNullOrBlank() && newLine.translation.isNullOrBlank()) {
                                newLine.copy(translation = tr)
                            } else {
                                newLine
                            }
                        }
                    )
                } else {
                    cleaned
                }
                publishLyricsIfCurrent(track.uri, merged)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep locally loaded lyrics intact if online dictionary lookup fails.
            }
        }
    }

    private fun launchAutoTranslate(
        track: MediaTrack,
        baseLyrics: ParsedLyrics,
        lyricsFingerprint: String,
        settings: AppSettings
    ) {
        val service = aiTranslationService ?: return
        val attemptKey = "${track.uri}|${settings.aiTargetLanguage.name}|${settings.aiModel}|$lyricsFingerprint"
        if (!autoTranslateAttemptedKeys.add(attemptKey)) return

        autoTranslateJob?.cancel()
        autoTranslateJob = scope.launch(Dispatchers.IO) {
            try {
                val result = service.translateParsedLyrics(
                    parsedLyrics = baseLyrics,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    config = AiApiConfig(
                        baseUrl = settings.aiApiBaseUrl,
                        apiKey = settings.aiApiKey,
                        model = settings.aiModel
                    ),
                    targetLanguage = settings.aiTargetLanguage
                )
                if (result is AiParsedTranslateResult.Success) {
                    aiTranslationCache?.put(
                        trackUri = track.uri,
                        targetLanguage = settings.aiTargetLanguage,
                        fingerprint = lyricsFingerprint,
                        translationsByIndex = result.translationsByIndex
                    )
                    if (result.translationCount > 0 && _state.value.currentTrack?.uri == track.uri) {
                        val current = _state.value.lyrics
                        val merged = if (!current.isEmpty && current.lines.size == result.updatedLyrics.lines.size) {
                            ParsedLyrics.fromLines(
                                current.lines.mapIndexed { idx, curLine ->
                                    val tr = result.updatedLyrics.lines[idx].translation
                                    if (!tr.isNullOrBlank()) curLine.copy(translation = tr) else curLine
                                }
                            )
                        } else {
                            result.updatedLyrics
                        }
                        publishLyricsIfCurrent(track.uri, merged)
                    }
                }
            } catch (ce: CancellationException) {
                autoTranslateAttemptedKeys.remove(attemptKey)
                throw ce
            } catch (_: Throwable) {
                // Keep locally loaded lyrics intact if AI translation fails unexpectedly.
            }
        }
    }

    private fun mergeTranslations(base: ParsedLyrics, translations: Map<Int, String>): ParsedLyrics {
        return ParsedLyrics.fromLines(
            base.lines.mapIndexed { idx, line ->
                val tr = translations[idx]
                if (!tr.isNullOrBlank() && line.translation.isNullOrBlank()) {
                    line.copy(translation = tr)
                } else {
                    line
                }
            }
        )
    }

    private fun publishLyricsIfCurrent(trackUri: String, lyrics: ParsedLyrics) {
        if (_state.value.currentTrack?.uri != trackUri) return
        val offsetMs = settingsStore.settings.value.effectiveLyricOffsetMs(trackUri)
        val activeIdx = findActiveLyricIndex(lyrics.lines, _positionMs.value + offsetMs)
        _state.update { it.copy(lyrics = lyrics, activeLyricIndex = activeIdx) }
    }

    internal fun applyPositionUpdateForRequest(
        track: MediaTrack,
        requestId: Long,
        activeGeneration: Long,
        activeEntryId: String?,
        activeResourceId: String?,
        pos: Long
    ) {
        val nowElapsed = elapsedClockMs()
        val settings = settingsStore.settings.value
        val store = sessionStore
        var historyEventToRecord: ListeningHistoryEvent? = null
        var progressSaveGeneration: Long? = null

        synchronized(sessionLock) {
            if (activeStreamRequestId != requestId || !_state.value.isPlaying) {
                return
            }
            _positionMs.value = pos
            updateLyricIndex(pos)
            if (settings.listenHistoryEnabled) {
                historyEventToRecord = historyTracker.onTickEvent(
                    trackUri = track.uri,
                    nowElapsedMs = nowElapsed,
                    playedAtWallMs = System.currentTimeMillis(),
                    durationMs = track.durationMs,
                    minDurationSec = settings.historyMinDurationSec,
                    minRatioPercent = settings.historyMinRatioPercent,
                    entryId = activeEntryId,
                    resourceId = activeResourceId
                )
            }
            if (store != null && activeEntryId != null &&
                nowElapsed - lastProgressSaveElapsedMs >= PROGRESS_SAVE_INTERVAL_MS
            ) {
                lastProgressSaveElapsedMs = nowElapsed
                progressSaveGeneration = sessionGeneration.coerceAtLeast(activeGeneration)
            }
        }

        // Dispatch async persistence/history writes strictly outside sessionLock.
        historyEventToRecord?.let { event ->
            scope.launch { libraryRepository.recordRecentPlay(track.uri, event) }
        }
        val saveGen = progressSaveGeneration
        if (store != null && activeEntryId != null && saveGen != null) {
            scope.launch(Dispatchers.IO) {
                synchronized(snapshotWriteLock) {
                    store.saveProgressIfGeneration(
                        generation = saveGen,
                        currentEntryId = activeEntryId,
                        positionMs = pos
                    )
                }
            }
        }
    }

    private fun launchAudioStream(
        track: MediaTrack,
        startMs: Long,
        activeGeneration: Long,
        requestId: Long,
        activeEntryId: String?,
        activeResourceId: String?,
        fadeIn: Boolean = false
    ) {
        val path = track.contentPath
        if (path.isNullOrBlank()) {
            engine.stop()
            synchronized(sessionLock) {
                if (activeStreamRequestId == requestId) {
                    activeStreamRequestId += 1L
                    hasActiveEngineStream = false
                    streamNaturallyEnded = false
                    _lastError.value = "Track has no local file path"
                    _state.update { it.copy(isPlaying = false) }
                }
            }
            return
        }
        val file = File(path)
        engine.playFile(
            file = file,
            startMs = startMs,
            fadeIn = fadeIn,
            onPositionMs = { pos ->
                applyPositionUpdateForRequest(
                    track = track,
                    requestId = requestId,
                    activeGeneration = activeGeneration,
                    activeEntryId = activeEntryId,
                    activeResourceId = activeResourceId,
                    pos = pos
                )
            },
            onCompleted = {
                // Separate stream termination (synchronous) from queue auto-advance (async on scope):
                // Even if the user pauses before the queued coroutine executes, `hasActiveEngineStream`
                // and `streamNaturallyEnded` already reflect that this engine stream has exited.
                val streamEndedForCurrentRequest = synchronized(sessionLock) {
                    if (activeStreamRequestId == requestId) {
                        hasActiveEngineStream = false
                        streamNaturallyEnded = true
                        true
                    } else {
                        false
                    }
                }
                if (streamEndedForCurrentRequest) {
                    scope.launch {
                        val shouldAdvanceQueue = synchronized(sessionLock) {
                            if (activeStreamRequestId == requestId) {
                                activeStreamRequestId += 1L
                                hasActiveEngineStream = false
                                _state.value.isPlaying
                            } else {
                                false
                            }
                        }
                        if (shouldAdvanceQueue) {
                            handleTrackCompleted()
                        }
                    }
                }
            },
            onError = { message ->
                synchronized(sessionLock) {
                    if (activeStreamRequestId == requestId) {
                        activeStreamRequestId += 1L
                        hasActiveEngineStream = false
                        streamNaturallyEnded = false
                        _lastError.value = message
                        _state.update { it.copy(isPlaying = false) }
                    }
                }
            }
        )
    }

    private fun handleTrackCompleted() {
        if (sleepTimerManager?.onTrackNaturallyEnded() == true) {
            return
        }
        val current = _state.value
        val track = current.currentTrack ?: return
        val entries = synchronized(sessionLock) {
            if (queueEntries.size == current.queue.size) queueEntries else current.queue.map(::createQueueEntry)
        }
        when (current.repeatMode) {
            RepeatMode.ONE -> startTrackAt(
                track = track,
                queue = current.queue,
                entries = entries,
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
                    synchronized(sessionLock) {
                        hasActiveEngineStream = false
                        streamNaturallyEnded = true
                        historyTracker.onPaused()
                        _positionMs.value = current.durationMs
                        _state.update { it.copy(isPlaying = false) }
                    }
                    commitSessionSnapshot(async = true)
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

    private fun applyEffectiveGain(
        track: MediaTrack?,
        volume: Float,
        queue: List<MediaTrack> = _state.value.queue,
        currentIndex: Int = _state.value.currentIndex,
        shuffleEnabled: Boolean = _state.value.shuffleEnabled
    ) {
        val preferAlbumInAuto = ReplayGainCalculator.shouldPreferAlbumInAuto(
            previousAlbum = queue.getOrNull(currentIndex - 1)?.album,
            currentAlbum = track?.album ?: queue.getOrNull(currentIndex)?.album,
            nextAlbum = queue.getOrNull(currentIndex + 1)?.album,
            shuffleEnabled = shuffleEnabled
        )
        val rgLinear = ReplayGainCalculator.computeLinearGain(
            track = track,
            settings = settingsStore.settings.value,
            preferAlbumInAuto = preferAlbumInAuto
        )
        engine.setLinearGain((volume * rgLinear).coerceIn(0f, ReplayGainCalculator.MAX_GAIN))
    }

    private fun buildPlayOrder(size: Int, anchorIndex: Int, shuffled: Boolean): List<Int> {
        if (size <= 0) return emptyList()
        if (!shuffled) return (0 until size).toList()
        val remaining = (0 until size).filter { it != anchorIndex }.shuffled()
        return if (anchorIndex in 0 until size) listOf(anchorIndex) + remaining else remaining
    }

    companion object {
        private const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
    }
}
