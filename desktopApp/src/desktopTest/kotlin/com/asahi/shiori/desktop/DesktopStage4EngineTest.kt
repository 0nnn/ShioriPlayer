package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioMath
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.desktop.data.resetLyricSettings
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem

class DesktopStage4EngineTest {

    @Test
    fun lyricSettingsSurviveRestartAndResetWithoutTouchingOffsets() = runBlocking {
        val dir = Files.createTempDirectory("shiori-lyrics").toFile()
        try {
            fun open() = DesktopSettingsStore(File(dir, "settings.json"), emptyList())
            val store = open()
            val original = store.settings.value.copy(
                trackLyricOffsets = mapOf("file:///example" to -350),
                themeMode = ThemeMode.DARK,
                onlineRubyDictEnabled = true
            )
            val edited = original.copy(
                lyricFontSizeSp = 41.5f, lyricWeight = LyricWeight.THIN,
                lyricLineBalance = true, lyricBlurEffect = false,
                nowPlayingTranslation = false, lyricFuriganaEnabled = false,
                lyricCleanRedundantRuby = false, embeddedLyricsFirst = false,
                lyricFilterCredits = true, landscapeVerticalCjkEnabled = true
            )
            store.update { edited }
            val reopened = open()
            assertEquals(edited, reopened.settings.value)
            reopened.update { it.resetLyricSettings() }
            assertEquals(original, open().settings.value)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun settingsStorePersistsAndReloadsJsonAtomically() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-settings-test").toFile()
        try {
            val file = File(tempDir, "settings.json")
            val store1 = DesktopSettingsStore(file = file, initialDefaultFolders = emptyList())
            store1.update { it.copy(themeMode = ThemeMode.LIGHT, lyricFilterCredits = true) }
            store1.updateConfig { it.copy(musicFolders = listOf("/music/anime"), volume = 0.62f) }

            val store2 = DesktopSettingsStore(file = file, initialDefaultFolders = emptyList())
            assertEquals(ThemeMode.LIGHT, store2.settings.value.themeMode)
            assertTrue(store2.settings.value.lyricFilterCredits)
            assertEquals(listOf("/music/anime"), store2.config.value.musicFolders)
            assertEquals(0.62f, store2.config.value.volume, 0.001f)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun flatSettingsMigrateOnceAndPreserveDesktopAndSharedValues() = runBlocking {
        val dir = Files.createTempDirectory("shiori-migration").toFile()
        try {
            val file = File(dir, "settings.json")
            file.writeText("""
                {
                    "themeMode": "DARK", "appLanguage": "ja", "volume": 0.42,
                    "musicFolders": ["/music"], "hiddenFolders": ["/music/private"],
                    "playlists": [{"id": 1, "name": "Test", "trackUris": ["a"]}],
                    "trackLyricOffsets": {"a": -150}, "favoriteTrackUris": ["a"],
                    "landscapeVerticalCjkEnabled": true, "lyricBlurEffect": false
                }
            """.trimIndent())
            val store = DesktopSettingsStore(file, emptyList())
            val migrated = store.config.value
            assertEquals(ThemeMode.DARK, migrated.appSettings.themeMode)
            assertEquals(-150, migrated.appSettings.trackLyricOffsets["a"])
            assertTrue(migrated.appSettings.landscapeVerticalCjkEnabled)
            assertTrue(!migrated.appSettings.lyricBlurEffect)
            assertTrue(!migrated.appSettings.excludeUnderOneMinute)
            assertEquals(listOf("a"), migrated.playlists.single().trackUris)
            assertEquals(listOf("/music/private"), migrated.hiddenFolders)
            assertEquals("ja", migrated.appLanguage)
            assertTrue(file.readText().contains("\"appSettings\""))
            store.update { it.copy(uiScale = 1.25f, refreshEveryTime = false, readEmbeddedCover = false) }
            val beforeReload = file.readText()
            val reloaded = DesktopSettingsStore(file, emptyList())
            assertEquals(migrated.copy(appSettings = migrated.appSettings.copy(
                uiScale = 1.25f, refreshEveryTime = false, readEmbeddedCover = false
            )), reloaded.config.value)
            assertEquals(beforeReload, file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audioScannerReadsGeneratedWavAndSidecarRubyLrc() {
        val tempDir = Files.createTempDirectory("shiori-scanner-test").toFile()
        try {
            val wavFile = File(tempDir, "test_track.wav")
            writeSilentWav(wavFile, durationSec = 2)
            File(tempDir, "test_track.lrc").writeText(
                """
                [00:00.50]{白鳥|はくちょう}たちはそう
                [00:00.50]就像天鹅一样
                """.trimIndent(),
                Charsets.UTF_8
            )

            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val scanned = scanner.scanFolders(listOf(tempDir.absolutePath), excludeUnderOneMinute = false)
            assertEquals(1, scanned.size)
            val track = scanned.first().track
            assertEquals("test_track", track.title)
            assertTrue("Expected ~2000ms duration, got ${track.durationMs}", track.durationMs in 1800L..2200L)

            val lyrics = scanner.loadLyrics(track, AppSettings())
            assertTrue(lyrics.hasRuby)
            assertTrue(lyrics.hasTranslation)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun audioMathComputesReplayGainAndScalesPcm16Safely() {
        val track = MediaTrack(
            id = "rg",
            uri = "file:///rg.flac",
            title = "RG",
            artist = "A",
            replayGainTrackGainDb = -6.0206f,
            replayGainTrackPeak = 0.9f
        )
        val settings = AppSettings(replayGainMode = ReplayGainMode.TRACK, replayGainPreventClipping = true)
        val linear = DesktopAudioMath.computeReplayGainLinear(track, settings)
        assertEquals(0.5f, linear, 0.01f)

        // Two 16-bit LE samples: 10000 and 30000; scale by 2.0f -> 20000 and clamped 32767
        val buf = byteArrayOf(
            (10000 and 0xFF).toByte(), ((10000 shr 8) and 0xFF).toByte(),
            (30000 and 0xFF).toByte(), ((30000 shr 8) and 0xFF).toByte()
        )
        DesktopAudioMath.applyPcm16GainInPlace(buf, buf.size, 2.0f)
        val s0 = ((buf[1].toInt() shl 8) or (buf[0].toInt() and 0xFF))
        val s1 = ((buf[3].toInt() shl 8) or (buf[2].toInt() and 0xFF))
        assertEquals(20000, s0)
        assertEquals(Short.MAX_VALUE.toInt(), s1)
    }

    @Test
    fun libraryRepositoryPersistsFavoritesAndPlaylistsCrud() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-playlist-test").toFile()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)
        try {
            val wavFile = File(tempDir, "song_a.wav")
            writeSilentWav(wavFile, durationSec = 2)
            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath)
            )
            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = com.asahi.shiori.desktop.data.DesktopLibraryRepository(store, scanner, scope)
            assertEquals(1, repo.refreshLibrary())
            val track = repo.tracks.value.first()

            repo.toggleFavorite(track.uri)
            assertTrue(track.uri in repo.favoriteUris.value)
            repo.toggleFavorite(track.uri)
            assertTrue(track.uri !in repo.favoriteUris.value)

            val pid = repo.createPlaylist("Night Drive")
            assertTrue(pid > 0L)
            repo.addTrackToPlaylist(pid, track.uri)
            assertEquals(listOf(track.uri), repo.tracksForPlaylist(pid).map { it.uri })

            repo.renamePlaylist(pid, "Midnight Drive")
            assertEquals("Midnight Drive", repo.playlists.value.first { it.id == pid }.name)

            repo.removeTrackFromPlaylist(pid, track.uri)
            assertTrue(repo.tracksForPlaylist(pid).isEmpty())

            repo.deletePlaylist(pid)
            assertTrue(repo.playlists.value.isEmpty())
        } finally {
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun inMemoryPlaybackPortSupportsEnqueueNextAndRemove() {
        val t1 = MediaTrack(id = "1", uri = "file:///1.flac", title = "One", artist = "A", durationMs = 10_000L)
        val t2 = MediaTrack(id = "2", uri = "file:///2.flac", title = "Two", artist = "A", durationMs = 10_000L)
        val t3 = MediaTrack(id = "3", uri = "file:///3.flac", title = "Three", artist = "A", durationMs = 10_000L)
        val port = com.asahi.shiori.playback.InMemoryPlaybackPort()

        port.playTrack(t1, listOf(t1, t2))
        port.enqueueNext(t3)
        assertEquals(listOf("1", "3", "2"), port.state.value.queue.map { it.id })

        port.removeFromQueue(1)
        assertEquals(listOf("1", "2"), port.state.value.queue.map { it.id })
    }

    @Test
    fun bundledDesktopIconResourcesExist() {
        val loader = Thread.currentThread().contextClassLoader
        val png = loader.getResourceAsStream("icons/shiori_icon.png")?.use { it.readBytes() }
        val ico = loader.getResourceAsStream("icons/shiori_icon.ico")?.use { it.readBytes() }
        assertTrue("shiori_icon.png should be bundled", png != null && png.size > 1024)
        assertTrue("shiori_icon.ico should be bundled", ico != null && ico.size > 1024)
    }

    @Test
    fun audioScannerDetectsCaseInsensitiveFolderCover() {
        val tempDir = Files.createTempDirectory("shiori-cover-test").toFile()
        try {
            val cover = File(tempDir, "Cover.PNG").apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) }
            val wav = File(tempDir, "track.wav")
            writeSilentWav(wav, durationSec = 2)

            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "cache"))
            val found = scanner.findFolderCover(tempDir)
            assertEquals(cover.canonicalPath, found?.canonicalPath)

            val folderOnly = scanner.readTrack(wav, readEmbeddedCover = false)
            assertTrue(folderOnly?.track?.artworkUri?.endsWith("Cover.PNG") == true)
            val scanned = scanner.readTrack(wav)
            assertTrue("Expected artworkUri to point to Cover.PNG", scanned?.track?.artworkUri?.endsWith("Cover.PNG") == true)
        } finally {
            tempDir.deleteRecursively()
        }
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
