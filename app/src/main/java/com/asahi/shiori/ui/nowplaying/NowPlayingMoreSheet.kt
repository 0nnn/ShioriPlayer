package com.asahi.shiori.ui.nowplaying

import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class MoreMenuPage {
    Main,
    AddToPlaylist,
    LyricOffset,
    SleepTimer,
    Details
}

/**
 * Translucent dark glass popup menu for NowPlaying.
 * Subpage content and shared menu primitives live in [NowPlayingMoreSheetPages].
 */
@Composable
fun NowPlayingMoreSheet(
    visible: Boolean,
    isTopAnchor: Boolean,
    track: Track,
    isFavorite: Boolean,
    playlists: List<Playlist>,
    lyricTimeOffsetMs: Int,
    sleepTimerState: SleepTimerState = SleepTimerState(),
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onAdjustLyricOffset: (Int) -> Unit,
    onResetLyricOffset: () -> Unit,
    onStartSleepTimer: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSaveCover: ((Boolean) -> Unit) -> Unit,
    onShare: (String) -> Boolean,
    onCopy: (String, String) -> Unit,
    onLoadTagDetails: suspend () -> TrackTagDetails?,
    onSuppressBackdropBlurChange: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    val scope = rememberCoroutineScope()
    val backCancelSpring = remember { spring<Float>(dampingRatio = 0.80f, stiffness = 440f) }
    var page by remember { mutableStateOf(MoreMenuPage.Main) }
    var tagDetails by remember(track.uri) { mutableStateOf<TrackTagDetails?>(null) }
    val backScrubAnim = remember { Animatable(0f) }
    var backSwipeDir by remember { mutableFloatStateOf(1f) }
    val backScrubProgress = backScrubAnim.value

    val suppressBackdrop = visible && page == MoreMenuPage.LyricOffset
    LaunchedEffect(suppressBackdrop) {
        onSuppressBackdropBlurChange(suppressBackdrop)
    }

    LaunchedEffect(visible, track.uri) {
        if (visible) {
            backScrubAnim.snapTo(0f)
            if (tagDetails == null) {
                tagDetails = onLoadTagDetails()
            }
        } else {
            backScrubAnim.snapTo(0f)
            page = MoreMenuPage.Main
        }
    }

    if (visible) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { event ->
                    val rawP = event.progress.coerceIn(0f, 1f)
                    val curvedP = 1f - (1f - rawP) * (1f - rawP)
                    backSwipeDir = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    backScrubAnim.snapTo(curvedP)
                }
                backScrubAnim.snapTo(0f)
                if (page != MoreMenuPage.Main) {
                    page = MoreMenuPage.Main
                } else {
                    onDismiss()
                }
            } catch (_: CancellationException) {
                scope.launch {
                    backScrubAnim.animateTo(0f, backCancelSpring)
                }
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160))
    ) {
        val scrimAlpha = if (suppressBackdrop) 0f else 0.24f * (1f - backScrubProgress * 0.55f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ -> change.consume() }
                }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss
                )
        )
    }

    val anchorOrigin = if (isTopAnchor) {
        TransformOrigin(0.92f, 0.06f)
    } else {
        TransformOrigin(0.92f, 0.42f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                top = if (isTopAnchor) 98.dp else 0.dp,
                end = if (isTopAnchor) 28.dp else 22.dp
            ),
        contentAlignment = if (isTopAnchor) Alignment.TopEnd else Alignment.CenterEnd
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)) + scaleIn(
                initialScale = 0.86f,
                transformOrigin = anchorOrigin,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMedium
                )
            ),
            exit = fadeOut(tween(140)) + scaleOut(
                targetScale = 0.88f,
                transformOrigin = anchorOrigin,
                animationSpec = tween(140)
            )
        ) {
            val cardShape = remember { FlamingoRoundedCornerShape(16.dp) }
            val glassBrush = remember {
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xD2282832),
                        Color(0xDC1C1C24),
                        Color(0xE217171E)
                    )
                )
            }

            // animateContentSize BEFORE inner width so width transitions smoothly
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val p = backScrubAnim.value
                        val s = 1f - p * 0.10f
                        scaleX = s
                        scaleY = s
                        translationX = backSwipeDir * p * 14.dp.toPx()
                        alpha = 1f - p * 0.55f
                        transformOrigin = anchorOrigin
                    }
                    .shadow(
                        elevation = 24.dp,
                        shape = cardShape,
                        ambientColor = Color.Black.copy(alpha = 0.45f),
                        spotColor = Color.Black.copy(alpha = 0.50f)
                    )
                    .clip(cardShape)
                    .background(glassBrush)
                    .border(
                        width = 0.6.dp,
                        color = Color.White.copy(alpha = 0.18f),
                        shape = cardShape
                    )
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {}
                    )
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "nowplaying_more_menu_page"
                ) { currentPage ->
                    val cardWidth = when (currentPage) {
                        MoreMenuPage.Main -> 254.dp
                        MoreMenuPage.LyricOffset, MoreMenuPage.SleepTimer -> 276.dp
                        MoreMenuPage.AddToPlaylist, MoreMenuPage.Details -> 296.dp
                    }
                    Column(modifier = Modifier.width(cardWidth)) {
                        if (currentPage == MoreMenuPage.Main) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FlamingoCoverImage(
                                    uri = track.artworkUri,
                                    cornerRadius = 6.dp,
                                    quality = CoverQuality.THUMB,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.96f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.artist,
                                        fontSize = 11.5.sp,
                                        color = Color.White.copy(alpha = 0.58f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            MenuSectionDivider()

                            GlassMenuRow(
                                title = stringResource(
                                    id = if (isFavorite) {
                                        R.string.nowplaying_more_fav_remove
                                    } else {
                                        R.string.nowplaying_more_fav_add
                                    }
                                ),
                                trailing = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (isFavorite) {
                                                R.drawable.ic_nowplaying_favorited
                                            } else {
                                                R.drawable.ic_nowplaying_favorite
                                            }
                                        ),
                                        contentDescription = null,
                                        tint = if (isFavorite) Color.White else Color.White.copy(alpha = 0.84f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    onToggleFavorite()
                                    onDismiss()
                                }
                            )
                            MenuHairlineDivider()
                            GlassMenuActionRow(
                                title = stringResource(id = R.string.nowplaying_more_add_to_playlist),
                                icon = ShioriIcons.PlaylistAdd,
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    page = MoreMenuPage.AddToPlaylist
                                }
                            )

                            MenuSectionDivider()

                            GlassMenuRow(
                                title = stringResource(id = R.string.nowplaying_more_lyric_offset),
                                trailing = {
                                    Text(
                                        text = formatLyricOffsetLabel(lyricTimeOffsetMs),
                                        fontSize = 12.5.sp,
                                        color = Color.White.copy(alpha = 0.62f)
                                    )
                                },
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    page = MoreMenuPage.LyricOffset
                                }
                            )
                            MenuHairlineDivider()
                            val sleepWaitEndLabel = stringResource(id = R.string.sleep_timer_wait_track_end_short)
                            val sleepStatusLabel = SleepTimerMath.formatStateLabel(sleepTimerState, sleepWaitEndLabel)
                            GlassMenuRow(
                                title = stringResource(id = R.string.nowplaying_more_sleep_timer),
                                trailing = {
                                    if (sleepStatusLabel != null) {
                                        Text(
                                            text = sleepStatusLabel,
                                            fontSize = 12.5.sp,
                                            color = Color.White.copy(alpha = 0.86f)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = ShioriIcons.Timer,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.80f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    page = MoreMenuPage.SleepTimer
                                }
                            )

                            MenuSectionDivider()

                            GlassMenuActionRow(
                                title = stringResource(id = R.string.nowplaying_more_save_cover),
                                icon = ShioriIcons.Image,
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    val savedMsg = context.getString(R.string.nowplaying_more_cover_saved)
                                    val failedMsg = context.getString(R.string.nowplaying_more_cover_failed)
                                    val appContext = context.applicationContext
                                    onSaveCover { ok ->
                                        Toast.makeText(
                                            appContext,
                                            if (ok) savedMsg else failedMsg,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    onDismiss()
                                }
                            )
                            MenuHairlineDivider()
                            GlassMenuActionRow(
                                title = stringResource(id = R.string.nowplaying_more_share),
                                icon = Icons.Rounded.Share,
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    val ok = onShare(context.getString(R.string.nowplaying_more_share))
                                    if (!ok) {
                                        Toast.makeText(
                                            context,
                                            R.string.nowplaying_more_share_failed,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    onDismiss()
                                }
                            )
                            MenuHairlineDivider()
                            GlassMenuActionRow(
                                title = stringResource(id = R.string.nowplaying_more_details),
                                icon = Icons.Rounded.Info,
                                onClick = {
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    page = MoreMenuPage.Details
                                }
                            )
                        } else {
                            // Subpage header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        FlamingoHaptics.click(view, hapticEnabled)
                                        page = MoreMenuPage.Main
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.86f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        id = when (currentPage) {
                                            MoreMenuPage.AddToPlaylist -> R.string.nowplaying_more_add_to_playlist
                                            MoreMenuPage.LyricOffset -> R.string.nowplaying_more_lyric_offset
                                            MoreMenuPage.SleepTimer -> R.string.nowplaying_more_sleep_timer
                                            else -> R.string.nowplaying_more_details
                                        }
                                    ),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.95f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MenuHairlineDivider()

                            when (currentPage) {
                                MoreMenuPage.AddToPlaylist -> MoreMenuAddToPlaylistContent(
                                    playlists = playlists,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onDismiss = onDismiss
                                )
                                MoreMenuPage.LyricOffset -> MoreMenuLyricOffsetContent(
                                    lyricTimeOffsetMs = lyricTimeOffsetMs,
                                    onAdjustLyricOffset = onAdjustLyricOffset,
                                    onResetLyricOffset = onResetLyricOffset
                                )
                                MoreMenuPage.SleepTimer -> MoreMenuSleepTimerContent(
                                    sleepTimerState = sleepTimerState,
                                    onStartSleepTimer = onStartSleepTimer,
                                    onCancelSleepTimer = onCancelSleepTimer,
                                    onDismiss = onDismiss
                                )
                                else -> MoreMenuTrackDetailsContent(
                                    track = track,
                                    tagDetails = tagDetails,
                                    onCopy = onCopy
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
