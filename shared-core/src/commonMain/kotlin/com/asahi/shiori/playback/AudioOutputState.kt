package com.asahi.shiori.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Opaque backend ID. A display name alone cannot identify the active route. */
data class AudioOutputDevice(val id: String, val name: String)

enum class OutputSelection { UNSUPPORTED, SYSTEM_PICKER, DIRECT }

data class AudioOutputState(
    val selection: OutputSelection = OutputSelection.UNSUPPORTED,
    val devices: List<AudioOutputDevice> = emptyList(),
    /** Confirmed route only. Null means unknown, even when following the system default. */
    val activeDeviceId: String? = null,
    val isSwitching: Boolean = false
)

enum class OutputResult { SUCCESS, UNSUPPORTED, DEVICE_GONE, FAILED }

/** Never restore an app volume into the OS. Only user changes should reach the writer. */
class SystemMediaVolume(
    private val read: () -> Float,
    private val write: (Float) -> Unit
) {
    private val current = MutableStateFlow(read())
    val fraction: StateFlow<Float> = current.asStateFlow()

    fun refresh() {
        current.value = read()
    }

    fun setFromUser(value: Float) {
        if (!value.isFinite()) return
        write(value.coerceIn(0f, 1f))
        refresh() // The OS may round, limit or reject the request.
    }
}
