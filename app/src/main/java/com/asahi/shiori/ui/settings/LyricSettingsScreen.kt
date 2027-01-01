package com.asahi.shiori.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.lyrics.ruby.DEFAULT_RUBY_DICT_REPO_URL
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.theme.FlamingoTheme

private const val RUBY_DICT_GITHUB_URL = "https://github.com/0nnn/shiori-ruby-dict"

@Composable
fun LyricSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val rubyCacheInfo by viewModel.rubyDictCacheInfo.collectAsState()
    var showRubySourceDialog by remember { mutableStateOf(false) }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_performance_lyric_title),
        compactHeader = true,
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        LyricSettingsContent(
            settings = settings,
            onLyricFontSizeSp = viewModel::setLyricFontSizeSp,
            onLyricWeight = viewModel::setLyricWeight,
            onLyricLineBalance = viewModel::setLyricLineBalance,
            onLyricBlurEffect = viewModel::setLyricBlurEffect,
            onNowPlayingTranslation = viewModel::setNowPlayingTranslation,
            onLyricFuriganaEnabled = viewModel::setLyricFuriganaEnabled,
            onLyricCleanRedundantRuby = viewModel::setLyricCleanRedundantRuby,
            onEmbeddedLyricsFirst = viewModel::setEmbeddedLyricsFirst,
            onLyricFilterCredits = viewModel::setLyricFilterCredits,
            onLandscapeVerticalCjkEnabled = viewModel::setLandscapeVerticalCjkEnabled,
            onReset = viewModel::resetLyricSettings
        )

        val onlineRubyActive = settings.onlineRubyDictEnabled
        SettingsGroupSpacer()
        SettingsSectionHeader(
            text = stringResource(id = R.string.settings_ruby_dict_section),
            valueText = if (rubyCacheInfo.cachedSongCount > 0) {
                stringResource(id = R.string.settings_ruby_dict_count, rubyCacheInfo.cachedSongCount)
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
