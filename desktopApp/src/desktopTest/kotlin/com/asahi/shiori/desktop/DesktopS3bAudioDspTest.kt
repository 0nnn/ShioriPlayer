package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopAudioMath
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import com.asahi.shiori.playback.ReplayGainCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.pow

class DesktopS3bAudioDspTest {

    @Test
    fun desktopAudioMathMatchesSharedReplayGainCalculatorAcrossAllModes() {
        val tagged = MediaTrack(
            id = "t1",
            uri = "file:///t1.flac",
            title = "Song 1",
            artist = "Artist",
            album = "Album A",
            replayGainTrackGainDb = -4f,
            replayGainTrackPeak = 0.9f,
            replayGainAlbumGainDb = -8f,
            replayGainAlbumPeak = 0.95f
        )
        val untagged = MediaTrack(
            id = "t2",
            uri = "file:///t2.flac",
            title = "Song 2",
            artist = "Artist"
        )

        for (mode in ReplayGainMode.entries) {
            val settings = AppSettings(
                replayGainMode = mode,
                replayGainPreampDb = 12f,
                replayGainFallbackGainDb = -6f,
                replayGainPreventClipping = true
            )
            assertEquals(
                ReplayGainCalculator.computeLinearGain(tagged, settings, preferAlbumInAuto = true),
                DesktopAudioMath.computeReplayGainLinear(tagged, settings, preferAlbumInAuto = true),
                0.0001f
            )
            assertEquals(
                ReplayGainCalculator.computeLinearGain(untagged, settings, preferAlbumInAuto = false),
                DesktopAudioMath.computeReplayGainLinear(untagged, settings, preferAlbumInAuto = false),
                0.0001f
            )
        }
    }

    @Test
    fun controllerAppliesAutoAlbumGainFullPreampVocalSettingsAndInstantPauseFeedback() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-s3b-desktop").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = DesktopAudioEngine()
        var controller: DesktopPlaybackController? = null
        try {
            val wav1 = File(tempDir, "track1.wav")
            val wav2 = File(tempDir, "track2.wav")
            writeSilentWav(wav1, durationSec = 3)
            writeSilentWav(wav2, durationSec = 3)

            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update {
                it.copy(
                    excludeUnderOneMinute = false,
                    replayGainMode = ReplayGainMode.AUTO,
                    replayGainPreampDb = 0f,
                    replayGainPreventClipping = false,
                    fadePlayEnabled = true,
                    vocalSeparationEnabled = true,
                    vocalSeparationActive = false,
                    vocalSeparationStrength = 0.75f
                )
            }
            store.updateConfig { it.copy(volume = 1.0f) }

            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope
            )

            val track1 = MediaTrack(
                id = wav1.toURI().toString(),
                uri = wav1.toURI().toString(),
                contentPath = wav1.absolutePath,
                title = "Track 1",
                artist = "Artist",
                album = "Shared Album",
                durationMs = 3_000L,
                replayGainTrackGainDb = -3f,
                replayGainAlbumGainDb = -9f
            )
            val track2 = MediaTrack(
                id = wav2.toURI().toString(),
                uri = wav2.toURI().toString(),
                contentPath = wav2.absolutePath,
                title = "Track 2",
                artist = "Artist",
                album = "Shared Album",
                durationMs = 3_000L,
                replayGainTrackGainDb = -2f,
                replayGainAlbumGainDb = -9f
            )

            // Sequential same-album queue in AUTO mode selects album gain (-9 dB)
            controller.playTrack(track1, listOf(track1, track2))
            assertEquals(10.0.pow(-9.0 / 20.0).toFloat(), engine.currentLinearGain, 0.005f)

            // Enabling shuffle switches AUTO mode to track gain (-3 dB)
            controller.toggleShuffle()
            assertEquals(10.0.pow(-3.0 / 20.0).toFloat(), engine.currentLinearGain, 0.005f)

            // +12 dB preamp on -3 dB track -> +9 dB (~2.818x), must NOT be capped at 2.0f
            store.update { it.copy(replayGainPreampDb = 12f) }
            assertEquals(10.0.pow(9.0 / 20.0).toFloat(), engine.currentLinearGain, 0.01f)

            // Vocal attenuation settings propagate live to engine
            assertFalse(engine.isVocalAttenuationEnabled)
            store.update { it.copy(vocalSeparationActive = true, vocalSeparationStrength = 0.65f) }
            assertTrue(engine.isVocalAttenuationEnabled)
            assertEquals(0.65f, engine.currentVocalStrength, 0.0001f)

            // Pause gives immediate UI state feedback even with fadePlayEnabled = true
            controller.pause()
            assertFalse("Pause button must reflect paused state immediately", controller.state.value.isPlaying)
        } finally {
            controller?.close()
            engine.close()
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
