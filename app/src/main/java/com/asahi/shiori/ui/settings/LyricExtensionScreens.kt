package com.asahi.shiori.ui.settings

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard

@Composable
fun ColorOsLyricSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_extend_coloros_lyric),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_extend_coloros_lyric),
                checked = settings.colorOsLockscreenLyricEnabled,
                onCheckedChange = viewModel::setColorOsLockscreenLyricEnabled
            )
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_extend_coloros_lyric_desc))
        SettingsGroupSpacer(24.dp)
    }
}

@Composable
fun LyriconSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val connected by viewModel.lyriconConnected.collectAsState()

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_extend_lyricon),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_others_statusbarlyric_basic_switch),
                checked = settings.lyriconEnabled,
                onCheckedChange = viewModel::setLyriconEnabled
            )
            FlamingoDivider()
            SettingsInfoRow(
                title = stringResource(id = R.string.settings_statusbarlyric_lyricon_status),
                desc = stringResource(
                    id = if (connected) {
                        R.string.settings_statusbarlyric_lyricon_status_connected
                    } else {
                        R.string.settings_statusbarlyric_lyricon_status_disconnected
                    }
                )
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_statusbarlyric_lyricon_translation),
                checked = settings.lyriconDisplayTranslation,
                enabled = settings.lyriconEnabled,
                onCheckedChange = viewModel::setLyriconDisplayTranslation
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_statusbarlyric_lyricon_repo),
                desc = "github.com/tomakino/lyricon",
                onClick = { openExternalUrl(context, "https://github.com/tomakino/lyricon") }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_others_statusbarlyric_debug))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_others_statusbarlyric_debug_send_lyric),
                accentTitle = true,
                enabled = settings.lyriconEnabled,
                onClick = {
                    val debugMsg = "[${(100000..9999999).random()}] Shiori Lyricon Debug"
                    viewModel.sendLyriconDebugText(debugMsg)
                    Toast.makeText(context, R.string.lyricon_debug_sent, Toast.LENGTH_SHORT).show()
                }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_others_statusbarlyric_debug_clear_lyric),
                accentTitle = true,
                enabled = settings.lyriconEnabled,
                onClick = {
                    viewModel.clearLyriconLyric()
                    Toast.makeText(context, R.string.lyricon_debug_cleared, Toast.LENGTH_SHORT).show()
                }
            )
        }
        SettingsGroupSpacer(24.dp)
    }
}
