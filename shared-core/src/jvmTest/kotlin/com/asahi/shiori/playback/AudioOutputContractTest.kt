package com.asahi.shiori.playback

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AudioOutputContractTest {
    @Test
    fun unsupportedSelectionNeverInventsAnActiveDevice() = runBlocking {
        val port = InMemoryPlaybackPort()
        assertEquals(OutputResult.UNSUPPORTED, port.selectOutput(null))
        assertEquals(OutputResult.UNSUPPORTED, port.selectOutput("missing"))
        assertEquals(AudioOutputState(), port.audioOutput.value)
    }

    @Test
    fun observingSystemVolumeNeverWritesAndUserChangesReadBackTheActualStep() {
        var system = 0.2f
        val writes = mutableListOf<Float>()
        val volume = SystemMediaVolume({ system }) { writes.add(it) }
        assertEquals(0.2f, volume.fraction.value, 0f)
        system = 0.6f
        volume.refresh()
        assertEquals(system, volume.fraction.value, 0f)
        volume.setFromUser(Float.NaN)
        volume.setFromUser(Float.POSITIVE_INFINITY)
        assertTrue(writes.isEmpty())
        volume.setFromUser(2f)
        volume.setFromUser(-1f)
        assertEquals(listOf(1f, 0f), writes)
        assertEquals(system, volume.fraction.value, 0f) // OS refused both requests
    }

    @Test
    fun systemVolumeReflectsRoundingRatherThanTheRequestedValue() {
        var system = 0f
        val volume = SystemMediaVolume({ system }) { system = (it * 10).toInt() / 10f }
        volume.setFromUser(0.57f)
        assertEquals(0.5f, volume.fraction.value, 0f)
    }

    @Test
    fun appVolumeIgnoresNonFiniteValues() {
        val port = InMemoryPlaybackPort()
        port.setVolume(0.4f)
        port.setVolume(Float.NaN)
        assertEquals(0.4f, port.state.value.volume, 0f)
    }
}
