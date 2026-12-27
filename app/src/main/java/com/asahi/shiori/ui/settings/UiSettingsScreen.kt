package com.asahi.shiori.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoOptionSheet
import com.asahi.shiori.ui.components.FlamingoStepperSlider
import com.asahi.shiori.ui.components.FlamingoValueSlider
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun UiSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    var showCornerSheet by rememberSaveable { mutableStateOf(false) }

    // Keep local draft while dragging UI scale so density changes never jitter the thumb under the finger
    var isDraggingScale by remember { mutableStateOf(false) }
    var draftUiScale by remember(settings.uiScale) { mutableFloatStateOf(settings.uiScale) }
    val displayedScale = if (isDraggingScale) draftUiScale else settings.uiScale

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_performance_ui_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSelectRow(
                title = stringResource(id = R.string.settings_performance_ui_theme),
                options = listOf(
                    ThemeMode.AUTO to stringResource(id = R.string.theme_mode_auto),
                    ThemeMode.DARK to stringResource(id = R.string.theme_mode_dark),
                    ThemeMode.LIGHT to stringResource(id = R.string.theme_mode_light)
                ),
                selected = settings.themeMode,
                onSelect = viewModel::setThemeMode
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_haptic),
                checked = settings.hapticFeedback,
                onCheckedChange = viewModel::setHapticFeedback
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_blur_effect_title),
                checked = settings.barBlurEffect,
                onCheckedChange = viewModel::setBarBlurEffect
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_performance_ui_screen_corner_title),
                accentTitle = true,
                onClick = { showCornerSheet = true }
            )
        }

        SettingsGroupSpacer()
        FlamingoGroupedCard {
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_performance_ui_scale),
                valueText = String.format(Locale.US, "%.2f", displayedScale),
                value = displayedScale,
                valueRange = 0.80f..1.25f,
                onValueChange = {
                    isDraggingScale = true
                    draftUiScale = (it * 20f).roundToInt() / 20f
                },
                onValueChangeFinished = {
                    isDraggingScale = false
                    viewModel.setUiScale(draftUiScale)
                }
            )
            if (settings.uiScale != 1.0f) {
                FlamingoDivider()
                SettingsNavigationRow(
                    title = stringResource(id = R.string.settings_performance_ui_scale_reset),
                    accentTitle = true,
                    onClick = { viewModel.setUiScale(1.0f) }
                )
            }
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_performance_ui_scale_desc))

        SettingsGroupSpacer()
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_nowplaying_show_volume_bar),
                checked = settings.nowPlayingShowVolumeBar,
                onCheckedChange = viewModel::setShowVolumeBar
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_fullscreen_cover),
                checked = settings.fullScreenStaticCover,
                onCheckedChange = viewModel::setFullScreenStaticCover
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_nowplaying_background_effect),
                checked = settings.nowPlayingBackgroundEffect,
                onCheckedChange = viewModel::setBackgroundEffect
            )
        }
        SettingsGroupSpacer(24.dp)
    }

    if (showCornerSheet) {
        ScreenCornerSetDialog(
            initialCornerDp = settings.screenCornerDp,
            onSave = { corner ->
                viewModel.setScreenCorner(corner)
                showCornerSheet = false
            },
            onDismiss = { showCornerSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenCornerSetDialog(
    initialCornerDp: Int,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
    dismissOnBackPress: Boolean = true
) {
    val colors = FlamingoTheme.colors
    var cornerValue by rememberSaveable { mutableFloatStateOf(initialCornerDp.coerceIn(0, 130).toFloat()) }

    FlamingoOptionSheet(
        title = stringResource(id = R.string.tip_corner_title),
        subTitle = stringResource(id = R.string.tip_corner_subtitle),
        cornerRadius = cornerValue.dp,
        applyNavigationBarsPadding = false,
        positiveText = stringResource(id = R.string.tip_corner_save),
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = dismissOnBackPress),
        icon = {
            Icon(
                painter = painterResource(id = R.drawable.ic_tips_roundcorner),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(62.dp)
            )
        },
        onPositive = { onSave(cornerValue.roundToInt()) },
        onDismissRequest = onDismiss
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FlamingoRoundedCornerShape(14.dp))
                .background(colors.surfaceElevated)
        ) {
            FlamingoStepperSlider(
                value = cornerValue,
                valueRange = 0f..130f,
                stepAmount = 1f,
                onValueChange = { cornerValue = it.roundToInt().toFloat() }
            )
        }
        Text(
            text = "${cornerValue.roundToInt()} dp · " + stringResource(id = R.string.tip_corner_desc),
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, start = 8.dp, end = 8.dp)
        )
    }
}
