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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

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
 *   (decodes FLAC, ALAC, MP3, AAC/M4A, OGG, OPUS, WAV, AIFF, WMA, DSF, APE, WavPack), while preserving the
 *   selected source audio stream's original channel count before `-ac 2` output formatting.
 * - Zero-dependency fallback: decodes standard PCM WAV/AIFF directly through JavaSound when `ffmpeg` is absent.
 * - Real-time DSP chain shared with Android via `:shared-core`:
 *   [VocalAttenuationDsp] (strictly stereo source + stereo output only; bypassed for mono, surround, or unknown)
 *   -> [GainRampProcessor] -> [AudioFadeEnvelope].
 */
class DesktopAudioEngine internal constructor(
    private val ffmpegResolver: () -> String? = ::resolveFfmpegExecutable,
    private val ffmpegCommandBuilder: (
        executable: String,
        file: File,
        startMs: Long,
        outputChannels: Int,
        sampleRate: Int
    ) -> List<String> = ::buildFfmpegDecodeCommand,
    private val sinkFactory: DesktopPcmSinkFactory = JavaSoundPcmSinkFactory,
    private val prewarmFfmpegProbe: Boolean = true
) : AutoCloseable {

    constructor() : this(
        ffmpegResolver = ::resolveFfmpegExecutable,
        ffmpegCommandBuilder = ::buildFfmpegDecodeCommand,
        sinkFactory = JavaSoundPcmSinkFactory,
        prewarmFfmpegProbe = true
    )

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
                    cachedFfmpeg = ffmpegResolver()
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

    @Volatile
    private var activeStreamInfo: ActiveStreamChannelInfo? = null

    @Volatile
    private var streamActive: Boolean = false

    val currentLinearGain: Float
        get() = linearGain

    val isVocalAttenuationEnabled: Boolean
        get() = vocalFeatureEnabled && vocalAttenuationActive

    val currentVocalStrength: Float
        get() = vocalAttenuationStrength

    val isFadingOutToPause: Boolean
        get() = transportState.get() == TRANSPORT_FADING_OUT

    val hasActiveSession: Boolean
        get() = streamActive

    val currentStreamChannelInfo: ActiveStreamChannelInfo?
        get() = activeStreamInfo

    val currentVocalBypassReason: VocalBypassReason
        get() {
            if (!vocalFeatureEnabled) return VocalBypassReason.FEATURE_DISABLED
            val safeStrength = if (vocalAttenuationStrength.isFinite()) {
                vocalAttenuationStrength.coerceIn(0f, 1f)
            } else {
                0f
            }
            if (!vocalAttenuationActive || safeStrength <= VocalAttenuationDsp.MIN_ACTIVE_STRENGTH) {
                return VocalBypassReason.INACTIVE
            }
            val info = activeStreamInfo ?: return VocalBypassReason.SOURCE_CHANNEL_UNKNOWN
            val src = info.sourceChannels ?: return VocalBypassReason.SOURCE_CHANNEL_UNKNOWN
            if (src != 2) return VocalBypassReason.NON_STEREO_SOURCE
            if (info.outputChannels != 2) return VocalBypassReason.NON_STEREO_OUTPUT
            return VocalBypassReason.NONE
        }

    val isVocalAttenuationEffectivelyActive: Boolean
        get() = currentVocalBypassReason == VocalBypassReason.NONE

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var activeSink: DesktopPcmSink? = null

    @Volatile
    private var workerThread: Thread? = null

    // Guarded by `lock`.
    private var activeSessionId: Long = 0L
    private var activeResources: SessionResources? = null

    private class SessionResources {
        var process: Process? = null
        var sink: DesktopPcmSink? = null
    }

    private val shutdownHook = Thread {
        val (proc, sink) = synchronized(lock) { activeProcess to activeSink }
        runCatching { proc?.destroyForcibly() }
        runCatching { sink?.close() }
    }

    init {
        runCatching { Runtime.getRuntime().addShutdownHook(shutdownHook) }
        if (prewarmFfmpegProbe) {
            Thread({
                runCatching { ffmpegExecutable }
            }, "shiori-ffmpeg-probe").apply {
                isDaemon = true
                start()
            }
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
        if (!file.exists() || !file.isFile) {
            stopInternal()
            onError("Audio file not found: ${file.name}")
            return
        }

        val prevSink: DesktopPcmSink?
        val prevProcess: Process?
        val prevThread: Thread?
        val sessionId: Long
        val sessionResources = SessionResources()
        lateinit var thread: Thread

        synchronized(lock) {
            prevSink = activeSink
            activeSink = null
            prevProcess = activeProcess
            activeProcess = null
            prevThread = workerThread
            workerThread = null
            activeResources?.let { prev ->
                prev.sink = null
                prev.process = null
            }
            activeStreamInfo = null

            sessionId = sessionCounter.incrementAndGet()
            activeSessionId = sessionId
            activeResources = sessionResources
            streamActive = true
            transportState.set(TRANSPORT_PLAYING)
            pendingFadeCommand.set(FADE_CMD_NONE)

            thread = Thread({
                try {
                    if (!isSessionCurrent(sessionId)) return@Thread
                    val ext = file.extension.lowercase(Locale.ROOT)
                    val resolvedFfmpeg = ffmpegExecutable
                    if (!isSessionCurrent(sessionId)) return@Thread
                    if (resolvedFfmpeg != null) {
                        streamViaFfmpeg(
                            executable = resolvedFfmpeg,
                            file = file,
                            startMs = startMs.coerceAtLeast(0L),
                            fadeIn = fadeIn,
                            sessionId = sessionId,
                            sessionResources = sessionResources,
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
                            sessionResources = sessionResources,
                            onPositionMs = onPositionMs,
                            onCompleted = onCompleted,
                            onError = onError
                        )
                    } else {
                        deliverErrorIfCurrent(sessionId, "Cannot decode .$ext without ffmpeg on PATH", onError)
                    }
                } catch (t: Throwable) {
                    deliverErrorIfCurrent(
                        sessionId,
                        t.message ?: "Playback error (${t.javaClass.simpleName})",
                        onError
                    )
                } finally {
                    releaseSessionResources(sessionId, sessionResources)
                }
            }, "shiori-desktop-audio-$sessionId").apply {
                isDaemon = true
            }
            workerThread = thread
        }

        closeDetachedResources(prevSink, prevProcess)
        prevThread?.interrupt()
        thread.start()
    }

    fun pause(fadeOut: Boolean = false) {
        val sink = synchronized(lock) { activeSink }
        if (fadeOut && sink != null && transportState.compareAndSet(TRANSPORT_PLAYING, TRANSPORT_FADING_OUT)) {
            pendingFadeCommand.set(FADE_CMD_FADE_OUT)
            return
        }
        transportState.set(TRANSPORT_PAUSED)
        pendingFadeCommand.set(FADE_CMD_IMMEDIATE_PAUSE)
        runCatching { sink?.stop() }
    }

    fun resume(fadeIn: Boolean = false) {
        val sink = synchronized(lock) { activeSink }
        pendingFadeCommand.set(if (fadeIn) FADE_CMD_FADE_IN else FADE_CMD_IMMEDIATE_FULL)
        transportState.set(TRANSPORT_PLAYING)
        runCatching { sink?.start() }
    }

    fun stop() {
        stopInternal()
    }

    override fun close() {
        stopInternal()
        runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHook) }
    }

    private fun isSessionCurrent(sessionId: Long): Boolean = sessionCounter.get() == sessionId

    private fun deliverErrorIfCurrent(sessionId: Long, message: String, onError: (String) -> Unit) {
        if (isSessionCurrent(sessionId)) {
            onError(message)
        }
    }

    private fun deliverCompletedIfCurrent(sessionId: Long, onCompleted: () -> Unit) {
        if (isSessionCurrent(sessionId)) {
            onCompleted()
        }
    }

    private fun attachProcess(sessionId: Long, process: Process, resources: SessionResources): Boolean {
        synchronized(lock) {
            if (activeSessionId != sessionId || sessionCounter.get() != sessionId) {
                return false
            }
            activeProcess = process
            resources.process = process
            return true
        }
    }

    private fun attachSinkAndStreamInfo(
        sessionId: Long,
        sink: DesktopPcmSink,
        streamInfo: ActiveStreamChannelInfo,
        resources: SessionResources
    ): Boolean {
        synchronized(lock) {
            if (activeSessionId != sessionId || sessionCounter.get() != sessionId) {
                return false
            }
            activeSink = sink
            activeStreamInfo = streamInfo
            resources.sink = sink
            return true
        }
    }

    private fun stopInternal() {
        val sinkToClose: DesktopPcmSink?
        val processToKill: Process?
        val threadToInterrupt: Thread?
        synchronized(lock) {
            sessionCounter.incrementAndGet()
            activeSessionId = 0L
            streamActive = false
            transportState.set(TRANSPORT_PAUSED)
            pendingFadeCommand.set(FADE_CMD_NONE)
            activeStreamInfo = null
            sinkToClose = activeSink
            activeSink = null
            processToKill = activeProcess
            activeProcess = null
            activeResources?.let { prev ->
                prev.sink = null
                prev.process = null
            }
            activeResources = null
            threadToInterrupt = workerThread
            workerThread = null
        }
        closeDetachedResources(sinkToClose, processToKill)
        threadToInterrupt?.interrupt()
    }

    private fun releaseSessionResources(sessionId: Long, resources: SessionResources) {
        val sinkToClose: DesktopPcmSink?
        val processToKill: Process?
        synchronized(lock) {
            val isOwner = activeSessionId == sessionId && sessionCounter.get() == sessionId
            if (isOwner) {
                activeSessionId = 0L
                streamActive = false
                sinkToClose = activeSink ?: resources.sink
                activeSink = null
                processToKill = activeProcess ?: resources.process
                activeProcess = null
                resources.sink = null
                resources.process = null
                if (activeResources === resources) {
                    activeResources = null
                }
                if (workerThread === Thread.currentThread()) {
                    workerThread = null
                }
            } else {
                // Ownership already transferred to stopInternal() or a newer session:
                // never touch activeSink/activeProcess/activeStreamInfo/workerThread.
                // Only clean up any un-detached local references owned by this stale session.
                sinkToClose = resources.sink
                processToKill = resources.process
                resources.sink = null
                resources.process = null
            }
        }
        closeDetachedResources(sinkToClose, processToKill)
    }

    private fun closeDetachedResources(sink: DesktopPcmSink?, process: Process?) {
        if (sink != null) {
            runCatching { sink.stop() }
            runCatching { sink.flush() }
            runCatching { sink.close() }
        }
        if (process != null) {
            runCatching { process.destroyForcibly() }
        }
    }

    private fun streamViaFfmpeg(
        executable: String,
        file: File,
        startMs: Long,
        fadeIn: Boolean,
        sessionId: Long,
        sessionResources: SessionResources,
        onPositionMs: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val sampleRate = 48_000
        val outputChannels = 2
        val format = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            sampleRate.toFloat(),
            16,
            outputChannels,
            outputChannels * 2,
            sampleRate.toFloat(),
            false
        )

        val cmd = ffmpegCommandBuilder(executable, file, startMs, outputChannels, sampleRate)
        val process = ProcessBuilder(cmd)
            .redirectErrorStream(false)
            .start()

        if (!attachProcess(sessionId, process, sessionResources)) {
            runCatching { process.destroyForcibly() }
            return
        }

        val parserLock = Any()
        val stderrParser = FfmpegStderrChannelParser()
        val probeSnapshot = AtomicReference<FfmpegSourceProbeResult?>(null)
        val headerReadyLatch = CountDownLatch(1)

        val stderrThread = Thread({
            try {
                process.errorStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        val becameReady = synchronized(parserLock) {
                            stderrParser.onLine(line)
                        }
                        if (becameReady) {
                            val snapshot = synchronized(parserLock) { stderrParser.snapshot() }
                            probeSnapshot.compareAndSet(null, snapshot)
                            headerReadyLatch.countDown()
                        }
                    }
                }
            } catch (_: Throwable) {
                // Stream closed on process exit or forced termination.
            } finally {
                val snapshot = synchronized(parserLock) { stderrParser.snapshot() }
                probeSnapshot.compareAndSet(null, snapshot)
                headerReadyLatch.countDown()
            }
        }, "shiori-ffmpeg-stderr-$sessionId").apply {
            isDaemon = true
            start()
        }

        try {
            headerReadyLatch.await(FFMPEG_HEADER_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            if (!isSessionCurrent(sessionId)) return
        }
        if (!isSessionCurrent(sessionId)) return

        if (!process.isAlive) {
            val earlyExitCode = runCatching { process.exitValue() }.getOrDefault(-1)
            if (earlyExitCode != 0) {
                runCatching { stderrThread.join(1000L) }
                if (!isSessionCurrent(sessionId)) return
                val errorText = synchronized(parserLock) { stderrParser.formatErrorSummary(earlyExitCode) }
                deliverErrorIfCurrent(sessionId, errorText, onError)
                return
            }
        }

        val probe = probeSnapshot.get() ?: synchronized(parserLock) { stderrParser.snapshot() }
        val sink = sinkFactory.open(format) ?: run {
            runCatching { process.destroyForcibly() }
            deliverErrorIfCurrent(sessionId, "No available desktop audio output device", onError)
            return
        }

        val streamInfo = ActiveStreamChannelInfo(
            sourceChannels = probe.sourceChannels,
            outputChannels = outputChannels,
            sampleRateHz = sampleRate,
            decoderBackend = DesktopDecoderBackend.FFMPEG,
            selectedStreamId = probe.selectedStreamId
        )
        if (!attachSinkAndStreamInfo(sessionId, sink, streamInfo, sessionResources)) {
            closeDetachedResources(sink, null)
            return
        }

        val completedNormally = pumpPcmStream(
            input = process.inputStream,
            sink = sink,
            sampleRate = sampleRate,
            sourceChannels = probe.sourceChannels,
            outputChannels = outputChannels,
            frameBytes = outputChannels * 2,
            startMs = startMs,
            fadeIn = fadeIn,
            sessionId = sessionId,
            onPositionMs = onPositionMs
        )

        val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
        runCatching { stderrThread.join(1000L) }
        if (!isSessionCurrent(sessionId)) return
        if (completedNormally && exitCode == 0) {
            runCatching { sink.drain() }
            deliverCompletedIfCurrent(sessionId, onCompleted)
        } else if (exitCode != 0) {
            val errorText = synchronized(parserLock) { stderrParser.formatErrorSummary(exitCode) }
            deliverErrorIfCurrent(sessionId, errorText, onError)
        }
    }

    private fun streamViaJavaSound(
        file: File,
        startMs: Long,
        fadeIn: Boolean,
        sessionId: Long,
        sessionResources: SessionResources,
        onPositionMs: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        AudioSystem.getAudioInputStream(file).use { rawStream ->
            val baseFormat = rawStream.format
            val sourceChannels = baseFormat.channels.takeIf { it > 0 }
            val outputChannels = sourceChannels ?: 1
            val targetFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                baseFormat.sampleRate,
                16,
                outputChannels,
                outputChannels * 2,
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
                if (!isSessionCurrent(sessionId)) return

                val sink = sinkFactory.open(targetFormat) ?: run {
                    deliverErrorIfCurrent(sessionId, "No available desktop audio output device", onError)
                    return
                }
                val streamInfo = ActiveStreamChannelInfo(
                    sourceChannels = sourceChannels,
                    outputChannels = outputChannels,
                    sampleRateHz = sampleRate,
                    decoderBackend = DesktopDecoderBackend.JAVA_SOUND,
                    selectedStreamId = null
                )
                if (!attachSinkAndStreamInfo(sessionId, sink, streamInfo, sessionResources)) {
                    closeDetachedResources(sink, null)
                    return
                }

                val completedNormally = pumpPcmStream(
                    input = pcmStream,
                    sink = sink,
                    sampleRate = sampleRate,
                    sourceChannels = sourceChannels,
                    outputChannels = outputChannels,
                    frameBytes = frameBytes,
                    startMs = startMs,
                    fadeIn = fadeIn,
                    sessionId = sessionId,
                    onPositionMs = onPositionMs
                )
                if (completedNormally && isSessionCurrent(sessionId)) {
                    runCatching { sink.drain() }
                    deliverCompletedIfCurrent(sessionId, onCompleted)
                }
            }
        }
    }

    private fun pumpPcmStream(
        input: InputStream,
        sink: DesktopPcmSink,
        sampleRate: Int,
        sourceChannels: Int?,
        outputChannels: Int,
        frameBytes: Int,
        startMs: Long,
        fadeIn: Boolean,
        sessionId: Long,
        onPositionMs: (Long) -> Unit
    ): Boolean {
        // Pre-allocate all buffers and DSP processors once before the hot loop (zero per-buffer allocation).
        val buffer = ByteArray(maxOf(PCM_CHUNK_BYTES, frameBytes * 64))
        // Vocal attenuation requires both an unambiguously stereo source stream AND a stereo PCM stream.
        // Mono, surround (e.g. 5.1), or unknown source channel counts strictly bypass vocal processing.
        val vocalProcessingAllowed = sourceChannels == 2 && outputChannels == 2
        val vocalDsp = if (vocalProcessingAllowed) {
            VocalAttenuationDsp().apply {
                configure(sampleRate, outputChannels)
                flush(
                    snapTargetStrength = effectiveTargetStrength(
                        featureEnabled = vocalFeatureEnabled,
                        active = vocalAttenuationActive,
                        strength = vocalAttenuationStrength,
                        channels = outputChannels
                    )
                )
            }
        } else {
            null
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

        if (!isSessionCurrent(sessionId)) return false
        sink.start()
        while (isSessionCurrent(sessionId)) {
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
                vocalDsp?.processPcm16LeInPlace(
                    buffer = buffer,
                    offset = 0,
                    byteLength = alignedBytes,
                    channels = outputChannels,
                    featureEnabled = vocalFeatureEnabled,
                    active = vocalAttenuationActive,
                    strength = vocalAttenuationStrength,
                    meteringEnabled = false
                )
                gainRamp.processPcm16LeInPlace(
                    buffer = buffer,
                    offset = 0,
                    byteLength = alignedBytes,
                    channels = outputChannels,
                    targetLinearGain = linearGain
                )
                fadeEnvelope.applyPcm16LeInPlace(
                    buffer = buffer,
                    offset = 0,
                    byteLength = alignedBytes,
                    channels = outputChannels
                )

                sink.write(buffer, 0, alignedBytes)
                if (!isSessionCurrent(sessionId)) return false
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
                if (isSessionCurrent(sessionId) &&
                    transportState.compareAndSet(TRANSPORT_FADING_OUT, TRANSPORT_PAUSED)
                ) {
                    runCatching { sink.stop() }
                }
            }
        }
        return false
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
        private const val FFMPEG_HEADER_WAIT_TIMEOUT_MS = 2_000L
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
