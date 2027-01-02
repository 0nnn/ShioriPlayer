package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.PlaybackQueueEntry
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSessionRestorerTest {

    private fun track(
        uri: String,
        title: String,
        artist: String = "Artist",
        durationMs: Long = 180_000L
    ): MediaTrack = MediaTrack(
        id = uri,
        uri = uri,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = durationMs
    )

    @Test
    fun restoresDuplicateTrackQueueAtExactEntryIdAndShuffleOrder() {
        val trackA = track("file:///music/a.flac", "Song A", durationMs = 200_000L)
        val trackB = track("file:///music/b.flac", "Song B", durationMs = 210_000L)
        val entries = listOf(
            PlaybackQueueEntry(entryId = "e1", trackUri = trackA.uri, title = trackA.title, durationMs = trackA.durationMs, sourceNodeId = LOCAL_SOURCE_NODE_ID),
            PlaybackQueueEntry(entryId = "e2", trackUri = trackB.uri, title = trackB.title, durationMs = trackB.durationMs, sourceNodeId = LOCAL_SOURCE_NODE_ID),
            PlaybackQueueEntry(entryId = "e3", trackUri = trackA.uri, title = trackA.title, durationMs = trackA.durationMs, sourceNodeId = LOCAL_SOURCE_NODE_ID)
        )
        val snapshot = PlaybackSessionRestorer.createSnapshot(
            sessionGeneration = 4L,
            entries = entries,
            currentEntryId = "e3",
            positionMs = 73_500L,
            playOrderIndices = listOf(1, 2, 0),
            shuffleEnabled = true,
            repeatMode = RepeatMode.ALL,
            updatedAtMs = 1_700_000_000_000L
        )

        assertTrue(PlaybackSessionRestorer.isStructurallyValid(snapshot))
        assertEquals(2, snapshot.currentIndex)
        assertEquals(listOf("e2", "e3", "e1"), snapshot.playOrderEntryIds)

        val tracksByUri = mapOf(trackA.uri to trackA, trackB.uri to trackB)
        val result = PlaybackSessionRestorer.restore(snapshot) { entry ->
            PlaybackSessionRestorer.defaultResolveLocalEntry(entry, tracksByUri)
        }

        assertEquals(SessionRestoreStatus.RESTORED_PAUSED, result.status)
        assertTrue(result.isPlayableRestore)
        assertEquals("e3", result.currentEntryId)
        assertEquals(2, result.currentIndex)
        assertEquals(73_500L, result.positionMs)
        assertEquals(listOf(1, 2, 0), result.playOrderIndices)
        assertTrue(result.shuffleEnabled)
        assertEquals(RepeatMode.ALL, result.repeatMode)
        assertEquals(3, result.queue.size)
        assertEquals(trackA.uri, result.queue[2].uri)
        assertTrue(result.unavailableEntries.isEmpty())
    }

    @Test
    fun clampsRestoredPositionToTrackDuration() {
        val song = track("file:///music/clamp.flac", "Clamp", durationMs = 120_000L)
        val entry = PlaybackQueueEntry(entryId = "e1", trackUri = song.uri, durationMs = song.durationMs)
        val snapshot = PlaybackSessionRestorer.createSnapshot(
            sessionGeneration = 1L,
            entries = listOf(entry),
            currentEntryId = "e1",
            positionMs = 999_999L,
            playOrderIndices = listOf(0),
            shuffleEnabled = false,
            repeatMode = RepeatMode.OFF,
            updatedAtMs = 1_000L
        )

        val result = PlaybackSessionRestorer.restore(snapshot) {
            PlaybackSessionRestorer.defaultResolveLocalEntry(it, mapOf(song.uri to song))
        }

        assertEquals(SessionRestoreStatus.RESTORED_PAUSED, result.status)
        assertEquals(120_000L, result.positionMs)
    }

    @Test
    fun confirmsUniqueResourceMoveAndRejectsUnconfirmedOrAmbiguousCandidates() {
        val uniqueConfirmed = ResourceIdentityResolver.bindConfirmedMove(
            resourceId = "res-1",
            candidateUris = listOf("file:///music/new/a.flac", "file:///music/copy/a.flac"),
            confirmedUris = listOf("file:///music/new/a.flac")
        )
        assertEquals(ResourceBindingStatus.CONFIRMED, uniqueConfirmed.status)
        assertEquals("file:///music/new/a.flac", uniqueConfirmed.resolvedUri)

        val unconfirmed = ResourceIdentityResolver.bindConfirmedMove(
            resourceId = "res-1",
            candidateUris = listOf("file:///music/new/a.flac"),
            confirmedUris = emptyList()
        )
        assertEquals(ResourceBindingStatus.PENDING_CONFIRMATION, unconfirmed.status)
        assertNull(unconfirmed.resolvedUri)

        val ambiguous = ResourceIdentityResolver.bindConfirmedMove(
            resourceId = "res-1",
            candidateUris = listOf("file:///music/new/a.flac", "file:///music/copy/a.flac"),
            confirmedUris = listOf("file:///music/new/a.flac", "file:///music/copy/a.flac")
        )
        assertEquals(ResourceBindingStatus.PENDING_CONFIRMATION, ambiguous.status)
        assertNull(ambiguous.resolvedUri)

        val unresolved = ResourceIdentityResolver.bindConfirmedMove(
            resourceId = "res-1",
            candidateUris = emptyList(),
            confirmedUris = emptyList()
        )
        assertEquals(ResourceBindingStatus.UNRESOLVED, unresolved.status)

        val movedRecord = ResourceIdentityResolver.applyConfirmedMove(
            record = LocalResourceRecord(resourceId = "res-1", currentUri = "file:///music/old/a.flac"),
            newUri = "file:///music/new/a.flac",
            newContentPath = "/music/new/a.flac"
        )
        assertEquals("file:///music/new/a.flac", movedRecord.currentUri)
        assertEquals(listOf("file:///music/old/a.flac"), movedRecord.previousUris)

        val movedTrack = track("file:///music/new/a.flac", "Moved Song", durationMs = 150_000L)
        val entry = PlaybackQueueEntry(
            entryId = "e1",
            trackUri = "file:///music/old/a.flac",
            resourceId = "res-1",
            title = "Moved Song",
            durationMs = 150_000L
        )
        val snapshot = PlaybackSessionRestorer.createSnapshot(
            sessionGeneration = 2L,
            entries = listOf(entry),
            currentEntryId = "e1",
            positionMs = 45_000L,
            playOrderIndices = listOf(0),
            shuffleEnabled = false,
            repeatMode = RepeatMode.OFF,
            updatedAtMs = 2_000L
        )
        val restored = PlaybackSessionRestorer.restore(snapshot) { e ->
            PlaybackSessionRestorer.defaultResolveLocalEntry(
                entry = e,
                tracksByUri = mapOf(movedTrack.uri to movedTrack),
                resourcesById = mapOf("res-1" to movedRecord)
            )
        }
        assertEquals(SessionRestoreStatus.RESTORED_PAUSED, restored.status)
        assertEquals(movedTrack.uri, restored.queue.single().uri)
        assertEquals(45_000L, restored.positionMs)
    }

    @Test
    fun missingCurrentLocalFileReturnsCurrentUnavailableWithoutAutoSwitching() {
        val trackB = track("file:///music/b.flac", "Song B")
        val missingCandidate = track("file:///music/moved/a.flac", "Song A", artist = "Artist", durationMs = 180_000L)
        val entries = listOf(
            PlaybackQueueEntry(entryId = "e1", trackUri = "file:///music/old/a.flac", title = "Song A", artist = "Artist", durationMs = 180_000L),
            PlaybackQueueEntry(entryId = "e2", trackUri = trackB.uri, title = trackB.title, artist = trackB.artist, durationMs = trackB.durationMs)
        )
        val snapshot = PlaybackSessionRestorer.createSnapshot(
            sessionGeneration = 3L,
            entries = entries,
            currentEntryId = "e1",
            positionMs = 31_000L,
            playOrderIndices = listOf(0, 1),
            shuffleEnabled = false,
            repeatMode = RepeatMode.OFF,
            updatedAtMs = 3_000L
        )

        val result = PlaybackSessionRestorer.restore(snapshot) { entry ->
            PlaybackSessionRestorer.defaultResolveLocalEntry(
                entry = entry,
                tracksByUri = mapOf(trackB.uri to trackB, missingCandidate.uri to missingCandidate),
                availableTracks = listOf(trackB, missingCandidate)
            )
        }

        assertEquals(SessionRestoreStatus.CURRENT_UNAVAILABLE, result.status)
        assertFalse(result.isPlayableRestore)
        assertEquals("e1", result.preservedCurrentEntry?.entryId)
        assertEquals(31_000L, result.positionMs)
        assertEquals(1, result.unavailableEntries.size)
        assertEquals(SessionUnavailableReason.MOVED_OR_MISSING, result.unavailableEntries.single().reason)
        assertEquals(listOf(missingCandidate.uri), result.unavailableEntries.single().candidateUris)
    }

    @Test
    fun remoteOfflineCurrentEntryReturnsCurrentUnavailableWithoutAutoSwitching() {
        val localTrack = track("file:///music/local.flac", "Local")
        val entries = listOf(
            PlaybackQueueEntry(entryId = "e1", trackUri = "connect://node-phone/track-9", sourceNodeId = "node-phone", title = "Remote Track"),
            PlaybackQueueEntry(entryId = "e2", trackUri = localTrack.uri, sourceNodeId = LOCAL_SOURCE_NODE_ID, title = "Local")
        )
        val snapshot = PlaybackSessionRestorer.createSnapshot(
            sessionGeneration = 5L,
            entries = entries,
            currentEntryId = "e1",
            positionMs = 12_000L,
            playOrderIndices = listOf(0, 1),
            shuffleEnabled = false,
            repeatMode = RepeatMode.ONE,
            updatedAtMs = 4_000L
        )

        val result = PlaybackSessionRestorer.restore(snapshot) { entry ->
            PlaybackSessionRestorer.defaultResolveLocalEntry(entry, mapOf(localTrack.uri to localTrack))
        }

        assertEquals(SessionRestoreStatus.CURRENT_UNAVAILABLE, result.status)
        assertFalse(result.isPlayableRestore)
        assertEquals("e1", result.preservedCurrentEntry?.entryId)
        assertEquals(12_000L, result.positionMs)
        assertEquals(SessionUnavailableReason.REMOTE_OFFLINE, result.unavailableEntries.single().reason)
    }

    @Test
    fun partialRestoreKeepsAvailableEntriesAndReportsUnavailableNonCurrentEntries() {
        val trackA = track("file:///music/a.flac", "Song A")
        val trackC = track("file:///music/c.flac", "Song C")
        val entries = listOf(
            PlaybackQueueEntry(entryId = "e1", trackUri = trackA.uri, title = "Song A"),
            PlaybackQueueEntry(entryId = "e2", trackUri = "file:///music/deleted.flac", title = "Deleted"),
            PlaybackQueueEntry(entryId = "e3", trackUri = trackC.uri, title = "Song C")
        )
        val snapshot = PlaybackSessionRestorer.createSnapshot(
            sessionGeneration = 6L,
            entries = entries,
            currentEntryId = "e3",
            positionMs = 50_000L,
            playOrderIndices = listOf(2, 1, 0),
            shuffleEnabled = true,
            repeatMode = RepeatMode.ALL,
            updatedAtMs = 5_000L
        )

        val result = PlaybackSessionRestorer.restore(snapshot) { entry ->
            PlaybackSessionRestorer.defaultResolveLocalEntry(entry, mapOf(trackA.uri to trackA, trackC.uri to trackC))
        }

        assertEquals(SessionRestoreStatus.RESTORED_PARTIAL, result.status)
        assertTrue(result.isPlayableRestore)
        assertEquals(listOf(trackA.uri, trackC.uri), result.queue.map { it.uri })
        assertEquals("e3", result.currentEntryId)
        assertEquals(1, result.currentIndex)
        assertEquals(listOf(1, 0), result.playOrderIndices)
        assertEquals(50_000L, result.positionMs)
        assertEquals(1, result.unavailableEntries.size)
        assertEquals("e2", result.unavailableEntries.single().entry.entryId)
    }

    @Test
    fun rejectsMalformedSnapshotsAndFutureSchemaVersion() {
        val duplicateIds = PlaybackSessionSnapshot(
            entries = listOf(
                PlaybackQueueEntry(entryId = "dup", trackUri = "file:///a.flac"),
                PlaybackQueueEntry(entryId = "dup", trackUri = "file:///b.flac")
            ),
            currentEntryId = "dup"
        )
        assertFalse(PlaybackSessionRestorer.isStructurallyValid(duplicateIds))
        assertEquals(
            SessionRestoreStatus.INVALID_SNAPSHOT,
            PlaybackSessionRestorer.restore(duplicateIds) { SessionEntryResolution.MovedOrMissing() }.status
        )

        val danglingCurrent = PlaybackSessionSnapshot(
            entries = listOf(PlaybackQueueEntry(entryId = "e1", trackUri = "file:///a.flac")),
            currentEntryId = "missing"
        )
        assertFalse(PlaybackSessionRestorer.isStructurallyValid(danglingCurrent))

        val badOrder = PlaybackSessionSnapshot(
            entries = listOf(
                PlaybackQueueEntry(entryId = "e1", trackUri = "file:///a.flac"),
                PlaybackQueueEntry(entryId = "e2", trackUri = "file:///b.flac")
            ),
            currentEntryId = "e1",
            playOrderEntryIds = listOf("e1", "e1")
        )
        assertFalse(PlaybackSessionRestorer.isStructurallyValid(badOrder))

        val future = PlaybackSessionSnapshot(schemaVersion = 99)
        assertFalse(PlaybackSessionRestorer.isStructurallyValid(future))
        assertEquals(
            SessionRestoreStatus.UNSUPPORTED_VERSION,
            PlaybackSessionRestorer.restore(future) { SessionEntryResolution.MovedOrMissing() }.status
        )
    }

    @Test
    fun downgradesLegacySnapshotWithDuplicateAmbiguityFlag() {
        val trackA = track("file:///music/a.flac", "Song A")
        val trackB = track("file:///music/b.flac", "Song B")
        val legacySnapshot = PlaybackSessionSnapshot(
            lastTrackUri = trackA.uri,
            shuffleEnabled = true,
            repeatMode = RepeatMode.ALL.code
        )
        val result = PlaybackSessionRestorer.restore(
            snapshot = legacySnapshot,
            legacyQueue = listOf(trackA, trackB, trackA),
            resolveEntry = { SessionEntryResolution.MovedOrMissing() }
        )

        assertEquals(SessionRestoreStatus.RESTORED_LEGACY_DEGRADED, result.status)
        assertTrue(result.isPlayableRestore)
        assertTrue(result.legacyDuplicateAmbiguity)
        assertEquals(0, result.currentIndex)
        assertEquals(0L, result.positionMs)
        assertTrue(result.shuffleEnabled)
        assertEquals(RepeatMode.ALL, result.repeatMode)

        val missingLegacy = PlaybackSessionRestorer.restore(
            snapshot = PlaybackSessionSnapshot(lastTrackUri = "file:///music/gone.flac"),
            legacyQueue = emptyList(),
            resolveEntry = { SessionEntryResolution.MovedOrMissing() }
        )
        assertEquals(SessionRestoreStatus.CURRENT_UNAVAILABLE, missingLegacy.status)
        assertEquals("file:///music/gone.flac", missingLegacy.preservedCurrentEntry?.trackUri)
    }

    @Test
    fun resolvePlaybackQueueForSelectionRespectsSearchSetting() {
        val all = listOf("a", "b", "c")
        val filtered = listOf("b")

        assertEquals(
            all,
            resolvePlaybackQueueForSelection("b", filtered, all, fromSearch = true, searchResultNotAsPlaylist = true)
        )
        assertEquals(
            filtered,
            resolvePlaybackQueueForSelection("b", filtered, all, fromSearch = true, searchResultNotAsPlaylist = false)
        )
        assertEquals(
            filtered,
            resolvePlaybackQueueForSelection("b", filtered, all, fromSearch = false, searchResultNotAsPlaylist = true)
        )
        assertEquals(
            listOf("b"),
            resolvePlaybackQueueForSelection("b", emptyList(), emptyList(), fromSearch = true, searchResultNotAsPlaylist = true)
        )
    }
}
