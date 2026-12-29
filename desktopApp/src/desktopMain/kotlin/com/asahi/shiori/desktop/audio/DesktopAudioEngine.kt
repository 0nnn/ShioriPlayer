package com.asahi.shiori.desktop.audio

import com.asahi.shiori.desktop.data.DesktopAppPaths
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ReplayGainMode
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure PCM & ReplayGain math shared by [DesktopAudioEngine] and unit tests.
 */
object DesktopAudioMath {
    fun computeReplayGainLinear(track: MediaTrack?, settings: AppSettings): Float {
        if (track == null || settings.replayGainMode == ReplayGainMode.OFF) return 1f
        val (rawGainDb, peak) = when (settings.replayGainMode) {
            ReplayGainMode.OFF -> return 1f
            ReplayGainMode.TRACK -> track.replayGainTrackGainDb to track.replayGainTrackPeak
            ReplayGainMode.ALBUM -> (track.replayGainAlbumGainDb ?: track.replayGainTrackGainDb) to
                (track.replayGainAlbumPeak ?: track.replayGainTrackPeak)
            ReplayGainMode.AUTO -> (track.replayGainTrackGainDb ?: track.replayGainAlbumGainDb) to
                (track.replayGainTrackPeak ?: track.replayGainAlbumPeak)
        }
        val gainDb = (rawGainDb ?: settings.replayGainFallbackGainDb) + settings.replayGainPreampDb
        var linear = 10.0.pow(gainDb / 20.0).toFloat()
        if (settings.replayGainPreventClipping && peak != null && peak > 0f) {
            val maxSafe = 1f / peak
            if (linear > maxSafe) linear = maxSafe
        }
        return linear.coerceIn(0.01f, 4.0f)
    }

    /**
     * Scales signed 16-bit little-endian PCM samples in-place with saturation clamping.
     */
    fun applyPcm16GainInPlace(buffer: ByteArray, length: Int, linearGain: Float) {
        if (linearGain == 1f) return
        val safeLen = length - (length % 2)
        var i = 0
        while (i < safeLen) {
            val lo = buffer[i].toInt() and 0xFF
            val hi = buffer[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val scaled = (sample * linearGain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            buffer[i] = (scaled and 0xFF).toByte()
            buffer[i + 1] = ((scaled shr 8) and 0xFF).toByte()
            i += 2
        }
    }
}

/**
 * Cross-platform JVM Desktop PCM audio sink supporting Windows x64, Linux amd64, and Linux arm64:
 * - Primary universal path: pipes sample-accurate PCM from `ffmpeg` into `javax.sound.sampled.SourceDataLine`
 *   (decodes FLAC, ALAC, MP3, AAC/M4A, OGG, OPUS, WAV, AIFF, WMA, DSF, APE, WavPack).
 * - Zero-dependency fallback: decodes standard PCM WAV/AIFF directly through JavaSound when `ffmpeg` is absent.
 */
class DesktopAudioEngine : AutoCloseable {

    private val ffmpegLock = Any()

    @Volatile
    private var ffmpegResolved = false

    @Volatile
    private var cachedFfmpeg: String? = null

    val ffmpegExecutable: String?
        get() {
            if (ffmpegResolved) return cachedFfmpeg
            return synchronized(ffmpegLock) {
                if (!ffmpegResolved) {
                    cachedFfmpeg = resolveFfmpegExecutable()
                    ffmpegResolved = true
                }
                cachedFfmpeg
            }
        }

    val hasFfmpeg: Boolean get() = ffmpegExecutable != null
    val backendLabel: String
        get() = when {
            !ffmpegResolved -> "FFmpeg / JavaSound (detecting…)"
            cachedFfmpeg != null -> "FFmpeg PCM · 48kHz Stereo"
            else -> "JavaSound Native (WAV/AIFF) · Install ffmpeg for FLAC/MP3/AAC"
        }

    private val lock = Any()
    private val sessionCounter = AtomicLong(0L)
    private val paused = AtomicBoolean(false)

    @Volatile
    private var linearGain: Float = 0.85f

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var activeLine: SourceDataLine? = null

    @Volatile
    private var workerThread: Thread? = null

    private val shutdownHook = Thread {
        runCatching { activeProcess?.destroyForcibly() }
        runCatching { activeLine?.close() }
    }

    init {
        runCatching { Runtime.getRuntime().addShutdownHook(shutdownHook) }
        Thread({
            runCatching { ffmpegExecutable }
        }, "shiori-ffmpeg-probe").apply {
            isDaemon = true
            start()
        }
    }

    fun setLinearGain(gain: Float) {
        linearGain = gain.coerceIn(0f, 4f)
    }

    fun playFile(
        file: File,
        startMs: Long = 0L,
        onPositionMs: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        stopInternal()
        if (!file.exists() || !file.isFile) {
            onError("Audio file not found: ${file.name}")
            return
        }

        val sessionId = sessionCounter.incrementAndGet()
        paused.set(false)

        val thread = Thread({
            try {
                val ext = file.extension.lowercase(Locale.ROOT)
                val resolvedFfmpeg = ffmpegExecutable
                if (resolvedFfmpeg != null) {
                    streamViaFfmpeg(
                        executable = resolvedFfmpeg,
                        file = file,
                        startMs = startMs.coerceAtLeast(0L),
                        sessionId = sessionId,
                        onPositionMs = onPositionMs,
                        onCompleted = onCompleted,
                        onError = onError
                    )
                } else if (ext == "wav" || ext == "aiff" || ext == "aif" || ext == "au") {
                    streamViaJavaSound(
                        file = file,
                        startMs = startMs.coerceAtLeast(0L),
                        sessionId = sessionId,
                        onPositionMs = onPositionMs,
                        onCompleted = onCompleted,
                        onError = onError
                    )
                } else {
                    onError("Cannot decode .$ext without ffmpeg on PATH")
                }
            } catch (t: Throwable) {
                if (sessionCounter.get() == sessionId) {
                    onError(t.message ?: "Playback error (${t.javaClass.simpleName})")
                }
            } finally {
                if (sessionCounter.get() == sessionId) {
                    releaseCurrentResources()
                }
            }
        }, "shiori-desktop-audio-$sessionId").apply {
            isDaemon = true
        }

        synchronized(lock) {
            workerThread = thread
        }
        thread.start()
    }

    fun pause() {
        paused.set(true)
        runCatching { activeLine?.stop() }
    }

    fun resume() {
        paused.set(false)
        runCatching { activeLine?.start() }
    }

    fun stop() {
        stopInternal()
    }

    override fun close() {
        stopInternal()
    }

    private fun stopInternal() {
        sessionCounter.incrementAndGet()
        paused.set(false)
        releaseCurrentResources()
        val prevThread = synchronized(lock) {
            val t = workerThread
            workerThread = null
            t
        }
        prevThread?.interrupt()
    }

    private fun releaseCurrentResources() {
        synchronized(lock) {
            runCatching {
                activeLine?.stop()
                activeLine?.flush()
                activeLine?.close()
            }
            activeLine = null
            runCatching { activeProcess?.destroyForcibly() }
            activeProcess = null
        }
    }

    private fun streamViaFfmpeg(
        executable: String,
        file: File,
        startMs: Long,
        sessionId: Long,
        onPositionMs: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val sampleRate = 48_000
        val channels = 2
        val format = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            sampleRate.toFloat(),
            16,
            channels,
            channels * 2,
            sampleRate.toFloat(),
            false
        )

        val cmd = ArrayList<String>().apply {
            add(executable)
            add("-nostdin")
            add("-v")
            add("error")
            if (startMs > 0L) {
                add("-ss")
                add(String.format(Locale.US, "%.3f", startMs / 1000.0))
            }
            add("-i")
            add(file.absolutePath)
            add("-vn")
            add("-f")
            add("s16le")
            add("-ac")
            add(channels.toString())
            add("-ar")
            add(sampleRate.toString())
            add("pipe:1")
        }

        val process = ProcessBuilder(cmd)
            .redirectErrorStream(false)
            .start()

        val line = openLine(format) ?: run {
            process.destroyForcibly()
            onError("No available desktop audio output device")
            return
        }

        synchronized(lock) {
            if (sessionCounter.get() != sessionId) {
                line.close()
                process.destroyForcibly()
                return
            }
            activeProcess = process
            activeLine = line
        }

        val completedNormally = pumpPcmStream(
            input = process.inputStream,
            line = line,
            sampleRate = sampleRate,
            frameBytes = channels * 2,
            startMs = startMs,
            sessionId = sessionId,
            onPositionMs = onPositionMs
        )

        val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
        if (sessionCounter.get() != sessionId) return
        if (completedNormally && exitCode == 0) {
            runCatching { line.drain() }
            onCompleted()
        } else if (exitCode != 0) {
            val stderr = runCatching {
                process.errorStream.bufferedReader(Charsets.UTF_8).readText().trim()
            }.getOrNull().orEmpty()
            onError(stderr.ifBlank { "FFmpeg exited with status $exitCode" })
        }
    }

    private fun streamViaJavaSound(
        file: File,
        startMs: Long,
        sessionId: Long,
        onPositionMs: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        AudioSystem.getAudioInputStream(file).use { rawStream ->
            val baseFormat = rawStream.format
            val targetFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                baseFormat.sampleRate,
                16,
                baseFormat.channels.coerceAtLeast(1),
                baseFormat.channels.coerceAtLeast(1) * 2,
                baseFormat.sampleRate,
                false
            )
            AudioSystem.getAudioInputStream(targetFormat, rawStream).use { pcmStream ->
                val frameBytes = targetFormat.frameSize.coerceAtLeast(2)
                val sampleRate = targetFormat.sampleRate.toInt().coerceAtLeast(8000)
                if (startMs > 0L) {
                    val bytesToSkip = ((startMs * sampleRate) / 1000L) * frameBytes
                    skipFully(pcmStream, bytesToSkip)
                }

                val line = openLine(targetFormat) ?: run {
                    onError("No available desktop audio output device")
                    return
                }
                synchronized(lock) {
                    if (sessionCounter.get() != sessionId) {
                        line.close()
                        return
                    }
                    activeLine = line
                }

                val completedNormally = pumpPcmStream(
                    input = pcmStream,
                    line = line,
                    sampleRate = sampleRate,
                    frameBytes = frameBytes,
                    startMs = startMs,
                    sessionId = sessionId,
                    onPositionMs = onPositionMs
                )
                if (completedNormally && sessionCounter.get() == sessionId) {
                    runCatching { line.drain() }
                    onCompleted()
                }
            }
        }
    }

    private fun pumpPcmStream(
        input: InputStream,
        line: SourceDataLine,
        sampleRate: Int,
        frameBytes: Int,
        startMs: Long,
        sessionId: Long,
        onPositionMs: (Long) -> Unit
    ): Boolean {
        val buffer = ByteArray(4096)
        var bytesWritten = 0L
        var lastReportMs = 0L

        line.start()
        while (sessionCounter.get() == sessionId) {
            if (paused.get()) {
                try {
                    Thread.sleep(25L)
                } catch (_: InterruptedException) {
                    return false
                }
                continue
            }

            val read = input.read(buffer)
            if (read < 0) {
                return true
            }
            if (read == 0) continue

            DesktopAudioMath.applyPcm16GainInPlace(buffer, read, linearGain)
            line.write(buffer, 0, read)
            bytesWritten += read

            val posMs = startMs + ((bytesWritten / frameBytes) * 1000L) / sampleRate
            if (posMs - lastReportMs >= 40L || lastReportMs == 0L) {
                lastReportMs = posMs
                onPositionMs(posMs)
            }
        }
        return false
    }

    private fun openLine(format: AudioFormat): SourceDataLine? {
        return runCatching {
            AudioSystem.getSourceDataLine(format).apply {
                open(format, 16384)
            }
        }.getOrNull()
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var remaining = bytes
        val discard = ByteArray(4096)
        while (remaining > 0L) {
            val read = stream.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
            if (read <= 0) break
            remaining -= read
        }
    }

    companion object {
        fun resolveFfmpegExecutable(): String? {
            val binaryName = if (DesktopAppPaths.isWindows) "ffmpeg.exe" else "ffmpeg"
            val appDir = System.getProperty("compose.application.resources.dir")?.let(::File)
            val bundledCandidates = listOfNotNull(
                appDir?.let { File(it, binaryName) },
                File(DesktopAppPaths.configDir, "bin/$binaryName")
            )
            bundledCandidates.firstOrNull { it.exists() && it.canExecute() }?.let { return it.absolutePath }

            val canRunPath = runCatching {
                val p = ProcessBuilder(binaryName, "-version")
                    .redirectErrorStream(true)
                    .start()
                p.waitFor() == 0
            }.getOrDefault(false)
            return if (canRunPath) binaryName else null
        }
    }
}
