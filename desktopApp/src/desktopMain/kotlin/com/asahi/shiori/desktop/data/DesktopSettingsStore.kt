package com.asahi.shiori.desktop.data

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import com.asahi.shiori.domain.port.CredentialSaveOutcome
import com.asahi.shiori.domain.port.CredentialStore
import com.asahi.shiori.domain.port.SettingsPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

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
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appSettings: AppSettings = defaultDesktopAppSettings(),
    val lastSession: PlaybackSessionSnapshot = PlaybackSessionSnapshot(),
    val appLanguage: String = "auto",
    val musicFolders: List<String> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
    val volume: Float = 0.85f,
    val recentTrackUris: List<String> = emptyList(),
    val favoriteTrackUris: List<String> = emptyList(),
    val playlists: List<DesktopPlaylistRecord> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Atomic JSON-backed desktop preferences & library-folder store implementing [SettingsPort].
 *
 * API secrets are reconciled through [CredentialStore] and scrubbed from disk only after verified
 * persistence. Corrupt or newer-schema files enter read-only protection so they are never clobbered.
 */
class DesktopSettingsStore(
    private val file: File = DesktopAppPaths.settingsFile,
    initialDefaultFolders: List<String> = DesktopAppPaths.defaultMusicFolders(),
    private val credentialStore: CredentialStore = DesktopCredentialStore()
) : SettingsPort {

    private val json = Json {
        prettyPrint = true
        coerceInputValues = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val ioMutex = Mutex()

    var isReadOnlyProtected: Boolean = false
        private set

    private var unmigratedLegacyDiskKey: String? = null

    private val _credentialPersistenceAvailable = MutableStateFlow(credentialStore.isPersistentAvailable)
    val credentialPersistenceAvailable: StateFlow<Boolean> = _credentialPersistenceAvailable.asStateFlow()
    val isCredentialPersistenceAvailable: Boolean
        get() = _credentialPersistenceAvailable.value

    private val _config = MutableStateFlow(loadInitial(initialDefaultFolders))
    val config: StateFlow<DesktopPersistedConfig> = _config.asStateFlow()

    private val _settings = MutableStateFlow(_config.value.appSettings)
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadInitial(defaultFolders: List<String>): DesktopPersistedConfig {
        val fallback = DesktopPersistedConfig(musicFolders = defaultFolders)
        if (!file.isFile) {
            val vaultKey = runCatching {
                credentialStore.readSecret(CredentialStore.KEY_AI_API_KEY)
            }.getOrNull().orEmpty()
            return if (vaultKey.isNotEmpty()) {
                fallback.copy(appSettings = fallback.appSettings.copy(aiApiKey = vaultKey))
            } else {
                fallback
            }
        }

        val rawText = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: run {
            isReadOnlyProtected = true
            return fallback
        }
        val root = runCatching { json.parseToJsonElement(rawText) as? JsonObject }.getOrNull() ?: run {
            isReadOnlyProtected = true
            return fallback
        }

        val schemaElement = root["schemaVersion"]
        if (schemaElement != null) {
            val parsedVersion = (schemaElement as? JsonPrimitive)?.intOrNull
            if (parsedVersion == null || parsedVersion > DesktopPersistedConfig.CURRENT_SCHEMA_VERSION) {
                isReadOnlyProtected = true
                val bestEffort = runCatching {
                    json.decodeFromJsonElement<DesktopPersistedConfig>(root)
                }.getOrDefault(fallback)
                val vaultKey = runCatching {
                    credentialStore.readSecret(CredentialStore.KEY_AI_API_KEY)
                }.getOrNull().orEmpty()
                val effectiveKey = vaultKey.ifEmpty { bestEffort.appSettings.aiApiKey }
                return bestEffort.copy(
                    appSettings = bestEffort.appSettings.copy(aiApiKey = effectiveKey)
                )
            }
        }

        val legacy = "appSettings" !in root
        val decoded = runCatching {
            val config = json.decodeFromJsonElement<DesktopPersistedConfig>(root)
            if (!legacy) config else {
                val defaults = json.encodeToJsonElement(config.appSettings).jsonObject
                val merged = JsonObject(defaults + root.filterKeys { it in defaults })
                config.copy(
                    schemaVersion = DesktopPersistedConfig.CURRENT_SCHEMA_VERSION,
                    appSettings = json.decodeFromJsonElement<AppSettings>(merged)
                )
            }
        }.getOrNull() ?: run {
            isReadOnlyProtected = true
            return fallback
        }

        val normalizedConfig = decoded.copy(schemaVersion = DesktopPersistedConfig.CURRENT_SCHEMA_VERSION)
        val diskKey = normalizedConfig.appSettings.aiApiKey
        var scrubbedForDisk = false
        val effectiveKey: String

        if (diskKey.isNotBlank()) {
            val outcome = credentialStore.writeSecretVerified(CredentialStore.KEY_AI_API_KEY, diskKey)
            _credentialPersistenceAvailable.value = credentialStore.isPersistentAvailable
            if (outcome == CredentialSaveOutcome.PERSISTED_VERIFIED) {
                unmigratedLegacyDiskKey = null
                scrubbedForDisk = true
            } else {
                unmigratedLegacyDiskKey = diskKey
            }
            effectiveKey = diskKey
        } else {
            unmigratedLegacyDiskKey = null
            effectiveKey = runCatching {
                credentialStore.readSecret(CredentialStore.KEY_AI_API_KEY)
            }.getOrNull().orEmpty()
        }

        if (legacy) {
            runCatching {
                writeLegacyBackup(rawRoot = root, scrubKey = scrubbedForDisk)
            }
        }

        val needsRewrite = legacy || scrubbedForDisk || schemaElement == null
        if (needsRewrite) {
            val diskConfig = normalizedConfig.copy(
                appSettings = normalizedConfig.appSettings.copy(
                    aiApiKey = unmigratedLegacyDiskKey.orEmpty()
                )
            )
            runCatching { persist(diskConfig) }
        } else {
            DesktopAppPaths.enforceOwnerOnlyPermissions(file.toPath().toAbsolutePath(), isDirectory = false)
        }

        return normalizedConfig.copy(
            appSettings = normalizedConfig.appSettings.copy(aiApiKey = effectiveKey)
        )
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        updateConfig { it.copy(appSettings = transform(it.appSettings)) }
    }

    suspend fun updateConfig(transform: (DesktopPersistedConfig) -> DesktopPersistedConfig) {
        ioMutex.withLock {
            val previous = _config.value
            val next = transform(previous).copy(schemaVersion = DesktopPersistedConfig.CURRENT_SCHEMA_VERSION)
            val prevKey = previous.appSettings.aiApiKey
            val nextKey = next.appSettings.aiApiKey

            if (nextKey != prevKey) {
                withContext(Dispatchers.IO) {
                    credentialStore.writeSecretVerified(CredentialStore.KEY_AI_API_KEY, nextKey)
                }
                _credentialPersistenceAvailable.value = credentialStore.isPersistentAvailable
                // User explicitly updated or cleared the API key: never persist a newly entered key to disk.
                unmigratedLegacyDiskKey = null
            }

            if (!isReadOnlyProtected) {
                val diskConfig = next.copy(
                    appSettings = next.appSettings.copy(
                        aiApiKey = unmigratedLegacyDiskKey.orEmpty()
                    )
                )
                withContext(Dispatchers.IO) { persist(diskConfig) }
            }

            _config.value = next
            _settings.value = next.appSettings
        }
    }

    private fun writeLegacyBackup(rawRoot: JsonObject, scrubKey: Boolean) {
        val absoluteTarget = file.toPath().toAbsolutePath()
        val backupPath = absoluteTarget.parent.resolve("${file.name}.legacy.bak")
        if (Files.exists(backupPath) && !scrubKey) {
            DesktopAppPaths.enforceOwnerOnlyPermissions(backupPath, isDirectory = false)
            return
        }
        val payload = if (scrubKey && "aiApiKey" in rawRoot) {
            buildJsonObject {
                rawRoot.forEach { (k, v) ->
                    put(k, if (k == "aiApiKey") JsonPrimitive("") else v)
                }
            }
        } else {
            rawRoot
        }
        writeAtomically(
            target = backupPath,
            content = json.encodeToString(JsonObject.serializer(), payload),
            verify = { written ->
                json.parseToJsonElement(written) is JsonObject
            }
        )
    }

    private fun persist(config: DesktopPersistedConfig) {
        if (isReadOnlyProtected) return
        val target = file.toPath().toAbsolutePath()
        val encoded = json.encodeToString(config)
        writeAtomically(
            target = target,
            content = encoded,
            verify = { written ->
                json.decodeFromString<DesktopPersistedConfig>(written)
                true
            }
        )
    }

    private fun writeAtomically(
        target: Path,
        content: String,
        verify: (String) -> Boolean
    ) {
        val parent = target.parent ?: return
        Files.createDirectories(parent)
        DesktopAppPaths.enforceOwnerOnlyPermissions(parent, isDirectory = true)
        val tmp = createOwnerOnlyTempFile(parent, "settings", ".tmp")
        try {
            Files.writeString(tmp, content, Charsets.UTF_8)
            DesktopAppPaths.enforceOwnerOnlyPermissions(tmp, isDirectory = false)
            val readBack = Files.readString(tmp, Charsets.UTF_8)
            check(verify(readBack)) { "Settings read-back verification failed" }
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
            DesktopAppPaths.enforceOwnerOnlyPermissions(target, isDirectory = false)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    private fun createOwnerOnlyTempFile(dir: Path, prefix: String, suffix: String): Path {
        val supportsPosix = runCatching {
            Files.getFileAttributeView(dir, PosixFileAttributeView::class.java) != null
        }.getOrDefault(false)
        return if (supportsPosix) {
            val perms = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
            Files.createTempFile(dir, prefix, suffix, PosixFilePermissions.asFileAttribute(perms))
        } else {
            Files.createTempFile(dir, prefix, suffix)
        }
    }
}
