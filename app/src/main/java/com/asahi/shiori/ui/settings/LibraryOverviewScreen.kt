package com.asahi.shiori.ui.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

@Composable
fun LibraryOverviewScreen(
    onBack: (() -> Unit)? = null,
    onOpenFolder: (String, String) -> Unit,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val folders by viewModel.folders.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val scanning by viewModel.isScanning.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val shape = remember { FlamingoRoundedCornerShape(8.dp) }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_library_overview),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        LibraryOverviewContent(
            settings = settings,
            trackCount = tracks.size,
            albumCount = albums.size,
            artistCount = artists.size,
            folders = folders,
            scanning = scanning,
            onRefreshEveryTime = viewModel::setRefreshEveryTime,
            onExcludeShort = viewModel::setExcludeUnderOneMinute,
            onEmbeddedCover = viewModel::setReadEmbeddedCover,
            onRescan = {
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
            },
            onSetHidden = viewModel::setFolderHidden,
            onOpen = onOpenFolder,
            folderIcon = {
                Image(
                    painter = painterResource(id = R.drawable.placeholder_folder),
                    contentDescription = null,
                    modifier = Modifier.padding(start = 16.dp).size(54.dp).clip(shape).hairlineBorder(shape)
                )
            }
        )
        if (folders.isEmpty()) SettingsSectionFooter(stringResource(R.string.settings_library_empty_folders))
    }
}
