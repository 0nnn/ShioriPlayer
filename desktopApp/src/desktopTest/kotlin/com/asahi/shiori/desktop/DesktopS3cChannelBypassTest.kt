package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.ActiveStreamChannelInfo
import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopDecoderBackend
import com.asahi.shiori.desktop.audio.DesktopPcmSink
import com.asahi.shiori.desktop.audio.DesktopPcmSinkFactory
import com.asahi.shiori.desktop.audio.FfmpegStderrChannelParser
import com.asahi.shiori.desktop.audio.VocalBypassReason
import com.asahi.shiori.desktop.audio.buildFfmpegDecodeCommand
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * S3c-1 (H002) regression tests verifying that [DesktopAudioEngine] preserves the selected
 * source audio stream's original channel count and strictly bypasses vocal attenuation for
 * mono, surround (e.g. 5.1), or unknown source channels across both FFmpeg and JavaSound paths.
 */
class DesktopS3cChannelBypassTest {

    @Test
    fun buildFfmpegDecodeCommandMapsFirstAudioStreamAndExposesInfoHeaders() {
        val file = File("sample.flac")
        val cmd = buildFfmpegDecodeCommand(
            executable = "ffmpeg",
            file = file,
            startMs = 12_345L,
            outputChannels = 2,
            sampleRate = 48_000
        )
        assertEquals("ffmpeg", cmd[0])
        assertTrue(cmd.contains("-nostdin"))
        assertTrue(cmd.contains("-hide_banner"))
        assertTrue(cmd.contains("-nostats"))
        assertTrue(cmd.contains("-v") && cmd[cmd.indexOf("-v") + 1] == "info")
        assertTrue(cmd.contains("-ss") && cmd[cmd.indexOf("-ss") + 1] == "12.345")
        assertTrue(cmd.contains("-map") && cmd[cmd.indexOf("-map") + 1] == "0:a:0")
        assertTrue(cmd.contains("-ac") && cmd[cmd.indexOf("-ac") + 1] == "2")
        assertTrue(cmd.contains("-ar") && cmd[cmd.indexOf("-ar") + 1] == "48000")
        assertEquals("pipe:1", cmd.last())
    }

    @Test
    fun ffmpegStderrParserResolvesSelectedSourceChannelsAndIgnoresOutputStereo() {
        // 1. Mono source upmixed to stereo output (-ac 2): MUST resolve 1, NEVER Output #0's stereo.
        val monoParser = FfmpegStderrChannelParser()
        listOf(
            "Input #0, wav, from 'mono.wav':",
            "  Duration: 00:00:02.00, bitrate: 768 kb/s",
            "  Stream #0:0: Audio: pcm_s16le ([1][0][0][0] / 0x0001), 48000 Hz, mono, s16, 768 kb/s",
            "Stream mapping:",
            "  Stream #0:0 -> #0:0 (pcm_s16le (native) -> pcm_s16le (native))",
            "Output #0, s16le, to 'pipe:1':",
            "  Stream #0:0: Audio: pcm_s16le, 48000 Hz, stereo, s16, 1536 kb/s"
        ).forEach { monoParser.onLine(it) }
        val monoResult = monoParser.snapshot()
        assertEquals("0:0", monoResult.selectedStreamId)
        assertEquals(1, monoResult.sourceChannels)
        assertTrue(monoResult.headerComplete)

        // 2. Cover art video #0:0 + 5.1 audio #0:1 + stereo audio #0:2, mapped #0:1 -> #0:0: MUST resolve 6.
        val multiParser = FfmpegStderrChannelParser()
        listOf(
            "Input #0, matroska,webm, from 'concert.mka':",
            "  Stream #0:0: Video: mjpeg (Baseline), yuvj420p, 500x500",
            "  Stream #0:1[0x2](jpn): Audio: flac, 48000 Hz, 5.1(side), s32 (24 bit) (default)",
            "  Stream #0:2(eng): Audio: flac, 48000 Hz, stereo, s16",
            "Stream mapping:",
            "  Stream #0:1 -> #0:0 (flac (native) -> pcm_s16le (native))",
            "Output #0, s16le, to 'pipe:1':",
            "  Stream #0:0: Audio: pcm_s16le, 48000 Hz, stereo, s16, 1536 kb/s"
        ).forEach { multiParser.onLine(it) }
        val multiResult = multiParser.snapshot()
        assertEquals("0:1", multiResult.selectedStreamId)
        assertEquals(6, multiResult.sourceChannels)

        // 3. Ambiguous multi-audio without Stream mapping: MUST fail safe to null (unknown).
        val ambiguousParser = FfmpegStderrChannelParser()
        listOf(
            "Input #0, matroska,webm, from 'ambiguous.mka':",
            "  Stream #0:0: Audio: flac, 48000 Hz, stereo, s16",
            "  Stream #0:1: Audio: flac, 48000 Hz, 5.1, s16",
            "Output #0, s16le, to 'pipe:1':",
            "  Stream #0:0: Audio: pcm_s16le, 48000 Hz, stereo, s16, 1536 kb/s"
        ).forEach { ambiguousParser.onLine(it) }
        assertNull(ambiguousParser.snapshot().sourceChannels)

        // 4. Layout parsing matrix
        assertEquals(1, FfmpegStderrChannelParser.parseChannelCount("mono"))
        assertEquals(1, FfmpegStderrChannelParser.parseChannelCount("1 channels"))
        assertEquals(2, FfmpegStderrChannelParser.parseChannelCount("stereo"))
        assertEquals(2, FfmpegStderrChannelParser.parseChannelCount("2 channels (FL+FR)"))
        assertEquals(2, FfmpegStderrChannelParser.parseChannelCount("stereo (default)"))
        assertEquals(3, FfmpegStderrChannelParser.parseChannelCount("2.1"))
        assertEquals(4, FfmpegStderrChannelParser.parseChannelCount("quad(side)"))
        assertEquals(6, FfmpegStderrChannelParser.parseChannelCount("5.1(side)"))
        assertEquals(6, FfmpegStderrChannelParser.parseChannelCount("6 channels"))
        assertEquals(8, FfmpegStderrChannelParser.parseChannelCount("7.1(wide)"))
        assertEquals(6, FfmpegStderrChannelParser.parseChannelCount("FL+FR+FC+LFE+BL+BR"))
        assertNull(FfmpegStderrChannelParser.parseChannelCount("0 channels"))
        assertNull(FfmpegStderrChannelParser.parseChannelCount("fltp"))
        assertNull(FfmpegStderrChannelParser.parseChannelCount("unknown_layout"))
    }

    @Test
    fun javaSoundRealDecodePathBypassesMonoAndSixChannelAndProcessesStereo() {
        val tempDir = Files.createTempDirectory("shiori-s3c-javasound").toFile()
        try {
            val monoWav = File(tempDir, "mono_1ch.wav").also { writeSynthesizedWav(it, channels = 1) }
            val stereoWav = File(tempDir, "stereo_2ch.wav").also { writeSynthesizedWav(it, channels = 2) }
            val surroundWav = File(tempDir, "surround_6ch.wav").also { writeSynthesizedWav(it, channels = 6) }

            // 1-channel mono: vocal OFF vs ON must be bit-for-bit identical.
            val monoOff = runEngineCapture(monoWav, vocalActive = false, ffmpegResolver = { null })
            val monoOn = runEngineCapture(monoWav, vocalActive = true, ffmpegResolver = { null })
            assertEquals(DesktopDecoderBackend.JAVA_SOUND, monoOn.streamInfo?.decoderBackend)
            assertEquals(1, monoOn.streamInfo?.sourceChannels)
            assertEquals(1, monoOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, monoOn.bypassReason)
            assertTrue("Mono output must be non-silent", computeOverallRmsPcm16(monoOff.pcmBytes) > 0.05)
            assertArrayEquals("Mono JavaSound output must bypass vocal attenuation bit-for-bit", monoOff.pcmBytes, monoOn.pcmBytes)

            // 6-channel 5.1 surround: vocal OFF vs ON must be bit-for-bit identical.
            val sixOff = runEngineCapture(surroundWav, vocalActive = false, ffmpegResolver = { null })
            val sixOn = runEngineCapture(surroundWav, vocalActive = true, ffmpegResolver = { null })
            assertEquals(DesktopDecoderBackend.JAVA_SOUND, sixOn.streamInfo?.decoderBackend)
            assertEquals(6, sixOn.streamInfo?.sourceChannels)
            assertEquals(6, sixOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, sixOn.bypassReason)
            assertTrue("6-ch output must be non-silent", computeOverallRmsPcm16(sixOff.pcmBytes) > 0.05)
            assertArrayEquals("6-ch JavaSound output must bypass vocal attenuation bit-for-bit", sixOff.pcmBytes, sixOn.pcmBytes)

            // 2-channel stereo with center vocal: vocal ON must significantly attenuate mid energy.
            val stereoOff = runEngineCapture(stereoWav, vocalActive = false, ffmpegResolver = { null })
            val stereoOn = runEngineCapture(stereoWav, vocalActive = true, ffmpegResolver = { null })
            assertEquals(DesktopDecoderBackend.JAVA_SOUND, stereoOn.streamInfo?.decoderBackend)
            assertEquals(2, stereoOn.streamInfo?.sourceChannels)
            assertEquals(2, stereoOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NONE, stereoOn.bypassReason)
            assertFalse("Stereo JavaSound output must change when vocal attenuation is enabled", stereoOff.pcmBytes.contentEquals(stereoOn.pcmBytes))
            assertStereoCenterAttenuated(stereoOff.pcmBytes, stereoOn.pcmBytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ffmpegSubprocessPathPreservesSourceChannelsAcross1Ch2Ch6ChMultiStreamAndUnknown() {
        val tempDir = Files.createTempDirectory("shiori-s3c-ffmpeg-shim").toFile()
        try {
            val monoWav = File(tempDir, "mono_1ch.wav").also { writeSynthesizedWav(it, channels = 1) }
            val stereoWav = File(tempDir, "stereo_2ch.wav").also { writeSynthesizedWav(it, channels = 2) }
            val surroundWav = File(tempDir, "surround_6ch.wav").also { writeSynthesizedWav(it, channels = 6) }

            val javaBin = resolveCurrentJavaExecutable()
            val shimCp = resolveShimClasspath()

            fun shimBuilder(mode: String): (String, File, Long, Int, Int) -> List<String> =
                { _, file, _, _, _ ->
                    listOf(
                        javaBin,
                        "-cp",
                        shimCp,
                        FfmpegDecodeShim::class.java.name,
                        "--mode",
                        mode,
                        file.absolutePath
                    )
                }

            // 1. 1-ch mono upmixed by FFmpeg (-ac 2) to 2-ch stereo PCM: MUST bypass vocal cut bit-for-bit.
            val monoOff = runEngineCapture(monoWav, vocalActive = false, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("normal"))
            val monoOn = runEngineCapture(monoWav, vocalActive = true, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("normal"))
            assertEquals(DesktopDecoderBackend.FFMPEG, monoOn.streamInfo?.decoderBackend)
            assertEquals(1, monoOn.streamInfo?.sourceChannels)
            assertEquals(2, monoOn.streamInfo?.outputChannels)
            assertEquals("0:0", monoOn.streamInfo?.selectedStreamId)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, monoOn.bypassReason)
            assertTrue("Upmixed mono PCM must be non-silent", computeOverallRmsPcm16(monoOff.pcmBytes) > 0.05)
            assertArrayEquals("Mono FFmpeg (-ac 2) output must bypass vocal attenuation bit-for-bit", monoOff.pcmBytes, monoOn.pcmBytes)

            // 2. 6-ch 5.1 downmixed by FFmpeg (-ac 2) to 2-ch stereo PCM: MUST bypass vocal cut bit-for-bit.
            val sixOff = runEngineCapture(surroundWav, vocalActive = false, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("normal"))
            val sixOn = runEngineCapture(surroundWav, vocalActive = true, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("normal"))
            assertEquals(DesktopDecoderBackend.FFMPEG, sixOn.streamInfo?.decoderBackend)
            assertEquals(6, sixOn.streamInfo?.sourceChannels)
            assertEquals(2, sixOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, sixOn.bypassReason)
            assertTrue("Downmixed 5.1 PCM must be non-silent", computeOverallRmsPcm16(sixOff.pcmBytes) > 0.05)
            assertArrayEquals("5.1 FFmpeg (-ac 2) output must bypass vocal attenuation bit-for-bit", sixOff.pcmBytes, sixOn.pcmBytes)

            // 3. 2-ch stereo with center vocal: MUST attenuate center signal when vocal cut is ON.
            val stereoOff = runEngineCapture(stereoWav, vocalActive = false, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("normal"))
            val stereoOn = runEngineCapture(stereoWav, vocalActive = true, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("normal"))
            assertEquals(DesktopDecoderBackend.FFMPEG, stereoOn.streamInfo?.decoderBackend)
            assertEquals(2, stereoOn.streamInfo?.sourceChannels)
            assertEquals(2, stereoOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NONE, stereoOn.bypassReason)
            assertFalse("Stereo FFmpeg output must change when vocal attenuation is enabled", stereoOff.pcmBytes.contentEquals(stereoOn.pcmBytes))
            assertStereoCenterAttenuated(stereoOff.pcmBytes, stereoOn.pcmBytes)

            // 4. Multi-stream container: cover #0:0 + 5.1 #0:1 (selected) + stereo #0:2 -> MUST bypass.
            val multi51Off = runEngineCapture(surroundWav, vocalActive = false, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("multi-stream-51-first"))
            val multi51On = runEngineCapture(surroundWav, vocalActive = true, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("multi-stream-51-first"))
            assertEquals("0:1", multi51On.streamInfo?.selectedStreamId)
            assertEquals(6, multi51On.streamInfo?.sourceChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, multi51On.bypassReason)
            assertArrayEquals("Selected 5.1 stream in multi-stream file must bypass bit-for-bit", multi51Off.pcmBytes, multi51On.pcmBytes)

            // 5. Unknown source channels (e.g. "0 channels"): MUST fail safe and bypass bit-for-bit.
            val unknownOff = runEngineCapture(stereoWav, vocalActive = false, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("unknown-layout"))
            val unknownOn = runEngineCapture(stereoWav, vocalActive = true, ffmpegResolver = { javaBin }, commandBuilder = shimBuilder("unknown-layout"))
            assertNull(unknownOn.streamInfo?.sourceChannels)
            assertEquals(2, unknownOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.SOURCE_CHANNEL_UNKNOWN, unknownOn.bypassReason)
            assertArrayEquals("Unknown source channel count must bypass vocal attenuation bit-for-bit", unknownOff.pcmBytes, unknownOn.pcmBytes)

            // 6. Early FFmpeg decode error must surface stderr summary cleanly instead of hanging.
            val errRef = AtomicReference<String?>(null)
            val errLatch = CountDownLatch(1)
            val errEngine = DesktopAudioEngine(
                ffmpegResolver = { javaBin },
                ffmpegCommandBuilder = shimBuilder("early-error"),
                sinkFactory = CapturingPcmSinkFactory(),
                prewarmFfmpegProbe = false
            )
            try {
                errEngine.playFile(
                    file = stereoWav,
                    onPositionMs = {},
                    onCompleted = { errLatch.countDown() },
                    onError = { msg ->
                        errRef.set(msg)
                        errLatch.countDown()
                    }
                )
                assertTrue("Early error must complete promptly", errLatch.await(10, TimeUnit.SECONDS))
                val msg = errRef.get()
                assertNotNull("Early FFmpeg failure must report error", msg)
                assertTrue("Error should surface FFmpeg diagnostic: $msg", msg!!.contains("matches no streams"))
            } finally {
                errEngine.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun realSystemFfmpegDecodePathBypassesMonoAnd51AndProcessesStereoWhenAvailable() {
        val ffmpeg = DesktopAudioEngine.resolveFfmpegExecutable()
        Assume.assumeNotNull("System ffmpeg not available on this environment", ffmpeg)

        val tempDir = Files.createTempDirectory("shiori-s3c-real-ffmpeg").toFile()
        try {
            val monoWav = File(tempDir, "mono_1ch.wav").also { writeSynthesizedWav(it, channels = 1) }
            val stereoWav = File(tempDir, "stereo_2ch.wav").also { writeSynthesizedWav(it, channels = 2) }
            val surroundWav = File(tempDir, "surround_6ch.wav").also { writeSynthesizedWav(it, channels = 6) }

            // 1-ch mono via real ffmpeg (-ac 2): MUST bypass bit-for-bit.
            val monoOff = runEngineCapture(monoWav, vocalActive = false, ffmpegResolver = { ffmpeg })
            val monoOn = runEngineCapture(monoWav, vocalActive = true, ffmpegResolver = { ffmpeg })
            assertEquals(DesktopDecoderBackend.FFMPEG, monoOn.streamInfo?.decoderBackend)
            assertEquals(1, monoOn.streamInfo?.sourceChannels)
            assertEquals(2, monoOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, monoOn.bypassReason)
            assertTrue(computeOverallRmsPcm16(monoOff.pcmBytes) > 0.05)
            assertArrayEquals("Real FFmpeg 1-ch output must bypass vocal cut bit-for-bit", monoOff.pcmBytes, monoOn.pcmBytes)

            // 6-ch 5.1 via real ffmpeg (-ac 2): MUST bypass bit-for-bit.
            val sixOff = runEngineCapture(surroundWav, vocalActive = false, ffmpegResolver = { ffmpeg })
            val sixOn = runEngineCapture(surroundWav, vocalActive = true, ffmpegResolver = { ffmpeg })
            assertEquals(DesktopDecoderBackend.FFMPEG, sixOn.streamInfo?.decoderBackend)
            assertEquals(6, sixOn.streamInfo?.sourceChannels)
            assertEquals(2, sixOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, sixOn.bypassReason)
            assertTrue(computeOverallRmsPcm16(sixOff.pcmBytes) > 0.05)
            assertArrayEquals("Real FFmpeg 6-ch output must bypass vocal cut bit-for-bit", sixOff.pcmBytes, sixOn.pcmBytes)

            // 2-ch stereo with center vocal via real ffmpeg: MUST attenuate center vocal.
            val stereoOff = runEngineCapture(stereoWav, vocalActive = false, ffmpegResolver = { ffmpeg })
            val stereoOn = runEngineCapture(stereoWav, vocalActive = true, ffmpegResolver = { ffmpeg })
            assertEquals(DesktopDecoderBackend.FFMPEG, stereoOn.streamInfo?.decoderBackend)
            assertEquals(2, stereoOn.streamInfo?.sourceChannels)
            assertEquals(2, stereoOn.streamInfo?.outputChannels)
            assertEquals(VocalBypassReason.NONE, stereoOn.bypassReason)
            assertFalse("Real FFmpeg 2-ch stereo output must change with vocal cut ON", stereoOff.pcmBytes.contentEquals(stereoOn.pcmBytes))
            assertStereoCenterAttenuated(stereoOff.pcmBytes, stereoOn.pcmBytes)

            // Real multi-audio Matroska container: track 0 = 6-ch 5.1, track 1 = 2-ch stereo.
            // With -map 0:a:0, engine selects track 0 (6-ch) and MUST bypass vocal cut bit-for-bit.
            val multiMka = File(tempDir, "multi_51_first.mka")
            val muxProc = ProcessBuilder(
                ffmpeg!!,
                "-nostdin",
                "-y",
                "-v",
                "error",
                "-i",
                surroundWav.absolutePath,
                "-i",
                stereoWav.absolutePath,
                "-map",
                "0:a:0",
                "-map",
                "1:a:0",
                "-c:a",
                "pcm_s16le",
                multiMka.absolutePath
            ).redirectErrorStream(true).start()
            val muxOutput = muxProc.inputStream.bufferedReader(Charsets.UTF_8).readText()
            val muxExit = muxProc.waitFor()
            assertEquals("FFmpeg muxing multi-stream MKA failed: $muxOutput", 0, muxExit)

            val multiOff = runEngineCapture(multiMka, vocalActive = false, ffmpegResolver = { ffmpeg })
            val multiOn = runEngineCapture(multiMka, vocalActive = true, ffmpegResolver = { ffmpeg })
            assertEquals("0:0", multiOn.streamInfo?.selectedStreamId)
            assertEquals(6, multiOn.streamInfo?.sourceChannels)
            assertEquals(VocalBypassReason.NON_STEREO_SOURCE, multiOn.bypassReason)
            assertArrayEquals("Real FFmpeg multi-stream (5.1 first) must bypass vocal cut bit-for-bit", multiOff.pcmBytes, multiOn.pcmBytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private data class CaptureResult(
        val pcmBytes: ByteArray,
        val outputFormat: AudioFormat,
        val streamInfo: ActiveStreamChannelInfo?,
        val bypassReason: VocalBypassReason
    )

    private fun runEngineCapture(
        file: File,
        vocalActive: Boolean,
        ffmpegResolver: () -> String?,
        commandBuilder: (String, File, Long, Int, Int) -> List<String> = ::buildFfmpegDecodeCommand
    ): CaptureResult {
        val sinkFactory = CapturingPcmSinkFactory()
        val engine = DesktopAudioEngine(
            ffmpegResolver = ffmpegResolver,
            ffmpegCommandBuilder = commandBuilder,
            sinkFactory = sinkFactory,
            prewarmFfmpegProbe = false
        )
        try {
            // Fix linear gain = 1.0 and fadeIn = false so vocal attenuation is the sole variable.
            engine.setLinearGain(1.0f)
            engine.configureVocalAttenuation(
                featureEnabled = true,
                active = vocalActive,
                strength = 0.85f
            )
            val done = CountDownLatch(1)
            val errRef = AtomicReference<String?>(null)
            engine.playFile(
                file = file,
                startMs = 0L,
                fadeIn = false,
                onPositionMs = {},
                onCompleted = { done.countDown() },
                onError = { err ->
                    errRef.set(err)
                    done.countDown()
                }
            )
            assertTrue("Engine playback timed out for ${file.name}", done.await(15, TimeUnit.SECONDS))
            assertNull("Unexpected playback error for ${file.name}: ${errRef.get()}", errRef.get())

            val captured = sinkFactory.lastSink
            assertNotNull("Expected PCM sink to open for ${file.name}", captured)
            val bytes = captured!!.capturedBytes()
            assertTrue("Expected non-empty decoded PCM for ${file.name}", bytes.isNotEmpty())
            return CaptureResult(
                pcmBytes = bytes,
                outputFormat = captured.format,
                streamInfo = engine.currentStreamChannelInfo,
                bypassReason = engine.currentVocalBypassReason
            )
        } finally {
            engine.close()
        }
    }

    private fun assertStereoCenterAttenuated(offBytes: ByteArray, onBytes: ByteArray) {
        assertEquals("Vocal OFF and ON must produce identical output length", offBytes.size, onBytes.size)
        val offMidRms = computeStereoMidRmsPcm16(offBytes)
        val onMidRms = computeStereoMidRmsPcm16(onBytes)
        val offSideRms = computeStereoSideRmsPcm16(offBytes)
        val onSideRms = computeStereoSideRmsPcm16(onBytes)
        assertTrue("Stereo test sample must have strong center energy (offMidRms=$offMidRms)", offMidRms > 0.15)
        assertTrue(
            "Vocal attenuation must strongly reduce center energy (offMidRms=$offMidRms, onMidRms=$onMidRms)",
            onMidRms < offMidRms * 0.55
        )
        assertTrue(
            "Stereo side energy must remain preserved/boosted (offSideRms=$offSideRms, onSideRms=$onSideRms)",
            onSideRms >= offSideRms * 0.95
        )
    }

    private fun computeOverallRmsPcm16(bytes: ByteArray): Double {
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < bytes.size) {
            val s = (((bytes[i + 1].toInt()) shl 8) or (bytes[i].toInt() and 0xFF)) / 32768.0
            sumSq += s * s
            count++
            i += 2
        }
        return if (count > 0) sqrt(sumSq / count) else 0.0
    }

    private fun computeStereoMidRmsPcm16(bytes: ByteArray): Double {
        // Measure steady-state second half of stream (well after any filter transient).
        val start = ((bytes.size / 2) / 4) * 4
        var sumSq = 0.0
        var frames = 0
        var i = start
        while (i + 3 < bytes.size) {
            val l = (((bytes[i + 1].toInt()) shl 8) or (bytes[i].toInt() and 0xFF)) / 32768.0
            val r = (((bytes[i + 3].toInt()) shl 8) or (bytes[i + 2].toInt() and 0xFF)) / 32768.0
            val mid = (l + r) * 0.5
            sumSq += mid * mid
            frames++
            i += 4
        }
        return if (frames > 0) sqrt(sumSq / frames) else 0.0
    }

    private fun computeStereoSideRmsPcm16(bytes: ByteArray): Double {
        val start = ((bytes.size / 2) / 4) * 4
        var sumSq = 0.0
        var frames = 0
        var i = start
        while (i + 3 < bytes.size) {
            val l = (((bytes[i + 1].toInt()) shl 8) or (bytes[i].toInt() and 0xFF)) / 32768.0
            val r = (((bytes[i + 3].toInt()) shl 8) or (bytes[i + 2].toInt() and 0xFF)) / 32768.0
            val side = (l - r) * 0.5
            sumSq += side * side
            frames++
            i += 4
        }
        return if (frames > 0) sqrt(sumSq / frames) else 0.0
    }

    private fun writeSynthesizedWav(file: File, channels: Int, sampleRate: Int = 48_000, durationMs: Int = 400) {
        val totalFrames = (sampleRate * durationMs) / 1000
        val frameSize = channels * 2
        val bytes = ByteArray(totalFrames * frameSize)
        var offset = 0
        for (frame in 0 until totalFrames) {
            val t = frame.toDouble() / sampleRate.toDouble()
            val vocal1k = sin(2.0 * PI * 1000.0 * t)
            val bass100 = sin(2.0 * PI * 100.0 * t)
            val side600 = sin(2.0 * PI * 600.0 * t)
            val rear440 = sin(2.0 * PI * 440.0 * t)
            when (channels) {
                1 -> {
                    val m = (14_000.0 * vocal1k + 4_000.0 * bass100).roundToInt().coerceIn(-32768, 32767)
                    writeShortLe(bytes, offset, m)
                    offset += 2
                }

                2 -> {
                    val left = (14_000.0 * vocal1k + 3_000.0 * bass100 + 5_000.0 * side600)
                        .roundToInt().coerceIn(-32768, 32767)
                    val right = (14_000.0 * vocal1k + 3_000.0 * bass100 - 5_000.0 * side600)
                        .roundToInt().coerceIn(-32768, 32767)
                    writeShortLe(bytes, offset, left)
                    writeShortLe(bytes, offset + 2, right)
                    offset += 4
                }

                6 -> {
                    val fl = (6_000.0 * side600 + 2_000.0 * bass100).roundToInt().coerceIn(-32768, 32767)
                    val fr = (-6_000.0 * side600 + 2_000.0 * bass100).roundToInt().coerceIn(-32768, 32767)
                    val fc = (14_000.0 * vocal1k).roundToInt().coerceIn(-32768, 32767)
                    val lfe = (5_000.0 * bass100).roundToInt().coerceIn(-32768, 32767)
                    val bl = (4_000.0 * rear440).roundToInt().coerceIn(-32768, 32767)
                    val br = (-4_000.0 * rear440).roundToInt().coerceIn(-32768, 32767)
                    writeShortLe(bytes, offset, fl)
                    writeShortLe(bytes, offset + 2, fr)
                    writeShortLe(bytes, offset + 4, fc)
                    writeShortLe(bytes, offset + 6, lfe)
                    writeShortLe(bytes, offset + 8, bl)
                    writeShortLe(bytes, offset + 10, br)
                    offset += 12
                }

                else -> error("Unsupported synthetic test channel count: $channels")
            }
        }
        val format = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            sampleRate.toFloat(),
            16,
            channels,
            frameSize,
            sampleRate.toFloat(),
            false
        )
        AudioInputStream(ByteArrayInputStream(bytes), format, totalFrames.toLong()).use { ais ->
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file)
        }
    }

    private fun writeShortLe(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun resolveCurrentJavaExecutable(): String {
        val javaHome = System.getProperty("java.home")
        val isWindows = System.getProperty("os.name").lowercase(Locale.ROOT).contains("win")
        val binary = if (isWindows) "java.exe" else "java"
        val candidate = File(File(javaHome, "bin"), binary)
        return if (candidate.exists()) candidate.absolutePath else binary
    }

    private fun resolveShimClasspath(): String = listOfNotNull(
        FfmpegDecodeShim::class.java.protectionDomain?.codeSource?.location?.toURI()?.let(::File)?.absolutePath,
        Unit::class.java.protectionDomain?.codeSource?.location?.toURI()?.let(::File)?.absolutePath
    ).distinct().joinToString(File.pathSeparator)

    private class CapturingPcmSink(val format: AudioFormat) : DesktopPcmSink {
        private val out = ByteArrayOutputStream()

        override fun start() = Unit

        override fun write(buffer: ByteArray, offset: Int, length: Int): Int {
            synchronized(out) {
                out.write(buffer, offset, length)
            }
            return length
        }

        override fun stop() = Unit
        override fun drain() = Unit
        override fun flush() = Unit
        override fun close() = Unit

        fun capturedBytes(): ByteArray = synchronized(out) { out.toByteArray() }
    }

    private class CapturingPcmSinkFactory : DesktopPcmSinkFactory {
        @Volatile
        var lastSink: CapturingPcmSink? = null

        override fun open(format: AudioFormat): DesktopPcmSink {
            val sink = CapturingPcmSink(format)
            lastSink = sink
            return sink
        }
    }
}

/**
 * Minimal cross-platform child process emulating FFmpeg `-v info -f s16le -ac 2 -ar 48000 pipe:1`
 * stderr headers and `-ac 2` stereo downmix/upmix from real WAV files so `DesktopAudioEngine`'s
 * `streamViaFfmpeg` ProcessBuilder + stderr parser + DSP bypass pipeline is tested on all 3 OSes
 * even when system `ffmpeg` is absent.
 */
object FfmpegDecodeShim {
    @JvmStatic
    fun main(args: Array<String>) {
        var mode = "normal"
        var inputPath: String? = null
        var i = 0
        while (i < args.size) {
            when (args[i]) {
                "--mode" -> {
                    mode = args.getOrNull(i + 1) ?: "normal"
                    i += 2
                }
                else -> {
                    inputPath = args[i]
                    i++
                }
            }
        }

        if (mode == "early-error") {
            System.err.println("Input #0, mov,mp4,m4a, from 'broken.mp4':")
            System.err.println("  Stream #0:0: Video: h264, yuv420p, 1920x1080")
            System.err.println("Stream map '0:a:0' matches no streams.")
            System.err.flush()
            System.exit(1)
        }

        val file = File(requireNotNull(inputPath) { "Missing WAV input path" })
        AudioSystem.getAudioInputStream(file).use { ais ->
            val fmt = ais.format
            val channels = fmt.channels
            val sampleRate = fmt.sampleRate.toInt()
            val layout = when (channels) {
                1 -> "mono"
                2 -> "stereo"
                6 -> "5.1"
                else -> "$channels channels"
            }

            when (mode) {
                "multi-stream-51-first" -> {
                    System.err.println("Input #0, matroska,webm, from '${file.name}':")
                    System.err.println("  Stream #0:0: Video: mjpeg (Baseline), yuvj420p, 500x500")
                    System.err.println("  Stream #0:1(jpn): Audio: flac, $sampleRate Hz, 5.1(side), s16 (default)")
                    System.err.println("  Stream #0:2(eng): Audio: flac, $sampleRate Hz, stereo, s16")
                    System.err.println("Stream mapping:")
                    System.err.println("  Stream #0:1 -> #0:0 (flac (native) -> pcm_s16le (native))")
                    System.err.println("Output #0, s16le, to 'pipe:1':")
                    System.err.println("  Stream #0:0: Audio: pcm_s16le, $sampleRate Hz, stereo, s16, 1536 kb/s")
                }

                "unknown-layout" -> {
                    System.err.println("Input #0, custom, from '${file.name}':")
                    System.err.println("  Stream #0:0: Audio: pcm_s16le, $sampleRate Hz, 0 channels, s16")
                    System.err.println("Stream mapping:")
                    System.err.println("  Stream #0:0 -> #0:0 (pcm_s16le (native) -> pcm_s16le (native))")
                    System.err.println("Output #0, s16le, to 'pipe:1':")
                    System.err.println("  Stream #0:0: Audio: pcm_s16le, $sampleRate Hz, stereo, s16, 1536 kb/s")
                }

                else -> {
                    System.err.println("Input #0, wav, from '${file.name}':")
                    System.err.println("  Duration: 00:00:00.40, bitrate: ${sampleRate * channels * 16 / 1000} kb/s")
                    System.err.println("  Stream #0:0: Audio: pcm_s16le ([1][0][0][0] / 0x0001), $sampleRate Hz, $layout, s16")
                    System.err.println("Stream mapping:")
                    System.err.println("  Stream #0:0 -> #0:0 (pcm_s16le (native) -> pcm_s16le (native))")
                    System.err.println("Output #0, s16le, to 'pipe:1':")
                    System.err.println("  Stream #0:0: Audio: pcm_s16le, $sampleRate Hz, stereo, s16, 1536 kb/s")
                }
            }
            System.err.flush()

            // Downmix / upmix input PCM16LE frames to 2-channel stereo s16le on stdout (same as FFmpeg -ac 2).
            val rawBytes = ais.readAllBytes()
            val frameBytes = channels * 2
            val frameCount = rawBytes.size / frameBytes
            val outBytes = ByteArray(frameCount * 4)
            var inPos = 0
            var outPos = 0
            for (f in 0 until frameCount) {
                val (l, r) = when (channels) {
                    1 -> {
                        val m = readShortLe(rawBytes, inPos)
                        m to m
                    }
                    2 -> {
                        val s0 = readShortLe(rawBytes, inPos)
                        val s1 = readShortLe(rawBytes, inPos + 2)
                        s0 to s1
                    }
                    6 -> {
                        val fl = readShortLe(rawBytes, inPos)
                        val fr = readShortLe(rawBytes, inPos + 2)
                        val fc = readShortLe(rawBytes, inPos + 4)
                        val bl = readShortLe(rawBytes, inPos + 8)
                        val br = readShortLe(rawBytes, inPos + 10)
                        val mixL = ((fl + 0.7071 * fc + 0.7071 * bl) * 0.5).toInt().coerceIn(-32768, 32767)
                        val mixR = ((fr + 0.7071 * fc + 0.7071 * br) * 0.5).toInt().coerceIn(-32768, 32767)
                        mixL to mixR
                    }
                    else -> {
                        val s0 = readShortLe(rawBytes, inPos)
                        val s1 = if (channels >= 2) readShortLe(rawBytes, inPos + 2) else s0
                        s0 to s1
                    }
                }
                outBytes[outPos] = (l and 0xFF).toByte()
                outBytes[outPos + 1] = ((l shr 8) and 0xFF).toByte()
                outBytes[outPos + 2] = (r and 0xFF).toByte()
                outBytes[outPos + 3] = ((r shr 8) and 0xFF).toByte()
                inPos += frameBytes
                outPos += 4
            }
            System.out.write(outBytes)
            System.out.flush()
        }
    }

    private fun readShortLe(src: ByteArray, offset: Int): Int =
        ((src[offset + 1].toInt()) shl 8) or (src[offset].toInt() and 0xFF)
}
