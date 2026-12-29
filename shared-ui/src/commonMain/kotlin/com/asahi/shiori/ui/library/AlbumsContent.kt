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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaAlbum
import com.asahi.shiori.ui.components.FlamingoGridScreen
import com.asahi.shiori.ui.components.FlamingoSearchBar
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout

/**
 * Single-source Shiori albums grid screen shared across Android, DeX, and Desktop.
 */
@Composable
fun AlbumsContent(
    albums: List<MediaAlbum>,
    onAlbumClick: (MediaAlbum) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    emptyState: (@Composable () -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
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
        title = strings.navAlbums,
        onBack = onBack,
        columns = gridColumns,
        modifier = modifier,
        searchBar = {
            FlamingoSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = strings.searchAlbumsHint
            )
        }
    ) {
        if (filtered.isEmpty()) {
            item(key = "albums_empty", span = { GridItemSpan(maxLineSpan) }) {
                if (albums.isEmpty() && emptyState != null) {
                    emptyState()
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = strings.emptyAlbums,
                            fontSize = 15.sp,
                            color = colors.textSecondary
                        )
                    }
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
                        .clickable { onAlbumClick(album) }
                ) {
                    ShioriCoverArt(
                        artworkUri = album.artworkUri,
                        contentDescription = album.name,
                        cornerRadius = 7.dp,
                        placeholderIconSize = 36.dp,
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
