package com.asahi.shiori.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.components.effects.cutoutEffect
import com.asahi.shiori.ui.strings.LocalShioriStrings

/**
 * Unified Shiori NowPlaying translation & furigana toggle button shared across Android and Desktop:
 * - Click / tap toggles translation display.
 * - Long-press (or right-click on Desktop) toggles furigana when ruby annotations are available.
 * - Morphs smoothly between [ShioriIcons.Translate] and [ShioriIcons.TranslateFuri] with cutout blending.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TranslationFuriganaButton(
    isTranslateOn: Boolean,
    hasRuby: Boolean,
    isFuriganaOn: Boolean,
    onToggleTranslation: () -> Unit,
    onToggleFurigana: () -> Unit,
    buttonSize: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val hapticClick = rememberPlatformHapticClick()
    val hapticLongClick = rememberPlatformHapticLongClick()
    val strings = LocalShioriStrings.current
    val showKanaState = hasRuby && isFuriganaOn
    val translateBgAlpha by animateFloatAsState(
        targetValue = if (isTranslateOn) 0.90f else 0.16f,
        animationSpec = tween(180),
        label = "translate_btn_bg_alpha"
    )
    val iconSize = (buttonSize.value * 0.525f).dp
    val cornerSize = (buttonSize.value * 0.30f).dp

    Box(
        modifier = modifier
            .size(buttonSize)
            .pointerInput(hasRuby, onToggleFurigana) {
                if (!hasRuby) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                            event.changes.forEach { it.consume() }
                            onToggleFurigana()
                        }
                    }
                }
            }
            .combinedClickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {
                    hapticClick()
                    onToggleTranslation()
                },
                onLongClick = if (hasRuby) {
                    {
                        hapticLongClick()
                        onToggleFurigana()
                    }
                } else {
                    null
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .clip(RoundedCornerShape(cornerSize))
                .background(Color.White.copy(alpha = translateBgAlpha)),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = showKanaState,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                label = "translate_furigana_glyph"
            ) { showKana ->
                val useCutout = translateBgAlpha > 0.5f
                Icon(
                    imageVector = if (showKana) ShioriIcons.TranslateFuri else ShioriIcons.Translate,
                    contentDescription = if (showKana) strings.lyricsRuby else strings.lyricsTranslation,
                    tint = if (useCutout) Color.White else Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .size(iconSize)
                        .cutoutEffect(enabled = useCutout)
                )
            }
        }
    }
}
