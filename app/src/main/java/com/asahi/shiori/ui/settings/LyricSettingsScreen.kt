package com.asahi.shiori.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen

@Composable
fun LyricSettingsScreen(
    onBack: (() -> Unit)? = null,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val rubyCacheInfo by viewModel.rubyDictCacheInfo.collectAsState()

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

        RubyDictionaryContent(
            settings, rubyCacheInfo.cachedSongCount,
            onEnable = viewModel::setOnlineRubyDictEnabled,
            onSource = viewModel::setRubySource,
            onClear = viewModel::clearRubyDictCache,
            onOpen = { openExternalUrl(context, it) }
        )
        SettingsGroupSpacer(24.dp)
    }
}
