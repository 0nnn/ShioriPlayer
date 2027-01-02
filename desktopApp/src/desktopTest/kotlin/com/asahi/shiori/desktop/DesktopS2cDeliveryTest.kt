package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAppPaths
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopCredentialBackend
import com.asahi.shiori.desktop.data.DesktopCredentialStore
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.desktop.data.Win32CredentialVault
import com.asahi.shiori.domain.port.CredentialStore
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem

class DesktopS2cDeliveryTest {

    private class FakeVerifiedBackend : DesktopCredentialBackend {
        private val map = LinkedHashMap<String, String>()
        override val isAvailable: Boolean = true
        override fun read(key: String): String? = map[key]
        override fun writeVerified(key: String, value: String): Boolean {
            if (value.isEmpty()) map.remove(key) else map[key] = value
            return read(key) == value.ifEmpty { null }
        }
    }

    @Test
    fun legacyFlatAndNestedConfigsMigrateSecretAndScrubDiskWhenVaultVerifies() = runBlocking {
        val dir = Files.createTempDirectory("shiori-s2c-migrate").toFile()
        try {
            val flatSecret = "sk-flat-secret-111"
            val flatFile = File(dir, "settings.json")
            flatFile.writeText(
                """
                {
                    "themeMode": "DARK",
                    "musicFolders": ["/music"],
                    "aiApiKey": "$flatSecret"
                }
                """.trimIndent(),
                Charsets.UTF_8
            )
            val backend1 = FakeVerifiedBackend()
            val store1 = DesktopSettingsStore(flatFile, emptyList(), DesktopCredentialStore(backend1))
            assertTrue(store1.isCredentialPersistenceAvailable)
            assertFalse(store1.isReadOnlyProtected)
            assertEquals(flatSecret, store1.settings.value.aiApiKey)
            assertEquals(flatSecret, backend1.read(CredentialStore.KEY_AI_API_KEY))

            val flatDiskText = flatFile.readText(Charsets.UTF_8)
            val backupFile = File(dir, "settings.json.legacy.bak")
            assertTrue("Expected legacy backup file to be created", backupFile.isFile)
            assertFalse(flatDiskText.contains(flatSecret))
            assertFalse(backupFile.readText(Charsets.UTF_8).contains(flatSecret))
            assertTrue(flatDiskText.contains("\"schemaVersion\": 1"))

            val reloaded1 = DesktopSettingsStore(flatFile, emptyList(), DesktopCredentialStore(backend1))
            assertEquals(flatSecret, reloaded1.settings.value.aiApiKey)

            val nestedSecret = "sk-nested-secret-222"
            val nestedFile = File(dir, "settings_nested.json")
            nestedFile.writeText(
                """
                {
                    "appLanguage": "en",
                    "appSettings": {
                        "aiApiKey": "$nestedSecret"
                    }
                }
                """.trimIndent(),
                Charsets.UTF_8
            )
            val backend2 = FakeVerifiedBackend()
            val store2 = DesktopSettingsStore(nestedFile, emptyList(), DesktopCredentialStore(backend2))
            assertTrue(store2.isCredentialPersistenceAvailable)
            assertEquals(nestedSecret, store2.settings.value.aiApiKey)
            assertEquals(nestedSecret, backend2.read(CredentialStore.KEY_AI_API_KEY))
            val nestedDiskText = nestedFile.readText(Charsets.UTF_8)
            assertFalse(nestedDiskText.contains(nestedSecret))
            assertTrue(nestedDiskText.contains("\"schemaVersion\": 1"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sessionOnlyFallbackPreservesUnmigratedLegacyKeyUntilUserEditsAndNeverWritesNewKey() = runBlocking {
        val dir = Files.createTempDirectory("shiori-s2c-session").toFile()
        try {
            val legacySecret = "sk-keep-until-edit"
            val file = File(dir, "settings.json")
            file.writeText(
                """
                {
                    "schemaVersion": 1,
                    "appSettings": {
                        "aiApiKey": "$legacySecret"
                    }
                }
                """.trimIndent(),
                Charsets.UTF_8
            )
            val store = DesktopSettingsStore(file, emptyList(), InMemorySessionCredentialStore())
            assertFalse(store.isCredentialPersistenceAvailable)
            assertEquals(legacySecret, store.settings.value.aiApiKey)
            assertTrue(file.readText(Charsets.UTF_8).contains(legacySecret))

            val newSecret = "sk-new-session-only"
            store.update { it.copy(aiApiKey = newSecret) }
            assertEquals(newSecret, store.settings.value.aiApiKey)
            val afterEditDisk = file.readText(Charsets.UTF_8)
            assertFalse(afterEditDisk.contains(newSecret))
            assertFalse(afterEditDisk.contains(legacySecret))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptJsonAndFutureSchemaVersionEnterReadOnlyProtectionWithoutClobberingDisk() = runBlocking {
        val dir = Files.createTempDirectory("shiori-s2c-readonly").toFile()
        try {
            val corruptFile = File(dir, "corrupt.json")
            val corruptRaw = "{ broken json"
            corruptFile.writeText(corruptRaw, Charsets.UTF_8)
            val corruptStore = DesktopSettingsStore(corruptFile, emptyList(), InMemorySessionCredentialStore())
            assertTrue(corruptStore.isReadOnlyProtected)
            corruptStore.update { it.copy(uiScale = 1.15f) }
            assertEquals(corruptRaw, corruptFile.readText(Charsets.UTF_8))

            val futureFile = File(dir, "future.json")
            val futureRaw = """{"schemaVersion": 99, "appLanguage": "ja", "futureField": true}"""
            futureFile.writeText(futureRaw, Charsets.UTF_8)
            val futureStore = DesktopSettingsStore(futureFile, emptyList(), InMemorySessionCredentialStore())
            assertTrue(futureStore.isReadOnlyProtected)
            assertEquals("ja", futureStore.config.value.appLanguage)
            futureStore.update { it.copy(uiScale = 1.2f) }
            assertEquals(futureRaw, futureFile.readText(Charsets.UTF_8))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun posixOwnerOnlyPermissionsAndZeroTempFilesLeftBehind() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s2c-perms").toFile()
        try {
            val cfgDir = File(tempDir, "conf").apply { mkdirs() }
            val settingsFile = File(cfgDir, "settings.json")
            settingsFile.writeText("""{"themeMode": "DARK", "aiApiKey": "sk-perm-test"}""", Charsets.UTF_8)
            val store = DesktopSettingsStore(settingsFile, emptyList(), DesktopCredentialStore(FakeVerifiedBackend()))
            store.update { it.copy(lyricFilterCredits = true) }

            assertTrue(cfgDir.listFiles()?.none { it.name.endsWith(".tmp") } == true)
            if (!DesktopAppPaths.isWindows) {
                val expectedDirPerms = setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE
                )
                val expectedFilePerms = setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
                )
                assertEquals(expectedDirPerms, Files.getPosixFilePermissions(cfgDir.toPath()))
                assertEquals(expectedFilePerms, Files.getPosixFilePermissions(settingsFile.toPath()))
                assertEquals(
                    expectedFilePerms,
                    Files.getPosixFilePermissions(File(cfgDir, "settings.json.legacy.bak").toPath())
                )
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun windowsCredentialManagerRoundTripWhenRunningOnWindows() {
        if (!DesktopAppPaths.isWindows) return
        val vault = Win32CredentialVault()
        assertTrue("Win32CredentialVault should be available on Windows", vault.isAvailable)
        val testKey = "s2c_win32_test_${UUID.randomUUID()}"
        val secret = "sk-win32-cred-roundtrip-\u681e"
        try {
            assertTrue(vault.writeVerified(testKey, ""))
            assertTrue(vault.writeVerified(testKey, secret))
            assertEquals(secret, vault.read(testKey))
            assertTrue(vault.writeVerified(testKey, ""))
            assertNull(vault.read(testKey))
        } finally {
            vault.writeVerified(testKey, "")
        }
    }

    @Test
    fun playbackControllerPreservesLocalLyricsWhenOnlineServicesFail() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s2c-lyrics").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val aiHitLatch = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.use {
                val body = """{"error":{"message":"invalid key sk-test-fail"}}""".toByteArray(Charsets.UTF_8)
                it.sendResponseHeaders(401, body.size.toLong())
                it.responseBody.write(body)
                aiHitLatch.countDown()
            }
        }
        server.createContext("/index.min.json") { exchange ->
            exchange.use {
                val body = """{"error":"upstream failure"}""".toByteArray(Charsets.UTF_8)
                it.sendResponseHeaders(500, body.size.toLong())
                it.responseBody.write(body)
            }
        }
        server.start()

        val engine = DesktopAudioEngine()
        var controller: DesktopPlaybackController? = null
        try {
            val port = server.address.port
            val wavFile = File(tempDir, "sample.wav")
            writeSilentWav(wavFile, durationSec = 2)
            File(tempDir, "sample.lrc").writeText("[00:00.50]夜に駆ける\n", Charsets.UTF_8)

            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update {
                it.copy(
                    onlineRubyDictEnabled = true,
                    rubyDictRepoUrl = "http://127.0.0.1:$port",
                    aiAutoTranslateEnabled = true,
                    aiApiBaseUrl = "http://127.0.0.1:$port/v1",
                    aiApiKey = "sk-test-fail"
                )
            }

            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            val rubyRepo = RubyDictRepository(File(tempDir, "ruby_cache"))
            val aiCache = AiTranslationCache(File(tempDir, "ai_cache"))
            val aiService = AiTranslationService()
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                rubyDictRepository = rubyRepo,
                aiTranslationService = aiService,
                aiTranslationCache = aiCache
            )

            assertEquals(1, repo.refreshLibrary())
            val track = withTimeout(5_000L) {
                repo.tracks.first { it.isNotEmpty() }.first()
            }
            controller.playTrack(track, listOf(track))

            val deadline = System.currentTimeMillis() + 5_000L
            while (controller.state.value.lyrics.isEmpty && System.currentTimeMillis() < deadline) {
                delay(50L)
            }
            assertTrue("Expected AI endpoint to be invoked", aiHitLatch.await(5, TimeUnit.SECONDS))
            delay(150L)
            assertTrue(
                "Local lyrics must remain intact after online failures",
                controller.state.value.lyrics.lines.any { it.plainText.contains("夜に駆ける") }
            )
        } finally {
            controller?.close()
            engine.close()
            server.stop(0)
            scope.coroutineContext[Job]?.cancel()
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
