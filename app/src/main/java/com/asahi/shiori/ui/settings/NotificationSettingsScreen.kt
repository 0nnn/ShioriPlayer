package com.asahi.shiori.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard

@Composable
fun NotificationSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_performance_notification_title),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_notification_basic_enable_icon_title),
                checked = settings.notificationEnableIcon,
                onCheckedChange = viewModel::setNotificationEnableIcon
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_performance_ui_notification_others_smaller_icon_title),
                checked = settings.notificationSmallerIcon,
                onCheckedChange = viewModel::setNotificationSmallerIcon
            )
        }
        SettingsGroupSpacer(24.dp)
    }
}
