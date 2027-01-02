package com.asahi.shiori.desktop

import com.asahi.shiori.desktop.audio.DesktopAudioEngine
import com.asahi.shiori.desktop.audio.DesktopAudioOutputCatalog
import com.asahi.shiori.desktop.audio.DesktopAudioOutputProvider
import com.asahi.shiori.desktop.audio.DesktopPcmSinkFactory
import com.asahi.shiori.desktop.audio.DesktopPlaybackController
import com.asahi.shiori.desktop.audio.RawAudioOutputDescriptor
import com.asahi.shiori.desktop.data.DesktopAudioScanner
import com.asahi.shiori.desktop.data.DesktopLibraryRepository
import com.asahi.shiori.desktop.data.DesktopSettingsStore
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import com.asahi.shiori.playback.OutputResult
import com.asahi.shiori.playback.OutputSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * H006 tests covering desktop audio output enumeration identity stability, input-only filtering,
 * missing/failing backends, non-intrusive probing, and volume boundary validation.
 */
class DesktopH006OutputEnumVolumeTest {

    @Test
    fun catalogFiltersInputOnlyDistinguishesSameNameAndKeepsStableIdsAcrossReordersAndRemovals() {
        val dac1 = RawAudioOutputDescriptor(
            name = "USB Audio DAC",
            vendor = "ALSA",
            description = "Direct Audio Device: plughw:1,0",
            version = "6.5",
            supportsPlayback = true
        )
        val dac2 = RawAudioOutputDescriptor(
            name = "USB Audio DAC",
            vendor = "ALSA",
            description = "Direct Audio Device: plughw:2,0",
            version = "6.5",
            supportsPlayback = true
        )
        val keyed1 = RawAudioOutputDescriptor(
            name = "Studio Monitor",
            vendor = "VendorX",
            description = "DirectSound Playback",
            supportsPlayback = true,
            backendKey = "endpoint-a"
        )
        val keyed2 = RawAudioOutputDescriptor(
            name = "Studio Monitor",
            vendor = "VendorX",
            description = "DirectSound Playback",
            supportsPlayback = true,
            backendKey = "endpoint-b"
        )
        val micOnly = RawAudioOutputDescriptor(
            name = "USB Microphone",
            vendor = "ALSA",
            description = "DirectSound Capture",
            supportsPlayback = false
        )

        var currentList: List<RawAudioOutputDescriptor> = listOf(dac1, micOnly, dac2, keyed1, keyed2)
        val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { currentList })

        // 1. Initial query filters out input-only microphone and distinguishes both same-name pairs.
        val snap1 = catalog.refresh()
        assertNull(snap1.queryError)
        assertEquals(0, snap1.unidentifiableCount)
        assertEquals(4, snap1.devices.size)
        assertFalse(snap1.devices.any { it.name == "USB Microphone" })
        assertEquals(4, snap1.devices.map { it.id }.toSet().size)
        assertTrue(snap1.devices.all { it.id != it.name })

        val idDac1 = snap1.devices[0].id
        val idDac2 = snap1.devices[1].id
        val idKeyed1 = snap1.devices[2].id
        val idKeyed2 = snap1.devices[3].id
        assertNotEquals(idDac1, idDac2)
        assertNotEquals(idKeyed1, idKeyed2)

        // 2. Reordering MUST preserve identical opaque runtime IDs (independent of list position).
        currentList = listOf(keyed2, dac2, keyed1, dac1)
        val snap2 = catalog.refresh()
        assertEquals(listOf(idKeyed2, idDac2, idKeyed1, idDac1), snap2.devices.map { it.id })

        // 3. Removing one device preserves remaining IDs.
        currentList = listOf(keyed2, dac1)
        val snap3 = catalog.refresh()
        assertEquals(listOf(idKeyed2, idDac1), snap3.devices.map { it.id })
        assertNull(catalog.resolveById(idDac2))

        // 4. Re-adding previously removed device restores its original runtime ID.
        currentList = listOf(dac2, keyed2, dac1)
        val snap4 = catalog.refresh()
        assertEquals(listOf(idDac2, idKeyed2, idDac1), snap4.devices.map { it.id })

        // 5. Repeated refresh with unchanged input is strictly idempotent.
        val snap5 = catalog.refresh()
        assertEquals(snap4.devices, snap5.devices)
    }

    @Test
    fun catalogRefusesToGuessUnidentifiableOrCollidingDuplicateDescriptors() {
        val unique = RawAudioOutputDescriptor(
            name = "Headphones",
            description = "Direct Audio Device: hw:0,0",
            supportsPlayback = true
        )
        val ambiguousA = RawAudioOutputDescriptor(
            name = "Generic USB Audio",
            vendor = "Unknown",
            description = "DirectSound Playback",
            version = "1.0",
            supportsPlayback = true,
            backendKey = null
        )
        val ambiguousB = RawAudioOutputDescriptor(
            name = "Generic USB Audio",
            vendor = "Unknown",
            description = "DirectSound Playback",
            version = "1.0",
            supportsPlayback = true,
            backendKey = null
        )
        val blank = RawAudioOutputDescriptor(
            name = "   ",
            vendor = "",
            description = "",
            version = "",
            supportsPlayback = true,
            backendKey = null
        )

        val catalog = DesktopAudioOutputCatalog(
            DesktopAudioOutputProvider { listOf(ambiguousA, unique, ambiguousB, blank) }
        )
        val snap = catalog.refresh()
        assertNull(snap.queryError)
        assertEquals("Only unambiguously identifiable output should be exposed", 1, snap.devices.size)
        assertEquals("Headphones", snap.devices.single().name)
        assertEquals("Ambiguous duplicates (2) + blank descriptor (1) must be excluded without guessing", 3, snap.unidentifiableCount)
    }

    @Test
    fun catalogHandlesNoSoundCardAndQueryExceptionsGracefullyAndRecoversStableIds() {
        val speakers = RawAudioOutputDescriptor(
            name = "Built-in Speakers",
            description = "Direct Audio Device: default",
            supportsPlayback = true
        )
        var mode = "empty"
        val catalog = DesktopAudioOutputCatalog(
            DesktopAudioOutputProvider {
                when (mode) {
                    "empty" -> emptyList()
                    "populated" -> listOf(speakers)
                    "error" -> throw IllegalStateException("Audio backend unavailable")
                    else -> emptyList()
                }
            }
        )

        // No sound card
        val emptySnap = catalog.refresh()
        assertTrue(emptySnap.devices.isEmpty())
        assertNull(emptySnap.queryError)

        // Populate
        mode = "populated"
        val popSnap = catalog.refresh()
        assertEquals(1, popSnap.devices.size)
        val speakerId = popSnap.devices.single().id

        // Query exception must not crash or return stale phantom devices
        mode = "error"
        val errSnap = catalog.refresh()
        assertTrue(errSnap.devices.isEmpty())
        assertEquals("Audio backend unavailable", errSnap.queryError)

        // Recovery restores the same runtime ID
        mode = "populated"
        val recoveredSnap = catalog.refresh()
        assertNull(recoveredSnap.queryError)
        assertEquals(listOf(speakerId), recoveredSnap.devices.map { it.id })
    }

    @Test
    fun controllerExposesEnumeratedOutputsWithoutClaimingDirectOrOpeningAudioLinesAndGuardsVolume() = runBlocking {
        val tempDir = Files.createTempDirectory("shiori-h006-controller").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val sinkOpens = AtomicInteger(0)
        val engine = DesktopAudioEngine(
            ffmpegResolver = { null },
            sinkFactory = DesktopPcmSinkFactory {
                sinkOpens.incrementAndGet()
                null
            },
            prewarmFfmpegProbe = false
        )
        var controller: DesktopPlaybackController? = null
        try {
            val store = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = emptyList(),
                credentialStore = InMemorySessionCredentialStore()
            )
            store.update {
                it.copy(
                    replayGainMode = ReplayGainMode.OFF,
                    excludeUnderOneMinute = false
                )
            }
            store.updateConfig { it.copy(volume = 0.45f) }

            val devices = listOf(
                RawAudioOutputDescriptor(name = "Speakers", description = "hw:0,0", supportsPlayback = true),
                RawAudioOutputDescriptor(name = "Mic", description = "capture", supportsPlayback = false)
            )
            val catalog = DesktopAudioOutputCatalog(DesktopAudioOutputProvider { devices })
            val scanner = DesktopAudioScanner(coverCacheDir = File(tempDir, "covers"))
            val repo = DesktopLibraryRepository(store, scanner, scope)
            controller = DesktopPlaybackController(
                engine = engine,
                scanner = scanner,
                libraryRepository = repo,
                settingsStore = store,
                scope = scope,
                outputCatalog = catalog
            )

            // H006 contract checks: enumerated without opening lines or starting playback; not DIRECT before H007.
            val outState = controller.audioOutput.value
            assertEquals(OutputSelection.UNSUPPORTED, outState.selection)
            assertEquals(1, outState.devices.size)
            assertEquals("Speakers", outState.devices.single().name)
            assertNull("Unknown actual output route must stay null", outState.activeDeviceId)
            assertFalse(outState.isSwitching)
            assertNull(controller.preferredOutputId)
            assertEquals(OutputResult.UNSUPPORTED, controller.selectOutput(outState.devices.single().id))
            assertEquals(OutputResult.UNSUPPORTED, controller.selectOutput(null))
            assertEquals("Enumeration must never open any audio line", 0, sinkOpens.get())
            assertFalse("Enumeration must never trigger playback", controller.state.value.isPlaying)

            // Repeated refresh stays non-intrusive
            val refreshed = controller.refreshAudioOutputs()
            assertEquals(outState.devices, refreshed.devices)
            assertEquals(0, sinkOpens.get())

            // Volume boundary tests: baseline 0.45f
            assertEquals(0.45f, controller.state.value.volume, 0.0001f)
            assertEquals(0.45f, engine.currentLinearGain, 0.0001f)
            assertEquals(0.45f, store.config.value.volume, 0.0001f)

            // Non-finite values MUST be rejected without mutating state, engine gain, or persisted config.
            for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
                controller.setVolume(bad)
                controller.awaitVolumePersistenceForTest()
                assertEquals("State volume must ignore $bad", 0.45f, controller.state.value.volume, 0.0001f)
                assertEquals("Engine gain must ignore $bad", 0.45f, engine.currentLinearGain, 0.0001f)
                assertEquals("Persisted volume must ignore $bad", 0.45f, store.config.value.volume, 0.0001f)
            }

            // Finite out-of-range values MUST clamp cleanly to 0..1.
            controller.setVolume(-0.75f)
            controller.awaitVolumePersistenceForTest()
            assertEquals(0f, controller.state.value.volume, 0.0001f)
            assertEquals(0f, engine.currentLinearGain, 0.0001f)
            assertEquals(0f, store.config.value.volume, 0.0001f)

            controller.setVolume(2.5f)
            controller.awaitVolumePersistenceForTest()
            assertEquals(1f, controller.state.value.volume, 0.0001f)
            assertEquals(1f, engine.currentLinearGain, 0.0001f)
            assertEquals(1f, store.config.value.volume, 0.0001f)

            // Valid mid-range value persists cleanly.
            controller.setVolume(0.62f)
            controller.awaitVolumePersistenceForTest()
            assertEquals(0.62f, controller.state.value.volume, 0.0001f)
            assertEquals(0.62f, engine.currentLinearGain, 0.0001f)
            assertEquals(0.62f, store.config.value.volume, 0.0001f)
            val persisted = DesktopSettingsStore(
                file = File(tempDir, "settings.json"),
                initialDefaultFolders = emptyList(),
                credentialStore = InMemorySessionCredentialStore()
            )
            assertNotNull(persisted.config.value)
            assertEquals(0.62f, persisted.config.value.volume, 0.0001f)
        } finally {
            controller?.close()
            engine.close()
            scope.coroutineContext[Job]?.cancel()
            tempDir.deleteRecursively()
        }
    }
}
