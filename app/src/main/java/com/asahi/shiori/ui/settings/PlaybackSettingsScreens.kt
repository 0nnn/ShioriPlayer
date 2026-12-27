package com.asahi.shiori.ui.settings

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoValueSlider
import com.asahi.shiori.ui.theme.FlamingoTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ListeningHistorySettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val colors = FlamingoTheme.colors
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_play_history_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_play_history),
                checked = settings.listenHistoryEnabled,
                onCheckedChange = viewModel::setListenHistoryEnabled
            )
            FlamingoDivider()
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_play_history_ratio),
                valueText = "${settings.historyMinRatioPercent}%",
                value = settings.historyMinRatioPercent.toFloat(),
                valueRange = 10f..100f,
                enabled = settings.listenHistoryEnabled,
                onValueChange = {
                    viewModel.setHistoryMinRatioPercent(((it / 5f).roundToInt() * 5).coerceIn(10, 100))
                }
            )
            FlamingoDivider()
            val secs = settings.historyMinDurationSec
            FlamingoValueSlider(
                title = stringResource(id = R.string.settings_play_history_duration),
                valueText = String.format(Locale.US, "%02d:%02d", secs / 60, secs % 60),
                value = secs.toFloat(),
                valueRange = 10f..300f,
                enabled = settings.listenHistoryEnabled,
                onValueChange = {
                    viewModel.setHistoryMinDurationSec(it.roundToInt().coerceIn(10, 300))
                }
            )
        }
        SettingsSectionFooter(stringResource(id = R.string.settings_play_history_rules_desc))

        SettingsGroupSpacer()
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_play_history_clear),
                accentTitle = true,
                onClick = { showClearConfirm = true }
            )
        }
        SettingsGroupSpacer(24.dp)
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = colors.cardBackground,
            title = {
                Text(
                    text = stringResource(id = R.string.settings_play_history_clear),
                    color = colors.onBackground,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = stringResource(id = R.string.settings_play_history_clear_confirm),
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearHistory()
                        Toast.makeText(context, R.string.settings_play_history_cleared, Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(id = R.string.action_confirm), color = colors.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(id = R.string.action_cancel), color = colors.textSecondary)
                }
            }
        )
    }
}
