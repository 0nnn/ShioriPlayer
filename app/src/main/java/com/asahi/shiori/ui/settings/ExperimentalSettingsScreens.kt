package com.asahi.shiori.ui.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.domain.model.FluidQuality
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiConnectionTestResult
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.ai.formatAiError
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoValueSlider
import com.asahi.shiori.ui.theme.FlamingoTheme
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoFuriganaSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val colors = FlamingoTheme.colors
    val settings by viewModel.settings.collectAsState()

    var baseUrlInput by remember { mutableStateOf(settings.aiApiBaseUrl) }
    var apiKeyInput by remember { mutableStateOf(settings.aiApiKey) }
    var modelInput by remember { mutableStateOf(settings.aiModel) }
    var initialized by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(settings.aiApiBaseUrl, settings.aiApiKey, settings.aiModel) {
        if (!initialized) {
            baseUrlInput = settings.aiApiBaseUrl
            apiKeyInput = settings.aiApiKey
            modelInput = settings.aiModel
            initialized = true
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.divider,
        focusedTextColor = colors.onBackground,
        unfocusedTextColor = colors.onBackground,
        cursorColor = colors.primary,
        focusedLabelColor = colors.primary,
        unfocusedLabelColor = colors.textSecondary
    )

    fun persistConfig() {
        val cleanBase = baseUrlInput.trim().ifEmpty { AiTranslationService.DEFAULT_BASE_URL }
        val cleanModel = modelInput.trim().ifEmpty { AiTranslationService.DEFAULT_MODEL }
        val cleanKey = apiKeyInput.trim()
        baseUrlInput = cleanBase
        modelInput = cleanModel
        apiKeyInput = cleanKey
        viewModel.setAiApiBaseUrl(cleanBase)
        viewModel.setAiApiKey(cleanKey)
        viewModel.setAiModel(cleanModel)
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { persistConfig() }
    }

    val langOptions = listOf(
        AiTargetLanguage.ZH_CN to stringResource(id = R.string.settings_exp_ai_lang_zh_cn),
        AiTargetLanguage.ZH_TW to stringResource(id = R.string.settings_exp_ai_lang_zh_tw),
        AiTargetLanguage.EN to stringResource(id = R.string.settings_exp_ai_lang_en),
        AiTargetLanguage.JA to stringResource(id = R.string.settings_exp_ai_lang_ja)
    )

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_exp_auto_furigana_title),
        onBack = onBack?.let { back ->
            {
                persistConfig()
                back()
            }
        },
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_ai_auto_translate_title),
                checked = settings.aiAutoTranslateEnabled,
                onCheckedChange = { enabled ->
                    persistConfig()
                    viewModel.setAiAutoTranslateEnabled(enabled)
                }
            )
            FlamingoDivider()
            SettingsSelectRow(
                title = stringResource(id = R.string.settings_exp_ai_target_language_title),
                options = langOptions,
                selected = settings.aiTargetLanguage,
                onSelect = viewModel::setAiTargetLanguage
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_exp_ai_api_section))
        FlamingoGroupedCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = baseUrlInput,
                    onValueChange = {
                        baseUrlInput = it
                        viewModel.setAiApiBaseUrl(it)
                    },
                    label = { Text(stringResource(id = R.string.settings_exp_ai_base_url)) },
                    placeholder = { Text(AiTranslationService.DEFAULT_BASE_URL) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = {
                        apiKeyInput = it
                        viewModel.setAiApiKey(it)
                    },
                    label = { Text(stringResource(id = R.string.settings_exp_ai_api_key)) },
                    placeholder = { Text("sk-...") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) ShioriIcons.VisibilityOff else ShioriIcons.Visibility,
                                contentDescription = null,
                                tint = colors.textSecondary
                            )
                        }
                    },
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = modelInput,
                    onValueChange = {
                        modelInput = it
                        viewModel.setAiModel(it)
                    },
                    label = { Text(stringResource(id = R.string.settings_exp_ai_model)) },
                    placeholder = { Text(AiTranslationService.DEFAULT_MODEL) },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (fetchedModels.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        fetchedModels.forEach { m ->
                            val selected = modelInput.trim() == m
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) colors.primary.copy(alpha = 0.16f) else colors.divider.copy(alpha = 0.45f),
                                modifier = Modifier.clickable {
                                    modelInput = m
                                    viewModel.setAiModel(m)
                                }
                            ) {
                                Text(
                                    text = m,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.primary else colors.onBackground,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_ai_test_connection),
                accentTitle = true,
                enabled = !isTesting && apiKeyInput.isNotBlank(),
                trailing = if (isTesting) {
                    {
                        CircularProgressIndicator(
                            color = colors.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                onClick = {
                    persistConfig()
                    isTesting = true
                    viewModel.testAiConnection(
                        AiApiConfig(
                            baseUrl = baseUrlInput,
                            apiKey = apiKeyInput,
                            model = modelInput
                        )
                    ) { res ->
                        isTesting = false
                        when (res) {
                            is AiConnectionTestResult.Success -> {
                                fetchedModels = res.sampleModels
                                val msg = context.getString(R.string.settings_exp_ai_test_ok, res.modelCount)
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                            is AiConnectionTestResult.Failure -> {
                                val reason = formatAiError(context, res.code, res.detail, res.httpCode)
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.settings_exp_ai_test_failed, reason),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            )
        }

        SettingsGroupSpacer()
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_ai_clear_cache),
                onClick = {
                    viewModel.clearAiTranslationCache {
                        Toast.makeText(context, R.string.settings_exp_ai_cache_cleared, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
        SettingsGroupSpacer(24.dp)
    }
}
