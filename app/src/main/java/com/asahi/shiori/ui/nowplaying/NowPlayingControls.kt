package com.asahi.shiori.ui.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.lyrics.model.ParsedLyrics

/**
 * Thin Android wrapper bridging [OrientationCoverMorphState] into the single-source
 * `:shared-ui` [NowPlayingControls].
 */
@Composable
fun NowPlayingControls(
    currentPage: NowPlayingPage,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    lyrics: ParsedLyrics,
    audioQuality: AudioQuality,
    settings: AppSettings,
    volumeFraction: Float,
    activeOutputDevice: String?,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleFurigana: () -> Unit,
    onSetVocalActive: (Boolean) -> Unit,
    onVocalStrengthLive: (Float) -> Unit,
    onCommitVocalStrength: (Float) -> Unit,
    onVocalExpandedChange: (Boolean) -> Unit = {},
    onVolumeChange: (Float) -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onToggleLyricPage: () -> Unit,
    onToggleQueuePage: () -> Unit,
    onUserInteract: () -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    coverMorphState: OrientationCoverMorphState?,
    progressAnchorActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    NowPlayingControls(
        currentPage = currentPage,
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        lyrics = lyrics,
        audioQuality = audioQuality,
        settings = settings,
        volumeFraction = volumeFraction,
        activeOutputDevice = activeOutputDevice,
        onSeek = onSeek,
        onPrevious = onPrevious,
        onTogglePlayPause = onTogglePlayPause,
        onNext = onNext,
        onToggleTranslation = onToggleTranslation,
        onToggleFurigana = onToggleFurigana,
        onSetVocalActive = onSetVocalActive,
        onVocalStrengthLive = onVocalStrengthLive,
        onCommitVocalStrength = onCommitVocalStrength,
        onVocalExpandedChange = onVocalExpandedChange,
        onVolumeChange = onVolumeChange,
        onOpenOutputSwitcher = onOpenOutputSwitcher,
        onToggleLyricPage = onToggleLyricPage,
        onToggleQueuePage = onToggleQueuePage,
        onUserInteract = onUserInteract,
        onDragStateChange = onDragStateChange,
        progressTrackModifier = Modifier.orientationProgressAnchor(
            morphState = coverMorphState,
            isVertical = false,
            trackAlpha = 0.24f,
            fillAlpha = 0.92f,
            isActive = progressAnchorActive
        ),
        modifier = modifier
    )
}
