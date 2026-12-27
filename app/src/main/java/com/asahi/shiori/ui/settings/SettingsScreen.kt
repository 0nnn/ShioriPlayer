package com.asahi.shiori.ui.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.navigation.AppDestination
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics

private enum class SettingsDetailPane {
    LIBRARY_OVERVIEW,
    UI,
    LYRICS,
    NOTIFICATION,
    EXOPLAYER,
    CROSSFADE,
    REPLAY_GAIN,
    LISTENING_HISTORY,
    COLOROS_LYRIC,
    LYRICON,
    FLUID_SHADER,
    VOCAL_SEPARATION,
    LANDSCAPE,
    AI_ANNOTATIONS,
    ABOUT
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigate: (AppDestination) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val colors = FlamingoTheme.colors
    val settings by viewModel.settings.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()

    val windowMetrics = LocalWindowMetrics.current
    val stablePaneWidth = LocalStablePaneWidthDp.current
    val effectivePaneWidth = if (stablePaneWidth.isSpecified) stablePaneWidth else windowMetrics.widthDp
    val useTwoPane = windowMetrics.useTwoPaneSettings && effectivePaneWidth >= 720.dp

    var selectedPane by rememberSaveable { mutableStateOf(SettingsDetailPane.UI) }

    fun openDetail(pane: SettingsDetailPane, destination: AppDestination) {
        if (useTwoPane) {
            selectedPane = pane
        } else {
            onNavigate(destination)
        }
    }

    val masterContent: @Composable ColumnScope.() -> Unit = {
        SettingsSectionHeader(stringResource(id = R.string.page_library_title))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_library_overview),
                selected = useTwoPane && selectedPane == SettingsDetailPane.LIBRARY_OVERVIEW,
                onClick = { openDetail(SettingsDetailPane.LIBRARY_OVERVIEW, AppDestination.LibraryOverview) }
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_library_refresh_everytime),
                checked = settings.refreshEveryTime,
                onCheckedChange = viewModel::setRefreshEveryTime
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_library_exclude_short),
                checked = settings.excludeUnderOneMinute,
                onCheckedChange = viewModel::setExcludeUnderOneMinute
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_library_read_embedded_cover),
                checked = settings.readEmbeddedCover,
                onCheckedChange = viewModel::setReadEmbeddedCover
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_library_refresh_now),
                accentTitle = true,
                enabled = !isScanning,
                trailing = if (isScanning) {
                    {
                        CircularProgressIndicator(
                            color = colors.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                onClick = {
                    val scanningToast = Toast.makeText(context, R.string.tip_scanning, Toast.LENGTH_SHORT)
                    scanningToast.show()
                    viewModel.scanLibrary { count ->
                        scanningToast.cancel()
                        val msg = if (count == 0) {
                            context.getString(R.string.tip_no_song)
                        } else {
                            context.getString(R.string.tip_scan_finished, count)
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_performance))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_performance_ui_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.UI,
                onClick = { openDetail(SettingsDetailPane.UI, AppDestination.UiSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_performance_lyric_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.LYRICS,
                onClick = { openDetail(SettingsDetailPane.LYRICS, AppDestination.LyricSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_landscape_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.LANDSCAPE,
                onClick = { openDetail(SettingsDetailPane.LANDSCAPE, AppDestination.LandscapePlayerSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_performance_notification_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.NOTIFICATION,
                onClick = { openDetail(SettingsDetailPane.NOTIFICATION, AppDestination.NotificationSettings) }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_audio))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_audio_exoplayer),
                selected = useTwoPane && selectedPane == SettingsDetailPane.EXOPLAYER,
                onClick = { openDetail(SettingsDetailPane.EXOPLAYER, AppDestination.ExoPlayerSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_audio_replay_gain),
                selected = useTwoPane && selectedPane == SettingsDetailPane.REPLAY_GAIN,
                onClick = { openDetail(SettingsDetailPane.REPLAY_GAIN, AppDestination.ReplayGainSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_audio_crossfade),
                selected = useTwoPane && selectedPane == SettingsDetailPane.CROSSFADE,
                onClick = { openDetail(SettingsDetailPane.CROSSFADE, AppDestination.CrossfadeSettings) }
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_audio_fade_in_out),
                checked = settings.fadePlayEnabled,
                onCheckedChange = viewModel::setFadePlayEnabled
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_play))
        FlamingoGroupedCard {
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_play_search_not_as_playlist),
                checked = settings.searchResultNotAsPlaylist,
                onCheckedChange = viewModel::setSearchResultNotAsPlaylist
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_play_history_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.LISTENING_HISTORY,
                onClick = { openDetail(SettingsDetailPane.LISTENING_HISTORY, AppDestination.ListeningHistorySettings) }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_extend))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_extend_coloros_lyric),
                selected = useTwoPane && selectedPane == SettingsDetailPane.COLOROS_LYRIC,
                onClick = { openDetail(SettingsDetailPane.COLOROS_LYRIC, AppDestination.ColorOsLyricSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_extend_lyricon),
                selected = useTwoPane && selectedPane == SettingsDetailPane.LYRICON,
                onClick = { openDetail(SettingsDetailPane.LYRICON, AppDestination.LyriconSettings) }
            )
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_experimental))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_shader_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.FLUID_SHADER,
                onClick = { openDetail(SettingsDetailPane.FLUID_SHADER, AppDestination.FluidShaderSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_vocal_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.VOCAL_SEPARATION,
                onClick = { openDetail(SettingsDetailPane.VOCAL_SEPARATION, AppDestination.VocalSeparationSettings) }
            )
            FlamingoDivider()
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_exp_auto_furigana_title),
                selected = useTwoPane && selectedPane == SettingsDetailPane.AI_ANNOTATIONS,
                onClick = { openDetail(SettingsDetailPane.AI_ANNOTATIONS, AppDestination.AutoFuriganaSettings) }
            )
            FlamingoDivider()
            SettingsSwitchRow(
                title = stringResource(id = R.string.settings_exp_audio_offload),
                checked = settings.audioOffloadEnabled,
                onCheckedChange = viewModel::setAudioOffloadEnabled
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                FlamingoDivider()
                SettingsSwitchRow(
                    title = stringResource(id = R.string.settings_exp_adaptive_refresh_rate),
                    checked = settings.adaptiveRefreshRateEnabled,
                    onCheckedChange = viewModel::setAdaptiveRefreshRateEnabled
                )
            }
        }

        SettingsGroupSpacer()
        SettingsSectionHeader(stringResource(id = R.string.settings_others))
        FlamingoGroupedCard {
            SettingsNavigationRow(
                title = stringResource(id = R.string.settings_others_about),
                selected = useTwoPane && selectedPane == SettingsDetailPane.ABOUT,
                onClick = { openDetail(SettingsDetailPane.ABOUT, AppDestination.About) }
            )
        }
        SettingsGroupSpacer(24.dp)
    }

    if (useTwoPane) {
        val masterWidth = if (windowMetrics.heightDp < 520.dp) {
            (effectivePaneWidth * 0.38f).coerceIn(260.dp, 316.dp)
        } else {
            (effectivePaneWidth * 0.37f).coerceIn(288.dp, 344.dp)
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.groupedBackground)
        ) {
            FlamingoColumnScreen(
                title = stringResource(id = R.string.page_settings_title),
                onBack = onBack,
                constrainMaxWidth = false,
                modifier = Modifier
                    .width(masterWidth)
                    .fillMaxHeight(),
                content = masterContent
            )
            Box(
                modifier = Modifier
                    .width(0.5.dp)
                    .fillMaxHeight()
                    .background(colors.divider)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                when (selectedPane) {
                    SettingsDetailPane.LIBRARY_OVERVIEW -> LibraryOverviewScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        onOpenFolder = { path, name ->
                            onNavigate(AppDestination.FolderTracks(path, name))
                        },
                        viewModel = viewModel
                    )
                    SettingsDetailPane.UI -> UiSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.LYRICS -> LyricSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.NOTIFICATION -> NotificationSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.EXOPLAYER -> ExoPlayerSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        onOpenMediaCodec = { onNavigate(AppDestination.MediaCodecList) },
                        onOpenFfmpegCodec = { onNavigate(AppDestination.FfmpegCodecList) },
                        viewModel = viewModel
                    )
                    SettingsDetailPane.CROSSFADE -> CrossfadeSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.REPLAY_GAIN -> ReplayGainSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.LISTENING_HISTORY -> ListeningHistorySettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.COLOROS_LYRIC -> ColorOsLyricSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.LYRICON -> LyriconSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.FLUID_SHADER -> FluidShaderSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.VOCAL_SEPARATION -> VocalSeparationSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.LANDSCAPE -> LandscapePlayerSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.AI_ANNOTATIONS -> AutoFuriganaSettingsScreen(
                        onBack = null,
                        constrainMaxWidth = false,
                        viewModel = viewModel
                    )
                    SettingsDetailPane.ABOUT -> AboutScreen(
                        onBack = null,
                        constrainMaxWidth = false
                    )
                }
            }
        }
    } else {
        FlamingoColumnScreen(
            title = stringResource(id = R.string.page_settings_title),
            onBack = onBack,
            content = masterContent
        )
    }
}
