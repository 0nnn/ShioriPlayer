package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.PlaybackQueueEntry
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission

class FilePlaybackSessionStoreTest {

    private fun sampleSnapshot(
        generation: Long,
        entryId: String,
        trackUri: String,
        positionMs: Long
    ): PlaybackSessionSnapshot = PlaybackSessionRestorer.createSnapshot(
        sessionGeneration = generation,
        entries = listOf(
            PlaybackQueueEntry(entryId = entryId, trackUri = trackUri, title = "Track $entryId", durationMs = 240_000L)
        ),
        currentEntryId = entryId,
        positionMs = positionMs,
        playOrderIndices = listOf(0),
        shuffleEnabled = false,
        repeatMode = RepeatMode.OFF,
        updatedAtMs = generation * 10_000L
    )

    @Test
    fun atomicRoundTripLeavesNoTempFilesAndAppliesOwnerOnlyPermissionsOnPosix() {
        val dir = Files.createTempDirectory("shiori-session-store").toFile()
        try {
            val file = File(dir, "playback_session.json")
            val store = FilePlaybackSessionStore(file)
            val snapshot = sampleSnapshot(generation = 1L, entryId = "e1", trackUri = "file:///a.flac", positionMs = 42_500L)

            assertTrue(store.saveSnapshot(snapshot))
            assertTrue(file.isFile)
            val tempLeftovers = dir.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
            assertTrue("Expected no leftover temp files, found $tempLeftovers", tempLeftovers.isEmpty())

            val posixView = Files.getFileAttributeView(file.toPath(), PosixFileAttributeView::class.java)
            if (posixView != null) {
                val perms = posixView.readAttributes().permissions()
                assertEquals(
                    setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    perms
                )
            }

            val reloaded = FilePlaybackSessionStore(file).load()
            assertEquals(snapshot, reloaded.snapshot)
            assertFalse(reloaded.fellBackToPrevious)
            assertFalse(reloaded.corruptPrimaryPreserved)
            assertFalse(reloaded.unsupportedFutureVersion)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptPrimaryFallsBackToPreviousAndArchivesCorruptBackupOnNextWrite() {
        val dir = Files.createTempDirectory("shiori-session-fallback").toFile()
        try {
            val file = File(dir, "playback_session.json")
            val store = FilePlaybackSessionStore(file)
            val v1 = sampleSnapshot(generation = 1L, entryId = "e1", trackUri = "file:///v1.flac", positionMs = 10_000L)
            val v2 = sampleSnapshot(generation = 2L, entryId = "e2", trackUri = "file:///v2.flac", positionMs = 20_000L)
            val v3 = sampleSnapshot(generation = 3L, entryId = "e3", trackUri = "file:///v3.flac", positionMs = 30_000L)

            assertTrue(store.saveSnapshot(v1))
            assertTrue(store.saveSnapshot(v2))
            assertTrue(File(dir, "playback_session.prev.json").isFile)

            // Corrupt the primary file directly on disk.
            val corruptPayload = "{not valid json"
            Files.write(file.toPath(), corruptPayload.toByteArray(Charsets.UTF_8))

            val reader = FilePlaybackSessionStore(file)
            val outcome = reader.load()
            assertEquals(v1, outcome.snapshot)
            assertTrue(outcome.fellBackToPrevious)
            assertTrue(outcome.corruptPrimaryPreserved)
            // Corrupt primary remains preserved until a subsequent valid write supersedes it.
            assertEquals(corruptPayload, String(Files.readAllBytes(file.toPath()), Charsets.UTF_8))

            assertTrue(reader.saveSnapshot(v3))
            val corruptBackup = File(dir, "playback_session.json.corrupt.bak")
            assertTrue(corruptBackup.isFile)
            assertEquals(corruptPayload, String(Files.readAllBytes(corruptBackup.toPath()), Charsets.UTF_8))
            assertEquals(v3, FilePlaybackSessionStore(file).load().snapshot)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun saveProgressIfGenerationArchivesCorruptPrimaryWhenResumedAfterFallback() {
        val dir = Files.createTempDirectory("shiori-session-progress-corrupt").toFile()
        try {
            val file = File(dir, "playback_session.json")
            val store = FilePlaybackSessionStore(file)
            val v1 = sampleSnapshot(generation = 1L, entryId = "e1", trackUri = "file:///v1.flac", positionMs = 10_000L)
            val v2 = sampleSnapshot(generation = 2L, entryId = "e2", trackUri = "file:///v2.flac", positionMs = 20_000L)
            assertTrue(store.saveSnapshot(v1))
            assertTrue(store.saveSnapshot(v2))

            val corruptPayload = "corrupt-bytes"
            Files.write(file.toPath(), corruptPayload.toByteArray(Charsets.UTF_8))

            val reader = FilePlaybackSessionStore(file)
            val loaded = reader.load()
            assertEquals(v1, loaded.snapshot)
            assertTrue(loaded.fellBackToPrevious)

            assertTrue(reader.saveProgressIfGeneration(generation = 1L, currentEntryId = "e1", positionMs = 45_000L))
            val backup = File(dir, "playback_session.json.corrupt.bak")
            assertTrue(backup.isFile)
            assertEquals(corruptPayload, String(Files.readAllBytes(backup.toPath()), Charsets.UTF_8))
            assertEquals(45_000L, FilePlaybackSessionStore(file).load().snapshot?.positionMs)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun doubleCorruptionReturnsNullCleanlyWithoutThrowing() {
        val dir = Files.createTempDirectory("shiori-session-double-corrupt").toFile()
        try {
            val file = File(dir, "playback_session.json")
            val prev = File(dir, "playback_session.prev.json")
            Files.write(file.toPath(), "broken-primary".toByteArray(Charsets.UTF_8))
            Files.write(prev.toPath(), "broken-prev".toByteArray(Charsets.UTF_8))

            val outcome = FilePlaybackSessionStore(file).load()
            assertNull(outcome.snapshot)
            assertFalse(outcome.fellBackToPrevious)
            assertTrue(outcome.corruptPrimaryPreserved)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun futureSchemaVersionEntersStrictReadOnlyProtection() {
        val dir = Files.createTempDirectory("shiori-session-future").toFile()
        try {
            val file = File(dir, "playback_session.json")
            val futureJson = """{"schemaVersion": 99, "entries": [], "futureField": "keep-me"}"""
            Files.write(file.toPath(), futureJson.toByteArray(Charsets.UTF_8))

            val store = FilePlaybackSessionStore(file)
            val outcome = store.load()
            assertNull(outcome.snapshot)
            assertTrue(outcome.unsupportedFutureVersion)
            assertTrue(store.isReadOnlyProtected)

            val candidate = sampleSnapshot(generation = 1L, entryId = "e1", trackUri = "file:///a.flac", positionMs = 5_000L)
            assertFalse(store.saveSnapshot(candidate))
            assertFalse(store.saveProgressIfGeneration(generation = 1L, currentEntryId = "e1", positionMs = 9_000L))
            assertEquals(futureJson, String(Files.readAllBytes(file.toPath()), Charsets.UTF_8))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun saveProgressIfGenerationGuardsAgainstStaleGenerationAndEntryMismatch() {
        val dir = Files.createTempDirectory("shiori-session-gen-guard").toFile()
        try {
            val file = File(dir, "playback_session.json")
            val store = FilePlaybackSessionStore(file)
            val v2 = sampleSnapshot(generation = 2L, entryId = "e2", trackUri = "file:///v2.flac", positionMs = 10_000L)
            assertTrue(store.saveSnapshot(v2))

            assertFalse(store.saveProgressIfGeneration(generation = 1L, currentEntryId = "e2", positionMs = 99_000L))
            assertFalse(store.saveProgressIfGeneration(generation = 2L, currentEntryId = "e1", positionMs = 99_000L))
            assertTrue(store.saveProgressIfGeneration(generation = 2L, currentEntryId = "e2", positionMs = 25_000L))

            val loaded = FilePlaybackSessionStore(file).load().snapshot
            assertNotNull(loaded)
            assertEquals(25_000L, loaded?.positionMs)
            assertEquals(2L, loaded?.sessionGeneration)
            assertEquals("e2", loaded?.currentEntryId)
        } finally {
            dir.deleteRecursively()
        }
    }
}
