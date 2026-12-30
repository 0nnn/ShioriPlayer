package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaPlaylist
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.ui.components.LocalShioriPlatformHost
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.ShioriNowPlayingIcons
import com.asahi.shiori.ui.components.rememberPlatformHapticClick
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

enum class MoreMenuPage {
    Main,
    AddToPlaylist,
    LyricOffset,
    SleepTimer,
    Details
}

/**
 * Single-source translucent dark glass popup menu for NowPlaying shared across Android and Desktop.
 * Supports Favorite, Add to Playlist, Lyric Timing Offset, Sleep Timer, Track Details, and optional
 * platform Save Cover / Share actions.
 */
@Composable
fun NowPlayingMoreSheetContent(
    visible: Boolean,
    isTopAnchor: Boolean,
    track: MediaTrack,
    isFavorite: Boolean,
    playlists: List<MediaPlaylist>,
    lyricTimeOffsetMs: Int,
    sleepTimerState: SleepTimerState = SleepTimerState(),
    currentPage: MoreMenuPage,
    onPageChange: (MoreMenuPage) -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onAdjustLyricOffset: (Int) -> Unit,
    onResetLyricOffset: () -> Unit,
    onStartSleepTimer: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSaveCover: (((Boolean) -> Unit) -> Unit)? = null,
    onShare: ((String) -> Boolean)? = null,
    onCopy: ((String, String) -> Unit)? = null,
    onFeedbackMessage: ((String) -> Unit)? = null,
    onLoadTagDetails: suspend () -> TrackTagDetails? = { null },
    onSuppressBackdropBlurChange: (Boolean) -> Unit = {},
    backScrubProgress: Float = 0f,
    backSwipeDir: Float = 1f,
    onDismiss: () -> Unit
) {
    val hapticClick = rememberPlatformHapticClick()
    val strings = LocalShioriStrings.current
    val platformHost = LocalShioriPlatformHost.current
    val effectiveCopy = onCopy ?: platformHost.onCopyToClipboard
    val effectiveFeedback = onFeedbackMessage ?: platformHost.onShowMessage

    var tagDetails by remember(track.uri) { mutableStateOf<TrackTagDetails?>(null) }

    val suppressBackdrop = visible && currentPage == MoreMenuPage.LyricOffset
    LaunchedEffect(suppressBackdrop) {
        onSuppressBackdropBlurChange(suppressBackdrop)
    }

    LaunchedEffect(visible, track.uri) {
        if (visible) {
            if (tagDetails == null) {
                tagDetails = onLoadTagDetails()
            }
        } else {
            onPageChange(MoreMenuPage.Main)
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

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = 1f - backScrubProgress * 0.10f
                        scaleX = s
                        scaleY = s
                        translationX = backSwipeDir * backScrubProgress * 14.dp.toPx()
                        alpha = 1f - backScrubProgress * 0.55f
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
                    targetState = currentPage,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "nowplaying_more_menu_page"
                ) { activePage ->
                    val cardWidth = when (activePage) {
                        MoreMenuPage.Main -> 254.dp
                        MoreMenuPage.LyricOffset, MoreMenuPage.SleepTimer -> 276.dp
                        MoreMenuPage.AddToPlaylist, MoreMenuPage.Details -> 296.dp
                    }
                    Column(modifier = Modifier.width(cardWidth)) {
                        if (activePage == MoreMenuPage.Main) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShioriCoverArt(
                                    artworkUri = track.artworkUri,
                                    contentDescription = track.title,
                                    cornerRadius = 6.dp,
                                    placeholderIconSize = 16.dp,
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
                                title = if (isFavorite) {
                                    strings.nowPlayingMoreFavRemove
                                } else {
                                    strings.nowPlayingMoreFavAdd
                                },
                                trailing = {
                                    Icon(
                                        imageVector = if (isFavorite) {
                                            ShioriNowPlayingIcons.Favorited
                                        } else {
                                            ShioriNowPlayingIcons.Favorite
                                        },
                                        contentDescription = null,
                                        tint = if (isFavorite) Color.White else Color.White.copy(alpha = 0.84f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    hapticClick()
                                    onToggleFavorite()
                                    onDismiss()
                                }
                            )
                            MenuHairlineDivider()
                            GlassMenuActionRow(
                                title = strings.nowPlayingMoreAddToPlaylist,
                                icon = ShioriIcons.PlaylistAdd,
                                onClick = {
                                    hapticClick()
                                    onPageChange(MoreMenuPage.AddToPlaylist)
                                }
                            )

                            MenuSectionDivider()

                            GlassMenuRow(
                                title = strings.nowPlayingMoreLyricOffset,
                                trailing = {
                                    Text(
                                        text = formatLyricOffsetLabel(lyricTimeOffsetMs),
                                        fontSize = 12.5.sp,
                                        color = Color.White.copy(alpha = 0.62f)
                                    )
                                },
                                onClick = {
                                    hapticClick()
                                    onPageChange(MoreMenuPage.LyricOffset)
                                }
                            )
                            MenuHairlineDivider()
                            val sleepStatusLabel = SleepTimerMath.formatStateLabel(
                                sleepTimerState,
                                strings.sleepTimerWaitTrackEndShort
                            )
                            GlassMenuRow(
                                title = strings.nowPlayingMoreSleepTimer,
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
                                    hapticClick()
                                    onPageChange(MoreMenuPage.SleepTimer)
                                }
                            )

                            MenuSectionDivider()

                            if (onSaveCover != null) {
                                GlassMenuActionRow(
                                    title = strings.nowPlayingMoreSaveCover,
                                    icon = ShioriIcons.Image,
                                    onClick = {
                                        hapticClick()
                                        val savedMsg = strings.nowPlayingMoreCoverSaved
                                        val failedMsg = strings.nowPlayingMoreCoverFailed
                                        onSaveCover { ok ->
                                            effectiveFeedback(if (ok) savedMsg else failedMsg)
                                        }
                                        onDismiss()
                                    }
                                )
                                MenuHairlineDivider()
                            }
                            if (onShare != null) {
                                GlassMenuActionRow(
                                    title = strings.nowPlayingMoreShare,
                                    icon = ShioriIcons.Share,
                                    onClick = {
                                        hapticClick()
                                        val ok = onShare(strings.nowPlayingMoreShare)
                                        if (!ok) {
                                            effectiveFeedback(strings.nowPlayingMoreShareFailed)
                                        }
                                        onDismiss()
                                    }
                                )
                                MenuHairlineDivider()
                            }
                            GlassMenuActionRow(
                                title = strings.nowPlayingMoreDetails,
                                icon = ShioriIcons.Info,
                                onClick = {
                                    hapticClick()
                                    onPageChange(MoreMenuPage.Details)
                                }
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        hapticClick()
                                        onPageChange(MoreMenuPage.Main)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = ShioriIcons.Back,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.86f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when (activePage) {
                                        MoreMenuPage.AddToPlaylist -> strings.nowPlayingMoreAddToPlaylist
                                        MoreMenuPage.LyricOffset -> strings.nowPlayingMoreLyricOffset
                                        MoreMenuPage.SleepTimer -> strings.nowPlayingMoreSleepTimer
                                        else -> strings.nowPlayingMoreDetails
                                    },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.95f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MenuHairlineDivider()

                            when (activePage) {
                                MoreMenuPage.AddToPlaylist -> MoreMenuAddToPlaylistContent(
                                    playlists = playlists,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onFeedbackMessage = effectiveFeedback,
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
                                    onCopy = effectiveCopy,
                                    onFeedbackMessage = effectiveFeedback
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
