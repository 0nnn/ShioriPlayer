package com.asahi.shiori.ui.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.theme.FlamingoTheme

@Composable
fun LibraryScreen(
    onOpenSettings: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenArtists: () -> Unit,
    onOpenAlbums: () -> Unit,
    onOpenAllSongs: () -> Unit
) {
    FlamingoListScreen(
        title = stringResource(id = R.string.page_library_title),
        rightIcon = Icons.Outlined.AccountCircle,
        onRightIcon = onOpenSettings
    ) {
        item(key = "library_categories") {
            LibraryCategoryRow(
                iconRes = R.drawable.ic_library_link_icon_playlists,
                label = stringResource(id = R.string.page_library_playlists),
                onClick = onOpenPlaylists
            )
            FlamingoDivider(startIndent = 62.dp)
            LibraryCategoryRow(
                iconRes = R.drawable.ic_library_link_icon_artists,
                label = stringResource(id = R.string.page_library_artists),
                onClick = onOpenArtists
            )
            FlamingoDivider(startIndent = 62.dp)
            LibraryCategoryRow(
                iconRes = R.drawable.ic_library_link_icon_album,
                label = stringResource(id = R.string.page_library_albums),
                onClick = onOpenAlbums
            )
            FlamingoDivider(startIndent = 62.dp)
            LibraryCategoryRow(
                iconRes = R.drawable.ic_library_link_icon_songs,
                label = stringResource(id = R.string.page_library_songs),
                onClick = onOpenAllSongs
            )
            FlamingoDivider(startIndent = 62.dp)
        }
    }
}

@Composable
private fun LibraryCategoryRow(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = colors.primary,
            modifier = Modifier
                .padding(end = 6.dp)
                .size(40.dp)
        )
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Normal,
            color = colors.onBackground,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painter = painterResource(id = R.drawable.ic_action_next),
            contentDescription = null,
            tint = colors.onBackground,
            modifier = Modifier
                .height(12.dp)
                .alpha(0.30f)
        )
    }
}
