package com.asahi.shiori.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

enum class WorkspaceKeyAction {
    NONE,
    TOGGLE_FULLSCREEN,
    EXIT_FULLSCREEN,
    BLUR_TEXT_INPUT,
    COLLAPSE_NOW_PLAYING,
    POP_DETAIL_OR_SUBPAGE,
    TOGGLE_PLAY_PAUSE,
    SEEK_BACKWARD_5S,
    SEEK_FORWARD_5S,
    SEEK_PREVIOUS_TRACK,
    SEEK_NEXT_TRACK,
    TOGGLE_NOW_PLAYING_EXPANDED,
    OPEN_ALL_SONGS_SEARCH
}

fun resolveWorkspaceKeyAction(
    key: Key,
    type: KeyEventType,
    isCtrlPressed: Boolean,
    isAltPressed: Boolean,
    isMetaPressed: Boolean,
    isTextInputFocused: Boolean,
    isImeComposing: Boolean,
    isModalOpen: Boolean,
    supportsFullscreenToggle: Boolean,
    isFullscreen: Boolean,
    nowPlayingExpanded: Boolean,
    hasActiveDetail: Boolean,
    hasCurrentTrack: Boolean
): WorkspaceKeyAction {
    if (type != KeyEventType.KeyDown) return WorkspaceKeyAction.NONE
    if (isImeComposing || isModalOpen) return WorkspaceKeyAction.NONE

    if (isTextInputFocused) {
        return when (key) {
            Key.Escape -> WorkspaceKeyAction.BLUR_TEXT_INPUT
            Key.F11 -> if (supportsFullscreenToggle) WorkspaceKeyAction.TOGGLE_FULLSCREEN else WorkspaceKeyAction.NONE
            else -> WorkspaceKeyAction.NONE
        }
    }

    return when (key) {
        Key.F11 -> if (supportsFullscreenToggle) WorkspaceKeyAction.TOGGLE_FULLSCREEN else WorkspaceKeyAction.NONE
        Key.Escape -> when {
            isFullscreen && supportsFullscreenToggle -> WorkspaceKeyAction.EXIT_FULLSCREEN
            nowPlayingExpanded -> WorkspaceKeyAction.COLLAPSE_NOW_PLAYING
            hasActiveDetail -> WorkspaceKeyAction.POP_DETAIL_OR_SUBPAGE
            else -> WorkspaceKeyAction.NONE
        }
        Key.Spacebar -> if (!isCtrlPressed && !isAltPressed && !isMetaPressed && hasCurrentTrack) {
            WorkspaceKeyAction.TOGGLE_PLAY_PAUSE
        } else {
            WorkspaceKeyAction.NONE
        }
        Key.DirectionLeft -> if (hasCurrentTrack) {
            if (isCtrlPressed || isAltPressed) WorkspaceKeyAction.SEEK_PREVIOUS_TRACK
            else WorkspaceKeyAction.SEEK_BACKWARD_5S
        } else {
            WorkspaceKeyAction.NONE
        }
        Key.DirectionRight -> if (hasCurrentTrack) {
            if (isCtrlPressed || isAltPressed) WorkspaceKeyAction.SEEK_NEXT_TRACK
            else WorkspaceKeyAction.SEEK_FORWARD_5S
        } else {
            WorkspaceKeyAction.NONE
        }
        Key.L -> if (!isCtrlPressed && !isAltPressed && !isMetaPressed && hasCurrentTrack) {
            WorkspaceKeyAction.TOGGLE_NOW_PLAYING_EXPANDED
        } else {
            WorkspaceKeyAction.NONE
        }
        Key.F -> if (isCtrlPressed || isMetaPressed) {
            WorkspaceKeyAction.OPEN_ALL_SONGS_SEARCH
        } else {
            WorkspaceKeyAction.NONE
        }
        else -> WorkspaceKeyAction.NONE
    }
}

/**
 * Coordinates text-input focus, active IME preedit composition, modal dialog state, and
 * workspace focus restoration so single-key playback shortcuts never intercept typing.
 */
@Stable
class WorkspaceShortcutController {
    private val activeInputs = mutableStateMapOf<Any, Boolean>()
    private val activeModals = mutableStateListOf<Any>()
    private var workspaceFocusRequester: FocusRequester? = null

    val isTextInputFocused: Boolean
        get() = activeInputs.isNotEmpty()

    val isImeComposing: Boolean
        get() = activeInputs.values.any { it }

    val isModalOpen: Boolean
        get() = activeModals.isNotEmpty()

    fun updateTextInput(token: Any, focused: Boolean, composing: Boolean) {
        if (focused) {
            activeInputs[token] = composing
        } else {
            activeInputs.remove(token)
        }
    }

    fun removeTextInput(token: Any) {
        activeInputs.remove(token)
    }

    fun registerModal(token: Any) {
        if (token !in activeModals) {
            activeModals.add(token)
        }
    }

    fun unregisterModal(token: Any) {
        activeModals.remove(token)
    }

    fun bindWorkspaceFocus(requester: FocusRequester?) {
        workspaceFocusRequester = requester
    }

    fun requestWorkspaceFocus(): Boolean {
        val requester = workspaceFocusRequester ?: return false
        runCatching { requester.requestFocus() }
        return true
    }
}

val LocalWorkspaceShortcutController = staticCompositionLocalOf { WorkspaceShortcutController() }

@Composable
fun RegisterWorkspaceModal() {
    val controller = LocalWorkspaceShortcutController.current
    val token = remember { Any() }
    DisposableEffect(controller, token) {
        controller.registerModal(token)
        onDispose {
            controller.unregisterModal(token)
            controller.requestWorkspaceFocus()
        }
    }
}

@Composable
fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit
): Pair<TextFieldValue, (TextFieldValue) -> Unit> {
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    if (fieldValue.text != value) {
        val clampedStart = fieldValue.selection.start.coerceIn(0, value.length)
        val clampedEnd = fieldValue.selection.end.coerceIn(0, value.length)
        fieldValue = fieldValue.copy(
            text = value,
            selection = TextRange(clampedStart, clampedEnd),
            composition = null
        )
    }
    val onChange: (TextFieldValue) -> Unit = { next ->
        val textChanged = next.text != fieldValue.text
        fieldValue = next
        if (textChanged) {
            onValueChange(next.text)
        }
    }
    return fieldValue to onChange
}

@Composable
fun Modifier.workspaceTextInputFocus(composing: Boolean): Modifier {
    val controller = LocalWorkspaceShortcutController.current
    val token = remember { Any() }
    var focused by remember { mutableStateOf(false) }
    val latestComposing by rememberUpdatedState(composing)

    LaunchedEffect(controller, token, focused, composing) {
        controller.updateTextInput(token, focused = focused, composing = composing)
    }
    DisposableEffect(controller, token) {
        onDispose {
            controller.removeTextInput(token)
        }
    }

    return this.onFocusChanged { state ->
        focused = state.isFocused
        controller.updateTextInput(token, focused = state.isFocused, composing = latestComposing)
    }
}
