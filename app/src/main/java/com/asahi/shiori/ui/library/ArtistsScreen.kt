package com.asahi.shiori.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoGridScreen
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.FlamingoSearchBar
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout

@Composable
fun ArtistsScreen(
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val artists by viewModel.artists.collectAsState()
    val colors = FlamingoTheme.colors
    var query by rememberSaveable { mutableStateOf("") }

    val stablePaneWidth = LocalStablePaneWidthDp.current
    val effectivePaneWidth = if (stablePaneWidth.isSpecified) stablePaneWidth else LocalWindowMetrics.current.widthDp
    val useGrid = effectivePaneWidth >= 600.dp

    val filtered = remember(artists, query) {
        val q = query.trim()
        if (q.isEmpty()) artists else artists.filter { it.name.contains(q, ignoreCase = true) }
    }

    if (useGrid) {
        val columns = remember(effectivePaneWidth) {
            calculateAdaptiveImageLayout(
                containerWidth = effectivePaneWidth,
                startPadding = 20.dp,
                endPadding = 20.dp,
                minImageSize = 132.dp,
                spacing = 18.dp
            ).itemCount.coerceAtLeast(3)
        }
        FlamingoGridScreen(
            title = stringResource(id = R.string.page_library_artists),
            onBack = onBack,
            columns = columns,
            horizontalPadding = 20.dp,
            horizontalSpacing = 18.dp,
            verticalSpacing = 22.dp,
            searchBar = {
                FlamingoSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(id = R.string.page_library_search_artists)
                )
            }
        ) {
            if (filtered.isEmpty()) {
                item(key = "artists_empty_grid", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(id = R.string.page_library_empty_artists),
                            fontSize = 15.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                gridItems(
                    items = filtered,
                    key = { it.name }
                ) { artist ->
                    val cardShape = remember { FlamingoRoundedCornerShape(12.dp) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .clickable { onArtistClick(artist.name) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FlamingoCoverImage(
                            uri = artist.artworkUri,
                            shape = CircleShape,
                            quality = CoverQuality.MEDIUM,
                            placeholderRes = R.drawable.songcredits_monogram_person,
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .aspectRatio(1f)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = artist.name,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(id = R.string.page_library_album_desc, artist.trackCount),
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    } else {
        FlamingoListScreen(
            title = stringResource(id = R.string.page_library_artists),
            onBack = onBack,
            searchBar = {
                FlamingoSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(id = R.string.page_library_search_artists),
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .padding(top = 5.dp, bottom = 12.dp)
                )
            }
        ) {
            if (filtered.isEmpty()) {
                item(key = "artists_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(id = R.string.page_library_empty_artists),
                            fontSize = 15.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                items(
                    items = filtered,
                    key = { it.name }
                ) { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clickable { onArtistClick(artist.name) }
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlamingoCoverImage(
                            uri = artist.artworkUri,
                            shape = CircleShape,
                            quality = CoverQuality.THUMB,
                            placeholderRes = R.drawable.songcredits_monogram_person,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.width(13.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist.name,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(id = R.string.page_library_album_desc, artist.trackCount),
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                        Icon(
                            painter = painterResource(id = R.drawable.ic_action_next),
                            contentDescription = null,
                            tint = colors.onBackground,
                            modifier = Modifier
                                .height(13.dp)
                                .alpha(0.30f)
                        )
                    }
                    FlamingoDivider(startIndent = 81.dp)
                }
            }
        }
    }
}
