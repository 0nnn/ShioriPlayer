package com.asahi.shiori.desktop.data

import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.domain.port.SettingsPort
import com.asahi.shiori.lyrics.ruby.DEFAULT_RUBY_DICT_REPO_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DesktopPlaylistRecord(
    val id: Long,
    val name: String,
    val trackUris: List<String> = emptyList(),
    val createdAtMs: Long = 0L
)

@Serializable
data class DesktopPersistedConfig(
    val themeMode: String = ThemeMode.AUTO.name,
    val appLanguage: String = "auto",
    val musicFolders: List<String> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
    val excludeUnderOneMinute: Boolean = false,
    val songSortOrder: String = SongSortOrder.TITLE.name,
    val sortDescending: Boolean = false,
    val listenHistoryEnabled: Boolean = true,
    val nowPlayingShowVolumeBar: Boolean = true,
    val nowPlayingTranslation: Boolean = true,
    val lyricFontSizeSp: Float = 30.5f,
    val lyricWeight: String = LyricWeight.EXTRA_BOLD.name,
    val lyricLineBalance: Boolean = false,
    val lyricBlurEffect: Boolean = true,
    val lyricFuriganaEnabled: Boolean = true,
    val lyricCleanRedundantRuby: Boolean = true,
    val onlineRubyDictEnabled: Boolean = true,
    val rubyDictRepoUrl: String = DEFAULT_RUBY_DICT_REPO_URL,
    val rubyDictApiUrl: String = "",
    val embeddedLyricsFirst: Boolean = true,
    val lyricFilterCredits: Boolean = false,
    val landscapeVerticalCjkEnabled: Boolean = false,
    val trackLyricOffsets: Map<String, Int> = emptyMap(),
    val replayGainMode: String = ReplayGainMode.OFF.name,
    val replayGainPreampDb: Float = 0f,
    val replayGainFallbackGainDb: Float = 0f,
    val replayGainPreventClipping: Boolean = true,
    val aiAutoTranslateEnabled: Boolean = false,
    val aiApiBaseUrl: String = "https://api.openai.com/v1",
    val aiApiKey: String = "",
    val aiModel: String = "gpt-4o-mini",
    val aiTargetLanguage: String = AiTargetLanguage.ZH_CN.name,
    val volume: Float = 0.85f,
    val recentTrackUris: List<String> = emptyList(),
    val favoriteTrackUris: List<String> = emptyList(),
    val playlists: List<DesktopPlaylistRecord> = emptyList()
)

/**
 * Atomic JSON-backed desktop preferences & library-folder store implementing [SettingsPort].
 */
class DesktopSettingsStore(
    private val file: File = DesktopAppPaths.settingsFile,
    initialDefaultFolders: List<String> = DesktopAppPaths.defaultMusicFolders()
) : SettingsPort {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val ioMutex = Mutex()

    private val _config = MutableStateFlow(loadInitial(initialDefaultFolders))
    val config: StateFlow<DesktopPersistedConfig> = _config.asStateFlow()

    private val _settings = MutableStateFlow(_config.value.toAppSettings())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadInitial(defaultFolders: List<String>): DesktopPersistedConfig {
        if (file.exists()) {
            val loaded = runCatching {
                json.decodeFromString<DesktopPersistedConfig>(file.readText(Charsets.UTF_8))
            }.getOrNull()
            if (loaded != null) return loaded
        }
        return DesktopPersistedConfig(musicFolders = defaultFolders)
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        updateConfig { current ->
            val updated = transform(current.toAppSettings())
            current.copy(
                themeMode = updated.themeMode.name,
                excludeUnderOneMinute = updated.excludeUnderOneMinute,
                songSortOrder = updated.songSortOrder.name,
                sortDescending = updated.sortDescending,
                listenHistoryEnabled = updated.listenHistoryEnabled,
                nowPlayingShowVolumeBar = updated.nowPlayingShowVolumeBar,
                nowPlayingTranslation = updated.nowPlayingTranslation,
                lyricFontSizeSp = updated.lyricFontSizeSp,
                lyricWeight = updated.lyricWeight.name,
                lyricLineBalance = updated.lyricLineBalance,
                lyricBlurEffect = updated.lyricBlurEffect,
                lyricFuriganaEnabled = updated.lyricFuriganaEnabled,
                lyricCleanRedundantRuby = updated.lyricCleanRedundantRuby,
                onlineRubyDictEnabled = updated.onlineRubyDictEnabled,
                rubyDictRepoUrl = updated.rubyDictRepoUrl,
                rubyDictApiUrl = updated.rubyDictApiUrl,
                embeddedLyricsFirst = updated.embeddedLyricsFirst,
                lyricFilterCredits = updated.lyricFilterCredits,
                landscapeVerticalCjkEnabled = updated.landscapeVerticalCjkEnabled,
                trackLyricOffsets = updated.trackLyricOffsets,
                replayGainMode = updated.replayGainMode.name,
                replayGainPreampDb = updated.replayGainPreampDb,
                replayGainFallbackGainDb = updated.replayGainFallbackGainDb,
                replayGainPreventClipping = updated.replayGainPreventClipping,
                aiAutoTranslateEnabled = updated.aiAutoTranslateEnabled,
                aiApiBaseUrl = updated.aiApiBaseUrl,
                aiApiKey = updated.aiApiKey,
                aiModel = updated.aiModel,
                aiTargetLanguage = updated.aiTargetLanguage.name
            )
        }
    }

    suspend fun updateConfig(transform: (DesktopPersistedConfig) -> DesktopPersistedConfig) {
        ioMutex.withLock {
            val next = transform(_config.value)
            _config.value = next
            _settings.value = next.toAppSettings()
            persist(next)
        }
    }

    private suspend fun persist(config: DesktopPersistedConfig) = withContext(Dispatchers.IO) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(config), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(json.encodeToString(config), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun DesktopPersistedConfig.toAppSettings(): AppSettings = AppSettings(
        themeMode = ThemeMode.fromStored(themeMode),
        excludeUnderOneMinute = excludeUnderOneMinute,
        songSortOrder = SongSortOrder.fromStored(songSortOrder),
        sortDescending = sortDescending,
        listenHistoryEnabled = listenHistoryEnabled,
        nowPlayingShowVolumeBar = nowPlayingShowVolumeBar,
        nowPlayingTranslation = nowPlayingTranslation,
        lyricFontSizeSp = lyricFontSizeSp,
        lyricWeight = LyricWeight.fromStored(lyricWeight),
        lyricLineBalance = lyricLineBalance,
        lyricBlurEffect = lyricBlurEffect,
        lyricFuriganaEnabled = lyricFuriganaEnabled,
        lyricCleanRedundantRuby = lyricCleanRedundantRuby,
        onlineRubyDictEnabled = onlineRubyDictEnabled,
        rubyDictRepoUrl = rubyDictRepoUrl,
        rubyDictApiUrl = rubyDictApiUrl,
        embeddedLyricsFirst = embeddedLyricsFirst,
        lyricFilterCredits = lyricFilterCredits,
        landscapeVerticalCjkEnabled = landscapeVerticalCjkEnabled,
        trackLyricOffsets = trackLyricOffsets,
        replayGainMode = ReplayGainMode.fromStored(replayGainMode),
        replayGainPreampDb = replayGainPreampDb,
        replayGainFallbackGainDb = replayGainFallbackGainDb,
        replayGainPreventClipping = replayGainPreventClipping,
        aiAutoTranslateEnabled = aiAutoTranslateEnabled,
        aiApiBaseUrl = aiApiBaseUrl,
        aiApiKey = aiApiKey,
        aiModel = aiModel,
        aiTargetLanguage = AiTargetLanguage.fromStored(aiTargetLanguage)
    )
}
