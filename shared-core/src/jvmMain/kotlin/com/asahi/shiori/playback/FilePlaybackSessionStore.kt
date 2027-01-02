package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

data class SessionLoadOutcome(
    val snapshot: PlaybackSessionSnapshot?,
    val fellBackToPrevious: Boolean = false,
    val corruptPrimaryPreserved: Boolean = false,
    val unsupportedFutureVersion: Boolean = false
)

/**
 * Independent atomic JSON store for [PlaybackSessionSnapshot] shared by Desktop and Android.
 *
 * Design guarantees:
 * - Stored independently of `settings.json` / DataStore and library indexes so throttled progress
 *   saves never rewrite preferences or track tables.
 * - Maintains a previous valid generation (`<name>.prev.json`) and falls back automatically when
 *   the primary file is corrupt.
 * - Preserves corrupt primaries (`<name>.corrupt.bak` if superseded by a later user playback) and
 *   enters strict read-only protection when encountering an unsupported newer `schemaVersion`.
 * - Uses Java 7 / Android API 26 compatible `java.nio.file.Files` APIs (`Files.write`, `Files.readAllBytes`).
 */
class FilePlaybackSessionStore(
    private val file: File
) {
    private val lock = Any()
    private val json = Json {
        prettyPrint = true
        coerceInputValues = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    var isReadOnlyProtected: Boolean = false
        private set

    private var corruptPrimaryObserved: Boolean = false
    private var lastValidSnapshot: PlaybackSessionSnapshot? = null

    private val primaryPath: Path
        get() = file.toPath().toAbsolutePath()

    private val previousPath: Path
        get() = primaryPath.parent.resolve("${file.nameWithoutExtension}.prev.json")

    private val corruptBackupPath: Path
        get() = primaryPath.parent.resolve("${file.name}.corrupt.bak")

    fun load(): SessionLoadOutcome = synchronized(lock) {
        val primary = primaryPath
        if (!Files.isRegularFile(primary)) {
            val prevParsed = readAndValidate(previousPath)
            if (prevParsed is ParsedSnapshot.Valid) {
                lastValidSnapshot = prevParsed.snapshot
                return@synchronized SessionLoadOutcome(
                    snapshot = prevParsed.snapshot,
                    fellBackToPrevious = true
                )
            }
            return@synchronized SessionLoadOutcome(snapshot = null)
        }

        when (val primaryParsed = readAndValidate(primary)) {
            is ParsedSnapshot.Valid -> {
                enforceOwnerOnlyPermissions(primary, isDirectory = false)
                corruptPrimaryObserved = false
                isReadOnlyProtected = false
                lastValidSnapshot = primaryParsed.snapshot
                SessionLoadOutcome(snapshot = primaryParsed.snapshot)
            }
            ParsedSnapshot.UnsupportedFutureVersion -> {
                isReadOnlyProtected = true
                SessionLoadOutcome(
                    snapshot = null,
                    unsupportedFutureVersion = true
                )
            }
            ParsedSnapshot.Corrupt -> {
                corruptPrimaryObserved = true
                val prevParsed = readAndValidate(previousPath)
                if (prevParsed is ParsedSnapshot.Valid) {
                    lastValidSnapshot = prevParsed.snapshot
                    SessionLoadOutcome(
                        snapshot = prevParsed.snapshot,
                        fellBackToPrevious = true,
                        corruptPrimaryPreserved = true
                    )
                } else {
                    SessionLoadOutcome(
                        snapshot = null,
                        fellBackToPrevious = false,
                        corruptPrimaryPreserved = true
                    )
                }
            }
        }
    }

    fun saveSnapshot(snapshot: PlaybackSessionSnapshot): Boolean = synchronized(lock) {
        if (isReadOnlyProtected) return@synchronized false
        val normalized = snapshot.copy(
            schemaVersion = PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION,
            positionMs = snapshot.positionMs.coerceAtLeast(0L)
        )
        if (!PlaybackSessionRestorer.isStructurallyValid(normalized)) {
            return@synchronized false
        }

        val primary = primaryPath
        if (Files.isRegularFile(primary)) {
            when (val existing = readAndValidate(primary)) {
                is ParsedSnapshot.Valid -> {
                    runCatching {
                        val raw = String(Files.readAllBytes(primary), Charsets.UTF_8)
                        writeAtomically(previousPath, raw)
                    }
                }
                ParsedSnapshot.UnsupportedFutureVersion -> {
                    isReadOnlyProtected = true
                    return@synchronized false
                }
                ParsedSnapshot.Corrupt -> {
                    corruptPrimaryObserved = true
                    archiveCorruptPrimaryIfNeeded(primary)
                }
            }
        }

        val encoded = json.encodeToString(normalized)
        val written = runCatching {
            writeAtomically(primary, encoded)
        }.isSuccess
        if (written) {
            corruptPrimaryObserved = false
            lastValidSnapshot = normalized
        }
        written
    }

    /**
     * Generation-guarded progress update: only writes [positionMs] when [generation] and
     * [currentEntryId] still match the active committed snapshot, preventing stale async ticks
     * from writing an older track's timestamp onto a newly started track.
     */
    fun saveProgressIfGeneration(
        generation: Long,
        currentEntryId: String,
        positionMs: Long,
        updatedAtMs: Long = System.currentTimeMillis()
    ): Boolean = synchronized(lock) {
        if (isReadOnlyProtected) return@synchronized false
        val current = lastValidSnapshot ?: return@synchronized false
        if (current.sessionGeneration != generation || current.currentEntryId != currentEntryId) {
            return@synchronized false
        }
        val clampedPos = positionMs.coerceAtLeast(0L)
        if (current.positionMs == clampedPos && !corruptPrimaryObserved) return@synchronized true
        val primary = primaryPath
        if (corruptPrimaryObserved && Files.isRegularFile(primary)) {
            archiveCorruptPrimaryIfNeeded(primary)
        }
        val updated = current.copy(
            positionMs = clampedPos,
            updatedAtMs = updatedAtMs
        )
        val encoded = json.encodeToString(updated)
        val written = runCatching {
            writeAtomically(primary, encoded)
        }.isSuccess
        if (written) {
            corruptPrimaryObserved = false
            lastValidSnapshot = updated
        }
        written
    }

    private sealed interface ParsedSnapshot {
        data class Valid(val snapshot: PlaybackSessionSnapshot) : ParsedSnapshot
        data object UnsupportedFutureVersion : ParsedSnapshot
        data object Corrupt : ParsedSnapshot
    }

    private fun readAndValidate(path: Path): ParsedSnapshot {
        if (!Files.isRegularFile(path)) return ParsedSnapshot.Corrupt
        val rawText = runCatching {
            String(Files.readAllBytes(path), Charsets.UTF_8)
        }.getOrNull() ?: return ParsedSnapshot.Corrupt

        val root = runCatching { json.parseToJsonElement(rawText) as? JsonObject }.getOrNull()
            ?: return ParsedSnapshot.Corrupt

        val schemaEl = root["schemaVersion"]
        if (schemaEl != null) {
            val version = (schemaEl as? JsonPrimitive)?.intOrNull
            if (version == null || version <= 0) return ParsedSnapshot.Corrupt
            if (version > PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION) {
                return ParsedSnapshot.UnsupportedFutureVersion
            }
        }

        val decoded = runCatching {
            json.decodeFromJsonElement<PlaybackSessionSnapshot>(root)
        }.getOrNull() ?: return ParsedSnapshot.Corrupt

        if (!PlaybackSessionRestorer.isStructurallyValid(decoded)) {
            return ParsedSnapshot.Corrupt
        }
        return ParsedSnapshot.Valid(decoded)
    }

    private fun archiveCorruptPrimaryIfNeeded(primary: Path) {
        runCatching {
            val backup = corruptBackupPath
            if (!Files.exists(backup)) {
                val bytes = Files.readAllBytes(primary)
                val parent = backup.parent ?: return
                Files.createDirectories(parent)
                enforceOwnerOnlyPermissions(parent, isDirectory = true)
                val tmp = createOwnerOnlyTempFile(parent, "session_corrupt", ".tmp")
                try {
                    Files.write(tmp, bytes)
                    enforceOwnerOnlyPermissions(tmp, isDirectory = false)
                    moveReplacing(tmp, backup)
                    enforceOwnerOnlyPermissions(backup, isDirectory = false)
                } finally {
                    Files.deleteIfExists(tmp)
                }
            }
        }
    }

    private fun writeAtomically(target: Path, content: String) {
        val parent = target.parent ?: return
        Files.createDirectories(parent)
        enforceOwnerOnlyPermissions(parent, isDirectory = true)
        val tmp = createOwnerOnlyTempFile(parent, "playback_session", ".tmp")
        try {
            Files.write(tmp, content.toByteArray(Charsets.UTF_8))
            enforceOwnerOnlyPermissions(tmp, isDirectory = false)
            val readBack = String(Files.readAllBytes(tmp), Charsets.UTF_8)
            val decoded = json.decodeFromString<PlaybackSessionSnapshot>(readBack)
            check(PlaybackSessionRestorer.isStructurallyValid(decoded)) {
                "Playback session read-back validation failed"
            }
            moveReplacing(tmp, target)
            enforceOwnerOnlyPermissions(target, isDirectory = false)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    private fun moveReplacing(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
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

    private fun enforceOwnerOnlyPermissions(path: Path, isDirectory: Boolean) {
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
}
