package com.asahi.shiori.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.asahi.shiori.MainActivity
import com.asahi.shiori.R
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.domain.model.CodecMode
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.bridge.ColorOsLyricBridge
import com.asahi.shiori.lyrics.bridge.LyriconBridge
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject

@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var replayGainProcessor: ReplayGainAudioProcessor

    @Inject
    lateinit var vocalProcessor: VocalAttenuationAudioProcessor

    @Inject
    lateinit var usbBitPerfectController: UsbBitPerfectController

    @Inject
    lateinit var colorOsLyricBridge: ColorOsLyricBridge

    @Inject
    lateinit var lyriconBridge: LyriconBridge

    @Inject
    lateinit var sleepTimerManager: SleepTimerManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fadeController = FadeController(serviceScope)

    private var exoPlayer: ExoPlayer? = null
    private var forwardingPlayer: ForwardingPlayer? = null
    private var mediaSession: MediaSession? = null
    private val forwardingListeners = CopyOnWriteArrayList<Player.Listener>()

    private var crossfadeMonitorJob: Job? = null
    private var errorRecoveryJob: Job? = null
    private var consecutiveErrorCount: Int = 0
    private var isCrossfadeDucking: Boolean = false

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val initialSettings = settingsRepository.settings.value
        syncDspSettings(
            vocalEnabled = initialSettings.vocalSeparationEnabled,
            vocalActive = initialSettings.vocalSeparationActive,
            vocalStrength = initialSettings.vocalSeparationStrength,
            meteringEnabled = initialSettings.fluidShaderEnabled
        )
        usbBitPerfectController.setEnabled(initialSettings.usbBitPerfectEnabled)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val extensionMode = when (initialSettings.codecMode) {
            CodecMode.AUTO -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            CodecMode.FFMPEG -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
            CodecMode.SYSTEM -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
        }

        val player = ExoPlayer.Builder(
            this,
            FlamingoRenderersFactory(this, replayGainProcessor, vocalProcessor)
                .setEnableAudioFloatOutput(initialSettings.audioFloatOutput)
                .setEnableDecoderFallback(true)
                .setEnableAudioOutputPlaybackParameters(initialSettings.hardwareAudioTrackPlaybackParams)
                .setExtensionRendererMode(extensionMode)
        )
            .setAudioAttributes(audioAttributes, initialSettings.audioAttributesEnabled)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exoPlayer = player
        syncAudioOffload(player, initialSettings)

        val wrapped = object : ForwardingPlayer(player) {
            override fun addListener(listener: Player.Listener) {
                forwardingListeners.addIfAbsent(listener)
                super.addListener(listener)
            }

            override fun removeListener(listener: Player.Listener) {
                forwardingListeners.remove(listener)
                super.removeListener(listener)
            }

            override fun getMediaMetadata(): MediaMetadata {
                val base = super.getMediaMetadata()
                val wantColorOs = settingsRepository.settings.value.colorOsLockscreenLyricEnabled
                val lyricJson = colorOsLyricBridge.currentLyricInfoJson.value
                if (!wantColorOs || lyricJson.isNullOrEmpty()) return base

                val extras = Bundle(base.extras ?: Bundle.EMPTY)
                extras.putString(EXTRA_COLOR_OS_LYRIC_INFO, lyricJson)
                return base.buildUpon().setExtras(extras).build()
            }

            override fun play() {
                fadeController.fadePlay(player, settingsRepository.settings.value.fadePlayEnabled)
            }

            override fun pause() {
                fadeController.fadePause(player, settingsRepository.settings.value.fadePlayEnabled)
            }

            override fun isPlaying(): Boolean {
                return super.isPlaying() && !fadeController.isFadingToPause
            }
        }
        forwardingPlayer = wrapped

        sleepTimerManager.attachPlaybackHooks(
            isTrackPlaying = {
                player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
            },
            onShutdown = {
                fadeController.cancel(player, resetVolume = true)
                player.pause()
                player.stop()
                pauseAllPlayersAndStopSelf()
            }
        )

        wrapped.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                ) {
                    if (sleepTimerManager.onTrackNaturallyEnded()) {
                        return
                    }
                }
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    errorRecoveryJob?.cancel()
                    errorRecoveryJob = null
                    consecutiveErrorCount = 0
                }
                val settings = settingsRepository.settings.value
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && settings.crossfadeEnabled) {
                    val fadeInMs = (settings.crossfadeDurationSec * 500L).coerceIn(500L, 6000L)
                    isCrossfadeDucking = false
                    fadeController.crossfadeIn(player, fadeInMs)
                } else if (isCrossfadeDucking || (player.volume < 0.99f && wrapped.isPlaying)) {
                    isCrossfadeDucking = false
                    fadeController.cancel(player, resetVolume = true)
                } else {
                    isCrossfadeDucking = false
                }
                syncReplayGainForCurrentItem(player)
            }

            override fun onTracksChanged(tracks: Tracks) {
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                        for (i in 0 until group.length) {
                            if (group.isTrackSelected(i)) {
                                val fmt = group.getTrackFormat(i)
                                if (fmt.sampleRate > 0) {
                                    usbBitPerfectController.onTrackFormatChanged(
                                        sampleRateHz = fmt.sampleRate,
                                        channelCount = fmt.channelCount,
                                        pcmEncoding = fmt.pcmEncoding
                                    )
                                }
                                return
                            }
                        }
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    consecutiveErrorCount = 0
                } else if (playbackState == Player.STATE_ENDED) {
                    sleepTimerManager.onTrackNaturallyEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(
                    TAG,
                    "Playback error (${error.errorCodeName}) at index ${player.currentMediaItemIndex}",
                    error
                )
                if (!player.playWhenReady || player.mediaItemCount <= 0) return
                if (consecutiveErrorCount >= MAX_CONSECUTIVE_ERRORS) return

                consecutiveErrorCount++
                isCrossfadeDucking = false
                fadeController.cancel(player, resetVolume = true)

                val attempt = consecutiveErrorCount
                val isTransientAudioOrCodecError = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                    PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED -> true
                    else -> false
                }

                errorRecoveryJob?.cancel()
                errorRecoveryJob = serviceScope.launch {
                    delay(250L)
                    if (!player.playWhenReady || player.mediaItemCount <= 0) return@launch
                    if (attempt == 1 && isTransientAudioOrCodecError) {
                        player.prepare()
                        player.play()
                    } else if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    }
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
                    if (isCrossfadeDucking) {
                        isCrossfadeDucking = false
                        fadeController.cancel(player, resetVolume = true)
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateCrossfadeMonitor(player)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                updateNotificationCustomButtons(wrapped)
                updateCrossfadeMonitor(player)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                updateNotificationCustomButtons(wrapped)
                syncReplayGainForCurrentItem(player)
            }
        })

        mediaSession = MediaSession.Builder(this, wrapped)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setShowPlayButtonIfPlaybackIsSuppressed(true)
            .setCallback(SessionCallback(wrapped))
            .build()

        ensureNotificationChannel()
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(NOTIFICATION_ID)
            .setChannelId(CHANNEL_ID)
            .build()
        notificationProvider.setSmallIcon(R.drawable.shiori_icon_notification)
        setMediaNotificationProvider(notificationProvider)

        updateNotificationCustomButtons(wrapped)
        observeSettingsAndColorOs(player, wrapped)
    }

    private inner class SessionCallback(
        private val wrappedPlayer: ForwardingPlayer
    ) : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
                .add(SessionCommand(ACTION_REFRESH_METADATA, Bundle.EMPTY))
                .add(SessionCommand(ACTION_REFRESH_CUSTOM_LAYOUT, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_TOGGLE_SHUFFLE -> {
                    wrappedPlayer.shuffleModeEnabled = !wrappedPlayer.shuffleModeEnabled
                    updateNotificationCustomButtons(wrappedPlayer)
                }
                ACTION_CYCLE_REPEAT -> {
                    wrappedPlayer.repeatMode = when (wrappedPlayer.repeatMode) {
                        REPEAT_MODE_OFF -> REPEAT_MODE_ALL
                        REPEAT_MODE_ALL -> REPEAT_MODE_ONE
                        else -> REPEAT_MODE_OFF
                    }
                    updateNotificationCustomButtons(wrappedPlayer)
                }
                ACTION_REFRESH_METADATA -> notifyMetadataChanged(wrappedPlayer)
                ACTION_REFRESH_CUSTOM_LAYOUT -> updateNotificationCustomButtons(wrappedPlayer)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun observeSettingsAndColorOs(player: ExoPlayer, wrapped: ForwardingPlayer) {
        serviceScope.launch {
            settingsRepository.settings
                .map { it.notificationEnableIcon to it.notificationSmallerIcon }
                .distinctUntilChanged()
                .collect {
                    updateNotificationCustomButtons(wrapped)
                }
        }

        serviceScope.launch {
            settingsRepository.settings
                .map {
                    DspParams(
                        vocalEnabled = it.vocalSeparationEnabled,
                        vocalActive = it.vocalSeparationActive,
                        vocalStrength = it.vocalSeparationStrength,
                        meteringEnabled = it.fluidShaderEnabled
                    )
                }
                .distinctUntilChanged()
                .collect { params ->
                    syncDspSettings(
                        vocalEnabled = params.vocalEnabled,
                        vocalActive = params.vocalActive,
                        vocalStrength = params.vocalStrength,
                        meteringEnabled = params.meteringEnabled
                    )
                }
        }

        serviceScope.launch {
            settingsRepository.settings
                .map {
                    ReplayGainParams(
                        mode = it.replayGainMode,
                        preampDb = it.replayGainPreampDb,
                        fallbackGainDb = it.replayGainFallbackGainDb,
                        preventClipping = it.replayGainPreventClipping
                    )
                }
                .distinctUntilChanged()
                .collect {
                    syncReplayGainForCurrentItem(player)
                }
        }

        serviceScope.launch {
            settingsRepository.settings
                .map { it.usbBitPerfectEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    usbBitPerfectController.setEnabled(enabled)
                }
        }

        serviceScope.launch {
            settingsRepository.settings
                .map {
                    OffloadParams(
                        offloadEnabled = it.audioOffloadEnabled,
                        vocalActive = it.vocalSeparationEnabled && it.vocalSeparationActive,
                        meteringEnabled = it.fluidShaderEnabled,
                        replayGainActive = it.replayGainMode != ReplayGainMode.OFF,
                        bitPerfectEnabled = it.usbBitPerfectEnabled
                    )
                }
                .distinctUntilChanged()
                .collect {
                    syncAudioOffload(player, settingsRepository.settings.value)
                }
        }

        serviceScope.launch {
            settingsRepository.settings
                .map { it.crossfadeEnabled }
                .distinctUntilChanged()
                .collect {
                    updateCrossfadeMonitor(player)
                }
        }

        serviceScope.launch {
            combine(
                settingsRepository.settings.map { it.colorOsLockscreenLyricEnabled }.distinctUntilChanged(),
                colorOsLyricBridge.currentLyricInfoJson
            ) { enabled, json -> enabled to json }
                .distinctUntilChanged()
                .collect {
                    notifyMetadataChanged(wrapped)
                }
        }
    }

    private fun syncReplayGainForCurrentItem(player: ExoPlayer) {
        val settings = settingsRepository.settings.value
        val item = player.currentMediaItem
        val extras = item?.mediaMetadata?.extras
        val trackGain = extras?.takeIf { it.containsKey(Track.EXTRA_RG_TRACK_GAIN) }
            ?.getFloat(Track.EXTRA_RG_TRACK_GAIN)
        val trackPeak = extras?.takeIf { it.containsKey(Track.EXTRA_RG_TRACK_PEAK) }
            ?.getFloat(Track.EXTRA_RG_TRACK_PEAK)
        val albumGain = extras?.takeIf { it.containsKey(Track.EXTRA_RG_ALBUM_GAIN) }
            ?.getFloat(Track.EXTRA_RG_ALBUM_GAIN)
        val albumPeak = extras?.takeIf { it.containsKey(Track.EXTRA_RG_ALBUM_PEAK) }
            ?.getFloat(Track.EXTRA_RG_ALBUM_PEAK)

        val currentAlbum = item?.mediaMetadata?.albumTitle?.toString()
        val idx = player.currentMediaItemIndex
        val previousAlbum = if (idx > 0 && idx <= player.mediaItemCount) {
            player.getMediaItemAt(idx - 1).mediaMetadata.albumTitle?.toString()
        } else {
            null
        }
        val nextAlbum = if (idx >= 0 && idx + 1 < player.mediaItemCount) {
            player.getMediaItemAt(idx + 1).mediaMetadata.albumTitle?.toString()
        } else {
            null
        }
        val preferAlbumInAuto = ReplayGainCalculator.shouldPreferAlbumInAuto(
            previousAlbum = previousAlbum,
            currentAlbum = currentAlbum,
            nextAlbum = nextAlbum,
            shuffleEnabled = player.shuffleModeEnabled
        )

        replayGainProcessor.targetLinearGain = ReplayGainCalculator.computeLinearGain(
            mode = settings.replayGainMode,
            trackGainDb = trackGain,
            trackPeak = trackPeak,
            albumGainDb = albumGain,
            albumPeak = albumPeak,
            preampDb = settings.replayGainPreampDb,
            fallbackGainDb = settings.replayGainFallbackGainDb,
            preventClipping = settings.replayGainPreventClipping,
            preferAlbumInAuto = preferAlbumInAuto
        )
    }

    @OptIn(UnstableApi::class)
    private fun syncAudioOffload(player: ExoPlayer, settings: com.asahi.shiori.domain.model.AppSettings) {
        val anySoftwareDsp = (settings.vocalSeparationEnabled && settings.vocalSeparationActive) ||
            settings.fluidShaderEnabled ||
            settings.replayGainMode != ReplayGainMode.OFF ||
            settings.usbBitPerfectEnabled
        val mode = if (settings.audioOffloadEnabled && !anySoftwareDsp) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }
        val offloadPrefs = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(mode)
            .setIsGaplessSupportRequired(true)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(offloadPrefs)
            .build()
    }

    private fun updateCrossfadeMonitor(player: ExoPlayer) {
        val settings = settingsRepository.settings.value
        val shouldRun = player.isPlaying && settings.crossfadeEnabled && player.repeatMode != REPEAT_MODE_ONE
        if (!shouldRun) {
            crossfadeMonitorJob?.cancel()
            crossfadeMonitorJob = null
            if (isCrossfadeDucking) {
                isCrossfadeDucking = false
                fadeController.applyCrossfadeDucking(player, 1f)
            }
            return
        }
        if (crossfadeMonitorJob?.isActive == true) return
        crossfadeMonitorJob = serviceScope.launch {
            while (isActive) {
                val curSettings = settingsRepository.settings.value
                if (!player.isPlaying ||
                    !curSettings.crossfadeEnabled ||
                    player.repeatMode == REPEAT_MODE_ONE ||
                    sleepTimerManager.state.value.phase == SleepTimerPhase.WAITING_TRACK_END
                ) {
                    if (isCrossfadeDucking) {
                        isCrossfadeDucking = false
                        fadeController.applyCrossfadeDucking(player, 1f)
                    }
                    break
                }
                val durationMs = player.duration
                val posMs = player.currentPosition
                val fadeWindowMs = (curSettings.crossfadeDurationSec * 500L).coerceIn(500L, 6000L)
                if (durationMs > 15_000L && posMs > 1000L) {
                    val remainingMs = durationMs - posMs
                    if (remainingMs in 0..fadeWindowMs) {
                        isCrossfadeDucking = true
                        val targetVol = AudioFadeEnvelope.crossfadeDuckingGain(
                            remainingMs = remainingMs,
                            windowMs = fadeWindowMs
                        )
                        fadeController.applyCrossfadeDucking(player, targetVol)
                    } else if (isCrossfadeDucking) {
                        isCrossfadeDucking = false
                        fadeController.applyCrossfadeDucking(player, 1f)
                    }
                }
                delay(100L)
            }
        }
    }

    private fun syncDspSettings(
        vocalEnabled: Boolean,
        vocalActive: Boolean,
        vocalStrength: Float,
        meteringEnabled: Boolean
    ) {
        vocalProcessor.vocalFeatureEnabled = vocalEnabled
        vocalProcessor.vocalAttenuationActive = vocalActive
        vocalProcessor.attenuationStrength = vocalStrength.coerceIn(0f, 1f)
        vocalProcessor.meteringEnabled = meteringEnabled
    }

    private fun notifyMetadataChanged(wrapped: ForwardingPlayer) {
        runCatching {
            val updated = wrapped.mediaMetadata
            forwardingListeners.forEach { listener ->
                listener.onMediaMetadataChanged(updated)
            }
        }
    }

    private fun updateNotificationCustomButtons(player: Player) {
        val session = mediaSession ?: return
        val settings = settingsRepository.settings.value
        if (!settings.notificationEnableIcon) {
            session.setCustomLayout(emptyList())
            return
        }

        val small = settings.notificationSmallerIcon
        val shuffleIcon = if (player.shuffleModeEnabled) {
            if (small) R.drawable.ic_mini_shuffle else R.drawable.ic_shuffle
        } else {
            if (small) R.drawable.ic_mini_shuffle_off else R.drawable.ic_shuffle_off
        }
        val repeatIcon = when (player.repeatMode) {
            REPEAT_MODE_ONE -> if (small) R.drawable.ic_mini_repeat_one else R.drawable.ic_repeat_one
            REPEAT_MODE_ALL -> if (small) R.drawable.ic_mini_repeat else R.drawable.ic_repeat
            else -> if (small) R.drawable.ic_mini_repeat_off else R.drawable.ic_repeat_off
        }

        val shuffleButton = CommandButton.Builder()
            .setIconResId(shuffleIcon)
            .setDisplayName(ACTION_TOGGLE_SHUFFLE)
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .build()

        val repeatButton = CommandButton.Builder()
            .setIconResId(repeatIcon)
            .setDisplayName(ACTION_CYCLE_REPEAT)
            .setSessionCommand(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
            .build()

        session.setCustomLayout(ImmutableList.of(shuffleButton, repeatButton))
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ContextCompat.getSystemService(this, NotificationManager::class.java) ?: return
            // Remove legacy IMPORTANCE_NONE channel so Android/ColorOS never suppresses foreground playback notification
            runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Shiori Media Control",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shiori Media Control Notification Channel"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        sleepTimerManager.detachPlaybackHooks()
        errorRecoveryJob?.cancel()
        errorRecoveryJob = null
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = null
        fadeController.cancel(exoPlayer, resetVolume = true)
        serviceScope.cancel()
        lyriconBridge.destroy()
        colorOsLyricBridge.clear()
        usbBitPerfectController.release()
        replayGainProcessor.targetLinearGain = 1f
        vocalProcessor.resetState()
        forwardingListeners.clear()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        exoPlayer?.run {
            release()
            exoPlayer = null
        }
        forwardingPlayer = null
        super.onDestroy()
    }

    private data class DspParams(
        val vocalEnabled: Boolean,
        val vocalActive: Boolean,
        val vocalStrength: Float,
        val meteringEnabled: Boolean
    )

    private data class ReplayGainParams(
        val mode: ReplayGainMode,
        val preampDb: Float,
        val fallbackGainDb: Float,
        val preventClipping: Boolean
    )

    private data class OffloadParams(
        val offloadEnabled: Boolean,
        val vocalActive: Boolean,
        val meteringEnabled: Boolean,
        val replayGainActive: Boolean,
        val bitPerfectEnabled: Boolean
    )

    companion object {
        private const val TAG = "PlaybackService"
        private const val MAX_CONSECUTIVE_ERRORS = 3
        private const val NOTIFICATION_ID = 1145
        private const val LEGACY_CHANNEL_ID = "ShioriMediaControlChannel"
        private const val CHANNEL_ID = "ShioriMediaControlChannelV2"
        private const val EXTRA_COLOR_OS_LYRIC_INFO = "lyricInfo"

        const val ACTION_TOGGLE_SHUFFLE = "com.asahi.shiori.ACTION_TOGGLE_SHUFFLE"
        const val ACTION_CYCLE_REPEAT = "com.asahi.shiori.ACTION_CYCLE_REPEAT"
        const val ACTION_REFRESH_METADATA = "com.asahi.shiori.ACTION_REFRESH_METADATA"
        const val ACTION_REFRESH_CUSTOM_LAYOUT = "com.asahi.shiori.ACTION_REFRESH_CUSTOM_LAYOUT"
    }
}
