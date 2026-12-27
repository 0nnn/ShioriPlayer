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
import com.asahi.shiori.domain.model.AudioQuality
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
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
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

    val lyriconConnected: StateFlow<Boolean> get() = trackLyricsCoordinator.lyriconConnected
    val liveAudioLevel: Float get() = vocalProcessor.liveAudioLevel

    private val started = AtomicBoolean(false)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var syncJob: Job? = null
    private var snapshotSaveJob: Job? = null

    private val historyTracker = ListeningHistoryTracker()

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
        return if (live != null && live >= 0L) live else _positionMs.value
    }

    fun setVocalStrengthLive(strength: Float) {
        vocalProcessor.attenuationStrength = strength.coerceIn(0f, 1f)
    }

    fun playTrack(track: Track, queue: List<Track>) {
        val safeQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val targetIndex = safeQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        val targetTrack = safeQueue[targetIndex]

        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            val currentQueue = _state.value.queue
            val sameQueue = currentQueue.size == safeQueue.size &&
                currentQueue.zip(safeQueue).all { (a, b) -> a.uri == b.uri }

            if (sameQueue && controller.mediaItemCount == safeQueue.size) {
                controller.seekToDefaultPosition(targetIndex)
                controller.prepare()
                controller.play()
            } else {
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
                historyTracker.reset(targetTrack.uri.toString(), SystemClock.elapsedRealtime())
                appScope.launch(ioDispatcher) {
                    musicRepository.saveQueue(safeQueue)
                }
                loadTrackExtras(targetTrack)
                scheduleSnapshotSave()
            }
        }
    }

    fun playQueueShuffled(queue: List<Track>) {
        if (queue.isEmpty()) return
        appScope.launch(mainDispatcher) {
            mediaController?.shuffleModeEnabled = true
            val startTrack = queue.random()
            playTrack(startTrack, queue)
        }
    }

    fun playAtIndex(index: Int) {
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            val q = _state.value.queue
            if (index !in q.indices) return@launch
            controller.seekToDefaultPosition(index)
            controller.play()
        }
    }

    /**
     * Switches to [index] in the current queue while strictly preserving the existing
     * play/pause state (never auto-plays when currently paused).
     */
    fun seekToQueueIndex(index: Int) {
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            val q = _state.value.queue
            if (index !in q.indices) return@launch
            val shouldPlay = controller.isPlaying || controller.playWhenReady
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            controller.seekToDefaultPosition(index)
            if (shouldPlay) {
                controller.play()
            } else {
                controller.pause()
            }
        }
    }

    fun togglePlayPause() {
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                    controller.prepare()
                }
                controller.play()
            }
        }
    }

    fun play() {
        appScope.launch(mainDispatcher) {
            mediaController?.play()
        }
    }

    fun pause() {
        appScope.launch(mainDispatcher) {
            mediaController?.pause()
        }
    }

    fun seekTo(positionMs: Long) {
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
        }
    }

    fun seekToNext() {
        appScope.launch(mainDispatcher) {
            mediaController?.seekToNextMediaItem()
        }
    }

    fun seekToPrevious() {
        appScope.launch(mainDispatcher) {
            mediaController?.seekToPreviousMediaItem()
        }
    }

    fun toggleShuffle() {
        appScope.launch(mainDispatcher) {
            val controller = mediaController ?: return@launch
            controller.shuffleModeEnabled = !controller.shuffleModeEnabled
        }
    }

    fun cycleRepeatMode() {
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

    fun clearAutoTranslationSessionAndReload() {
        trackLyricsCoordinator.clearAutoTranslationAttempts()
        reloadCurrentLyrics()
    }

    fun sendLyriconDebugText(text: String) = trackLyricsCoordinator.sendLyriconDebugText(text)

    fun clearLyriconLyric() = trackLyricsCoordinator.clearLyriconLyric()

    private fun restoreSessionIfEmpty(controller: MediaController) {
        if (controller.mediaItemCount > 0) {
            syncCurrentTrackFromController(controller)
            return
        }
        appScope.launch(ioDispatcher) {
            val savedQueue = musicRepository.getSavedQueue()
            if (savedQueue.isEmpty()) return@launch
            val snapshot = settingsRepository.getPlaybackSnapshot()
            val startIndex = snapshot.lastTrackUri
                ?.let { savedUri -> savedQueue.indexOfFirst { it.uri.toString() == savedUri } }
                ?.takeIf { it >= 0 }
                ?: 0
            val startTrack = savedQueue[startIndex]

            withContext(mainDispatcher) {
                if (controller.mediaItemCount > 0) return@withContext
                // Cold start always restores at 00:00 (positionMs = 0L)
                controller.setMediaItems(savedQueue.map { it.toMediaItem() }, startIndex, 0L)
                controller.shuffleModeEnabled = snapshot.shuffleEnabled
                controller.repeatMode = snapshot.repeatMode
                controller.prepare()
                _state.update {
                    it.copy(
                        queue = savedQueue,
                        currentTrack = startTrack,
                        currentIndex = startIndex,
                        playOrderIndices = computePlayOrderIndices(controller, savedQueue.size),
                        durationMs = startTrack.durationMs,
                        shuffleEnabled = snapshot.shuffleEnabled,
                        repeatMode = snapshot.repeatMode,
                        activeLyricIndex = -1
                    )
                }
                _positionMs.value = 0L
                historyTracker.reset(startTrack.uri.toString(), SystemClock.elapsedRealtime())
                controller.sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_REFRESH_CUSTOM_LAYOUT, Bundle.EMPTY),
                    Bundle.EMPTY
                )
            }
            loadTrackExtras(startTrack)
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
                val offsetPos = (controller.currentPosition.coerceAtLeast(0L) +
                    currentLyricOffsetMs()).coerceAtLeast(0L)
                trackLyricsCoordinator.updateLyriconPlaybackState(isPlaying, offsetPos)
                if (isPlaying) {
                    startSyncLoop()
                } else {
                    stopSyncLoop()
                    _positionMs.value = controller.currentPosition.coerceAtLeast(0L)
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
                scheduleSnapshotSave()
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val order = computePlayOrderIndices(controller, _state.value.queue.size)
                _state.update { it.copy(playOrderIndices = order) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _state.update { it.copy(repeatMode = repeatMode) }
                scheduleSnapshotSave()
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
                }
            }
        })
    }

    private fun syncCurrentTrackFromController(controller: MediaController) {
        val currentItem = controller.currentMediaItem ?: return
        val mediaId = currentItem.mediaId
        val itemUri = currentItem.localConfiguration?.uri?.toString()
        val queue = _state.value.queue
        val idx = queue.indexOfFirst { it.id == mediaId || it.uri.toString() == itemUri }
        val resolvedTrack = if (idx >= 0) {
            queue[idx]
        } else {
            queue.getOrNull(controller.currentMediaItemIndex)
        } ?: return

        val dur = controller.duration.takeIf { it > 0L } ?: resolvedTrack.durationMs
        _state.update {
            it.copy(
                currentTrack = resolvedTrack,
                currentIndex = if (idx >= 0) idx else controller.currentMediaItemIndex,
                playOrderIndices = computePlayOrderIndices(controller, queue.size),
                durationMs = dur,
                lyrics = ParsedLyrics.EMPTY,
                activeLyricIndex = -1
            )
        }
        _positionMs.value = controller.currentPosition.coerceAtLeast(0L)
        historyTracker.reset(resolvedTrack.uri.toString(), SystemClock.elapsedRealtime())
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
        scheduleSnapshotSave()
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
                    val shouldRecord = historyTracker.onTick(
                        trackUri = uriStr,
                        nowElapsedMs = nowElapsed,
                        durationMs = durationMs,
                        minDurationSec = settings.historyMinDurationSec,
                        minRatioPercent = settings.historyMinRatioPercent
                    )
                    if (shouldRecord) {
                        appScope.launch(ioDispatcher) {
                            historyRepository.recordPlay(uriStr)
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

    private fun scheduleSnapshotSave() {
        snapshotSaveJob?.cancel()
        snapshotSaveJob = appScope.launch(ioDispatcher) {
            delay(300L)
            val s = _state.value
            settingsRepository.savePlaybackSnapshot(
                lastTrackUri = s.currentTrack?.uri?.toString(),
                shuffleEnabled = s.shuffleEnabled,
                repeatMode = s.repeatMode
            )
        }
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
