package com.asahi.shiori.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceShortcutsTest {

    private fun resolve(
        key: Key,
        type: KeyEventType = KeyEventType.KeyDown,
        ctrl: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
        textInputFocused: Boolean = false,
        imeComposing: Boolean = false,
        modalOpen: Boolean = false,
        supportsFullscreen: Boolean = true,
        isFullscreen: Boolean = false,
        nowPlayingExpanded: Boolean = false,
        hasActiveDetail: Boolean = false,
        hasCurrentTrack: Boolean = true
    ): WorkspaceKeyAction = resolveWorkspaceKeyAction(
        key = key,
        type = type,
        isCtrlPressed = ctrl,
        isAltPressed = alt,
        isMetaPressed = meta,
        isTextInputFocused = textInputFocused,
        isImeComposing = imeComposing,
        isModalOpen = modalOpen,
        supportsFullscreenToggle = supportsFullscreen,
        isFullscreen = isFullscreen,
        nowPlayingExpanded = nowPlayingExpanded,
        hasActiveDetail = hasActiveDetail,
        hasCurrentTrack = hasCurrentTrack
    )

    @Test
    fun textInputFocusSuppressesSingleKeyPlaybackShortcutsAndAllowsEscapeBlur() {
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Spacebar, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.DirectionLeft, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.DirectionRight, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.DirectionLeft, ctrl = true, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.DirectionRight, alt = true, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.L, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.F, ctrl = true, textInputFocused = true))
        assertEquals(WorkspaceKeyAction.BLUR_TEXT_INPUT, resolve(Key.Escape, textInputFocused = true, isFullscreen = true))
        assertEquals(WorkspaceKeyAction.TOGGLE_FULLSCREEN, resolve(Key.F11, textInputFocused = true))
    }

    @Test
    fun imeCompositionSuppressesEveryShortcutIncludingEscapeAndF11() {
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Spacebar, textInputFocused = true, imeComposing = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.DirectionLeft, textInputFocused = true, imeComposing = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Escape, textInputFocused = true, imeComposing = true, isFullscreen = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.F11, textInputFocused = true, imeComposing = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.L, imeComposing = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.F, ctrl = true, imeComposing = true))
    }

    @Test
    fun modalOpenSuppressesWorkspaceShortcutsAndF11() {
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Spacebar, modalOpen = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Escape, modalOpen = true, isFullscreen = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.F11, modalOpen = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.L, modalOpen = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.F, meta = true, modalOpen = true))
    }

    @Test
    fun workspaceShortcutsResolveExpectedPriorityWhenIdle() {
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Spacebar, type = KeyEventType.KeyUp))
        assertEquals(WorkspaceKeyAction.TOGGLE_PLAY_PAUSE, resolve(Key.Spacebar))
        assertEquals(WorkspaceKeyAction.SEEK_BACKWARD_5S, resolve(Key.DirectionLeft))
        assertEquals(WorkspaceKeyAction.SEEK_FORWARD_5S, resolve(Key.DirectionRight))
        assertEquals(WorkspaceKeyAction.SEEK_PREVIOUS_TRACK, resolve(Key.DirectionLeft, ctrl = true))
        assertEquals(WorkspaceKeyAction.SEEK_NEXT_TRACK, resolve(Key.DirectionRight, alt = true))
        assertEquals(WorkspaceKeyAction.TOGGLE_NOW_PLAYING_EXPANDED, resolve(Key.L))
        assertEquals(WorkspaceKeyAction.OPEN_ALL_SONGS_SEARCH, resolve(Key.F, ctrl = true))
        assertEquals(WorkspaceKeyAction.TOGGLE_FULLSCREEN, resolve(Key.F11))
        assertEquals(WorkspaceKeyAction.EXIT_FULLSCREEN, resolve(Key.Escape, isFullscreen = true, nowPlayingExpanded = true, hasActiveDetail = true))
        assertEquals(WorkspaceKeyAction.COLLAPSE_NOW_PLAYING, resolve(Key.Escape, nowPlayingExpanded = true, hasActiveDetail = true))
        assertEquals(WorkspaceKeyAction.POP_DETAIL_OR_SUBPAGE, resolve(Key.Escape, hasActiveDetail = true))
        assertEquals(WorkspaceKeyAction.NONE, resolve(Key.Spacebar, hasCurrentTrack = false))
    }

    @Test
    fun controllerTracksMultipleInputsAndModalsIndependently() {
        val controller = WorkspaceShortcutController()
        val inputA = Any()
        val inputB = Any()
        val modalA = Any()

        assertFalse(controller.isTextInputFocused)
        assertFalse(controller.isImeComposing)
        assertFalse(controller.isModalOpen)

        controller.updateTextInput(inputA, focused = true, composing = false)
        controller.updateTextInput(inputB, focused = true, composing = true)
        assertTrue(controller.isTextInputFocused)
        assertTrue(controller.isImeComposing)

        controller.removeTextInput(inputB)
        assertTrue(controller.isTextInputFocused)
        assertFalse(controller.isImeComposing)

        controller.updateTextInput(inputA, focused = false, composing = false)
        assertFalse(controller.isTextInputFocused)

        controller.registerModal(modalA)
        controller.registerModal(modalA)
        assertTrue(controller.isModalOpen)
        controller.unregisterModal(modalA)
        assertFalse(controller.isModalOpen)
    }
}
