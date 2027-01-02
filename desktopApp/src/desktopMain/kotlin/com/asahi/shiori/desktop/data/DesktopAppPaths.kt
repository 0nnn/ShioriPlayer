package com.asahi.shiori.desktop.data

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission

/**
 * Resolves OS-standard persistent config, data, and cache directories across
 * Windows (`%APPDATA%` / `%LOCALAPPDATA%`), Linux (XDG Base Directory), and macOS.
 */
object DesktopAppPaths {
    private val osNameLower: String = System.getProperty("os.name").orEmpty().lowercase()
    private val userHome: String = System.getProperty("user.home").orEmpty()

    val isWindows: Boolean = osNameLower.contains("win")
    val isMac: Boolean = osNameLower.contains("mac")
    val isLinux: Boolean = !isWindows && !isMac

    internal fun enforceOwnerOnlyPermissions(path: Path, isDirectory: Boolean) {
        runCatching {
            val view = Files.getFileAttributeView(path, PosixFileAttributeView::class.java) ?: return
            val perms = if (isDirectory) {
                setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE
                )
            } else {
                setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
                )
            }
            view.setPermissions(perms)
        }
    }

    val configDir: File
        get() = when {
            isWindows -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                    ?: File(userHome, "AppData/Roaming").path
                File(appData, "Shiori")
            }
            isMac -> File(userHome, "Library/Application Support/Shiori")
            else -> {
                val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(userHome, ".config").path
                File(xdg, "shiori")
            }
        }.also {
            it.mkdirs()
            enforceOwnerOnlyPermissions(it.toPath(), isDirectory = true)
        }

    val cacheDir: File
        get() = when {
            isWindows -> {
                val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                    ?: File(userHome, "AppData/Local").path
                File(localAppData, "Shiori/Cache")
            }
            isMac -> File(userHome, "Library/Caches/Shiori")
            else -> {
                val xdg = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(userHome, ".cache").path
                File(xdg, "shiori")
            }
        }.also { it.mkdirs() }

    val coverCacheDir: File
        get() = File(cacheDir, "covers").also { it.mkdirs() }

    val settingsFile: File
        get() = File(configDir, "settings.json")

    val playbackSessionFile: File
        get() = File(configDir, "playback_session.json")

    val resourceMapFile: File
        get() = File(configDir, "resource_map.json")

    val libraryIndexFile: File
        get() = File(cacheDir, "library_index.json")

    val rubyDictCacheDir: File
        get() = File(cacheDir, "ruby_dict").also { it.mkdirs() }

    val aiTranslationCacheDir: File
        get() = File(cacheDir, "ai_translations").also { it.mkdirs() }

    fun defaultMusicFolders(): List<String> {
        val candidates = listOf(
            File(userHome, "Music"),
            File(userHome, "音乐")
        )
        return candidates.filter { it.exists() && it.isDirectory }.map { it.absolutePath }.distinct()
    }
}
