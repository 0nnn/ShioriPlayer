package com.asahi.shiori.ui.nowplaying

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.playback.AudioOutputDevice
import com.asahi.shiori.playback.AudioOutputState
import com.asahi.shiori.playback.OutputResult
import com.asahi.shiori.playback.OutputSelection
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.ui.screens.WorkspaceKeyAction
import com.asahi.shiori.ui.screens.WorkspaceShortcutController
import com.asahi.shiori.ui.screens.resolveWorkspaceKeyAction
import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.resolveShioriStrings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * H008 tests covering all three [OutputSelection] capability modes, opaque ID matching for
 * same-name devices, unknown-route non-selection, duplicate-submit suppression, Escape/shortcut
 * isolation, and 4-locale string completeness in `:shared-ui`.
 */
class AudioOutputPickerTest {

    @Test
    fun directModeHandlesUnknownRouteSameNameDevicesAndEmptyList() {
        // 1. Unknown route (activeDeviceId == null) must NEVER mark any device selected.
        val dev1 = AudioOutputDevice(id = "desktop-out-1", name = "USB Audio DAC")
        val dev2 = AudioOutputDevice(id = "desktop-out-2", name = "USB Audio DAC")
        val dev3 = AudioOutputDevice(id = "desktop-out-3", name = "Built-in Speakers")
        val unknownModel = buildAudioOutputPickerUiModel(
            AudioOutputState(
                selection = OutputSelection.DIRECT,
                devices = listOf(dev1, dev2, dev3),
                activeDeviceId = null,
                isSwitching = false
            )
        )
        assertTrue(unknownModel.showFollowSystem)
        assertFalse(unknownModel.showEmptyState)
        assertFalse(unknownModel.showSystemPickerAction)
        assertFalse(unknownModel.showUnsupportedHint)
        assertNull("Unknown route must not claim a confirmed active device", unknownModel.confirmedActiveName)
        assertTrue("No row may be marked active when activeDeviceId is null", unknownModel.rows.none { it.isConfirmedActive })

        // Same-name devices get distinct disambiguation tags (#1 / #2), unique device gets null.
        assertEquals(listOf("#1", "#2", null), unknownModel.rows.map { it.disambiguationTag })

        // 2. Confirmed activeDeviceId matches strictly by opaque id, never by display name.
        val activeSecondModel = buildAudioOutputPickerUiModel(
            AudioOutputState(
                selection = OutputSelection.DIRECT,
                devices = listOf(dev1, dev2, dev3),
                activeDeviceId = "desktop-out-2",
                isSwitching = false
            )
        )
        assertEquals("USB Audio DAC", activeSecondModel.confirmedActiveName)
        assertFalse(activeSecondModel.rows[0].isConfirmedActive)
        assertTrue(activeSecondModel.rows[1].isConfirmedActive)
        assertFalse(activeSecondModel.rows[2].isConfirmedActive)

        // 3. Empty device list in DIRECT mode keeps Follow System and exposes empty-state hint.
        val emptyModel = buildAudioOutputPickerUiModel(
            AudioOutputState(
                selection = OutputSelection.DIRECT,
                devices = emptyList(),
                activeDeviceId = null,
                isSwitching = false
            )
        )
        assertTrue(emptyModel.showFollowSystem)
        assertTrue(emptyModel.showEmptyState)
        assertTrue(emptyModel.rows.isEmpty())
    }

    @Test
    fun systemPickerAndUnsupportedModesExposeNoFakeSelectableDevices() {
        val fakeDevices = listOf(AudioOutputDevice("fake-1", "Should Not Render"))

        // SYSTEM_PICKER routes button click directly to openOutputPicker() and renders no fake list.
        assertEquals(
            OutputButtonClickAction.OPEN_SYSTEM_PICKER,
            resolveOutputButtonClickAction(OutputSelection.SYSTEM_PICKER)
        )
        val systemModel = buildAudioOutputPickerUiModel(
            AudioOutputState(
                selection = OutputSelection.SYSTEM_PICKER,
                devices = fakeDevices,
                activeDeviceId = "fake-1"
            )
        )
        assertTrue(systemModel.showSystemPickerAction)
        assertFalse(systemModel.showFollowSystem)
        assertFalse(systemModel.showUnsupportedHint)
        assertTrue(systemModel.rows.isEmpty())
        assertNull(systemModel.confirmedActiveName)

        // UNSUPPORTED toggles honest informational popover with zero fake selectable devices.
        assertEquals(
            OutputButtonClickAction.TOGGLE_POPOVER,
            resolveOutputButtonClickAction(OutputSelection.UNSUPPORTED)
        )
        val unsupportedModel = buildAudioOutputPickerUiModel(
            AudioOutputState(
                selection = OutputSelection.UNSUPPORTED,
                devices = fakeDevices,
                activeDeviceId = "fake-1"
            )
        )
        assertTrue(unsupportedModel.showUnsupportedHint)
        assertFalse(unsupportedModel.showFollowSystem)
        assertFalse(unsupportedModel.showSystemPickerAction)
        assertTrue(unsupportedModel.rows.isEmpty())
        assertNull(unsupportedModel.confirmedActiveName)
    }

    @Test
    fun submitGuardSuppressesDuplicateSubmissionsAndFormatsAllErrorOutcomes() = runBlocking {
        val strings = resolveShioriStrings(ShioriLanguage.EN)
        val gate = CompletableDeferred<OutputResult>()
        val selectCalls = AtomicInteger(0)
        val refreshCalls = AtomicInteger(0)
        val outputFlow = MutableStateFlow(
            AudioOutputState(
                selection = OutputSelection.DIRECT,
                devices = listOf(AudioOutputDevice("out-1", "USB DAC")),
                activeDeviceId = null,
                isSwitching = false
            )
        )
        val fakePort = FakeOutputPlaybackPort(
            audioOutputFlow = outputFlow,
            onSelect = {
                selectCalls.incrementAndGet()
                gate.await()
            }
        )
        val guard = AudioOutputSubmitGuard()

        // First submission blocks on gate; duplicate submission must be ignored while busy.
        val first = async(Dispatchers.Default) {
            guard.submit(fakePort, "out-1", "USB DAC", strings) { refreshCalls.incrementAndGet() }
        }
        // Wait until first submission enters selectOutput
        val deadline = System.nanoTime() + 5_000_000_000L
        while (selectCalls.get() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(5L)
        }
        assertEquals(1, selectCalls.get())

        val duplicate = guard.submit(fakePort, "out-1", "USB DAC", strings) { refreshCalls.incrementAndGet() }
        assertEquals(OutputSubmitOutcome.IgnoredBusy, duplicate)
        assertEquals("Duplicate submission must NOT invoke selectOutput twice", 1, selectCalls.get())

        // Complete first submission as DEVICE_GONE -> refreshes list and surfaces clear message.
        gate.complete(OutputResult.DEVICE_GONE)
        val outcome = first.await()
        assertTrue(outcome is OutputSubmitOutcome.Completed)
        val completed = outcome as OutputSubmitOutcome.Completed
        assertEquals(OutputResult.DEVICE_GONE, completed.result)
        assertEquals(strings.outputDeviceGone, completed.feedbackMessage)
        assertEquals("DEVICE_GONE must trigger list refresh", 1, refreshCalls.get())
        assertFalse(guard.isSubmitting)

        // When state.isSwitching is externally true, guard also suppresses submissions.
        outputFlow.value = outputFlow.value.copy(isSwitching = true)
        val blockedByState = guard.submit(fakePort, "out-1", "USB DAC", strings)
        assertEquals(OutputSubmitOutcome.IgnoredBusy, blockedByState)

        // Verify remaining result feedback formatting.
        assertNull(formatOutputResultFeedback(OutputResult.SUCCESS, "USB DAC", strings))
        assertEquals(
            strings.outputSwitchFailedNamedFormat("USB DAC"),
            formatOutputResultFeedback(OutputResult.FAILED, "USB DAC", strings)
        )
        assertEquals(
            strings.outputSwitchFailed,
            formatOutputResultFeedback(OutputResult.FAILED, null, strings)
        )
        assertEquals(
            strings.outputUnsupportedHint,
            formatOutputResultFeedback(OutputResult.UNSUPPORTED, null, strings)
        )
    }

    @Test
    fun escapeDismissesPopoverAndModalRegistrationBlocksPlaybackShortcuts() {
        assertEquals(
            OutputPickerKeyAction.DISMISS,
            resolveOutputPickerKeyAction(Key.Escape, KeyEventType.KeyDown)
        )
        assertEquals(
            OutputPickerKeyAction.NONE,
            resolveOutputPickerKeyAction(Key.Escape, KeyEventType.KeyUp)
        )
        assertEquals(
            OutputPickerKeyAction.NONE,
            resolveOutputPickerKeyAction(Key.Spacebar, KeyEventType.KeyDown)
        )

        val controller = WorkspaceShortcutController()
        val modalToken = Any()
        controller.registerModal(modalToken)
        assertTrue(controller.isModalOpen)

        // While output popover modal is open, NO workspace playback/fullscreen shortcut may fire.
        for (key in listOf(Key.Spacebar, Key.DirectionLeft, Key.DirectionRight, Key.L, Key.F11, Key.Escape)) {
            assertEquals(
                "Key $key must be suppressed while output picker modal is open",
                WorkspaceKeyAction.NONE,
                resolveWorkspaceKeyAction(
                    key = key,
                    type = KeyEventType.KeyDown,
                    isCtrlPressed = false,
                    isAltPressed = false,
                    isMetaPressed = false,
                    isTextInputFocused = false,
                    isImeComposing = false,
                    isModalOpen = controller.isModalOpen,
                    supportsFullscreenToggle = true,
                    isFullscreen = false,
                    nowPlayingExpanded = true,
                    hasActiveDetail = false,
                    hasCurrentTrack = true
                )
            )
        }

        // After modal closes, shortcuts work again normally.
        controller.unregisterModal(modalToken)
        assertFalse(controller.isModalOpen)
        assertEquals(
            WorkspaceKeyAction.TOGGLE_PLAY_PAUSE,
            resolveWorkspaceKeyAction(
                key = Key.Spacebar,
                type = KeyEventType.KeyDown,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                isTextInputFocused = false,
                isImeComposing = false,
                isModalOpen = controller.isModalOpen,
                supportsFullscreenToggle = true,
                isFullscreen = false,
                nowPlayingExpanded = true,
                hasActiveDetail = false,
                hasCurrentTrack = true
            )
        )
    }

    @Test
    fun allFourLocalesProvideNonBlankOutputPickerAndDisconnectStrings() {
        for (lang in listOf(ShioriLanguage.ZH_CN, ShioriLanguage.ZH_TW, ShioriLanguage.JA, ShioriLanguage.EN)) {
            val s = resolveShioriStrings(lang)
            assertTrue(s.outputCardTitle.isNotBlank())
            assertTrue(s.outputFollowSystem.isNotBlank())
            assertTrue(s.outputFollowSystemSubtitle.isNotBlank())
            assertTrue(s.outputConfirmedActive.isNotBlank())
            assertTrue(s.outputRouteUnknown.isNotBlank())
            assertTrue(s.outputSwitching.isNotBlank())
            assertTrue(s.outputRefresh.isNotBlank())
            assertTrue(s.outputEmptyList.isNotBlank())
            assertTrue(s.outputOpenSystemPicker.isNotBlank())
            assertTrue(s.outputUnsupportedHint.isNotBlank())
            assertTrue(s.outputSwitchFailed.isNotBlank())
            assertTrue(s.outputDeviceGone.isNotBlank())
            assertTrue(s.outputDisconnectedUnknown.isNotBlank())
            assertTrue(s.outputDismissNotice.isNotBlank())
            assertTrue(s.outputSwitchFailedNamedFormat("USB DAC").contains("USB DAC"))
            assertTrue(s.outputDisconnectedNamedFormat("USB DAC").contains("USB DAC"))
            assertNotNull(s.outputLocalDevice)
        }
    }

    private class FakeOutputPlaybackPort(
        private val audioOutputFlow: MutableStateFlow<AudioOutputState>,
        private val onSelect: suspend (String?) -> OutputResult
    ) : PlaybackPort {
        override val state: StateFlow<SharedPlaybackState> = MutableStateFlow(SharedPlaybackState())
        override val positionMs: StateFlow<Long> = MutableStateFlow(0L)
        override val audioOutput: StateFlow<AudioOutputState> = audioOutputFlow

        override suspend fun selectOutput(id: String?): OutputResult = onSelect(id)
        override fun playTrack(track: MediaTrack, queue: List<MediaTrack>) = Unit
        override fun playQueueShuffled(queue: List<MediaTrack>) = Unit
        override fun skipToQueueIndex(index: Int) = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun seekToNext() = Unit
        override fun seekToPrevious() = Unit
        override fun toggleShuffle() = Unit
        override fun cycleRepeatMode() = Unit
        override fun setVolume(volume: Float) = Unit
    }
}
