package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.port.PlaybackPort
import com.asahi.shiori.playback.AudioOutputState
import com.asahi.shiori.playback.OutputResult
import com.asahi.shiori.playback.OutputSelection
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.screens.RegisterWorkspaceModal
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.strings.ShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.ShioriMotion
import kotlinx.coroutines.launch

data class AudioOutputDeviceRowUi(
    val id: String,
    val name: String,
    val disambiguationTag: String?,
    val isConfirmedActive: Boolean
)

data class AudioOutputPickerUiModel(
    val selection: OutputSelection,
    val confirmedActiveName: String?,
    val rows: List<AudioOutputDeviceRowUi>,
    val isSwitching: Boolean,
    val showFollowSystem: Boolean,
    val showEmptyState: Boolean,
    val showSystemPickerAction: Boolean,
    val showUnsupportedHint: Boolean
)

enum class OutputPickerKeyAction {
    NONE,
    DISMISS
}

enum class OutputButtonClickAction {
    TOGGLE_POPOVER,
    OPEN_SYSTEM_PICKER
}

sealed interface OutputSubmitOutcome {
    data object IgnoredBusy : OutputSubmitOutcome
    data class Completed(
        val result: OutputResult,
        val feedbackMessage: String?
    ) : OutputSubmitOutcome
}

/**
 * Returns the confirmed active output device display name ONLY when capability is [OutputSelection.DIRECT]
 * and [AudioOutputState.activeDeviceId] matches a known device ID. Unknown routes strictly return `null`.
 */
fun resolveConfirmedActiveOutputName(state: AudioOutputState): String? {
    if (state.selection != OutputSelection.DIRECT) return null
    val activeId = state.activeDeviceId ?: return null
    return state.devices.firstOrNull { it.id == activeId }?.name
}

/**
 * Maps the shared [AudioOutputState] contract into a platform-agnostic UI presentation model.
 * - Matches active route strictly by opaque `id` (never by display name).
 * - Unknown routes (`activeDeviceId == null`) never highlight any device as selected.
 * - Duplicate display names receive `#1`, `#2`, ... disambiguation tags while preserving opaque IDs.
 * - `SYSTEM_PICKER` and `UNSUPPORTED` never expose fake selectable devices.
 */
fun buildAudioOutputPickerUiModel(state: AudioOutputState): AudioOutputPickerUiModel {
    val isDirect = state.selection == OutputSelection.DIRECT
    val rows = if (isDirect) {
        val nameCounts = HashMap<String, Int>(state.devices.size * 2)
        for (device in state.devices) {
            val normalized = device.name.trim()
            nameCounts[normalized] = (nameCounts[normalized] ?: 0) + 1
        }
        val seenCounts = HashMap<String, Int>(state.devices.size * 2)
        state.devices.map { device ->
            val normalized = device.name.trim()
            val total = nameCounts[normalized] ?: 1
            val occurrence = (seenCounts[normalized] ?: 0) + 1
            seenCounts[normalized] = occurrence
            AudioOutputDeviceRowUi(
                id = device.id,
                name = device.name,
                disambiguationTag = if (total > 1) "#$occurrence" else null,
                isConfirmedActive = state.activeDeviceId != null && device.id == state.activeDeviceId
            )
        }
    } else {
        emptyList()
    }

    return AudioOutputPickerUiModel(
        selection = state.selection,
        confirmedActiveName = resolveConfirmedActiveOutputName(state),
        rows = rows,
        isSwitching = state.isSwitching,
        showFollowSystem = isDirect,
        showEmptyState = isDirect && rows.isEmpty(),
        showSystemPickerAction = state.selection == OutputSelection.SYSTEM_PICKER,
        showUnsupportedHint = state.selection == OutputSelection.UNSUPPORTED
    )
}

fun formatOutputResultFeedback(
    result: OutputResult,
    targetName: String?,
    strings: ShioriStrings
): String? = when (result) {
    OutputResult.SUCCESS -> null
    OutputResult.DEVICE_GONE -> strings.outputDeviceGone
    OutputResult.FAILED -> targetName?.takeIf { it.isNotBlank() }
        ?.let(strings.outputSwitchFailedNamedFormat)
        ?: strings.outputSwitchFailed
    OutputResult.UNSUPPORTED -> strings.outputUnsupportedHint
}

fun resolveOutputPickerKeyAction(key: Key, type: KeyEventType): OutputPickerKeyAction =
    if (type == KeyEventType.KeyDown && key == Key.Escape) {
        OutputPickerKeyAction.DISMISS
    } else {
        OutputPickerKeyAction.NONE
    }

fun resolveOutputButtonClickAction(selection: OutputSelection): OutputButtonClickAction =
    if (selection == OutputSelection.SYSTEM_PICKER) {
        OutputButtonClickAction.OPEN_SYSTEM_PICKER
    } else {
        OutputButtonClickAction.TOGGLE_POPOVER
    }

/**
 * Prevents duplicate concurrent output switch submissions while a switch is already in-flight.
 */
class AudioOutputSubmitGuard {
    private var submitting: Boolean = false

    val isSubmitting: Boolean
        get() = submitting

    suspend fun submit(
        playbackPort: PlaybackPort,
        targetId: String?,
        targetName: String?,
        strings: ShioriStrings,
        onRefresh: () -> Unit = {}
    ): OutputSubmitOutcome {
        if (submitting || playbackPort.audioOutput.value.isSwitching) {
            return OutputSubmitOutcome.IgnoredBusy
        }
        submitting = true
        return try {
            val result = playbackPort.selectOutput(targetId)
            if (result == OutputResult.DEVICE_GONE) {
                onRefresh()
            }
            OutputSubmitOutcome.Completed(
                result = result,
                feedbackMessage = formatOutputResultFeedback(result, targetName, strings)
            )
        } finally {
            submitting = false
        }
    }
}

/**
 * Shared NowPlaying audio output selector popover backed strictly by [PlaybackPort.audioOutput],
 * [PlaybackPort.selectOutput], and [PlaybackPort.openOutputPicker].
 *
 * Registers as a workspace modal while visible so single-key playback shortcuts never fire and
 * `Escape` cleanly closes only the selector and restores workspace focus.
 */
@Composable
fun AudioOutputPickerPopover(
    visible: Boolean,
    audioOutput: AudioOutputState,
    playbackPort: PlaybackPort,
    onRefreshOutputs: () -> Unit,
    onDismiss: () -> Unit,
    externalNotice: String? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current
    val scope = rememberCoroutineScope()
    val submitGuard = remember { AudioOutputSubmitGuard() }
    val popoverFocusRequester = remember { FocusRequester() }
    var localSubmitting by remember { mutableStateOf(false) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    val uiModel = remember(audioOutput) { buildAudioOutputPickerUiModel(audioOutput) }
    val isBusy = uiModel.isSwitching || localSubmitting

    LaunchedEffect(visible) {
        if (visible) {
            localFeedback = null
            if (audioOutput.selection == OutputSelection.DIRECT) {
                onRefreshOutputs()
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(ShioriMotion.lyricalTween(180)),
        exit = fadeOut(ShioriMotion.lyricalTween(160)),
        modifier = modifier.fillMaxSize()
    ) {
        RegisterWorkspaceModal()
        LaunchedEffect(Unit) {
            runCatching { popoverFocusRequester.requestFocus() }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val cardMaxWidth = (maxWidth - 32.dp).coerceIn(220.dp, 340.dp)
            val cardMaxHeight = (maxHeight - 128.dp).coerceIn(160.dp, 420.dp)
            val horizontalInset = if (maxWidth < 520.dp) 16.dp else 36.dp
            val bottomInset = if (maxHeight < 460.dp) 64.dp else 84.dp

            // Transparent click-away scrim dismissing the popover without leaking clicks underneath.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )

            val popoverShape = remember { FlamingoRoundedCornerShape(16.dp) }
            val itemShape = remember { FlamingoRoundedCornerShape(10.dp) }
            val scrollState = rememberScrollState()

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = horizontalInset, end = 16.dp, bottom = bottomInset)
                    .widthIn(min = 220.dp, max = cardMaxWidth)
                    .heightIn(max = cardMaxHeight)
                    .shadow(18.dp, popoverShape, spotColor = Color.Black.copy(alpha = 0.45f))
                    .clip(popoverShape)
                    .background(Color(0xEB1C1D24), popoverShape)
                    .hairlineBorder(popoverShape, color = Color.White.copy(alpha = 0.16f))
                    .focusRequester(popoverFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (resolveOutputPickerKeyAction(event.key, event.type) == OutputPickerKeyAction.DISMISS) {
                            onDismiss()
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header: Title + Refresh (DIRECT) + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = ShioriIcons.Devices,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.outputCardTitle,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiModel.showFollowSystem) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(itemShape)
                                .alpha(if (isBusy) 0.45f else 1f)
                                .clickable(
                                    enabled = !isBusy,
                                    role = Role.Button,
                                    onClick = {
                                        localFeedback = null
                                        onRefreshOutputs()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = ShioriIcons.Refresh,
                                contentDescription = strings.outputRefresh,
                                tint = Color.White.copy(alpha = 0.80f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(itemShape)
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = ShioriIcons.Close,
                            contentDescription = strings.outputDismissNotice,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Route status subtitle for DIRECT capability
                if (uiModel.showFollowSystem) {
                    val statusText = when {
                        isBusy -> strings.outputSwitching
                        uiModel.confirmedActiveName != null ->
                            "${strings.outputConfirmedActive} · ${uiModel.confirmedActiveName}"
                        else -> strings.outputRouteUnknown
                    }
                    Text(
                        text = statusText,
                        fontSize = 11.5.sp,
                        color = if (uiModel.confirmedActiveName != null && !isBusy) {
                            Color(0xFF9ED5FF)
                        } else {
                            Color.White.copy(alpha = 0.62f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Inline feedback / error message
                val feedbackToShow = localFeedback ?: externalNotice
                if (!feedbackToShow.isNullOrBlank()) {
                    val bannerShape = remember { FlamingoRoundedCornerShape(10.dp) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(bannerShape)
                            .background(Color(0x38FF6B6B), bannerShape)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = feedbackToShow,
                            fontSize = 11.5.sp,
                            color = Color(0xFFFFD0D0),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Scrollable body adapting cleanly to narrow/short windows
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when {
                        uiModel.showFollowSystem -> {
                            // Follow System Default option (null id; never falsely checked when route is unknown)
                            OutputOptionRow(
                                title = strings.outputFollowSystem,
                                subtitle = strings.outputFollowSystemSubtitle,
                                disambiguationTag = null,
                                isConfirmedActive = false,
                                enabled = !isBusy,
                                itemShape = itemShape,
                                onClick = {
                                    scope.launch {
                                        localSubmitting = true
                                        try {
                                            val outcome = submitGuard.submit(
                                                playbackPort = playbackPort,
                                                targetId = null,
                                                targetName = null,
                                                strings = strings,
                                                onRefresh = onRefreshOutputs
                                            )
                                            if (outcome is OutputSubmitOutcome.Completed) {
                                                localFeedback = outcome.feedbackMessage
                                            }
                                        } finally {
                                            localSubmitting = false
                                        }
                                    }
                                }
                            )

                            if (uiModel.showEmptyState) {
                                Text(
                                    text = strings.outputEmptyList,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.56f),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                )
                            } else {
                                for (row in uiModel.rows) {
                                    key(row.id) {
                                        OutputOptionRow(
                                            title = row.name,
                                            subtitle = if (row.isConfirmedActive) strings.outputConfirmedActive else null,
                                            disambiguationTag = row.disambiguationTag,
                                            isConfirmedActive = row.isConfirmedActive,
                                            enabled = !isBusy,
                                            itemShape = itemShape,
                                            onClick = {
                                                scope.launch {
                                                    localSubmitting = true
                                                    try {
                                                        val outcome = submitGuard.submit(
                                                            playbackPort = playbackPort,
                                                            targetId = row.id,
                                                            targetName = row.name,
                                                            strings = strings,
                                                            onRefresh = onRefreshOutputs
                                                        )
                                                        if (outcome is OutputSubmitOutcome.Completed) {
                                                            localFeedback = outcome.feedbackMessage
                                                        }
                                                    } finally {
                                                        localSubmitting = false
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        uiModel.showSystemPickerAction -> {
                            OutputOptionRow(
                                title = strings.outputOpenSystemPicker,
                                subtitle = strings.outputLocalDevice,
                                disambiguationTag = null,
                                isConfirmedActive = false,
                                enabled = !isBusy,
                                itemShape = itemShape,
                                onClick = {
                                    playbackPort.openOutputPicker()
                                    onDismiss()
                                }
                            )
                        }

                        uiModel.showUnsupportedHint -> {
                            Text(
                                text = strings.outputUnsupportedHint,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.68f),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputOptionRow(
    title: String,
    subtitle: String?,
    disambiguationTag: String?,
    isConfirmedActive: Boolean,
    enabled: Boolean,
    itemShape: FlamingoRoundedCornerShape,
    onClick: () -> Unit
) {
    val bgColor = if (isConfirmedActive) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.05f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(itemShape)
            .background(bgColor, itemShape)
            .alpha(if (enabled) 1f else 0.55f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = if (isConfirmedActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = Color.White.copy(alpha = if (isConfirmedActive) 0.96f else 0.86f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!disambiguationTag.isNullOrBlank()) {
                    val tagShape = remember { FlamingoRoundedCornerShape(6.dp) }
                    Box(
                        modifier = Modifier
                            .clip(tagShape)
                            .background(Color.White.copy(alpha = 0.12f), tagShape)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = disambiguationTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = if (isConfirmedActive) Color(0xFF9ED5FF) else Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isConfirmedActive) {
            Icon(
                imageVector = ShioriIcons.Check,
                contentDescription = subtitle,
                tint = Color(0xFF9ED5FF),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
