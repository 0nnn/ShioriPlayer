package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopResourceRegistry
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import com.asahi.shiori.playback.FilePlaybackSessionStore
import com.asahi.shiori.playback.ListeningHistoryEvent
import com.asahi.shiori.playback.ResourceBindingStatus
import com.asahi.shiori.playback.SessionRestoreStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem

class DesktopS3aSessionHistoryTest {

    @Test
    fun duplicateQueueRestoresPausedAtSecondOccurrenceWithoutTouchingSettingsFileOrRecordingHistory() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s3a-restore").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine1 = DesktopAudioEngine()
        val engine2 = DesktopAudioEngine()
        var controller1: DesktopPlaybackController? = null
        var controller2: DesktopPlaybackController? = null
        try {
            val wavA = File(tempDir, "alpha.wav")
            val wavB = File(tempDir, "beta.wav")
            writeSilentWav(wavA, durationSec = 5)
            writeSilentWav(wavB, durationSec = 5)

            val settingsFile = File(tempDir, "settings.json")
            val sessionFile = File(tempDir, "playback_session.json")
            val resourceFile = File(tempDir, "resource_map.json")

            val store = DesktopSettingsStore(
                file = settingsFile,
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update { it.copy(excludeUnderOneMinute = false) }
            val settingsBytesBeforeSession = Files.readAllBytes(settingsFile.toPath()).copyOf()

            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            assertEquals(2, repo.refreshLibrary())
            val tracks = withTimeout(5_000L) {
                repo.tracks.first { it.size == 2 }
            }
            val trackA = tracks.first { it.uri == wavA.toURI().toString() }
            val trackB = tracks.first { it.uri == wavB.toURI().toString() }

            val sessionStore1 = FilePlaybackSessionStore(sessionFile)
            val registry1 = DesktopResourceRegistry(resourceFile)
            controller1 = DesktopPlaybackController(
                engine = engine1,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = sessionStore1,
                resourceRegistry = registry1
            )

            // Queue [A, B, A], switch to second A (index 2), pause, seek to 2,400ms, close (flushes synchronously).
            controller1.playTrack(trackA, listOf(trackA, trackB, trackA))
            controller1.skipToQueueIndex(2)
            controller1.pause()
            controller1.seekTo(2_400L)
            controller1.close()
            controller1 = null

            assertTrue("Session file must be persisted independently", sessionFile.isFile)
            assertEquals(
                "Session saves must not rewrite settings.json",
                String(settingsBytesBeforeSession, Charsets.UTF_8),
                String(Files.readAllBytes(settingsFile.toPath()), Charsets.UTF_8)
            )

            // Cold start with a fresh controller and session store.
            val sessionStore2 = FilePlaybackSessionStore(sessionFile)
            val registry2 = DesktopResourceRegistry(resourceFile)
            controller2 = DesktopPlaybackController(
                engine = engine2,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = sessionStore2,
                resourceRegistry = registry2
            )

            val result = controller2.restoreSavedSession()
            assertEquals(SessionRestoreStatus.RESTORED_PAUSED, result.status)
            assertEquals(2, controller2.state.value.currentIndex)
            assertEquals(trackA.uri, controller2.state.value.currentTrack?.uri)
            assertEquals(2_400L, controller2.positionMs.value)
            assertFalse("Restored session must start paused", controller2.state.value.isPlaying)
            assertTrue(
                "Restoring paused session must not record listening history",
                repo.recentlyPlayed.value.isEmpty()
            )
        } finally {
            controller1?.close()
            controller2?.close()
            engine1.close()
            engine2.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun activeUserPlaybackIsNeverOverwrittenByRestoreSavedSession() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s3a-active").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine1 = DesktopAudioEngine()
        val engine2 = DesktopAudioEngine()
        var controller1: DesktopPlaybackController? = null
        var controller2: DesktopPlaybackController? = null
        try {
            val wavA = File(tempDir, "a.wav")
            val wavB = File(tempDir, "b.wav")
            writeSilentWav(wavA, durationSec = 4)
            writeSilentWav(wavB, durationSec = 4)

            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update { it.copy(excludeUnderOneMinute = false) }
            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            assertEquals(2, repo.refreshLibrary())
            val tracks = withTimeout(5_000L) { repo.tracks.first { it.size == 2 } }
            val trackA = tracks.first { it.uri == wavA.toURI().toString() }
            val trackB = tracks.first { it.uri == wavB.toURI().toString() }

            val sessionFile = File(tempDir, "playback_session.json")
            controller1 = DesktopPlaybackController(
                engine = engine1,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = FilePlaybackSessionStore(sessionFile)
            )
            controller1.playTrack(trackA, listOf(trackA, trackB))
            controller1.pause()
            controller1.seekTo(1_500L)
            controller1.close()
            controller1 = null

            // Fresh controller where user immediately plays trackB before restore runs.
            controller2 = DesktopPlaybackController(
                engine = engine2,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = FilePlaybackSessionStore(sessionFile)
            )
            controller2.playTrack(trackB, listOf(trackB))
            controller2.restoreSavedSession()

            assertEquals(trackB.uri, controller2.state.value.currentTrack?.uri)
            assertEquals(1, controller2.state.value.queue.size)
        } finally {
            controller1?.close()
            controller2?.close()
            engine1.close()
            engine2.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun missingCurrentFileReportsCurrentUnavailableAndConfirmedMoveRestoresIt() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s3a-moved").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine1 = DesktopAudioEngine()
        val engine2 = DesktopAudioEngine()
        val engine3 = DesktopAudioEngine()
        var c1: DesktopPlaybackController? = null
        var c2: DesktopPlaybackController? = null
        var c3: DesktopPlaybackController? = null
        try {
            val subDir = File(tempDir, "relocated").apply { mkdirs() }
            val wavA = File(tempDir, "movable.wav")
            val wavB = File(tempDir, "other.wav")
            writeSilentWav(wavA, durationSec = 4)
            writeSilentWav(wavB, durationSec = 4)

            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update { it.copy(excludeUnderOneMinute = false) }
            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            assertEquals(2, repo.refreshLibrary())
            val tracks = withTimeout(5_000L) { repo.tracks.first { it.size == 2 } }
            val trackA = tracks.first { it.uri == wavA.toURI().toString() }
            val trackB = tracks.first { it.uri == wavB.toURI().toString() }

            val sessionFile = File(tempDir, "playback_session.json")
            val resourceFile = File(tempDir, "resource_map.json")
            val registry = DesktopResourceRegistry(resourceFile)

            c1 = DesktopPlaybackController(
                engine = engine1,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = FilePlaybackSessionStore(sessionFile),
                resourceRegistry = registry
            )
            c1.playTrack(trackA, listOf(trackA, trackB))
            c1.pause()
            c1.seekTo(1_800L)
            c1.close()
            c1 = null

            val resourceId = registry.resourceIdForUri(trackA.uri)
            assertNotNull("Expected stable resourceId assigned to trackA", resourceId)

            // Move trackA to relocated subdirectory and rescan library.
            engine1.close()
            val movedWavA = File(subDir, "movable.wav")
            moveFileWithRetry(wavA.toPath(), movedWavA.toPath())
            assertEquals(2, repo.refreshLibrary())
            val movedUri = movedWavA.toURI().toString()
            withTimeout(5_000L) {
                repo.tracks.first { list -> list.any { it.uri == movedUri } }
            }

            // Before confirmation: restore reports CURRENT_UNAVAILABLE without auto-switching to trackB.
            c2 = DesktopPlaybackController(
                engine = engine2,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = FilePlaybackSessionStore(sessionFile),
                resourceRegistry = DesktopResourceRegistry(resourceFile)
            )
            val missingResult = c2.restoreSavedSession()
            assertEquals(SessionRestoreStatus.CURRENT_UNAVAILABLE, missingResult.status)
            assertEquals(trackA.uri, missingResult.preservedCurrentEntry?.trackUri)
            assertEquals(1_800L, missingResult.positionMs)
            assertNull(c2.state.value.currentTrack)
            c2.close()
            c2 = null

            // Confirm move in DesktopResourceRegistry, then restore succeeds at the moved URI and saved position.
            val registryAfterMove = DesktopResourceRegistry(resourceFile)
            val binding = registryAfterMove.confirmMove(
                resourceId = resourceId!!,
                candidateUris = listOf(movedUri),
                confirmedUris = listOf(movedUri),
                newContentPath = movedWavA.absolutePath
            )
            assertEquals(ResourceBindingStatus.CONFIRMED, binding.status)

            c3 = DesktopPlaybackController(
                engine = engine3,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                sessionStore = FilePlaybackSessionStore(sessionFile),
                resourceRegistry = DesktopResourceRegistry(resourceFile)
            )
            val restoredAfterMove = c3.restoreSavedSession()
            assertEquals(SessionRestoreStatus.RESTORED_PAUSED, restoredAfterMove.status)
            assertEquals(movedUri, c3.state.value.currentTrack?.uri)
            assertEquals(1_800L, c3.positionMs.value)
            assertFalse(c3.state.value.isPlaying)
        } finally {
            c1?.close()
            c2?.close()
            c3?.close()
            engine1.close()
            engine2.close()
            engine3.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun libraryRepositoryHonorsHistoryToggleDeduplicatesEventsAndClearsHistory() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s3a-history").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val wavA = File(tempDir, "h1.wav")
            val wavB = File(tempDir, "h2.wav")
            writeSilentWav(wavA, durationSec = 3)
            writeSilentWav(wavB, durationSec = 3)

            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update { it.copy(excludeUnderOneMinute = false, listenHistoryEnabled = false) }
            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            assertEquals(2, repo.refreshLibrary())
            val tracks = withTimeout(5_000L) { repo.tracks.first { it.size == 2 } }
            val trackA = tracks.first { it.uri == wavA.toURI().toString() }
            val trackB = tracks.first { it.uri == wavB.toURI().toString() }

            // History disabled -> recording is ignored.
            val ev1 = ListeningHistoryEvent("evt-1", trackA.uri, null, 1_000L, 2_000L, 3_000L)
            repo.recordRecentPlay(trackA.uri, ev1)
            assertTrue(repo.recentlyPlayed.value.isEmpty())

            // Re-enable history -> records once, drops duplicate eventId.
            store.update { it.copy(listenHistoryEnabled = true) }
            repo.recordRecentPlay(trackA.uri, ev1)
            val afterEv1 = withTimeout(2_000L) { repo.recentlyPlayed.first { it.size == 1 } }
            assertEquals(listOf(trackA.uri), afterEv1.map { it.uri })

            val ev2 = ListeningHistoryEvent("evt-2", trackB.uri, null, 2_000L, 2_000L, 3_000L)
            repo.recordRecentPlay(trackB.uri, ev2)
            val afterEv2 = withTimeout(2_000L) { repo.recentlyPlayed.first { it.size == 2 } }
            assertEquals(listOf(trackB.uri, trackA.uri), afterEv2.map { it.uri })

            // Duplicate delivery of ev1 must NOT move trackA back ahead of trackB.
            repo.recordRecentPlay(trackA.uri, ev1)
            assertEquals(listOf(trackB.uri, trackA.uri), store.config.value.recentTrackUris)

            // Clear history empties recentlyPlayed.
            repo.clearHistory()
            val afterClear = withTimeout(2_000L) { repo.recentlyPlayed.first { it.isEmpty() } }
            assertTrue(afterClear.isEmpty())
            assertTrue(store.config.value.recentTrackUris.isEmpty())
        } finally {
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    private fun moveFileWithRetry(source: java.nio.file.Path, target: java.nio.file.Path) {
        var lastError: Throwable? = null
        repeat(20) {
            try {
                Files.move(source, target)
                return
            } catch (e: java.io.IOException) {
                lastError = e
                Thread.sleep(50L)
            }
        }
        throw lastError ?: IllegalStateException("Failed to move $source to $target")
    }

    private fun writeSilentWav(file: File, durationSec: Int) {
        val sampleRate = 44_100f
        val channels = 2
        val frameSize = channels * 2
        val totalFrames = (sampleRate * durationSec).toLong()
        val format = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, channels, frameSize, sampleRate, false)
        val bytes = ByteArray((totalFrames * frameSize).toInt())
        AudioInputStream(ByteArrayInputStream(bytes), format, totalFrames).use { ais ->
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file)
        }
    }
}
