package com.asahi.shiori.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoGridScreen
import com.asahi.shiori.ui.components.FlamingoSearchBar
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout

@Composable
fun AlbumsScreen(
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val albums by viewModel.albums.collectAsState()
    val colors = FlamingoTheme.colors
    var query by rememberSaveable { mutableStateOf("") }

    val stablePaneWidth = LocalStablePaneWidthDp.current
    val effectivePaneWidth = if (stablePaneWidth.isSpecified) stablePaneWidth else LocalWindowMetrics.current.widthDp
    val gridColumns = remember(effectivePaneWidth) {
        calculateAdaptiveImageLayout(
            containerWidth = effectivePaneWidth,
            startPadding = 18.dp,
            endPadding = 18.dp,
            minImageSize = 148.dp,
            spacing = 15.dp
        ).itemCount.coerceAtLeast(2)
    }

    val filtered = remember(albums, query) {
        val q = query.trim()
        if (q.isEmpty()) albums else albums.filter {
            it.name.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
        }
    }

    FlamingoGridScreen(
        title = stringResource(id = R.string.page_library_albums),
        onBack = onBack,
        columns = gridColumns,
        searchBar = {
            FlamingoSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(id = R.string.page_library_search_album)
            )
        }
    ) {
        if (filtered.isEmpty()) {
            item(key = "albums_empty", span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.tip_no_album_info),
                        fontSize = 15.sp,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            items(
                items = filtered,
                key = { it.name }
            ) { album ->
                val cardShape = remember { FlamingoRoundedCornerShape(8.dp) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { onAlbumClick(album.name) }
                ) {
                    FlamingoCoverImage(
                        uri = album.artworkUri,
                        cornerRadius = 7.dp,
                        quality = CoverQuality.MEDIUM,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = album.name,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist,
                        fontSize = 12.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
