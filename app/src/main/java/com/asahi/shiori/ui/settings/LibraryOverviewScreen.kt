package com.asahi.shiori.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoColumnScreen
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGroupedCard
import com.asahi.shiori.ui.components.FlamingoSwitch
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

@Composable
fun LibraryOverviewScreen(
    onBack: (() -> Unit)? = null,
    onOpenFolder: (String, String) -> Unit,
    constrainMaxWidth: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val folders by viewModel.folders.collectAsState()
    val colors = FlamingoTheme.colors
    val shape = remember { FlamingoRoundedCornerShape(8.dp) }

    FlamingoColumnScreen(
        title = stringResource(id = R.string.settings_library_overview),
        onBack = onBack,
        constrainMaxWidth = constrainMaxWidth
    ) {
        if (folders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 72.dp, horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.settings_library_empty_folders),
                    fontSize = 15.sp,
                    color = colors.textSecondary
                )
            }
        } else {
            FlamingoGroupedCard {
                folders.forEachIndexed { index, folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                            .clickable { onOpenFolder(folder.path, folder.name) }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.placeholder_folder),
                            contentDescription = null,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(shape)
                                .hairlineBorder(shape)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(id = R.string.settings_library_folder_tracks, folder.trackCount),
                                fontSize = 12.5.sp,
                                color = colors.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FlamingoSwitch(
                            checked = !folder.isHidden,
                            onCheckedChange = { visible ->
                                viewModel.setFolderHidden(folder.path, !visible)
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            painter = painterResource(id = R.drawable.ic_action_next),
                            contentDescription = null,
                            tint = colors.onBackground,
                            modifier = Modifier
                                .height(12.dp)
                                .alpha(0.30f)
                        )
                    }
                    if (index < folders.lastIndex) {
                        FlamingoDivider(startIndent = 82.dp)
                    }
                }
            }
        }
        SettingsGroupSpacer(24.dp)
    }
}
