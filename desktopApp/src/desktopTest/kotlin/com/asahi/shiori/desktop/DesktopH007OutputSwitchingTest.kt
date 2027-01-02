package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopAudioOutputCatalog
import com.asahi.shiori.desktop.audio.DesktopAudioOutputProvider
import com.asahi.shiori.desktop.audio.DesktopAudioSinkProvider
import com.asahi.shiori.desktop.audio.DesktopOutputNoticeKind
import com.asahi.shiori.desktop.audio.DesktopPcmSink
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.audio.RawAudioOutputDescriptor
import com.asahi.shiori.desktop.audio.ResolvedDesktopOutput
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import com.asahi.shiori.playback.OutputResult
import com.asahi.shiori.playback.OutputSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * H007 deterministic concurrency tests covering targeted desktop output routing, switching,
 * rapid A->B->C superseding, open failures, hot-unplug pause/notice protection, and clean release.
 */
class DesktopH007OutputSwitchingTest {

    @Test
    fun selectOutputWhileIdleAndPausedVerifiesTargetWithoutStartingAudioAndMapsResults() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-idle-paused").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val openLog = CopyOnWriteArrayList<String>()
        val failTargetIds = mutableSetOf<String>()
        val createdSinks = CopyOnWriteArrayList<TrackingPcmSink>()

        val dacA = RawAudioOutputDescriptor(name = "USB DAC A", description = "hw:1,0", supportsPlayback = true)
        val dacB = RawAudioOutputDescriptor(name = "USB DAC B", description = "hw:2,0", supportsPlayback = true)
        var availableDescriptors = listOf(dacA, dacB)
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { availableDescriptors })

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink? {
                val key = targetOutput?.device?.id ?: "SYSTEM_DEFAULT"
                openLog.add(key)
                if (key in failTargetIds) return null
                return TrackingPcmSink(targetKey = key).also { createdSinks.add(it) }
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav1 = File(tempDir, "t1.wav").also { writeToneWav(it, durationMs = 600) }
            val wav2 = File(tempDir, "t2.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog,
                outputMonitorIntervalMs = 0L
            )

            // 1. DIRECT capability exposed, but activeDeviceId stays null until explicitly confirmed.
            val initial = controller.audioOutput.value
            assertEquals(OutputSelection.DIRECT, initial.selection)
            assertEquals(2, initial.devices.size)
            assertNull(initial.activeDeviceId)
            assertFalse(initial.isSwitching)
            assertFalse(controller.isOutputMonitorActiveForTest)

            val idA = initial.devices[0].id
            val idB = initial.devices[1].id

            // 2. Idle select -> probes target and closes immediately without playing.
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(idA))
            assertEquals(idA, controller.audioOutput.value.activeDeviceId)
            assertFalse(controller.audioOutput.value.isSwitching)
            assertFalse(controller.state.value.isPlaying)
            assertTrue("Idle probe sink must be closed", createdSinks.last().closeCount.get() >= 1)
            assertEquals("Idle probe sink must never start", 0, createdSinks.last().startCount.get())

            // 3. Selecting a missing device returns DEVICE_GONE and keeps A confirmed.
            assertEquals(OutputResult.DEVICE_GONE, controller.selectOutput("desktop-out-missing"))
            assertEquals(idA, controller.audioOutput.value.activeDeviceId)
            assertFalse(controller.audioOutput.value.isSwitching)
            assertEquals(DesktopOutputNoticeKind.DEVICE_GONE, controller.outputNotice.value?.kind)

            // 4. Selecting B when open fails returns FAILED, sets notice, resets isSwitching, keeps A.
            failTargetIds.add(idB)
            assertEquals(OutputResult.FAILED, controller.selectOutput(idB))
            assertEquals(idA, controller.audioOutput.value.activeDeviceId)
            assertFalse(controller.audioOutput.value.isSwitching)
            assertEquals(DesktopOutputNoticeKind.SWITCH_FAILED, controller.outputNotice.value?.kind)
            assertNotNull(controller.lastError.value)
            failTargetIds.clear()

            // 5. Selecting null (system default) succeeds with activeDeviceId = null (unknown physical route).
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(null))
            assertNull(controller.audioOutput.value.activeDeviceId)
            assertNull(controller.preferredOutputId)
            assertNull(controller.outputNotice.value)

            // 6. Load queue, pause, then select B while paused -> preserves queue/position/pause intent.
            val track1 = makeTrack(wav1, "Track 1", 600L)
            val track2 = makeTrack(wav2, "Track 2", 600L)
            controller.playTrack(track1, listOf(track1, track2))
            controller.pause()
            controller.seekTo(200L)
            val opensBeforePausedSelect = openLog.size

            assertEquals(OutputResult.SUCCESS, controller.selectOutput(idB))
            assertEquals(idB, controller.audioOutput.value.activeDeviceId)
            assertFalse("Selecting while paused must keep paused", controller.state.value.isPlaying)
            assertEquals(200L, controller.positionMs.value)
            assertEquals(0, controller.state.value.currentIndex)
            assertEquals(listOf(track1.uri, track2.uri), controller.state.value.queue.map { it.uri })
            assertTrue(openLog.size > opensBeforePausedSelect)
            assertEquals(idB, openLog.last())
            assertEquals(0, createdSinks.last().startCount.get())

            // 7. Resuming play opens directly on B.
            val bPlayStarted = CountDownLatch(1)
            val releaseBPlay = CountDownLatch(1)
            // Next play uses sinkProvider; verify openLog records idB on play().
            val opensBeforePlay = openLog.size
            controller.play()
            awaitCondition(5_000L) { openLog.size > opensBeforePlay && createdSinks.last().startCount.get() > 0 }
            assertEquals(idB, openLog.last())
            assertEquals(idB, controller.audioOutput.value.activeDeviceId)
            bPlayStarted.countDown()
            releaseBPlay.countDown()
        } finally {
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun switchOutputWhilePlayingPreservesQueuePositionAndHistoryWithoutDoubleAudioOrSkip() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-playing-switch").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val activeStartedCount = AtomicInteger(0)
        val maxConcurrentStarted = AtomicInteger(0)
        val clockMs = AtomicLong(1_000L)

        val dacA = RawAudioOutputDescriptor(name = "DAC A", description = "hw:1,0", supportsPlayback = true)
        val dacB = RawAudioOutputDescriptor(name = "DAC B", description = "hw:2,0", supportsPlayback = true)
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { listOf(dacA, dacB) })

        val aWroteFirstChunk = CountDownLatch(1)
        val releaseASink = CountDownLatch(1)
        val bStarted = CountDownLatch(1)
        val releaseBSink = CountDownLatch(1)
        val defaultStarted = CountDownLatch(1)
        val releaseDefaultSink = CountDownLatch(1)

        var sinkA: TrackingPcmSink? = null
        var sinkB: TrackingPcmSink? = null

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink {
                val id = targetOutput?.device?.id
                return when {
                    id == null -> TrackingPcmSink(
                        targetKey = "DEFAULT",
                        activeCounter = activeStartedCount,
                        maxConcurrent = maxConcurrentStarted,
                        onFirstWrite = {
                            defaultStarted.countDown()
                            awaitLatch(releaseDefaultSink)
                        }
                    )
                    sinkA == null -> TrackingPcmSink(
                        targetKey = id,
                        activeCounter = activeStartedCount,
                        maxConcurrent = maxConcurrentStarted,
                        blockOnWriteNumber = 2,
                        onFirstWrite = {
                            aWroteFirstChunk.countDown()
                            awaitLatch(releaseASink)
                        }
                    ).also { sinkA = it }
                    else -> TrackingPcmSink(
                        targetKey = id,
                        activeCounter = activeStartedCount,
                        maxConcurrent = maxConcurrentStarted,
                        onFirstWrite = {
                            bStarted.countDown()
                            awaitLatch(releaseBSink)
                        }
                    ).also { sinkB = it }
                }
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav1 = File(tempDir, "song1.wav").also { writeToneWav(it, durationMs = 600) }
            val wav2 = File(tempDir, "song2.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            store.update {
                it.copy(
                    listenHistoryEnabled = true,
                    historyMinDurationSec = 0,
                    historyMinRatioPercent = 0,
                    fadePlayEnabled = false
                )
            }
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                elapsedClockMs = { clockMs.getAndAdd(1_000L) },
                outputCatalog = catalog,
                outputMonitorIntervalMs = 5_000L
            )

            val idA = controller.audioOutput.value.devices[0].id
            val idB = controller.audioOutput.value.devices[1].id
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(idA))
            // Reset sinkA after idle probe
            sinkA = null

            val track1 = makeTrack(wav1, "Song 1", 600L)
            val track2 = makeTrack(wav2, "Song 2", 600L)
            controller.playTrack(track1, listOf(track1, track2))
            assertTrue("A must start writing PCM", aWroteFirstChunk.await(5, TimeUnit.SECONDS))
            awaitCondition(5_000L) { controller.positionMs.value > 0L }
            val posBeforeSwitch = controller.positionMs.value
            assertTrue("Hot-unplug monitor must run while playing on specific device", controller.isOutputMonitorActiveForTest)

            // Switch from A -> B while playing.
            val switchResult = controller.selectOutput(idB)
            assertEquals(OutputResult.SUCCESS, switchResult)
            assertTrue("B must start writing PCM", bStarted.await(5, TimeUnit.SECONDS))
            assertEquals(idB, controller.audioOutput.value.activeDeviceId)
            assertFalse(controller.audioOutput.value.isSwitching)
            assertTrue(controller.state.value.isPlaying)
            assertEquals("Must not skip to next track", 0, controller.state.value.currentIndex)
            assertEquals(track1.uri, controller.state.value.currentTrack?.uri)
            assertEquals(listOf(track1.uri, track2.uri), controller.state.value.queue.map { it.uri })
            assertTrue("Position must not reset behind pre-switch position", controller.positionMs.value >= posBeforeSwitch)
            assertTrue("Old sink A must be closed", (sinkA?.closeCount?.get() ?: 0) >= 1)
            assertEquals("Strictly zero double-audio allowed", 1, maxConcurrentStarted.get())
            assertTrue("Monitor stays active on specific device B", controller.isOutputMonitorActiveForTest)

            // Switch from B -> System Default (null) while playing.
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(null))
            assertTrue("System default sink must start", defaultStarted.await(5, TimeUnit.SECONDS))
            assertNull("System default activeDeviceId must remain null", controller.audioOutput.value.activeDeviceId)
            assertFalse("Monitor must stop when following system default", controller.isOutputMonitorActiveForTest)
            assertEquals("Still zero double-audio allowed", 1, maxConcurrentStarted.get())
            assertEquals("Track must remain Song 1", track1.uri, controller.state.value.currentTrack?.uri)
            assertTrue("Listening history must not duplicate on output switch", repo.recentlyPlayed.value.size <= 1)
        } finally {
            releaseASink.countDown()
            releaseBSink.countDown()
            releaseDefaultSink.countDown()
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rapidOutputSwitchAToBToCWithBlockingSinkSupersedesBClosesLeakedSinkAndCommitsC() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-rapid-abc").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val dacA = RawAudioOutputDescriptor(name = "Device A", description = "hw:1,0", supportsPlayback = true)
        val dacB = RawAudioOutputDescriptor(name = "Device B", description = "hw:2,0", supportsPlayback = true)
        val dacC = RawAudioOutputDescriptor(name = "Device C", description = "hw:3,0", supportsPlayback = true)
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { listOf(dacA, dacB, dacC) })

        val aWriting = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        val bEnteredOpen = CountDownLatch(1)
        val releaseBOpen = CountDownLatch(1)
        val cWriting = CountDownLatch(1)
        val releaseC = CountDownLatch(1)

        var sinkB: TrackingPcmSink? = null
        var sinkC: TrackingPcmSink? = null
        var idBRef = ""
        var idCRef = ""
        var initialAOpened = AtomicBoolean(false)

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink {
                val id = targetOutput?.device?.id ?: "DEFAULT"
                return when (id) {
                    idBRef -> {
                        bEnteredOpen.countDown()
                        awaitLatch(releaseBOpen)
                        TrackingPcmSink(targetKey = id).also { sinkB = it }
                    }
                    idCRef -> {
                        TrackingPcmSink(
                            targetKey = id,
                            onFirstWrite = {
                                cWriting.countDown()
                                awaitLatch(releaseC)
                            }
                        ).also { sinkC = it }
                    }
                    else -> {
                        if (initialAOpened.compareAndSet(false, true)) {
                            // Idle probe for A
                            TrackingPcmSink(targetKey = id)
                        } else {
                            TrackingPcmSink(
                                targetKey = id,
                                onFirstWrite = {
                                    aWriting.countDown()
                                    awaitLatch(releaseA)
                                }
                            )
                        }
                    }
                }
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav = File(tempDir, "song.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog,
                outputMonitorIntervalMs = 0L
            )
            val idA = controller.audioOutput.value.devices[0].id
            idBRef = controller.audioOutput.value.devices[1].id
            idCRef = controller.audioOutput.value.devices[2].id

            assertEquals(OutputResult.SUCCESS, controller.selectOutput(idA))
            controller.playTrack(makeTrack(wav, "Song", 600L))
            assertTrue(aWriting.await(5, TimeUnit.SECONDS))

            // Launch B which blocks in open(B).
            val switchB = async(Dispatchers.Default) { controller.selectOutput(idBRef) }
            assertTrue("B must enter blocked open()", bEnteredOpen.await(5, TimeUnit.SECONDS))
            assertTrue("isSwitching must be true while B is in flight", controller.audioOutput.value.isSwitching)

            // Rapidly supersede with C while B is still blocked!
            val resC = controller.selectOutput(idCRef)
            assertEquals(OutputResult.SUCCESS, resC)
            assertTrue("C must start playing", cWriting.await(5, TimeUnit.SECONDS))
            assertEquals(idCRef, controller.audioOutput.value.activeDeviceId)
            assertFalse("isSwitching must reset once latest switch C finishes", controller.audioOutput.value.isSwitching)

            // Release B late -> B must NOT overwrite C, must close sinkB, and must never start sinkB!
            releaseBOpen.countDown()
            val resB = switchB.await()
            assertEquals("Superseded B must not report SUCCESS", OutputResult.FAILED, resB)
            assertNotNull(sinkB)
            assertTrue("Late sinkB must be closed immediately", sinkB!!.closeCount.get() >= 1)
            assertEquals("Late sinkB must NEVER start audio", 0, sinkB!!.startCount.get())
            assertEquals("Active device must remain C", idCRef, controller.audioOutput.value.activeDeviceId)
            assertFalse(controller.audioOutput.value.isSwitching)
            assertEquals("Sink C must still be open and active", 0, sinkC!!.closeCount.get())
        } finally {
            releaseBOpen.countDown()
            releaseA.countDown()
            releaseC.countDown()
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun targetOpenFailureKeepsReliableOldOutputOrPausesWhenOldOutputIsUnreliable() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-open-fail").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        val dacA = RawAudioOutputDescriptor(name = "DAC A", description = "hw:1,0", supportsPlayback = true)
        val dacB = RawAudioOutputDescriptor(name = "DAC B", description = "hw:2,0", supportsPlayback = true)
        var currentDescriptors = listOf(dacA, dacB)
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { currentDescriptors })

        val aWriting = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        var sinkA: TrackingPcmSink? = null
        var idBRef = ""
        val probeDone = AtomicBoolean(false)

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink? {
                val id = targetOutput?.device?.id ?: "DEFAULT"
                if (id == idBRef) return null // Always fail opening B
                if (probeDone.compareAndSet(false, true)) {
                    return TrackingPcmSink(targetKey = id)
                }
                return TrackingPcmSink(
                    targetKey = id,
                    onFirstWrite = {
                        aWriting.countDown()
                        awaitLatch(releaseA)
                    }
                ).also { sinkA = it }
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav = File(tempDir, "song.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog,
                outputMonitorIntervalMs = 0L
            )
            val idA = controller.audioOutput.value.devices[0].id
            idBRef = controller.audioOutput.value.devices[1].id

            assertEquals(OutputResult.SUCCESS, controller.selectOutput(idA))
            controller.playTrack(makeTrack(wav, "Song", 600L))
            assertTrue(aWriting.await(5, TimeUnit.SECONDS))

            // Case 1: B fails to open while old output A is still present and reliable -> keep A playing!
            assertEquals(OutputResult.FAILED, controller.selectOutput(idBRef))
            assertTrue("Reliable old output A must keep playing", controller.state.value.isPlaying)
            assertEquals(idA, controller.audioOutput.value.activeDeviceId)
            assertEquals(0, sinkA!!.closeCount.get())
            assertFalse(controller.audioOutput.value.isSwitching)
            assertEquals(DesktopOutputNoticeKind.SWITCH_FAILED, controller.outputNotice.value?.kind)

            // Case 2: Old output A is ALSO gone when B fails to open -> must pause safely!
            currentDescriptors = listOf(dacB)
            assertEquals(OutputResult.FAILED, controller.selectOutput(idBRef))
            assertFalse("Unreliable old output must pause safely", controller.state.value.isPlaying)
            assertNull(controller.audioOutput.value.activeDeviceId)
            assertTrue("Old sink A must be closed", sinkA!!.closeCount.get() >= 1)
            assertFalse(controller.audioOutput.value.isSwitching)
            assertNotNull(controller.outputNotice.value)
        } finally {
            releaseA.countDown()
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun selectedDeviceDisappearancePausesSafelyEmitsNoticeRefusesSpeakerFallbackAndDoesNotAutoPlayOnReplug() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-unplug").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val usbDac = RawAudioOutputDescriptor(name = "USB Audio DAC", description = "hw:1,0", supportsPlayback = true)
        val builtIn = RawAudioOutputDescriptor(name = "Built-in Speakers", description = "hw:0,0", supportsPlayback = true)
        val currentDescriptors = AtomicReference(listOf(usbDac, builtIn))
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { currentDescriptors.get() })

        val openedTargets = CopyOnWriteArrayList<String>()
        val usbWriting = CountDownLatch(1)
        val releaseUsb = CountDownLatch(1)
        val probeDone = AtomicBoolean(false)
        var usbSink: TrackingPcmSink? = null

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink {
                val id = targetOutput?.device?.id ?: "SYSTEM_DEFAULT"
                openedTargets.add(id)
                if (probeDone.compareAndSet(false, true)) {
                    return TrackingPcmSink(targetKey = id)
                }
                return TrackingPcmSink(
                    targetKey = id,
                    onFirstWrite = {
                        usbWriting.countDown()
                        awaitLatch(releaseUsb)
                    }
                ).also { usbSink = it }
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav1 = File(tempDir, "s1.wav").also { writeToneWav(it, durationMs = 600) }
            val wav2 = File(tempDir, "s2.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog,
                outputMonitorIntervalMs = 25L
            )
            val usbId = controller.audioOutput.value.devices[0].id
            val speakerId = controller.audioOutput.value.devices[1].id

            assertEquals(OutputResult.SUCCESS, controller.selectOutput(usbId))
            controller.playTrack(
                makeTrack(wav1, "Track 1", 600L),
                listOf(makeTrack(wav1, "Track 1", 600L), makeTrack(wav2, "Track 2", 600L))
            )
            assertTrue(usbWriting.await(5, TimeUnit.SECONDS))
            assertTrue(controller.isOutputMonitorActiveForTest)

            // Simulate hot-unplug of USB DAC (only Built-in Speakers remain) while output sheet is closed.
            currentDescriptors.set(listOf(builtIn))

            // Hot-unplug monitor detects disappearance, pauses playback, and emits observable notice.
            awaitCondition(5_000L) {
                !controller.state.value.isPlaying &&
                    controller.outputNotice.value?.kind == DesktopOutputNoticeKind.DEVICE_DISCONNECTED
            }
            assertNull("Disconnected device must clear activeDeviceId", controller.audioOutput.value.activeDeviceId)
            assertEquals("USB Audio DAC", controller.outputNotice.value?.deviceName)
            assertEquals(usbId, controller.outputNotice.value?.deviceId)
            assertNotNull("lastError must surface disconnect even with sheet closed", controller.lastError.value)
            assertEquals("Must not accidentally skip to Track 2", 0, controller.state.value.currentIndex)
            assertFalse("Must never fall back to Built-in Speakers", openedTargets.contains(speakerId))
            assertFalse("Must never fall back to SYSTEM_DEFAULT", openedTargets.contains("SYSTEM_DEFAULT"))
            assertTrue("USB sink must be closed", usbSink!!.closeCount.get() >= 1)
            awaitCondition(5_000L) { !controller.isOutputMonitorActiveForTest }

            // Pressing play() while USB DAC is still unplugged must refuse silent speaker fallback.
            val opensBeforePlay = openedTargets.size
            controller.play()
            assertFalse(controller.state.value.isPlaying)
            assertEquals("No fallback sink may be opened", opensBeforePlay, openedTargets.size)

            // Re-plug USB DAC -> MUST NOT auto-play!
            currentDescriptors.set(listOf(usbDac, builtIn))
            val refreshed = controller.refreshAudioOutputs()
            assertTrue("Re-plugged USB DAC restores its runtime ID", refreshed.devices.any { it.id == usbId })
            assertFalse("Re-plug must NEVER auto-resume playback", controller.state.value.isPlaying)
        } finally {
            releaseUsb.countDown()
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun pauseOrSeekDuringBlockedSwitchAndCloseReleaseResourcesCleanly() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-pause-seek-close").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val dacA = RawAudioOutputDescriptor(name = "DAC A", description = "hw:1,0", supportsPlayback = true)
        val dacB = RawAudioOutputDescriptor(name = "DAC B", description = "hw:2,0", supportsPlayback = true)
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { listOf(dacA, dacB) })

        val aWriting = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        var bOpenEntered = CountDownLatch(1)
        var bOpenRelease = CountDownLatch(1)
        var bWriting = CountDownLatch(1)
        val releaseBWrite = CountDownLatch(1)
        var lastSinkB: TrackingPcmSink? = null
        var idBRef = ""
        val probeA = AtomicBoolean(false)

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink {
                val id = targetOutput?.device?.id ?: "DEFAULT"
                if (id == idBRef) {
                    bOpenEntered.countDown()
                    awaitLatch(bOpenRelease)
                    return TrackingPcmSink(
                        targetKey = id,
                        onFirstWrite = {
                            bWriting.countDown()
                            awaitLatch(releaseBWrite)
                        }
                    ).also { lastSinkB = it }
                }
                if (probeA.compareAndSet(false, true)) {
                    return TrackingPcmSink(targetKey = id)
                }
                return TrackingPcmSink(
                    targetKey = id,
                    onFirstWrite = {
                        aWriting.countDown()
                        awaitLatch(releaseA)
                    }
                )
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav = File(tempDir, "song.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog,
                outputMonitorIntervalMs = 5_000L
            )
            val idA = controller.audioOutput.value.devices[0].id
            idBRef = controller.audioOutput.value.devices[1].id

            // --- Subcase 1: Seek during blocked switch A -> B ---
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(idA))
            controller.playTrack(makeTrack(wav, "Song", 600L))
            assertTrue(aWriting.await(5, TimeUnit.SECONDS))

            val seekSwitch = async(Dispatchers.Default) { controller.selectOutput(idBRef) }
            assertTrue(bOpenEntered.await(5, TimeUnit.SECONDS))
            controller.seekTo(250L)
            bOpenRelease.countDown()
            assertEquals(OutputResult.SUCCESS, seekSwitch.await())
            assertTrue("B must start after seek-during-switch", bWriting.await(5, TimeUnit.SECONDS))
            assertEquals(idBRef, controller.audioOutput.value.activeDeviceId)
            assertTrue(controller.state.value.isPlaying)
            assertTrue("Position must honor seek(250ms)", controller.positionMs.value >= 250L)

            // --- Subcase 2: Pause during blocked switch back to A -> B ---
            bOpenEntered = CountDownLatch(1)
            bOpenRelease = CountDownLatch(1)
            bWriting = CountDownLatch(1)
            // First switch quickly to system default so B is not a fast-path no-op.
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(null))

            val pauseSwitch = async(Dispatchers.Default) { controller.selectOutput(idBRef) }
            assertTrue(bOpenEntered.await(5, TimeUnit.SECONDS))
            controller.pause()
            bOpenRelease.countDown()
            assertEquals(OutputResult.SUCCESS, pauseSwitch.await())
            assertEquals(idBRef, controller.audioOutput.value.activeDeviceId)
            assertFalse("Pause intent during switch MUST be preserved", controller.state.value.isPlaying)
            assertEquals("Paused switch must NOT start audio on sinkB", 0, lastSinkB!!.startCount.get())
            assertTrue("Paused switch must close probed sinkB", lastSinkB!!.closeCount.get() >= 1)

            // --- Subcase 3: close() during blocked switch releases sink & resets isSwitching ---
            bOpenEntered = CountDownLatch(1)
            bOpenRelease = CountDownLatch(1)
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(null))
            val closeSwitch = async(Dispatchers.Default) { controller.selectOutput(idBRef) }
            assertTrue(bOpenEntered.await(5, TimeUnit.SECONDS))
            assertTrue(controller.audioOutput.value.isSwitching)

            controller.close()
            assertFalse("close() must reset isSwitching", controller.audioOutput.value.isSwitching)
            assertFalse("close() must cancel output monitor", controller.isOutputMonitorActiveForTest)

            bOpenRelease.countDown()
            assertEquals(OutputResult.FAILED, closeSwitch.await())
            assertTrue("Late sink opened after close() must be closed", lastSinkB!!.closeCount.get() >= 1)
            assertEquals(0, lastSinkB!!.startCount.get())
        } finally {
            bOpenRelease.countDown()
            releaseA.countDown()
            releaseBWrite.countDown()
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun runtimeSinkWriteFailureOnRemovedDevicePausesWithoutSkippingAndEmitsDisconnectNotice() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h007-write-fail").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        val usbDac = RawAudioOutputDescriptor(name = "USB DAC", description = "hw:1,0", supportsPlayback = true)
        val currentDescriptors = AtomicReference(listOf(usbDac))
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { currentDescriptors.get() })
        val probeDone = AtomicBoolean(false)

        val sinkProvider = object : DesktopAudioSinkProvider {
            override fun open(format: AudioFormat, targetOutput: ResolvedDesktopOutput?): DesktopPcmSink {
                val id = targetOutput?.device?.id ?: "DEFAULT"
                if (probeDone.compareAndSet(false, true)) {
                    return TrackingPcmSink(targetKey = id)
                }
                return TrackingPcmSink(
                    targetKey = id,
                    onFirstWrite = {
                        currentDescriptors.set(emptyList())
                        throw IllegalStateException("Audio line disconnected")
                    }
                )
            }
        }

        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = sinkProvider,
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val wav1 = File(tempDir, "w1.wav").also { writeToneWav(it, durationMs = 600) }
            val wav2 = File(tempDir, "w2.wav").also { writeToneWav(it, durationMs = 600) }
            val (store, scanner, repo) = createTestFixture(tempDir, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog,
                outputMonitorIntervalMs = 0L
            )
            val usbId = controller.audioOutput.value.devices[0].id
            assertEquals(OutputResult.SUCCESS, controller.selectOutput(usbId))
            val track1 = makeTrack(wav1, "Track 1", 600L)
            val track2 = makeTrack(wav2, "Track 2", 600L)
            controller.playTrack(track1, listOf(track1, track2))

            awaitCondition(5_000L) {
                !controller.state.value.isPlaying &&
                    controller.outputNotice.value?.kind == DesktopOutputNoticeKind.DEVICE_DISCONNECTED
            }
            assertNull(controller.audioOutput.value.activeDeviceId)
            assertEquals("Must NOT skip to Track 2 on output failure", 0, controller.state.value.currentIndex)
            assertNotNull(controller.lastError.value)
        } finally {
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }

    private fun createTestFixture(
        tempDir: File,
        scope: CoroutineScope
    ): Triple<DesktopSettingsStore, DesktopAudioScanner, DesktopLibraryRepository> {
        val store = DesktopSettingsStore(
            file = File(tempDir, "settings.json"),
            initialDefaultFolders = emptyList(),
            credentialStore = InMemorySessionCredentialStore()
        )
        runBlocking {
            store.update {
                it.copy(
                    replayGainMode = ReplayGainMode.OFF,
                    excludeUnderOneMinute = false,
                    fadePlayEnabled = false,
                    listenHistoryEnabled = false
                )
            }
        }
        val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
        val repo = DesktopLibraryRepository(store, scanner, scope)
        return Triple(store, scanner, repo)
    }

    private fun makeTrack(file: File, title: String, durationMs: Long): MediaTrack = MediaTrack(
        id = file.toURI().toString(),
        uri = file.toURI().toString(),
        title = title,
        artist = "Test Artist",
        album = "Test Album",
        durationMs = durationMs,
        contentPath = file.absolutePath
    )

    private class TrackingPcmSink(
        val targetKey: String,
        private val activeCounter: AtomicInteger? = null,
        private val maxConcurrent: AtomicInteger? = null,
        private val blockOnWriteNumber: Int = 1,
        private val onFirstWrite: (() -> Unit)? = null
    ) : DesktopPcmSink {
        val startCount = AtomicInteger(0)
        val writeCount = AtomicInteger(0)
        val closeCount = AtomicInteger(0)
        private val startedFlag = AtomicBoolean(false)
        @Volatile
        private var openFlag = true

        override val isOpen: Boolean
            get() = openFlag

        override fun start() {
            startCount.incrementAndGet()
            if (startedFlag.compareAndSet(false, true) && activeCounter != null && maxConcurrent != null) {
                val now = activeCounter.incrementAndGet()
                maxConcurrent.accumulateAndGet(now, ::maxOf)
            }
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int): Int {
            val n = writeCount.incrementAndGet()
            if (n == blockOnWriteNumber) {
                onFirstWrite?.invoke()
            }
            return length
        }

        override fun stop() {
            if (startedFlag.compareAndSet(true, false)) {
                activeCounter?.decrementAndGet()
            }
        }

        override fun drain() = Unit

        override fun flush() = Unit

        override fun close() {
            openFlag = false
            stop()
            closeCount.incrementAndGet()
        }
    }

    private fun awaitLatch(latch: CountDownLatch) {
        try {
            latch.await(10, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun awaitCondition(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadline) {
            if (predicate()) return
            Thread.sleep(10L)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    private fun writeToneWav(file: File, durationMs: Int, sampleRate: Int = 8_000, channels: Int = 1) {
        val frameCount = (sampleRate * durationMs) / 1000
        val pcm = ByteArray(frameCount * channels * 2)
        var offset = 0
        for (i in 0 until frameCount) {
            val sample = (sin(2.0 * PI * 440.0 * i / sampleRate) * 12_000.0).roundToInt().toShort()
            for (ch in 0 until channels) {
                pcm[offset++] = (sample.toInt() and 0xFF).toByte()
                pcm[offset++] = ((sample.toInt() ushr 8) and 0xFF).toByte()
            }
        }
        val format = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            sampleRate.toFloat(),
            16,
            channels,
            channels * 2,
            sampleRate.toFloat(),
            false
        )
        AudioInputStream(ByteArrayInputStream(pcm), format, frameCount.toLong()).use { ais ->
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file)
        }
    }
}
