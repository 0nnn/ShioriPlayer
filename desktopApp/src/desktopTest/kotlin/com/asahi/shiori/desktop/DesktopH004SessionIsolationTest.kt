package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopDecoderBackend
import com.asahi.shiori.desktop.audio.DesktopPcmSink
import com.asahi.shiori.desktop.audio.DesktopPcmSinkFactory
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.RepeatMode
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.coroutines.CoroutineContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * H004 deterministic concurrency regression tests verifying strict session ownership in
 * [DesktopAudioEngine] and stale-callback rejection in [DesktopPlaybackController].
 *
 * Uses blocking test sinks, explicit [CountDownLatch] barriers, and [Thread.join] with zero
 * fixed-sleep guesswork.
 */
class DesktopH004SessionIsolationTest {

    @Test
    fun rapidSwitchWhileOldSessionBlockedInDrainNeverClosesNewSinkOrRegressesDiagnostics() {
        val tempDir = Files.createTempDirectory("shiori-h004-switch-drain").toFile()
        try {
            val wavA = File(tempDir, "a_mono.wav").also { writeToneWav(it, channels = 1) }
            val wavB = File(tempDir, "b_stereo.wav").also { writeToneWav(it, channels = 2) }

            val aEnteredDrain = CountDownLatch(1)
            val releaseADrain = CountDownLatch(1)
            val aWorkerThread = AtomicReference<Thread?>(null)

            val bEnteredWrite = CountDownLatch(1)
            val releaseBWrite = CountDownLatch(1)

            val sinkA = ControlledPcmSink(
                onDrain = {
                    aWorkerThread.set(Thread.currentThread())
                    aEnteredDrain.countDown()
                    awaitUninterruptibly(releaseADrain)
                }
            )
            val sinkB = ControlledPcmSink(
                onFirstWrite = {
                    bEnteredWrite.countDown()
                    awaitUninterruptibly(releaseBWrite)
                }
            )

            val openIndex = AtomicInteger(0)
            val engine = DesktopAudioEngine(
                ffmpegResolver = { null },
                sinkFactory = DesktopPcmSinkFactory {
                    when (openIndex.getAndIncrement()) {
                        0 -> sinkA
                        1 -> sinkB
                        else -> ControlledPcmSink()
                    }
                },
                prewarmFfmpegProbe = false
            )
            try {
                val aCompleted = AtomicInteger(0)
                val aErrors = AtomicInteger(0)
                val bCompleted = AtomicInteger(0)
                val bErrors = AtomicInteger(0)
                val bDone = CountDownLatch(1)

                engine.playFile(
                    file = wavA,
                    onPositionMs = {},
                    onCompleted = { aCompleted.incrementAndGet() },
                    onError = { aErrors.incrementAndGet() }
                )
                assertTrue("Session A must reach drain", aEnteredDrain.await(5, TimeUnit.SECONDS))
                assertEquals(1, engine.currentStreamChannelInfo?.sourceChannels)

                // Switch to B while A is still blocked inside drain().
                engine.playFile(
                    file = wavB,
                    onPositionMs = {},
                    onCompleted = {
                        bCompleted.incrementAndGet()
                        bDone.countDown()
                    },
                    onError = {
                        bErrors.incrementAndGet()
                        bDone.countDown()
                    }
                )
                assertTrue("Session B must open and enter write()", bEnteredWrite.await(5, TimeUnit.SECONDS))
                assertEquals(2, engine.currentStreamChannelInfo?.sourceChannels)
                assertEquals("Session B sink must still be open", 0, sinkB.closeCount.get())

                // Release A and wait deterministically for A's worker thread (including finally) to exit.
                releaseADrain.countDown()
                val threadA = aWorkerThread.get()!!
                threadA.join(5_000L)
                assertFalse("Session A worker thread must have terminated", threadA.isAlive)

                // Session A's exit must NOT close B's sink, deliver stale completion/error, or overwrite diagnostics.
                assertEquals(0, aCompleted.get())
                assertEquals(0, aErrors.get())
                assertEquals("Session A cleanup must NOT close Session B sink", 0, sinkB.closeCount.get())
                assertEquals(2, engine.currentStreamChannelInfo?.sourceChannels)

                // Allow B to complete normally and verify completion fires exactly once.
                releaseBWrite.countDown()
                assertTrue("Session B must complete cleanly", bDone.await(5, TimeUnit.SECONDS))
                assertEquals(1, bCompleted.get())
                assertEquals(0, bErrors.get())
                assertEquals(1, sinkA.closeCount.get())
            } finally {
                releaseADrain.countDown()
                releaseBWrite.countDown()
                engine.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun lateSinkOpenFailureAndLateSinkOpenSuccessNeverCorruptNewSessionOrStoppedState() {
        val tempDir = Files.createTempDirectory("shiori-h004-late-open").toFile()
        try {
            val wavA = File(tempDir, "a_mono.wav").also { writeToneWav(it, channels = 1) }
            val wavB = File(tempDir, "b_stereo.wav").also { writeToneWav(it, channels = 2) }

            // Part 1: A blocks inside sinkFactory.open() and returns null LATE after B is already running.
            val aEnteredOpen = CountDownLatch(1)
            val releaseAOpen = CountDownLatch(1)
            val aThreadRef = AtomicReference<Thread?>(null)
            val bEnteredWrite = CountDownLatch(1)
            val releaseBWrite = CountDownLatch(1)
            val sinkB = ControlledPcmSink(
                onFirstWrite = {
                    bEnteredWrite.countDown()
                    awaitUninterruptibly(releaseBWrite)
                }
            )
            val openCount = AtomicInteger(0)
            val engine1 = DesktopAudioEngine(
                ffmpegResolver = { null },
                sinkFactory = DesktopPcmSinkFactory {
                    when (openCount.getAndIncrement()) {
                        0 -> {
                            aThreadRef.set(Thread.currentThread())
                            aEnteredOpen.countDown()
                            awaitUninterruptibly(releaseAOpen)
                            null
                        }
                        else -> sinkB
                    }
                },
                prewarmFfmpegProbe = false
            )
            try {
                val aErrors = AtomicInteger(0)
                val bCompleted = AtomicInteger(0)
                val bErrors = AtomicInteger(0)
                val bDone = CountDownLatch(1)

                engine1.playFile(
                    file = wavA,
                    onPositionMs = {},
                    onCompleted = {},
                    onError = { aErrors.incrementAndGet() }
                )
                assertTrue(aEnteredOpen.await(5, TimeUnit.SECONDS))

                engine1.playFile(
                    file = wavB,
                    onPositionMs = {},
                    onCompleted = {
                        bCompleted.incrementAndGet()
                        bDone.countDown()
                    },
                    onError = {
                        bErrors.incrementAndGet()
                        bDone.countDown()
                    }
                )
                assertTrue(bEnteredWrite.await(5, TimeUnit.SECONDS))

                // Unblock A's failed open() and wait for A's thread to finish completely.
                releaseAOpen.countDown()
                val threadA = aThreadRef.get()!!
                threadA.join(5_000L)
                assertFalse(threadA.isAlive)

                assertEquals("Late open failure from A must NOT report error", 0, aErrors.get())
                assertEquals("B sink must remain open", 0, sinkB.closeCount.get())
                assertEquals(2, engine1.currentStreamChannelInfo?.sourceChannels)

                releaseBWrite.countDown()
                assertTrue(bDone.await(5, TimeUnit.SECONDS))
                assertEquals(1, bCompleted.get())
                assertEquals(0, bErrors.get())
            } finally {
                releaseAOpen.countDown()
                releaseBWrite.countDown()
                engine1.close()
            }

            // Part 2: A blocks inside sinkFactory.open() and returns a sink LATE after stop().
            val enteredOpen2 = CountDownLatch(1)
            val releaseOpen2 = CountDownLatch(1)
            val thread2Ref = AtomicReference<Thread?>(null)
            val staleSink = ControlledPcmSink()
            val engine2 = DesktopAudioEngine(
                ffmpegResolver = { null },
                sinkFactory = DesktopPcmSinkFactory {
                    thread2Ref.set(Thread.currentThread())
                    enteredOpen2.countDown()
                    awaitUninterruptibly(releaseOpen2)
                    staleSink
                },
                prewarmFfmpegProbe = false
            )
            try {
                val completed2 = AtomicInteger(0)
                val errors2 = AtomicInteger(0)
                engine2.playFile(
                    file = wavA,
                    onPositionMs = {},
                    onCompleted = { completed2.incrementAndGet() },
                    onError = { errors2.incrementAndGet() }
                )
                assertTrue(enteredOpen2.await(5, TimeUnit.SECONDS))
                engine2.stop()
                assertNull(engine2.currentStreamChannelInfo)

                releaseOpen2.countDown()
                val thread2 = thread2Ref.get()!!
                thread2.join(5_000L)
                assertFalse(thread2.isAlive)

                assertNull("Stopped engine must NOT receive stale streamInfo writeback", engine2.currentStreamChannelInfo)
                assertEquals("Stale sink opened after stop() must be closed immediately", 1, staleSink.closeCount.get())
                assertEquals(0, completed2.get())
                assertEquals(0, errors2.get())
            } finally {
                releaseOpen2.countDown()
                engine2.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun stopDuringBlockedDrainSuppressesCompletionAndClearsDiagnostics() {
        val tempDir = Files.createTempDirectory("shiori-h004-stop-drain").toFile()
        try {
            val wavA = File(tempDir, "a_mono.wav").also { writeToneWav(it, channels = 1) }

            val enteredDrain = CountDownLatch(1)
            val releaseDrain = CountDownLatch(1)
            val workerRef = AtomicReference<Thread?>(null)
            val sinkA = ControlledPcmSink(
                onDrain = {
                    workerRef.set(Thread.currentThread())
                    enteredDrain.countDown()
                    awaitUninterruptibly(releaseDrain)
                }
            )
            val engine = DesktopAudioEngine(
                ffmpegResolver = { null },
                sinkFactory = DesktopPcmSinkFactory { sinkA },
                prewarmFfmpegProbe = false
            )
            try {
                val completed = AtomicInteger(0)
                val errors = AtomicInteger(0)
                engine.playFile(
                    file = wavA,
                    onPositionMs = {},
                    onCompleted = { completed.incrementAndGet() },
                    onError = { errors.incrementAndGet() }
                )
                assertTrue(enteredDrain.await(5, TimeUnit.SECONDS))
                assertEquals(1, engine.currentStreamChannelInfo?.sourceChannels)

                engine.stop()
                assertNull(engine.currentStreamChannelInfo)

                releaseDrain.countDown()
                val worker = workerRef.get()!!
                worker.join(5_000L)
                assertFalse(worker.isAlive)

                assertEquals("Unblocking drain() after stop() must NOT emit onCompleted", 0, completed.get())
                assertEquals(0, errors.get())
                assertNull(engine.currentStreamChannelInfo)
                assertEquals(1, sinkA.closeCount.get())
            } finally {
                releaseDrain.countDown()
                engine.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ffmpegSubprocessRapidSwitchIsolatesProcessAndSinkAcrossSessions() {
        val tempDir = Files.createTempDirectory("shiori-h004-ffmpeg-switch").toFile()
        try {
            val wavA = File(tempDir, "a_mono.wav").also { writeToneWav(it, channels = 1) }
            val wavB = File(tempDir, "b_stereo.wav").also { writeToneWav(it, channels = 2) }

            val javaBin = resolveCurrentJavaExecutable()
            val shimCp = resolveShimClasspath()
            val aEnteredDrain = CountDownLatch(1)
            val releaseADrain = CountDownLatch(1)
            val aThreadRef = AtomicReference<Thread?>(null)
            val bEnteredWrite = CountDownLatch(1)
            val releaseBWrite = CountDownLatch(1)

            val sinkA = ControlledPcmSink(
                onDrain = {
                    aThreadRef.set(Thread.currentThread())
                    aEnteredDrain.countDown()
                    awaitUninterruptibly(releaseADrain)
                }
            )
            val sinkB = ControlledPcmSink(
                onFirstWrite = {
                    bEnteredWrite.countDown()
                    awaitUninterruptibly(releaseBWrite)
                }
            )
            val opens = AtomicInteger(0)
            val engine = DesktopAudioEngine(
                ffmpegResolver = { javaBin },
                ffmpegCommandBuilder = { _, file, _, _, _ ->
                    listOf(
                        javaBin,
                        "-cp",
                        shimCp,
                        FfmpegDecodeShim::class.java.name,
                        "--mode",
                        "normal",
                        file.absolutePath
                    )
                },
                sinkFactory = DesktopPcmSinkFactory {
                    if (opens.getAndIncrement() == 0) sinkA else sinkB
                },
                prewarmFfmpegProbe = false
            )
            try {
                val aCompleted = AtomicInteger(0)
                val aErrors = AtomicInteger(0)
                val bCompleted = AtomicInteger(0)
                val bErrors = AtomicInteger(0)
                val bDone = CountDownLatch(1)

                engine.playFile(
                    file = wavA,
                    onPositionMs = {},
                    onCompleted = { aCompleted.incrementAndGet() },
                    onError = { aErrors.incrementAndGet() }
                )
                assertTrue(aEnteredDrain.await(10, TimeUnit.SECONDS))
                assertEquals(DesktopDecoderBackend.FFMPEG, engine.currentStreamChannelInfo?.decoderBackend)
                assertEquals(1, engine.currentStreamChannelInfo?.sourceChannels)

                engine.playFile(
                    file = wavB,
                    onPositionMs = {},
                    onCompleted = {
                        bCompleted.incrementAndGet()
                        bDone.countDown()
                    },
                    onError = {
                        bErrors.incrementAndGet()
                        bDone.countDown()
                    }
                )
                assertTrue(bEnteredWrite.await(10, TimeUnit.SECONDS))
                assertEquals(2, engine.currentStreamChannelInfo?.sourceChannels)

                releaseADrain.countDown()
                val threadA = aThreadRef.get()!!
                threadA.join(5_000L)
                assertFalse(threadA.isAlive)

                assertEquals(0, aCompleted.get())
                assertEquals(0, aErrors.get())
                assertEquals(0, sinkB.closeCount.get())
                assertEquals(2, engine.currentStreamChannelInfo?.sourceChannels)

                releaseBWrite.countDown()
                assertTrue(bDone.await(10, TimeUnit.SECONDS))
                assertEquals(1, bCompleted.get())
                assertEquals(0, bErrors.get())
            } finally {
                releaseADrain.countDown()
                releaseBWrite.countDown()
                engine.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun controllerRejectsStaleCompletionLateOpenErrorAndSameTrackSeekCompletion() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h004-controller").toFile()
        val gatedDispatcher = GatedCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + gatedDispatcher)
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var controller: DesktopPlaybackController? = null
        var engine: DesktopAudioEngine? = null

        val releaseAll = ArrayList<CountDownLatch>()
        try {
            val wavA = File(tempDir, "track_a.wav").also { writeToneWav(it, channels = 1) }
            val wavB = File(tempDir, "track_b.wav").also { writeToneWav(it, channels = 2) }
            val wavC = File(tempDir, "track_c.wav").also { writeToneWav(it, channels = 2) }

            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = listOf(tempDir.absolutePath),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update {
                it.copy(
                    excludeUnderOneMinute = false,
                    fadePlayEnabled = false,
                    listenHistoryEnabled = false
                )
            }
            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, repoScope)

            // Sink schedule:
            // 0 (A1, initial play): reaches drain, pauses until dispatcher is held, then emits onCompleted
            //    so scope.launch { handleTrackCompleted() } is GUARANTEED queued BEFORE same-track seekTo().
            // 1 (A2, after same-track seekTo): blocks in write() until released.
            // 2 (A3 -> switch test): blocks in open() and returns null LATE after B starts.
            // 3 (B1): blocks in write() until released, then completes normally to advance ONCE to C1.
            // 4 (C1): runs to normal completion at end of queue.
            val a1EnteredDrain = CountDownLatch(1)
            val a1CanComplete = CountDownLatch(1).also { releaseAll.add(it) }
            val a2EnteredWrite = CountDownLatch(1)
            val releaseA2Write = CountDownLatch(1).also { releaseAll.add(it) }

            val a3EnteredOpen = CountDownLatch(1)
            val releaseA3Open = CountDownLatch(1).also { releaseAll.add(it) }
            val a3ThreadRef = AtomicReference<Thread?>(null)

            val b1EnteredWrite = CountDownLatch(1)
            val releaseB1Write = CountDownLatch(1).also { releaseAll.add(it) }
            val c1FinishedDrain = CountDownLatch(1)

            val sinkA1 = ControlledPcmSink(
                onDrain = {
                    a1EnteredDrain.countDown()
                    awaitUninterruptibly(a1CanComplete)
                }
            )
            val sinkA2 = ControlledPcmSink(
                onFirstWrite = {
                    a2EnteredWrite.countDown()
                    awaitUninterruptibly(releaseA2Write)
                }
            )
            val sinkB1 = ControlledPcmSink(
                onFirstWrite = {
                    b1EnteredWrite.countDown()
                    awaitUninterruptibly(releaseB1Write)
                }
            )
            val sinkC1 = ControlledPcmSink(onDrain = { c1FinishedDrain.countDown() })

            val openIdx = AtomicInteger(0)
            engine = DesktopAudioEngine(
                ffmpegResolver = { null },
                sinkFactory = DesktopPcmSinkFactory {
                    when (openIdx.getAndIncrement()) {
                        0 -> sinkA1
                        1 -> sinkA2
                        2 -> {
                            a3ThreadRef.set(Thread.currentThread())
                            a3EnteredOpen.countDown()
                            awaitUninterruptibly(releaseA3Open)
                            null
                        }
                        3 -> sinkB1
                        4 -> sinkC1
                        else -> ControlledPcmSink()
                    }
                },
                prewarmFfmpegProbe = false
            )
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope
            )
            // Drain initial collector launch tasks.
            gatedDispatcher.drainAll()

            val trackA = MediaTrack(
                id = wavA.toURI().toString(),
                uri = wavA.toURI().toString(),
                contentPath = wavA.absolutePath,
                title = "Track A",
                artist = "Artist",
                album = "Album",
                durationMs = 1_000L
            )
            val trackB = MediaTrack(
                id = wavB.toURI().toString(),
                uri = wavB.toURI().toString(),
                contentPath = wavB.absolutePath,
                title = "Track B",
                artist = "Artist",
                album = "Album",
                durationMs = 1_000L
            )
            val trackC = MediaTrack(
                id = wavC.toURI().toString(),
                uri = wavC.toURI().toString(),
                contentPath = wavC.absolutePath,
                title = "Track C",
                artist = "Artist",
                album = "Album",
                durationMs = 1_000L
            )
            val queue = listOf(trackA, trackB, trackC)

            // 1. Same-track seekTo while A1's onCompleted coroutine is ALREADY queued on scope.
            controller.playTrack(trackA, queue)
            assertTrue("A1 must reach drain", a1EnteredDrain.await(5, TimeUnit.SECONDS))
            gatedDispatcher.hold()
            val completionQueued = gatedDispatcher.expectNextEnqueued()
            a1CanComplete.countDown()
            assertTrue("A1 onCompleted must be queued in controller scope", completionQueued.await(5, TimeUnit.SECONDS))

            // Seek on the EXACT SAME track A BEFORE A1's queued completion runs.
            controller.seekTo(100L)
            assertTrue("A2 must open and start writing", a2EnteredWrite.await(5, TimeUnit.SECONDS))

            // Now flush the queued A1 onCompleted coroutine: it MUST be ignored!
            gatedDispatcher.releaseAndDrain()
            assertEquals("Stale same-track seek completion must NOT skip to B", trackA.uri, controller.state.value.currentTrack?.uri)
            assertTrue("Same-track seek must remain playing", controller.state.value.isPlaying)
            assertNull(controller.lastError.value)
            assertEquals("A2 sink must remain open", 0, sinkA2.closeCount.get())

            // 2. Late sink open failure on A3 after switching to B1 must NOT pause B1 or set lastError.
            releaseA2Write.countDown()
            controller.playTrack(trackA, queue)
            assertTrue("A3 must enter open()", a3EnteredOpen.await(5, TimeUnit.SECONDS))

            controller.skipToQueueIndex(1)
            assertTrue("B1 must open and enter write()", b1EnteredWrite.await(5, TimeUnit.SECONDS))
            assertEquals(trackB.uri, controller.state.value.currentTrack?.uri)
            assertTrue(controller.state.value.isPlaying)

            releaseA3Open.countDown()
            val a3Thread = a3ThreadRef.get()!!
            a3Thread.join(5_000L)
            assertFalse(a3Thread.isAlive)
            gatedDispatcher.drainAll()

            assertEquals("Late open failure from A3 must NOT change track", trackB.uri, controller.state.value.currentTrack?.uri)
            assertTrue("Late open failure from A3 must NOT pause B1", controller.state.value.isPlaying)
            assertNull("Late open failure from A3 must NOT pollute lastError", controller.lastError.value)
            assertEquals("B1 sink must NOT be closed", 0, sinkB1.closeCount.get())
            assertEquals(2, engine.currentStreamChannelInfo?.sourceChannels)

            // 3. Release B1 to complete normally -> advances ONCE to C1, then C1 ends queue cleanly.
            val c1CompleteLatch = CountDownLatch(1)
            releaseB1Write.countDown()
            assertTrue("B1 completion must advance once to C1", c1FinishedDrain.await(5, TimeUnit.SECONDS))

            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < deadline) {
                gatedDispatcher.drainAll()
                if (controller.state.value.currentTrack?.uri == trackC.uri && !controller.state.value.isPlaying) {
                    c1CompleteLatch.countDown()
                    break
                }
                Thread.yield()
            }
            assertTrue("Queue must finish cleanly on C1", c1CompleteLatch.await(1, TimeUnit.SECONDS))
            assertEquals(RepeatMode.OFF, controller.state.value.repeatMode)
            assertEquals(trackC.uri, controller.state.value.currentTrack?.uri)
            assertFalse(controller.state.value.isPlaying)
            assertNull(controller.lastError.value)
            assertEquals("Exactly 5 sink opens (A1, A2, A3-fail, B1, C1) expected", 5, openIdx.get())
        } finally {
            releaseAll.forEach { it.countDown() }
            gatedDispatcher.releaseAndDrain()
            controller?.close()
            engine?.close()
            scope.coroutineContext[Job]?.cancel()
            repoScope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    private fun awaitUninterruptibly(latch: CountDownLatch) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (true) {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0L) return
            try {
                if (latch.await(remaining, TimeUnit.NANOSECONDS)) return
            } catch (_: InterruptedException) {
                // Keep blocking until test explicitly releases the barrier.
            }
        }
    }

    private fun writeToneWav(file: File, channels: Int, sampleRate: Int = 48_000, durationMs: Int = 120) {
        val totalFrames = (sampleRate * durationMs) / 1000
        val frameSize = channels * 2
        val bytes = ByteArray(totalFrames * frameSize)
        var offset = 0
        for (frame in 0 until totalFrames) {
            val sample = (12_000.0 * sin(2.0 * PI * 440.0 * frame / sampleRate)).roundToInt().coerceIn(-32768, 32767)
            for (ch in 0 until channels) {
                bytes[offset] = (sample and 0xFF).toByte()
                bytes[offset + 1] = ((sample shr 8) and 0xFF).toByte()
                offset += 2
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

    private class ControlledPcmSink(
        private val onFirstWrite: (() -> Unit)? = null,
        private val onDrain: (() -> Unit)? = null
    ) : DesktopPcmSink {
        val closeCount = AtomicInteger(0)
        private val firstWriteDone = AtomicInteger(0)

        override fun start() = Unit

        override fun write(buffer: ByteArray, offset: Int, length: Int): Int {
            if (firstWriteDone.compareAndSet(0, 1)) {
                onFirstWrite?.invoke()
            }
            return length
        }

        override fun stop() = Unit

        override fun drain() {
            onDrain?.invoke()
        }

        override fun flush() = Unit

        override fun close() {
            closeCount.incrementAndGet()
        }
    }

    /**
     * Minimal deterministic dispatcher that can hold queued coroutines on demand so tests can
     * verify controller callback guards when an async `onCompleted` launch is already queued
     * before `seekTo` / track switch executes.
     */
    private class GatedCoroutineDispatcher : CoroutineDispatcher() {
        private val queue = ConcurrentLinkedQueue<Runnable>()
        @Volatile
        private var holding = false
        private val nextEnqueueLatch = AtomicReference<CountDownLatch?>(null)

        fun hold() {
            holding = true
        }

        fun expectNextEnqueued(): CountDownLatch {
            val latch = CountDownLatch(1)
            nextEnqueueLatch.set(latch)
            return latch
        }

        fun releaseAndDrain() {
            holding = false
            drainAll()
        }

        fun drainAll() {
            while (true) {
                val task = queue.poll() ?: break
                task.run()
            }
        }

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (holding) {
                queue.add(block)
                nextEnqueueLatch.getAndSet(null)?.countDown()
            } else {
                queue.add(block)
                drainAll()
            }
        }
    }
}
