package com.asahi.shiori.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlinx.coroutines.launch

/**
 * Floating rounded dialog sheet matching original Flamingo `YosBottomSheetDialog` / `OptionDialog`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlamingoOptionSheet(
    title: String,
    positiveText: String,
    onPositive: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    subTitle: String? = null,
    cornerRadius: Dp = 28.dp,
    applyNavigationBarsPadding: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    negativeText: String? = null,
    onNegative: (() -> Unit)? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlamingoTheme.colors
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        FlamingoHaptics.click(view, hapticEnabled)
    }

    val shape = remember(cornerRadius) {
        if (cornerRadius > 0.dp) FlamingoRoundedCornerShape(cornerRadius) else RectangleShape
    }

    fun dismissWithAnimation(afterHide: () -> Unit) {
        scope.launch {
            runCatching { sheetState.hide() }
        }.invokeOnCompletion {
            afterHide()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        contentColor = colors.onBackground,
        dragHandle = null,
        scrimColor = colors.onBackground.copy(alpha = 0.13f),
        contentWindowInsets = { WindowInsets(0) },
        properties = properties,
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .padding(5.dp)
                .then(if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
                .graphicsLayer {
                    this.shape = shape
                    shadowElevation = 10f
                    spotShadowColor = Color.Black
                }
                .graphicsLayer {
                    clip = true
                    this.shape = shape
                },
            color = colors.cardBackground,
            contentColor = colors.onBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (icon != null) {
                        icon()
                    }
                    Text(
                        text = title,
                        fontSize = 26.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
                    )
                    if (!subTitle.isNullOrBlank()) {
                        Text(
                            text = subTitle,
                            fontSize = 16.sp,
                            lineHeight = 20.5.sp,
                            color = colors.onBackground,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .alpha(0.5f)
                                .padding(horizontal = 14.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 19.5.dp)
                ) {
                    content()
                }

                val buttonHeight = 50.dp
                val pillShape = RoundedCornerShape(buttonHeight / 2)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(buttonHeight)
                        .clip(pillShape)
                        .background(colors.primary)
                        .clickable {
                            FlamingoHaptics.click(view, hapticEnabled)
                            dismissWithAnimation(onPositive)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = positiveText,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }

                if (negativeText != null && onNegative != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(buttonHeight)
                            .clip(pillShape)
                            .background(Color.Gray.copy(alpha = 0.22f))
                            .clickable {
                                FlamingoHaptics.click(view, hapticEnabled)
                                dismissWithAnimation(onNegative)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = negativeText,
                            fontSize = 16.5.sp,
                            color = colors.onBackground
                        )
                    }
                }
            }
        }
    }
}
