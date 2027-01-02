package com.asahi.shiori.ui.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.FluidQuality
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoValueSlider
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FluidShaderSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val settings by viewModel.settings.collectAsState()
    val shaderOn = supported && settings.fluidShaderEnabled
    val manualOn = shaderOn && settings.fluidShaderManualAdjust

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_exp_shader_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_shader_enable),
                checked = shaderOn,
                enabled = supported,
                onCheckedChange = viewModel::setFluidShaderEnabled
            )
            FlamingoDivider()
            SettingsSelectRow(
                title = stringResource(id = R.string.settings_exp_shader_quality),
                options = listOf(
                    FluidQuality.LOW to stringResource(id = R.string.shader_quality_low),
                    FluidQuality.BALANCED to stringResource(id = R.string.shader_quality_balanced),
                    FluidQuality.HIGH to stringResource(id = R.string.shader_quality_high),
                    FluidQuality.NATIVE to stringResource(id = R.string.shader_quality_native)
                ),
                selected = settings.fluidShaderQuality,
                enabled = shaderOn,
                onSelect = viewModel::setFluidShaderQuality
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_shader_audio_scale),
                checked = settings.fluidShaderAudioScale,
                enabled = shaderOn,
                onCheckedChange = viewModel::setFluidShaderAudioScale
            )
        }

        SettingsGroupSpacer()
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_shader_manual),
                checked = settings.fluidShaderManualAdjust,
                enabled = shaderOn,
                onCheckedChange = viewModel::setFluidShaderManualAdjust
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_exp_shader_blur),
                valueText = String.format(Locale.US, "%.2f", settings.fluidShaderBlurStrength),
                value = settings.fluidShaderBlurStrength,
                valueRange = 0.25f..2.0f,
                enabled = manualOn,
                onValueChange = { viewModel.setFluidShaderBlurStrength((it * 20f).roundToInt() / 20f) }
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_exp_shader_speed),
                valueText = String.format(Locale.US, "%.2f", settings.fluidShaderAnimSpeed),
                value = settings.fluidShaderAnimSpeed,
                valueRange = 0.2f..2.0f,
                enabled = manualOn,
                onValueChange = { viewModel.setFluidShaderAnimSpeed((it * 20f).roundToInt() / 20f) }
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_exp_shader_audio_response),
                valueText = String.format(Locale.US, "%.2f", settings.fluidShaderAudioResponse),
                value = settings.fluidShaderAudioResponse,
                valueRange = 0.0f..2.0f,
                enabled = manualOn,
                onValueChange = { viewModel.setFluidShaderAudioResponse((it * 20f).roundToInt() / 20f) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_shader_reset),
                accentTitle = true,
                enabled = shaderOn,
                onClick = {
                    viewModel.resetFluidShaderDefaults()
                    Toast.makeText(context, R.string.settings_exp_shader_reset_done, Toast.LENGTH_SHORT).show()
                }
            )
        }
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun VocalSeparationSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_exp_vocal_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_vocal_enable),
                checked = settings.vocalSeparationEnabled,
                onCheckedChange = viewModel::setVocalSeparationEnabled
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_exp_vocal_strength),
                valueText = "${(settings.vocalSeparationStrength * 100f).roundToInt()}%",
                value = settings.vocalSeparationStrength,
                valueRange = 0.2f..1.0f,
                enabled = settings.vocalSeparationEnabled,
                onValueChange = { viewModel.setVocalSeparationStrength((it * 20f).roundToInt() / 20f) }
            )
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_exp_vocal_desc))
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun LandscapePlayerSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val pureModeOn = settings.landscapeVerticalLyricsEnabled

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_exp_landscape_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_landscape_pure_mode),
                checked = pureModeOn,
                onCheckedChange = viewModel::setLandscapeVerticalLyricsEnabled
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_landscape_vertical_cjk),
                checked = settings.landscapeVerticalCjkEnabled,
                enabled = pureModeOn,
                onCheckedChange = viewModel::setLandscapeVerticalCjkEnabled
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_landscape_phone_immersive),
                checked = settings.landscapePhoneImmersiveEnabled,
                onCheckedChange = viewModel::setLandscapePhoneImmersiveEnabled
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_landscape_immersive_status),
                checked = settings.landscapeImmersiveStatusInfoEnabled,
                enabled = settings.landscapePhoneImmersiveEnabled,
                onCheckedChange = viewModel::setLandscapeImmersiveStatusInfoEnabled
            )
        }
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun AutoFuriganaSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val credentialPersistenceAvailable by viewModel.credentialPersistenceAvailable.collectAsState()
    val count by viewModel.translationCount.collectAsState()
    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_exp_auto_furigana_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        TranslationSettingsContent(
            settings, count,
            onEnable = viewModel::setAiAutoTranslateEnabled,
            onTarget = viewModel::setAiTargetLanguage,
            onSave = viewModel::setAiConfig,
            onTest = viewModel::testAiConnection,
            onClear = viewModel::clearAiTranslationCache,
            credentialPersistenceAvailable = credentialPersistenceAvailable
        )
        SettingsGroupSpacer(24.dp)
    }
}
