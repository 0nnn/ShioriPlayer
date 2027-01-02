package com.asahi.shiori.data.repository

import com.asahi.shiori.data.datastore.SettingsDataStore
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.CodecMode
import com.asahi.shiori.domain.model.FluidQuality
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: SettingsDataStore,
    @param:ApplicationScope private val appScope: CoroutineScope
) {
    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()
    val credentialPersistenceAvailable: StateFlow<Boolean> = dataStore.credentialPersistenceAvailable
    val isCredentialPersistenceAvailable: Boolean
        get() = dataStore.isCredentialPersistenceAvailable

    val settings: StateFlow<AppSettings> = dataStore.settings
        .onEach { _isLoaded.value = true }
        .stateIn(
            scope = appScope,
            started = SharingStarted.Eagerly,
            initialValue = AppSettings()
        )

    suspend fun readSettingsOnce(): AppSettings = dataStore.settings.first().also {
        _isLoaded.value = true
    }

    suspend fun getPlaybackSnapshot(): PlaybackSessionSnapshot = dataStore.playbackSnapshot.first()

    suspend fun savePlaybackSnapshot(lastTrackUri: String?, shuffleEnabled: Boolean, repeatMode: Int) {
        dataStore.updatePlaybackSnapshot(lastTrackUri, shuffleEnabled, repeatMode)
    }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.setThemeMode(mode)
    suspend fun setScreenCornerSet(set: Boolean) = dataStore.setScreenCornerSet(set)
    suspend fun setScreenCornerDp(dp: Int) = dataStore.setScreenCornerDp(dp)
    suspend fun setShowVolumeBar(v: Boolean) = dataStore.setShowVolumeBar(v)
    suspend fun setBackgroundEffect(v: Boolean) = dataStore.setBackgroundEffect(v)
    suspend fun setFullScreenStaticCover(v: Boolean) = dataStore.setFullScreenStaticCover(v)
    suspend fun setBarBlurEffect(v: Boolean) = dataStore.setBarBlurEffect(v)
    suspend fun setHapticFeedback(v: Boolean) = dataStore.setHapticFeedback(v)
    suspend fun setUiScale(v: Float) = dataStore.setUiScale(v)

    suspend fun setRefreshEveryTime(v: Boolean) = dataStore.setRefreshEveryTime(v)
    suspend fun setExcludeUnderOneMinute(v: Boolean) = dataStore.setExcludeUnderOneMinute(v)
    suspend fun setReadEmbeddedCover(v: Boolean) = dataStore.setReadEmbeddedCover(v)
    suspend fun setSongSortOrder(order: SongSortOrder) = dataStore.setSongSortOrder(order)
    suspend fun setSortDescending(desc: Boolean) = dataStore.setSortDescending(desc)

    suspend fun setSearchResultNotAsPlaylist(v: Boolean) = dataStore.setSearchResultNotAsPlaylist(v)
    suspend fun setListenHistoryEnabled(v: Boolean) = dataStore.setListenHistoryEnabled(v)
    suspend fun setHistoryMinRatioPercent(v: Int) = dataStore.setHistoryMinRatioPercent(v)
    suspend fun setHistoryMinDurationSec(v: Int) = dataStore.setHistoryMinDurationSec(v)
    suspend fun setFadePlayEnabled(v: Boolean) = dataStore.setFadePlayEnabled(v)
    suspend fun setCrossfadeEnabled(v: Boolean) = dataStore.setCrossfadeEnabled(v)
    suspend fun setCrossfadeDurationSec(v: Int) = dataStore.setCrossfadeDurationSec(v)

    suspend fun setNowPlayingTranslation(v: Boolean) = dataStore.setNowPlayingTranslation(v)
    suspend fun resetLyricSettings() = dataStore.resetLyricSettings()
    suspend fun setLyricFontSizeSp(v: Float) = dataStore.setLyricFontSizeSp(v)
    suspend fun setLyricWeight(w: LyricWeight) = dataStore.setLyricWeight(w)
    suspend fun setLyricLineBalance(v: Boolean) = dataStore.setLyricLineBalance(v)
    suspend fun setLyricBlurEffect(v: Boolean) = dataStore.setLyricBlurEffect(v)
    suspend fun setLyricFuriganaEnabled(v: Boolean) = dataStore.setLyricFuriganaEnabled(v)
    suspend fun setLyricCleanRedundantRuby(v: Boolean) = dataStore.setLyricCleanRedundantRuby(v)
    suspend fun setOnlineRubyDictEnabled(v: Boolean) = dataStore.setOnlineRubyDictEnabled(v)
    suspend fun setRubySource(repo: String, api: String) = dataStore.setRubySource(repo, api)
    suspend fun setEmbeddedLyricsFirst(v: Boolean) = dataStore.setEmbeddedLyricsFirst(v)
    suspend fun setLyricFilterCredits(v: Boolean) = dataStore.setLyricFilterCredits(v)
    suspend fun setTrackLyricOffsetMs(trackUri: String, offsetMs: Int) = dataStore.setTrackLyricOffsetMs(trackUri, offsetMs)
    suspend fun adjustTrackLyricOffsetMs(trackUri: String, deltaMs: Int): Int = dataStore.adjustTrackLyricOffsetMs(trackUri, deltaMs)

    suspend fun setNotificationEnableIcon(v: Boolean) = dataStore.setNotificationEnableIcon(v)
    suspend fun setNotificationSmallerIcon(v: Boolean) = dataStore.setNotificationSmallerIcon(v)

    suspend fun setLyriconEnabled(v: Boolean) = dataStore.setLyriconEnabled(v)
    suspend fun setLyriconDisplayTranslation(v: Boolean) = dataStore.setLyriconDisplayTranslation(v)
    suspend fun setColorOsLockscreenLyricEnabled(v: Boolean) = dataStore.setColorOsLockscreenLyricEnabled(v)

    suspend fun setAudioAttributesEnabled(v: Boolean) = dataStore.setAudioAttributesEnabled(v)
    suspend fun setCodecMode(mode: CodecMode) = dataStore.setCodecMode(mode)
    suspend fun setHardwareAudioTrackPlaybackParams(v: Boolean) = dataStore.setHardwareAudioTrackPlaybackParams(v)
    suspend fun setAudioFloatOutput(v: Boolean) = dataStore.setAudioFloatOutput(v)
    suspend fun setUsbBitPerfectEnabled(v: Boolean) = dataStore.setUsbBitPerfectEnabled(v)
    suspend fun setReplayGainMode(mode: ReplayGainMode) = dataStore.setReplayGainMode(mode)
    suspend fun setReplayGainPreampDb(v: Float) = dataStore.setReplayGainPreampDb(v)
    suspend fun setReplayGainFallbackGainDb(v: Float) = dataStore.setReplayGainFallbackGainDb(v)
    suspend fun setReplayGainPreventClipping(v: Boolean) = dataStore.setReplayGainPreventClipping(v)

    suspend fun setFluidShaderEnabled(v: Boolean) = dataStore.setFluidShaderEnabled(v)
    suspend fun setFluidShaderQuality(q: FluidQuality) = dataStore.setFluidShaderQuality(q)
    suspend fun setFluidShaderAudioScale(v: Boolean) = dataStore.setFluidShaderAudioScale(v)
    suspend fun setFluidShaderManualAdjust(v: Boolean) = dataStore.setFluidShaderManualAdjust(v)
    suspend fun setFluidShaderBlurStrength(v: Float) = dataStore.setFluidShaderBlurStrength(v)
    suspend fun setFluidShaderAnimSpeed(v: Float) = dataStore.setFluidShaderAnimSpeed(v)
    suspend fun setFluidShaderAudioResponse(v: Float) = dataStore.setFluidShaderAudioResponse(v)

    suspend fun setVocalSeparationEnabled(v: Boolean) = dataStore.setVocalSeparationEnabled(v)
    suspend fun setVocalSeparationActive(v: Boolean) = dataStore.setVocalSeparationActive(v)
    suspend fun setVocalSeparationStrength(v: Float) = dataStore.setVocalSeparationStrength(v)
    suspend fun setAudioOffloadEnabled(v: Boolean) = dataStore.setAudioOffloadEnabled(v)
    suspend fun setAdaptiveRefreshRateEnabled(v: Boolean) = dataStore.setAdaptiveRefreshRateEnabled(v)
    suspend fun setLandscapeVerticalLyricsEnabled(v: Boolean) = dataStore.setLandscapeVerticalLyricsEnabled(v)
    suspend fun setLandscapeVerticalCjkEnabled(v: Boolean) = dataStore.setLandscapeVerticalCjkEnabled(v)
    suspend fun setLandscapePhoneImmersiveEnabled(v: Boolean) = dataStore.setLandscapePhoneImmersiveEnabled(v)
    suspend fun setLandscapeImmersiveStatusInfoEnabled(v: Boolean) = dataStore.setLandscapeImmersiveStatusInfoEnabled(v)
    suspend fun setAiAutoTranslateEnabled(v: Boolean) = dataStore.setAiAutoTranslateEnabled(v)
    suspend fun setAiConfig(config: AiApiConfig) = dataStore.setAiConfig(config)
    suspend fun setAiTargetLanguage(lang: AiTargetLanguage) = dataStore.setAiTargetLanguage(lang)
}
