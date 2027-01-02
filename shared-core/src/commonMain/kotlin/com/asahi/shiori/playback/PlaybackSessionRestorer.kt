package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.PlaybackQueueEntry
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import kotlinx.serialization.Serializable

const val LOCAL_SOURCE_NODE_ID = "local"

enum class ResourceBindingStatus {
    CONFIRMED,
    PENDING_CONFIRMATION,
    UNRESOLVED
}

@Serializable
data class LocalResourceRecord(
    val resourceId: String,
    val currentUri: String,
    val previousUris: List<String> = emptyList(),
    val contentPath: String? = null,
    val title: String = "",
    val artist: String = "",
    val durationMs: Long = 0L
)

data class ResourceBindingResult(
    val resourceId: String,
    val resolvedUri: String?,
    val status: ResourceBindingStatus,
    val candidateUris: List<String> = emptyList()
)

/**
 * Pure identity confirmation rules matching R3 §3.1:
 * candidate matching alone never transfers identity; a single host- or user-confirmed URI is required.
 */
object ResourceIdentityResolver {

    fun bindConfirmedMove(
        resourceId: String,
        candidateUris: Collection<String>,
        confirmedUris: Collection<String>
    ): ResourceBindingResult {
        val candidates = candidateUris.filter { it.isNotBlank() }.distinct()
        val confirmedSet = confirmedUris.filter { it.isNotBlank() }.toSet()
        val matched = candidates.filter { it in confirmedSet }
        return when (matched.size) {
            1 -> ResourceBindingResult(
                resourceId = resourceId,
                resolvedUri = matched.first(),
                status = ResourceBindingStatus.CONFIRMED,
                candidateUris = candidates
            )
            0 -> ResourceBindingResult(
                resourceId = resourceId,
                resolvedUri = null,
                status = if (candidates.isEmpty()) {
                    ResourceBindingStatus.UNRESOLVED
                } else {
                    ResourceBindingStatus.PENDING_CONFIRMATION
                },
                candidateUris = candidates
            )
            else -> ResourceBindingResult(
                resourceId = resourceId,
                resolvedUri = null,
                status = ResourceBindingStatus.PENDING_CONFIRMATION,
                candidateUris = matched
            )
        }
    }

    fun applyConfirmedMove(
        record: LocalResourceRecord,
        newUri: String,
        newContentPath: String? = null
    ): LocalResourceRecord {
        if (newUri == record.currentUri) {
            return if (newContentPath != null && newContentPath != record.contentPath) {
                record.copy(contentPath = newContentPath)
            } else {
                record
            }
        }
        val history = (record.previousUris + record.currentUri).filter { it.isNotBlank() && it != newUri }.distinct()
        return record.copy(
            currentUri = newUri,
            previousUris = history,
            contentPath = newContentPath ?: record.contentPath
        )
    }
}

sealed interface SessionEntryResolution {
    data class Available(val track: MediaTrack) : SessionEntryResolution
    data class MovedOrMissing(val candidateUris: List<String> = emptyList()) : SessionEntryResolution
    data class RemoteOffline(val sourceNodeId: String) : SessionEntryResolution
}

enum class SessionUnavailableReason {
    MOVED_OR_MISSING,
    REMOTE_OFFLINE
}

data class UnavailableSessionEntry(
    val entry: PlaybackQueueEntry,
    val reason: SessionUnavailableReason,
    val candidateUris: List<String> = emptyList()
)

enum class SessionRestoreStatus {
    EMPTY,
    RESTORED_PAUSED,
    RESTORED_PARTIAL,
    RESTORED_LEGACY_DEGRADED,
    CURRENT_UNAVAILABLE,
    INVALID_SNAPSHOT,
    UNSUPPORTED_VERSION
}

data class SessionRestoreResult(
    val status: SessionRestoreStatus,
    val queue: List<MediaTrack> = emptyList(),
    val entries: List<PlaybackQueueEntry> = emptyList(),
    val currentEntryId: String? = null,
    val currentIndex: Int = -1,
    val playOrderIndices: List<Int> = emptyList(),
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val preservedCurrentEntry: PlaybackQueueEntry? = null,
    val unavailableEntries: List<UnavailableSessionEntry> = emptyList(),
    val legacyDuplicateAmbiguity: Boolean = false,
    val diagnostic: String = ""
) {
    val isPlayableRestore: Boolean
        get() = status == SessionRestoreStatus.RESTORED_PAUSED ||
            status == SessionRestoreStatus.RESTORED_PARTIAL ||
            status == SessionRestoreStatus.RESTORED_LEGACY_DEGRADED
}

/**
 * Pure multiplatform playback session validator, builder, and restorer.
 *
 * Guarantees:
 * - Current position is derived strictly from `currentEntryId` (supporting duplicate tracks in queue).
 * - Play order must be an exact permutation of unique queue `entryId`s when supplied.
 * - Restored sessions always resume paused (`isPlaying = false`) with position clamped to media duration.
 * - Missing local files and offline remote sources are explicitly reported without auto-switching tracks.
 */
object PlaybackSessionRestorer {

    fun isStructurallyValid(snapshot: PlaybackSessionSnapshot): Boolean {
        if (snapshot.schemaVersion > PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION) return false
        if (snapshot.entries.isEmpty()) {
            return snapshot.currentEntryId == null && snapshot.playOrderEntryIds.isEmpty()
        }
        val ids = LinkedHashSet<String>(snapshot.entries.size * 2)
        for (entry in snapshot.entries) {
            if (entry.entryId.isBlank() || entry.trackUri.isBlank()) return false
            if (!ids.add(entry.entryId)) return false
        }
        val currentId = snapshot.currentEntryId ?: return false
        if (currentId !in ids) return false
        if (snapshot.playOrderEntryIds.isNotEmpty()) {
            if (snapshot.playOrderEntryIds.size != ids.size) return false
            val orderSet = snapshot.playOrderEntryIds.toSet()
            if (orderSet != ids) return false
        }
        return true
    }

    fun createSnapshot(
        sessionGeneration: Long,
        entries: List<PlaybackQueueEntry>,
        currentEntryId: String?,
        positionMs: Long,
        playOrderIndices: List<Int>,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode,
        updatedAtMs: Long
    ): PlaybackSessionSnapshot {
        if (entries.isEmpty() || currentEntryId == null) {
            return PlaybackSessionSnapshot(
                schemaVersion = PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION,
                sessionGeneration = sessionGeneration,
                entries = emptyList(),
                currentEntryId = null,
                positionMs = 0L,
                playOrderEntryIds = emptyList(),
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode.code,
                updatedAtMs = updatedAtMs,
                lastTrackUri = null
            )
        }
        val validOrderIndices = if (
            playOrderIndices.size == entries.size &&
            playOrderIndices.toSet() == entries.indices.toSet()
        ) {
            playOrderIndices
        } else {
            entries.indices.toList()
        }
        val currentEntry = entries.firstOrNull { it.entryId == currentEntryId } ?: entries.first()
        return PlaybackSessionSnapshot(
            schemaVersion = PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION,
            sessionGeneration = sessionGeneration,
            entries = entries,
            currentEntryId = currentEntry.entryId,
            positionMs = positionMs.coerceAtLeast(0L),
            playOrderEntryIds = validOrderIndices.map { entries[it].entryId },
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode.code,
            updatedAtMs = updatedAtMs,
            lastTrackUri = currentEntry.trackUri
        )
    }

    fun defaultResolveLocalEntry(
        entry: PlaybackQueueEntry,
        tracksByUri: Map<String, MediaTrack>,
        resourcesById: Map<String, LocalResourceRecord> = emptyMap(),
        availableTracks: List<MediaTrack> = emptyList()
    ): SessionEntryResolution {
        val node = entry.sourceNodeId?.trim()
        if (!node.isNullOrEmpty() && node != LOCAL_SOURCE_NODE_ID) {
            return SessionEntryResolution.RemoteOffline(node)
        }
        tracksByUri[entry.trackUri]?.let { return SessionEntryResolution.Available(it) }
        val mapped = entry.resourceId?.let { resourcesById[it] }
        if (mapped != null) {
            tracksByUri[mapped.currentUri]?.let { return SessionEntryResolution.Available(it) }
        }
        val candidates = if (entry.title.isNotBlank() && availableTracks.isNotEmpty()) {
            availableTracks.filter { candidate ->
                candidate.title.equals(entry.title, ignoreCase = true) &&
                    (entry.artist.isBlank() || candidate.artist.equals(entry.artist, ignoreCase = true)) &&
                    (entry.durationMs <= 0L || kotlin.math.abs(candidate.durationMs - entry.durationMs) <= 2_000L)
            }.map { it.uri }
        } else {
            emptyList()
        }
        return SessionEntryResolution.MovedOrMissing(candidateUris = candidates)
    }

    fun restore(
        snapshot: PlaybackSessionSnapshot?,
        legacyQueue: List<MediaTrack> = emptyList(),
        resolveEntry: (PlaybackQueueEntry) -> SessionEntryResolution
    ): SessionRestoreResult {
        if (snapshot == null) {
            return if (legacyQueue.isEmpty()) {
                SessionRestoreResult(
                    status = SessionRestoreStatus.EMPTY,
                    diagnostic = "No saved playback session."
                )
            } else {
                restoreFromLegacy(
                    lastTrackUri = null,
                    shuffleEnabled = false,
                    repeatMode = RepeatMode.OFF,
                    legacyQueue = legacyQueue
                )
            }
        }

        if (snapshot.schemaVersion > PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION) {
            return SessionRestoreResult(
                status = SessionRestoreStatus.UNSUPPORTED_VERSION,
                diagnostic = "Snapshot schemaVersion ${snapshot.schemaVersion} exceeds supported version ${PlaybackSessionSnapshot.CURRENT_SCHEMA_VERSION}."
            )
        }

        if (snapshot.entries.isEmpty()) {
            return if (legacyQueue.isNotEmpty() || !snapshot.lastTrackUri.isNullOrBlank()) {
                restoreFromLegacy(
                    lastTrackUri = snapshot.lastTrackUri,
                    shuffleEnabled = snapshot.shuffleEnabled,
                    repeatMode = RepeatMode.fromCode(snapshot.repeatMode),
                    legacyQueue = legacyQueue
                )
            } else {
                SessionRestoreResult(
                    status = SessionRestoreStatus.EMPTY,
                    shuffleEnabled = snapshot.shuffleEnabled,
                    repeatMode = RepeatMode.fromCode(snapshot.repeatMode),
                    diagnostic = "Saved playback session is empty."
                )
            }
        }

        if (!isStructurallyValid(snapshot)) {
            return SessionRestoreResult(
                status = SessionRestoreStatus.INVALID_SNAPSHOT,
                diagnostic = "Snapshot failed entry uniqueness, currentEntryId, or playOrderEntryIds permutation validation."
            )
        }

        val currentId = snapshot.currentEntryId!!
        val repeatMode = RepeatMode.fromCode(snapshot.repeatMode)
        val rawOrderIds = snapshot.playOrderEntryIds.ifEmpty { snapshot.entries.map { it.entryId } }

        val resolvedEntries = ArrayList<PlaybackQueueEntry>(snapshot.entries.size)
        val resolvedTracks = ArrayList<MediaTrack>(snapshot.entries.size)
        val unavailable = ArrayList<UnavailableSessionEntry>()
        var currentResolution: SessionEntryResolution? = null
        var currentEntry: PlaybackQueueEntry? = null

        for (entry in snapshot.entries) {
            val res = resolveEntry(entry)
            if (entry.entryId == currentId) {
                currentResolution = res
                currentEntry = entry
            }
            when (res) {
                is SessionEntryResolution.Available -> {
                    resolvedEntries.add(entry.copy(trackUri = res.track.uri, durationMs = res.track.durationMs))
                    resolvedTracks.add(res.track)
                }
                is SessionEntryResolution.MovedOrMissing -> {
                    unavailable.add(
                        UnavailableSessionEntry(
                            entry = entry,
                            reason = SessionUnavailableReason.MOVED_OR_MISSING,
                            candidateUris = res.candidateUris
                        )
                    )
                }
                is SessionEntryResolution.RemoteOffline -> {
                    unavailable.add(
                        UnavailableSessionEntry(
                            entry = entry,
                            reason = SessionUnavailableReason.REMOTE_OFFLINE
                        )
                    )
                }
            }
        }

        val clampedFallbackPos = snapshot.positionMs.coerceAtLeast(0L)
        val currentRes = currentResolution
        if (currentRes !is SessionEntryResolution.Available || currentEntry == null) {
            val reasonText = when (currentRes) {
                is SessionEntryResolution.RemoteOffline ->
                    "Current entry '$currentId' belongs to offline remote node '${currentRes.sourceNodeId}'."
                is SessionEntryResolution.MovedOrMissing ->
                    if (currentRes.candidateUris.isNotEmpty()) {
                        "Current entry '$currentId' moved or missing (${currentRes.candidateUris.size} unconfirmed candidate(s)); preserved at ${clampedFallbackPos}ms."
                    } else {
                        "Current entry '$currentId' is missing; preserved at ${clampedFallbackPos}ms without switching tracks."
                    }
                else -> "Current entry '$currentId' is unavailable."
            }
            val resolvedIndexById = resolvedEntries.mapIndexed { idx, e -> e.entryId to idx }.toMap()
            val availableOrder = rawOrderIds.mapNotNull { resolvedIndexById[it] }
            return SessionRestoreResult(
                status = SessionRestoreStatus.CURRENT_UNAVAILABLE,
                queue = resolvedTracks,
                entries = resolvedEntries,
                currentEntryId = currentId,
                currentIndex = -1,
                playOrderIndices = availableOrder,
                positionMs = clampedFallbackPos,
                shuffleEnabled = snapshot.shuffleEnabled,
                repeatMode = repeatMode,
                preservedCurrentEntry = currentEntry,
                unavailableEntries = unavailable,
                diagnostic = reasonText
            )
        }

        val resolvedIndexById = resolvedEntries.mapIndexed { idx, e -> e.entryId to idx }.toMap()
        val resolvedCurrentIndex = resolvedIndexById[currentId] ?: return SessionRestoreResult(
            status = SessionRestoreStatus.INVALID_SNAPSHOT,
            diagnostic = "Resolved currentEntryId '$currentId' missing from available entries."
        )
        val resolvedOrder = rawOrderIds.mapNotNull { resolvedIndexById[it] }
            .takeIf { it.size == resolvedEntries.size }
            ?: resolvedEntries.indices.toList()
        val mediaDuration = currentRes.track.durationMs.coerceAtLeast(0L)
        val clampedPos = if (mediaDuration > 0L) {
            clampedFallbackPos.coerceIn(0L, mediaDuration)
        } else {
            clampedFallbackPos
        }

        return if (unavailable.isEmpty()) {
            SessionRestoreResult(
                status = SessionRestoreStatus.RESTORED_PAUSED,
                queue = resolvedTracks,
                entries = resolvedEntries,
                currentEntryId = currentId,
                currentIndex = resolvedCurrentIndex,
                playOrderIndices = resolvedOrder,
                positionMs = clampedPos,
                shuffleEnabled = snapshot.shuffleEnabled,
                repeatMode = repeatMode,
                diagnostic = "Restored paused at entry '$currentId' (${clampedPos}ms)."
            )
        } else {
            val missingCount = unavailable.count { it.reason == SessionUnavailableReason.MOVED_OR_MISSING }
            val offlineCount = unavailable.count { it.reason == SessionUnavailableReason.REMOTE_OFFLINE }
            SessionRestoreResult(
                status = SessionRestoreStatus.RESTORED_PARTIAL,
                queue = resolvedTracks,
                entries = resolvedEntries,
                currentEntryId = currentId,
                currentIndex = resolvedCurrentIndex,
                playOrderIndices = resolvedOrder,
                positionMs = clampedPos,
                shuffleEnabled = snapshot.shuffleEnabled,
                repeatMode = repeatMode,
                unavailableEntries = unavailable,
                diagnostic = "Restored paused at entry '$currentId' (${clampedPos}ms); omitted $missingCount missing and $offlineCount offline item(s)."
            )
        }
    }

    private fun restoreFromLegacy(
        lastTrackUri: String?,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode,
        legacyQueue: List<MediaTrack>
    ): SessionRestoreResult {
        if (legacyQueue.isEmpty()) {
            return if (lastTrackUri.isNullOrBlank()) {
                SessionRestoreResult(
                    status = SessionRestoreStatus.EMPTY,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    diagnostic = "Legacy session has no queue items."
                )
            } else {
                val synthetic = PlaybackQueueEntry(entryId = "legacy-0", trackUri = lastTrackUri)
                SessionRestoreResult(
                    status = SessionRestoreStatus.CURRENT_UNAVAILABLE,
                    currentEntryId = synthetic.entryId,
                    positionMs = 0L,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    preservedCurrentEntry = synthetic,
                    unavailableEntries = listOf(
                        UnavailableSessionEntry(synthetic, SessionUnavailableReason.MOVED_OR_MISSING)
                    ),
                    diagnostic = "Legacy lastTrackUri '$lastTrackUri' is not present in the library."
                )
            }
        }

        val entries = legacyQueue.mapIndexed { idx, track ->
            PlaybackQueueEntry(
                entryId = "legacy-$idx",
                trackUri = track.uri,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs
            )
        }
        val matchingIndices = if (lastTrackUri.isNullOrBlank()) {
            emptyList()
        } else {
            legacyQueue.indices.filter { legacyQueue[it].uri == lastTrackUri }
        }
        val resolvedIdx = matchingIndices.firstOrNull() ?: 0
        val ambiguous = matchingIndices.size > 1
        val diagnostic = when {
            ambiguous -> "Restored legacy snapshot at first matching occurrence of '$lastTrackUri' (0ms; duplicate ambiguity degraded)."
            lastTrackUri != null && matchingIndices.isEmpty() ->
                "Restored legacy queue from index 0 (0ms; saved lastTrackUri not found)."
            else -> "Restored legacy snapshot paused at 0ms."
        }
        return SessionRestoreResult(
            status = SessionRestoreStatus.RESTORED_LEGACY_DEGRADED,
            queue = legacyQueue,
            entries = entries,
            currentEntryId = entries[resolvedIdx].entryId,
            currentIndex = resolvedIdx,
            playOrderIndices = legacyQueue.indices.toList(),
            positionMs = 0L,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            legacyDuplicateAmbiguity = ambiguous,
            diagnostic = diagnostic
        )
    }
}

/**
 * Shared queue-selection rule honoring `AppSettings.searchResultNotAsPlaylist`.
 */
fun <T> resolvePlaybackQueueForSelection(
    selectedTrack: T,
    visibleQueue: List<T>,
    allTracks: List<T>,
    fromSearch: Boolean,
    searchResultNotAsPlaylist: Boolean
): List<T> {
    val chosen = if (fromSearch && searchResultNotAsPlaylist) allTracks else visibleQueue
    return chosen.ifEmpty { listOf(selectedTrack) }
}
