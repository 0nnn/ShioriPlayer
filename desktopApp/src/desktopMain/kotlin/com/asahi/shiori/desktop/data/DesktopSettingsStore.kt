package com.asahi.shiori.desktop.data

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import com.asahi.shiori.domain.port.SettingsPort
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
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

// Preserve the desktop defaults without changing Android's DataStore defaults.
private fun defaultDesktopAppSettings() = AppSettings(
    excludeUnderOneMinute = false,
    lyricBlurEffect = true,
    nowPlayingBackgroundEffect = true,
    landscapeVerticalCjkEnabled = false,
    readEmbeddedCover = true,
    refreshEveryTime = true
)

internal fun AppSettings.resetLyricSettings(): AppSettings {
    val defaults = defaultDesktopAppSettings()
    return copy(
        lyricFontSizeSp = defaults.lyricFontSizeSp,
        lyricWeight = defaults.lyricWeight,
        lyricLineBalance = defaults.lyricLineBalance,
        lyricBlurEffect = defaults.lyricBlurEffect,
        nowPlayingTranslation = defaults.nowPlayingTranslation,
        lyricFuriganaEnabled = defaults.lyricFuriganaEnabled,
        lyricCleanRedundantRuby = defaults.lyricCleanRedundantRuby,
        embeddedLyricsFirst = defaults.embeddedLyricsFirst,
        lyricFilterCredits = defaults.lyricFilterCredits,
        landscapeVerticalCjkEnabled = defaults.landscapeVerticalCjkEnabled
    )
}

@Serializable
data class DesktopPersistedConfig(
    val appSettings: AppSettings = defaultDesktopAppSettings(),
    val lastSession: PlaybackSessionSnapshot = PlaybackSessionSnapshot(),
    val appLanguage: String = "auto",
    val musicFolders: List<String> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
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
        coerceInputValues = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val ioMutex = Mutex()

    private val _config = MutableStateFlow(loadInitial(initialDefaultFolders))
    val config: StateFlow<DesktopPersistedConfig> = _config.asStateFlow()

    private val _settings = MutableStateFlow(_config.value.appSettings)
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadInitial(defaultFolders: List<String>): DesktopPersistedConfig {
        val fallback = DesktopPersistedConfig(musicFolders = defaultFolders)
        if (!file.isFile) return fallback
        val root = runCatching { json.parseToJsonElement(file.readText()).jsonObject }
            .getOrNull() ?: return fallback
        val legacy = "appSettings" !in root
        val loaded = runCatching {
            val config = json.decodeFromJsonElement<DesktopPersistedConfig>(root)
            if (!legacy) config else {
                val defaults = json.encodeToJsonElement(config.appSettings).jsonObject
                val merged = JsonObject(defaults + root.filterKeys { it in defaults })
                config.copy(appSettings = json.decodeFromJsonElement<AppSettings>(merged))
            }
        }.getOrNull() ?: return fallback
        // A failed migration write leaves the original intact and can retry on next launch.
        if (legacy) runCatching { persist(loaded) }
        return loaded
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        updateConfig { it.copy(appSettings = transform(it.appSettings)) }
    }

    suspend fun updateConfig(transform: (DesktopPersistedConfig) -> DesktopPersistedConfig) {
        ioMutex.withLock {
            val next = transform(_config.value)
            withContext(Dispatchers.IO) { persist(next) }
            _config.value = next
            _settings.value = next.appSettings
        }
    }

    private fun persist(config: DesktopPersistedConfig) {
        val target = file.toPath().toAbsolutePath()
        Files.createDirectories(target.parent)
        val tmp = Files.createTempFile(target.parent, "settings", ".tmp")
        try {
            Files.writeString(tmp, json.encodeToString(config))
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }
}
