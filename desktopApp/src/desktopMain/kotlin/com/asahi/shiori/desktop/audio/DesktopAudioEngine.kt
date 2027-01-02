package com.asahi.shiori.desktop.audio

import com.asahi.shiori.desktop.data.DesktopAppPaths
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.playback.AudioFadeEnvelope
import com.asahi.shiori.playback.GainRampProcessor
import com.asahi.shiori.playback.ReplayGainCalculator
import com.asahi.shiori.playback.VocalAttenuationDsp
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * Desktop audio math facade delegating to `:shared-core` [ReplayGainCalculator] and [GainRampProcessor].
 */
object DesktopAudioMath {
    fun computeReplayGainLinear(
        track: MediaTrack?,
        settings: AppSettings,
        preferAlbumInAuto: Boolean = false
    ): Float = ReplayGainCalculator.computeLinearGain(
        track = track,
        settings = settings,
        preferAlbumInAuto = preferAlbumInAuto
    )

    /**
     * Scales signed 16-bit little-endian PCM samples in-place with saturation clamping.
     */
    fun applyPcm16GainInPlace(buffer: ByteArray, length: Int, linearGain: Float) {
        if (linearGain == 1f) return
        val ramp = GainRampProcessor()
        ramp.flush(linearGain)
        ramp.processPcm16LeInPlace(
            buffer = buffer,
            offset = 0,
            byteLength = length - (length % 2),
            channels = 1,
            targetLinearGain = linearGain
        )
    }
}

/**
 * Cross-platform JVM Desktop PCM audio sink supporting Windows x64, Linux amd64, and Linux arm64:
 * - Primary universal path: pipes sample-accurate PCM from `ffmpeg` into `javax.sound.sampled.SourceDataLine`
 *   (decodes FLAC, ALAC, MP3, AAC/M4A, OGG, OPUS, WAV, AIFF, WMA, DSF, APE, WavPack).
 * - Zero-dependency fallback: decodes standard PCM WAV/AIFF directly through JavaSound when `ffmpeg` is absent.
 * - Real-time DSP chain shared with Android via `:shared-core`:
 *   [VocalAttenuationDsp] (stereo-only) -> [GainRampProcessor] -> [AudioFadeEnvelope].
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
    private val transportState = AtomicInteger(TRANSPORT_PLAYING)
    private val pendingFadeCommand = AtomicInteger(FADE_CMD_NONE)

    @Volatile
    private var linearGain: Float = 0.85f

    @Volatile
    private var vocalFeatureEnabled: Boolean = true

    @Volatile
    private var vocalAttenuationActive: Boolean = false

    @Volatile
    private var vocalAttenuationStrength: Float = 0.85f

    val currentLinearGain: Float
        get() = linearGain

    val isVocalAttenuationEnabled: Boolean
        get() = vocalFeatureEnabled && vocalAttenuationActive

    val currentVocalStrength: Float
        get() = vocalAttenuationStrength

    val isFadingOutToPause: Boolean
        get() = transportState.get() == TRANSPORT_FADING_OUT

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
        linearGain = if (gain.isFinite()) gain.coerceIn(0f, ReplayGainCalculator.MAX_GAIN) else 1f
    }

    fun configureVocalAttenuation(
        featureEnabled: Boolean,
        active: Boolean,
        strength: Float
    ) {
        vocalFeatureEnabled = featureEnabled
        vocalAttenuationActive = active
        vocalAttenuationStrength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 0.85f
    }

    fun playFile(
        file: File,
        startMs: Long = 0L,
        fadeIn: Boolean = false,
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
        transportState.set(TRANSPORT_PLAYING)
        pendingFadeCommand.set(FADE_CMD_NONE)

        val thread = Thread({
            try {
                val ext = file.extension.lowercase(Locale.ROOT)
                val resolvedFfmpeg = ffmpegExecutable
                if (resolvedFfmpeg != null) {
                    streamViaFfmpeg(
                        executable = resolvedFfmpeg,
                        file = file,
                        startMs = startMs.coerceAtLeast(0L),
                        fadeIn = fadeIn,
                        sessionId = sessionId,
                        onPositionMs = onPositionMs,
                        onCompleted = onCompleted,
                        onError = onError
                    )
                } else if (ext == "wav" || ext == "aiff" || ext == "aif" || ext == "au") {
                    streamViaJavaSound(
                        file = file,
                        startMs = startMs.coerceAtLeast(0L),
                        fadeIn = fadeIn,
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

    fun pause(fadeOut: Boolean = false) {
        if (fadeOut && activeLine != null && transportState.compareAndSet(TRANSPORT_PLAYING, TRANSPORT_FADING_OUT)) {
            pendingFadeCommand.set(FADE_CMD_FADE_OUT)
            return
        }
        transportState.set(TRANSPORT_PAUSED)
        pendingFadeCommand.set(FADE_CMD_IMMEDIATE_PAUSE)
        runCatching { activeLine?.stop() }
    }

    fun resume(fadeIn: Boolean = false) {
        pendingFadeCommand.set(if (fadeIn) FADE_CMD_FADE_IN else FADE_CMD_IMMEDIATE_FULL)
        transportState.set(TRANSPORT_PLAYING)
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
        transportState.set(TRANSPORT_PAUSED)
        pendingFadeCommand.set(FADE_CMD_NONE)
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
        fadeIn: Boolean,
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
            channels = channels,
            frameBytes = channels * 2,
            startMs = startMs,
            fadeIn = fadeIn,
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
        fadeIn: Boolean,
        sessionId: Long,
        onPositionMs: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        AudioSystem.getAudioInputStream(file).use { rawStream ->
            val baseFormat = rawStream.format
            val channels = baseFormat.channels.coerceAtLeast(1)
            val targetFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                baseFormat.sampleRate,
                16,
                channels,
                channels * 2,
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
                    channels = channels,
                    frameBytes = frameBytes,
                    startMs = startMs,
                    fadeIn = fadeIn,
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
        channels: Int,
        frameBytes: Int,
        startMs: Long,
        fadeIn: Boolean,
        sessionId: Long,
        onPositionMs: (Long) -> Unit
    ): Boolean {
        // Pre-allocate all buffers and DSP processors once before the hot loop (zero per-buffer allocation).
        val buffer = ByteArray(PCM_CHUNK_BYTES)
        val vocalDsp = VocalAttenuationDsp().apply {
            configure(sampleRate, channels)
            flush(
                snapTargetStrength = effectiveTargetStrength(
                    featureEnabled = vocalFeatureEnabled,
                    active = vocalAttenuationActive,
                    strength = vocalAttenuationStrength,
                    channels = channels
                )
            )
        }
        val gainRamp = GainRampProcessor().apply {
            configure(sampleRate)
            flush(linearGain)
        }
        val fadeEnvelope = AudioFadeEnvelope(sampleRate).apply {
            if (fadeIn) {
                startFadeIn(AudioFadeEnvelope.DEFAULT_PLAY_FADE_IN_MS, fromGain = 0f)
            } else {
                resetImmediate(1f)
            }
        }

        var leftoverBytes = 0
        var bytesWritten = 0L
        var lastReportMs = 0L

        line.start()
        while (sessionCounter.get() == sessionId) {
            when (pendingFadeCommand.getAndSet(FADE_CMD_NONE)) {
                FADE_CMD_FADE_IN -> fadeEnvelope.startFadeIn(AudioFadeEnvelope.DEFAULT_PLAY_FADE_IN_MS)
                FADE_CMD_FADE_OUT -> fadeEnvelope.startFadeOut(AudioFadeEnvelope.DEFAULT_PAUSE_FADE_OUT_MS)
                FADE_CMD_IMMEDIATE_FULL -> fadeEnvelope.resetImmediate(1f)
                FADE_CMD_IMMEDIATE_PAUSE -> fadeEnvelope.resetImmediate(0f)
            }

            if (transportState.get() == TRANSPORT_PAUSED) {
                try {
                    Thread.sleep(20L)
                } catch (_: InterruptedException) {
                    return false
                }
                continue
            }

            val read = input.read(buffer, leftoverBytes, buffer.size - leftoverBytes)
            if (read < 0) {
                return true
            }
            if (read == 0) continue

            val totalBytes = leftoverBytes + read
            val alignedBytes = totalBytes - (totalBytes % frameBytes)
            val nextLeftover = totalBytes - alignedBytes

            if (alignedBytes > 0) {
                vocalDsp.processPcm16LeInPlace(
                    buffer = buffer,
                    offset = 0,
                    byteLength = alignedBytes,
                    channels = channels,
                    featureEnabled = vocalFeatureEnabled,
                    active = vocalAttenuationActive,
                    strength = vocalAttenuationStrength,
                    meteringEnabled = false
                )
                gainRamp.processPcm16LeInPlace(
                    buffer = buffer,
                    offset = 0,
                    byteLength = alignedBytes,
                    channels = channels,
                    targetLinearGain = linearGain
                )
                fadeEnvelope.applyPcm16LeInPlace(
                    buffer = buffer,
                    offset = 0,
                    byteLength = alignedBytes,
                    channels = channels
                )

                line.write(buffer, 0, alignedBytes)
                bytesWritten += alignedBytes

                val posMs = startMs + ((bytesWritten / frameBytes) * 1000L) / sampleRate
                if (posMs - lastReportMs >= 40L || lastReportMs == 0L) {
                    lastReportMs = posMs
                    onPositionMs(posMs)
                }
            }

            if (nextLeftover > 0) {
                System.arraycopy(buffer, alignedBytes, buffer, 0, nextLeftover)
            }
            leftoverBytes = nextLeftover

            if (transportState.get() == TRANSPORT_FADING_OUT && fadeEnvelope.isFadeOutComplete) {
                if (transportState.compareAndSet(TRANSPORT_FADING_OUT, TRANSPORT_PAUSED)) {
                    runCatching { line.stop() }
                }
            }
        }
        return false
    }

    private fun openLine(format: AudioFormat): SourceDataLine? {
        return runCatching {
            AudioSystem.getSourceDataLine(format).apply {
                open(format, 8192)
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
        private const val PCM_CHUNK_BYTES = 2048
        private const val TRANSPORT_PLAYING = 0
        private const val TRANSPORT_FADING_OUT = 1
        private const val TRANSPORT_PAUSED = 2

        private const val FADE_CMD_NONE = 0
        private const val FADE_CMD_FADE_IN = 1
        private const val FADE_CMD_FADE_OUT = 2
        private const val FADE_CMD_IMMEDIATE_FULL = 3
        private const val FADE_CMD_IMMEDIATE_PAUSE = 4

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
