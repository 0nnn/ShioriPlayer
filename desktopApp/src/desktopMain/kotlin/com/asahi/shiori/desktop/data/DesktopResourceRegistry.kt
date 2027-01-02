package com.asahi.shiori.desktop.data

import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.playback.LocalResourceRecord
import com.asahi.shiori.playback.ResourceBindingResult
import com.asahi.shiori.playback.ResourceBindingStatus
import com.asahi.shiori.playback.ResourceIdentityResolver
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

@Serializable
private data class DesktopResourceMapFile(
    val schemaVersion: Int = 1,
    val records: List<LocalResourceRecord> = emptyList()
)

/**
 * Persistent local resource identity registry on Desktop (R3 §3.1 / §5).
 *
 * Assigns a stable random `resourceId` per local track URI and updates active URIs only on
 * explicitly confirmed moves, keeping previous URIs intact without silently overwriting identity.
 */
class DesktopResourceRegistry(
    private val file: File = DesktopAppPaths.resourceMapFile
) {
    private val lock = Any()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val byResourceId = LinkedHashMap<String, LocalResourceRecord>()
    private val resourceIdByUri = LinkedHashMap<String, String>()

    init {
        loadFromDisk()
    }

    fun getOrAssignResourceId(track: MediaTrack): String = synchronized(lock) {
        val existingId = resourceIdByUri[track.uri]
        if (existingId != null) {
            val prev = byResourceId[existingId]
            if (prev != null &&
                (prev.title != track.title || prev.artist != track.artist || prev.durationMs != track.durationMs || prev.contentPath != track.contentPath)
            ) {
                byResourceId[existingId] = prev.copy(
                    contentPath = track.contentPath,
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs
                )
                persistLocked()
            }
            return@synchronized existingId
        }
        val newId = "res-${UUID.randomUUID()}"
        val record = LocalResourceRecord(
            resourceId = newId,
            currentUri = track.uri,
            contentPath = track.contentPath,
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs
        )
        byResourceId[newId] = record
        resourceIdByUri[track.uri] = newId
        persistLocked()
        newId
    }

    fun resourceIdForUri(uri: String): String? = synchronized(lock) {
        resourceIdByUri[uri]
    }

    fun snapshotRecordsById(): Map<String, LocalResourceRecord> = synchronized(lock) {
        LinkedHashMap(byResourceId)
    }

    /**
     * Rebinds [resourceId] only when [ResourceIdentityResolver.bindConfirmedMove] confirms a unique URI.
     */
    fun confirmMove(
        resourceId: String,
        candidateUris: Collection<String>,
        confirmedUris: Collection<String>,
        newContentPath: String? = null
    ): ResourceBindingResult = synchronized(lock) {
        val result = ResourceIdentityResolver.bindConfirmedMove(resourceId, candidateUris, confirmedUris)
        val resolvedUri = result.resolvedUri
        if (result.status == ResourceBindingStatus.CONFIRMED && resolvedUri != null) {
            val existing = byResourceId[resourceId]
            if (existing != null) {
                val updated = ResourceIdentityResolver.applyConfirmedMove(
                    record = existing,
                    newUri = resolvedUri,
                    newContentPath = newContentPath
                )
                if (resourceIdByUri[existing.currentUri] == resourceId) {
                    resourceIdByUri.remove(existing.currentUri)
                }
                byResourceId[resourceId] = updated
                resourceIdByUri[updated.currentUri] = resourceId
                persistLocked()
            }
        }
        result
    }

    private fun loadFromDisk() = synchronized(lock) {
        if (!file.isFile) return@synchronized
        val raw = runCatching { String(Files.readAllBytes(file.toPath()), Charsets.UTF_8) }.getOrNull()
            ?: return@synchronized
        val parsed = runCatching { json.decodeFromString<DesktopResourceMapFile>(raw) }.getOrNull()
            ?: return@synchronized
        for (record in parsed.records) {
            if (record.resourceId.isBlank() || record.currentUri.isBlank()) continue
            byResourceId[record.resourceId] = record
            resourceIdByUri[record.currentUri] = record.resourceId
        }
    }

    private fun persistLocked() {
        runCatching {
            val target = file.toPath().toAbsolutePath()
            val parent = target.parent ?: return
            Files.createDirectories(parent)
            DesktopAppPaths.enforceOwnerOnlyPermissions(parent, isDirectory = true)
            val supportsPosix = runCatching {
                Files.getFileAttributeView(parent, PosixFileAttributeView::class.java) != null
            }.getOrDefault(false)
            val tmp = if (supportsPosix) {
                val perms = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
                Files.createTempFile(parent, "resource_map", ".tmp", PosixFilePermissions.asFileAttribute(perms))
            } else {
                Files.createTempFile(parent, "resource_map", ".tmp")
            }
            try {
                val payload = json.encodeToString(
                    DesktopResourceMapFile(records = byResourceId.values.toList())
                )
                Files.write(tmp, payload.toByteArray(Charsets.UTF_8))
                DesktopAppPaths.enforceOwnerOnlyPermissions(tmp, isDirectory = false)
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
    }
}
