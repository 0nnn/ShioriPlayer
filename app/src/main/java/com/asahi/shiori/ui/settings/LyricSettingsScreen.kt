package com.asahi.shiori.ui.settings

import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.parser.FuriganaParser
import com.asahi.shiori.lyrics.ruby.DEFAULT_RUBY_DICT_REPO_URL
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoStepperSlider
import com.asahi.shiori.ui.lyrics.RubyLineLayout
import com.asahi.shiori.ui.lyrics.buildLyricMainTextStyle
import com.asahi.shiori.ui.lyrics.buildLyricRubyTextStyle
import com.asahi.shiori.ui.theme.FlamingoTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PREVIEW_LYRIC_ANNOTATED = "{笑顔|えがお}に{花咲|はなさ}く{君|きみ}の{目|め}が"
private const val RUBY_DICT_GITHUB_URL = "https://github.com/0nnn/shiori-ruby-dict"

@Composable
fun LyricSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val colors = FlamingoTheme.colors
    val settings by viewModel.settings.collectAsState()
    val rubySyncInfo by viewModel.rubyDictSyncInfo.collectAsState()
    val weights = LyricWeight.entries
    val currentWeightIndex = weights.indexOf(settings.lyricWeight).coerceAtLeast(0)
    var showRubySourceDialog by remember { mutableStateOf(false) }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_performance_lyric_title),
        compactHeader = true,
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        LyricPreviewCard(
            fontSizeSp = settings.lyricFontSizeSp,
            weight = settings.lyricWeight,
            lineBalance = settings.lyricLineBalance,
            showFurigana = settings.lyricFuriganaEnabled
        )

        SettingsGroupSpacer()
        SettingsSectionHeader(
            text = stringResource(id = R.string.settings_performance_lyric_font_size),
            valueText = String.format(Locale.US, "%.1f sp", settings.lyricFontSizeSp)
        )
        FlamingoGroupedCard {
            FlamingoStepperSlider(
                value = settings.lyricFontSizeSp,
                valueRange = 18f..44f,
                stepAmount = 0.5f,
                onValueChange = { viewModel.setLyricFontSizeSp((it * 2f).roundToInt() / 2f) }
            )
            if (abs(settings.lyricFontSizeSp - 30.5f) > 0.01f) {
                FlamingoDivider()
                SettingsNavigationRow(
                    title = stringResource(id = R.string.settings_performance_lyric_font_size_reset),
                    accentTitle = true,
                    onClick = { viewModel.setLyricFontSizeSp(30.5f) }
                )
            }
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(
            text = stringResource(id = R.string.settings_performance_lyric_style_font_weight),
            valueText = settings.lyricWeight.name
                .split('_')
                .joinToString(" ") { part -> part.lowercase().replaceFirstChar { it.uppercase() } }
        )
        FlamingoGroupedCard {
            FlamingoStepperSlider(
                value = currentWeightIndex.toFloat(),
                valueRange = 0f..weights.lastIndex.toFloat(),
                stepAmount = 1f,
                onValueChange = {
                    val idx = it.roundToInt().coerceIn(0, weights.lastIndex)
                    viewModel.setLyricWeight(weights[idx])
                }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_performance_lyric_others))
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_lyric_line_balance),
                checked = settings.lyricLineBalance,
                onCheckedChange = viewModel::setLyricLineBalance
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_lyric_furigana),
                checked = settings.lyricFuriganaEnabled,
                onCheckedChange = viewModel::setLyricFuriganaEnabled
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_lyric_clean_redundant_ruby),
                checked = settings.lyricCleanRedundantRuby,
                onCheckedChange = viewModel::setLyricCleanRedundantRuby
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_lyric_blur_effect),
                checked = settings.lyricBlurEffect,
                onCheckedChange = viewModel::setLyricBlurEffect
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_lyric_filter_credits),
                checked = settings.lyricFilterCredits,
                onCheckedChange = viewModel::setLyricFilterCredits
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_lyric_embedded_first),
                checked = settings.embeddedLyricsFirst,
                onCheckedChange = viewModel::setEmbeddedLyricsFirst
            )
        }

        val onlineRubyActive = settings.onlineRubyDictEnabled
        SettingsGroupSpacer()
        SettingsSectionHeader(
            text = stringResource(id = R.string.settings_ruby_dict_section),
            valueText = if (rubySyncInfo.songCount > 0) {
                stringResource(id = R.string.settings_ruby_dict_count, rubySyncInfo.songCount)
            } else {
                null
            }
        )
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_ruby_dict_enable),
                checked = settings.onlineRubyDictEnabled,
                onCheckedChange = viewModel::setOnlineRubyDictEnabled
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_ruby_dict_source),
                enabled = onlineRubyActive,
                onClick = { showRubySourceDialog = true }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_ruby_dict_sync_now),
                accentTitle = true,
                enabled = onlineRubyActive && !rubySyncInfo.isSyncing,
                trailing = if (rubySyncInfo.isSyncing) {
                    {
                        CircularProgressIndicator(
                            color = colors.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                onClick = {
                    viewModel.syncRubyDictNow(settings.rubyDictRepoUrl) { ok, count ->
                        val msg = if (ok) {
                            context.getString(R.string.settings_ruby_dict_sync_ok, count)
                        } else {
                            context.getString(R.string.settings_ruby_dict_sync_failed)
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_ruby_dict_clear_cache),
                onClick = {
                    viewModel.clearRubyDictCache {
                        Toast.makeText(context, R.string.settings_ruby_dict_cache_cleared, Toast.LENGTH_SHORT).show()
                    }
                }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_ruby_dict_open_repo),
                onClick = { openExternalUrl(context, RUBY_DICT_GITHUB_URL) }
            )
        }
        SettingsGroupSpacer(24.dp)
    }

    if (showRubySourceDialog) {
        RubyDictSourceDialog(
            initialRepoUrl = settings.rubyDictRepoUrl,
            initialApiUrl = settings.rubyDictApiUrl,
            onDismiss = { showRubySourceDialog = false },
            onConfirm = { repoUrl, apiUrl ->
                viewModel.setRubyDictRepoUrl(repoUrl)
                viewModel.setRubyDictApiUrl(apiUrl)
                showRubySourceDialog = false
            }
        )
    }
}

@Composable
private fun RubyDictSourceDialog(
    initialRepoUrl: String,
    initialApiUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    val colors = FlamingoTheme.colors
    var repoInput by remember(initialRepoUrl) { mutableStateOf(initialRepoUrl) }
    var apiInput by remember(initialApiUrl) { mutableStateOf(initialApiUrl) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.divider,
        focusedTextColor = colors.onBackground,
        unfocusedTextColor = colors.onBackground,
        cursorColor = colors.primary,
        focusedLabelColor = colors.primary,
        unfocusedLabelColor = colors.textSecondary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardBackground,
        title = {
            Text(
                text = stringResource(id = R.string.settings_ruby_dict_source),
                color = colors.onBackground,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text(stringResource(id = R.string.settings_ruby_dict_repo_url)) },
                    placeholder = { Text(DEFAULT_RUBY_DICT_REPO_URL) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiInput,
                    onValueChange = { apiInput = it },
                    label = { Text(stringResource(id = R.string.settings_ruby_dict_api_url)) },
                    placeholder = { Text("https://api.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(repoInput, apiInput) }) {
                Text(stringResource(id = R.string.action_confirm), color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.action_cancel), color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun LyricPreviewCard(
    fontSizeSp: Float,
    weight: LyricWeight,
    lineBalance: Boolean,
    showFurigana: Boolean
) {
    val colors = FlamingoTheme.colors
    val previewLine = remember {
        val parsed = FuriganaParser.parse(PREVIEW_LYRIC_ANNOTATED)
        LyricLine(
            startMs = 0L,
            endMs = 4000L,
            plainText = parsed.plainText,
            rubies = parsed.rubies
        )
    }
    val mainStyle = remember(fontSizeSp, weight, lineBalance) {
        buildLyricMainTextStyle(fontSizeSp, weight, lineBalance)
    }
    val rubyStyle = remember(mainStyle) { buildLyricRubyTextStyle(mainStyle) }
    val measurer = rememberTextMeasurer(cacheSize = 64)

    val rubyProgress by animateFloatAsState(
        targetValue = if (showFurigana) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 280f),
        label = "preview_ruby_progress"
    )

    FlamingoGroupedCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 22.dp)
        ) {
            RubyLineLayout(
                line = previewLine,
                mainStyle = mainStyle,
                rubyStyle = rubyStyle,
                measurer = measurer,
                rubyProgress = rubyProgress,
                lineBalance = lineBalance,
                isCurrent = true,
                isWordSweepActive = false,
                focusedColor = colors.onBackground.copy(alpha = 0.90f),
                unfocusedColor = colors.onBackground.copy(alpha = 0.45f),
                rubyFocusedColor = colors.onBackground.copy(alpha = 0.62f),
                rubyUnfocusedColor = colors.onBackground.copy(alpha = 0.30f),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            val subSizeSp = (fontSizeSp * 0.56f).coerceIn(13f, 22f)
            Text(
                text = "Your smiling eyes are flower-like\n你笑时眼眸如花",
                fontSize = subSizeSp.sp,
                lineHeight = (subSizeSp * 1.32f).sp,
                fontFamily = mainStyle.fontFamily,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground.copy(alpha = 0.32f)
            )
        }
    }
}
