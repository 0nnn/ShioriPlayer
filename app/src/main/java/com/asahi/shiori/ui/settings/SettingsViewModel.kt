package com.asahi.shiori.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asahi.shiori.data.repository.HistoryRepository
import com.asahi.shiori.data.repository.MusicRepository
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.CodecMode
import com.asahi.shiori.domain.model.FluidQuality
import com.asahi.shiori.domain.model.Folder
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiConnectionTestResult
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.ruby.DEFAULT_RUBY_DICT_REPO_URL
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.asahi.shiori.lyrics.ruby.RubyDictSyncInfo
import com.asahi.shiori.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val musicRepository: MusicRepository,
    private val historyRepository: HistoryRepository,
    private val playbackController: PlaybackController,
    private val aiTranslationService: AiTranslationService,
    private val aiTranslationCache: AiTranslationCache,
    private val rubyDictRepository: RubyDictRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val folders: StateFlow<List<Folder>> = musicRepository.folders
    val isScanning: StateFlow<Boolean> = musicRepository.isScanning
    val lyriconConnected: StateFlow<Boolean> = playbackController.lyriconConnected
    val rubyDictSyncInfo: StateFlow<RubyDictSyncInfo> = rubyDictRepository.syncInfo

    init {
        viewModelScope.launch { rubyDictRepository.loadLocalStats() }
    }

    fun scanLibrary(onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val count = musicRepository.scanLibrary()
            onResult(count)
        }
    }

    fun setFolderHidden(path: String, hidden: Boolean) {
        viewModelScope.launch { musicRepository.setFolderHidden(path, hidden) }
    }

    fun clearHistory() {
        viewModelScope.launch { historyRepository.clearHistory() }
    }

    fun sendLyriconDebugText(text: String) = playbackController.sendLyriconDebugText(text)
    fun clearLyriconLyric() = playbackController.clearLyriconLyric()

    // UI & Theme
    fun setThemeMode(mode: ThemeMode) { viewModelScope.launch { settingsRepository.setThemeMode(mode) } }
    fun setScreenCorner(dp: Int) {
        viewModelScope.launch {
            settingsRepository.setScreenCornerDp(dp.coerceIn(0, 130))
            settingsRepository.setScreenCornerSet(true)
        }
    }
    fun setShowVolumeBar(v: Boolean) { viewModelScope.launch { settingsRepository.setShowVolumeBar(v) } }
    fun setBackgroundEffect(v: Boolean) { viewModelScope.launch { settingsRepository.setBackgroundEffect(v) } }
    fun setFullScreenStaticCover(v: Boolean) { viewModelScope.launch { settingsRepository.setFullScreenStaticCover(v) } }
    fun setBarBlurEffect(v: Boolean) { viewModelScope.launch { settingsRepository.setBarBlurEffect(v) } }
    fun setHapticFeedback(v: Boolean) { viewModelScope.launch { settingsRepository.setHapticFeedback(v) } }
    fun setUiScale(v: Float) { viewModelScope.launch { settingsRepository.setUiScale(v.coerceIn(0.80f, 1.25f)) } }

    // Library
    fun setRefreshEveryTime(v: Boolean) { viewModelScope.launch { settingsRepository.setRefreshEveryTime(v) } }
    fun setExcludeUnderOneMinute(v: Boolean) { viewModelScope.launch { settingsRepository.setExcludeUnderOneMinute(v) } }
    fun setReadEmbeddedCover(v: Boolean) { viewModelScope.launch { settingsRepository.setReadEmbeddedCover(v) } }

    // Playback & History
    fun setSearchResultNotAsPlaylist(v: Boolean) { viewModelScope.launch { settingsRepository.setSearchResultNotAsPlaylist(v) } }
    fun setListenHistoryEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setListenHistoryEnabled(v) } }
    fun setHistoryMinRatioPercent(v: Int) { viewModelScope.launch { settingsRepository.setHistoryMinRatioPercent(v) } }
    fun setHistoryMinDurationSec(v: Int) { viewModelScope.launch { settingsRepository.setHistoryMinDurationSec(v) } }
    fun setFadePlayEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setFadePlayEnabled(v) } }
    fun setCrossfadeEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setCrossfadeEnabled(v) } }
    fun setCrossfadeDurationSec(v: Int) { viewModelScope.launch { settingsRepository.setCrossfadeDurationSec(v) } }

    // Lyrics
    fun setLyricFontSizeSp(v: Float) { viewModelScope.launch { settingsRepository.setLyricFontSizeSp(v.coerceIn(18f, 44f)) } }
    fun setLyricWeight(w: LyricWeight) { viewModelScope.launch { settingsRepository.setLyricWeight(w) } }
    fun setLyricLineBalance(v: Boolean) { viewModelScope.launch { settingsRepository.setLyricLineBalance(v) } }
    fun setLyricBlurEffect(v: Boolean) { viewModelScope.launch { settingsRepository.setLyricBlurEffect(v) } }
    fun setLyricFuriganaEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setLyricFuriganaEnabled(v) } }
    fun setOnlineRubyDictEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setOnlineRubyDictEnabled(v) } }
    fun setRubyDictRepoUrl(v: String) {
        viewModelScope.launch {
            settingsRepository.setRubyDictRepoUrl(v.trim().ifEmpty { DEFAULT_RUBY_DICT_REPO_URL })
        }
    }
    fun setRubyDictApiUrl(v: String) {
        viewModelScope.launch { settingsRepository.setRubyDictApiUrl(v.trim()) }
    }
    fun syncRubyDictNow(repoUrl: String, onResult: (Boolean, Int) -> Unit) {
        viewModelScope.launch {
            val cleanRepo = repoUrl.trim().ifEmpty { DEFAULT_RUBY_DICT_REPO_URL }
            settingsRepository.setRubyDictRepoUrl(cleanRepo)
            val ok = rubyDictRepository.syncNow(cleanRepo)
            if (ok) {
                playbackController.reloadCurrentLyrics()
            }
            onResult(ok, rubyDictRepository.syncInfo.value.songCount)
        }
    }
    fun clearRubyDictCache(onCleared: () -> Unit) {
        viewModelScope.launch {
            rubyDictRepository.clearCache()
            playbackController.reloadCurrentLyrics()
            onCleared()
        }
    }
    fun setEmbeddedLyricsFirst(v: Boolean) { viewModelScope.launch { settingsRepository.setEmbeddedLyricsFirst(v) } }
    fun setLyricFilterCredits(v: Boolean) { viewModelScope.launch { settingsRepository.setLyricFilterCredits(v) } }
    fun setLyricCleanRedundantRuby(v: Boolean) { viewModelScope.launch { settingsRepository.setLyricCleanRedundantRuby(v) } }

    // Notifications
    fun setNotificationEnableIcon(v: Boolean) { viewModelScope.launch { settingsRepository.setNotificationEnableIcon(v) } }
    fun setNotificationSmallerIcon(v: Boolean) { viewModelScope.launch { settingsRepository.setNotificationSmallerIcon(v) } }

    // Status bar / Lockscreen lyrics
    fun setLyriconEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setLyriconEnabled(v) } }
    fun setLyriconDisplayTranslation(v: Boolean) { viewModelScope.launch { settingsRepository.setLyriconDisplayTranslation(v) } }
    fun setColorOsLockscreenLyricEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setColorOsLockscreenLyricEnabled(v) } }

    // Audio / ExoPlayer & ReplayGain
    fun setAudioAttributesEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setAudioAttributesEnabled(v) } }
    fun setCodecMode(mode: CodecMode) { viewModelScope.launch { settingsRepository.setCodecMode(mode) } }
    fun setHardwareAudioTrackPlaybackParams(v: Boolean) { viewModelScope.launch { settingsRepository.setHardwareAudioTrackPlaybackParams(v) } }
    fun setAudioFloatOutput(v: Boolean) { viewModelScope.launch { settingsRepository.setAudioFloatOutput(v) } }
    fun setUsbBitPerfectEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setUsbBitPerfectEnabled(v) } }
    fun setReplayGainMode(mode: ReplayGainMode) { viewModelScope.launch { settingsRepository.setReplayGainMode(mode) } }
    fun setReplayGainPreampDb(v: Float) { viewModelScope.launch { settingsRepository.setReplayGainPreampDb(v.coerceIn(-6f, 6f)) } }
    fun setReplayGainFallbackGainDb(v: Float) { viewModelScope.launch { settingsRepository.setReplayGainFallbackGainDb(v.coerceIn(-6f, 6f)) } }
    fun setReplayGainPreventClipping(v: Boolean) { viewModelScope.launch { settingsRepository.setReplayGainPreventClipping(v) } }

    // Experimental - Fluid Shader
    fun setFluidShaderEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setFluidShaderEnabled(v) } }
    fun setFluidShaderQuality(q: FluidQuality) { viewModelScope.launch { settingsRepository.setFluidShaderQuality(q) } }
    fun setFluidShaderAudioScale(v: Boolean) { viewModelScope.launch { settingsRepository.setFluidShaderAudioScale(v) } }
    fun setFluidShaderManualAdjust(v: Boolean) { viewModelScope.launch { settingsRepository.setFluidShaderManualAdjust(v) } }
    fun setFluidShaderBlurStrength(v: Float) { viewModelScope.launch { settingsRepository.setFluidShaderBlurStrength(v) } }
    fun setFluidShaderAnimSpeed(v: Float) { viewModelScope.launch { settingsRepository.setFluidShaderAnimSpeed(v) } }
    fun setFluidShaderAudioResponse(v: Float) { viewModelScope.launch { settingsRepository.setFluidShaderAudioResponse(v) } }
    fun resetFluidShaderDefaults() {
        viewModelScope.launch {
            settingsRepository.setFluidShaderQuality(FluidQuality.NATIVE)
            settingsRepository.setFluidShaderAudioScale(true)
            settingsRepository.setFluidShaderManualAdjust(false)
            settingsRepository.setFluidShaderBlurStrength(1.0f)
            settingsRepository.setFluidShaderAnimSpeed(1.0f)
            settingsRepository.setFluidShaderAudioResponse(1.0f)
        }
    }

    // Experimental - Vocal Attenuation
    fun setVocalSeparationEnabled(v: Boolean) {
        viewModelScope.launch {
            settingsRepository.setVocalSeparationEnabled(v)
            if (!v) settingsRepository.setVocalSeparationActive(false)
        }
    }
    fun setVocalSeparationStrength(v: Float) {
        viewModelScope.launch { settingsRepository.setVocalSeparationStrength(v.coerceIn(0f, 1f)) }
    }

    // Experimental - Audio Offload & Adaptive Refresh Rate
    fun setAudioOffloadEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setAudioOffloadEnabled(v) } }
    fun setAdaptiveRefreshRateEnabled(v: Boolean) { viewModelScope.launch { settingsRepository.setAdaptiveRefreshRateEnabled(v) } }

    // Experimental - Landscape Pure Gesture Player & Vertical CJK Lyrics
    fun setLandscapeVerticalLyricsEnabled(v: Boolean) {
        viewModelScope.launch { settingsRepository.setLandscapeVerticalLyricsEnabled(v) }
    }
    fun setLandscapeVerticalCjkEnabled(v: Boolean) {
        viewModelScope.launch { settingsRepository.setLandscapeVerticalCjkEnabled(v) }
    }
    fun setLandscapePhoneImmersiveEnabled(v: Boolean) {
        viewModelScope.launch { settingsRepository.setLandscapePhoneImmersiveEnabled(v) }
    }
    fun setLandscapeImmersiveStatusInfoEnabled(v: Boolean) {
        viewModelScope.launch { settingsRepository.setLandscapeImmersiveStatusInfoEnabled(v) }
    }

    // Experimental - AI Lyric Translation (OpenAI-compatible API)
    fun setAiAutoTranslateEnabled(v: Boolean) {
        viewModelScope.launch { settingsRepository.setAiAutoTranslateEnabled(v) }
    }
    fun setAiApiBaseUrl(v: String) {
        viewModelScope.launch { settingsRepository.setAiApiBaseUrl(v.trim()) }
    }
    fun setAiApiKey(v: String) {
        viewModelScope.launch { settingsRepository.setAiApiKey(v.trim()) }
    }
    fun setAiModel(v: String) {
        viewModelScope.launch { settingsRepository.setAiModel(v.trim()) }
    }
    fun setAiTargetLanguage(lang: AiTargetLanguage) {
        viewModelScope.launch { settingsRepository.setAiTargetLanguage(lang) }
    }
    fun testAiConnection(config: AiApiConfig, onResult: (AiConnectionTestResult) -> Unit) {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                aiTranslationService.testConnection(config)
            }
            onResult(result)
        }
    }
    fun clearAiTranslationCache(onCleared: (Int) -> Unit) {
        viewModelScope.launch {
            val removed = withContext(ioDispatcher) {
                aiTranslationCache.clearAll()
            }
            playbackController.clearAutoTranslationSessionAndReload()
            onCleared(removed)
        }
    }
}
