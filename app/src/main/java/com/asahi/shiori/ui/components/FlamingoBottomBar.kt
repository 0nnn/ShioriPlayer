package com.asahi.shiori.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.ui.theme.FlamingoTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

enum class HomeTab {
    HOME,
    LIBRARY
}

/**
 * Floating Apple Music–inspired frosted-glass tab capsule with an animated sliding active pill.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun FlamingoBottomBar(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val hapticEnabled = LocalHapticEnabled.current
    val barBlurEnabled = LocalBarBlurEnabled.current
    val colors = FlamingoTheme.colors

    val capsuleShape = CircleShape
    val shadowPx = with(density) { 10.dp.toPx() }
    val selectedIndex = if (selectedTab == HomeTab.HOME) 0f else 1f
    val indicatorFraction by animateFloatAsState(
        targetValue = selectedIndex,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "bottom_bar_indicator_x"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(64.dp)
            .padding(bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val capsuleWidth = (maxWidth * 0.62f).coerceIn(216.dp, 268.dp)
        Box(
            modifier = Modifier
                .width(capsuleWidth)
                .height(54.dp)
                .graphicsLayer {
                    shadowElevation = shadowPx
                    spotShadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.36f else 0.14f)
                    ambientShadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.24f else 0.08f)
                    shape = capsuleShape
                    clip = true
                }
                .background(
                    colors.cardBackground.copy(
                        alpha = if (barBlurEnabled && hazeState != null) 0.56f else 0.94f
                    )
                )
        ) {
            if (barBlurEnabled && hazeState != null) {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(colors.cardBackground).copy(blurRadius = 36.dp)
                        )
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .hairlineBorder(
                        shape = capsuleShape,
                        color = if (colors.isDark) {
                            Color.White.copy(alpha = 0.16f)
                        } else {
                            Color.Black.copy(alpha = 0.08f)
                        }
                    )
                    .padding(4.dp)
            ) {
                val slotWidth = maxWidth / 2f
                // Sliding frosted selection pill
                Box(
                    modifier = Modifier
                        .offset(x = slotWidth * indicatorFraction)
                        .width(slotWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.11f)
                        )
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BottomTabItem(
                        selected = selectedTab == HomeTab.HOME,
                        iconRes = R.drawable.shiori_icon,
                        label = stringResource(id = R.string.page_home_title),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            FlamingoHaptics.tick(view, hapticEnabled)
                            onSelectTab(HomeTab.HOME)
                        }
                    )
                    BottomTabItem(
                        selected = selectedTab == HomeTab.LIBRARY,
                        iconRes = R.drawable.ic_uitabbar_library,
                        label = stringResource(id = R.string.page_library_title),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            FlamingoHaptics.tick(view, hapticEnabled)
                            onSelectTab(HomeTab.LIBRARY)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomTabItem(
    selected: Boolean,
    iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val tint by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground.copy(alpha = 0.48f),
        label = "bottom_tab_tint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.06f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "bottom_tab_icon_scale"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier
                .size(23.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 10.5.sp,
            lineHeight = 12.sp,
            letterSpacing = 0.1.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * Adaptive side navigation rail shown on tablets and landscape windows (`widthDp >= 600.dp`).
 */
@Composable
fun ShioriNavigationRail(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    isSettingsSelected: Boolean = false,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val colors = FlamingoTheme.colors
    val metrics = com.asahi.shiori.ui.theme.LocalWindowMetrics.current
    val isShortLandscape = metrics.isLandscape && metrics.heightDp < 520.dp

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        Column(
            modifier = Modifier
                .width(if (isShortLandscape) 64.dp else 70.dp)
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = if (isShortLandscape) 10.dp else 16.dp, bottom = if (isShortLandscape) 10.dp else 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            RailTabItem(
                selected = selectedTab == HomeTab.HOME && !isSettingsSelected,
                iconRes = R.drawable.shiori_icon,
                label = stringResource(id = R.string.page_home_title),
                onClick = {
                    FlamingoHaptics.tick(view, hapticEnabled)
                    onSelectTab(HomeTab.HOME)
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            RailTabItem(
                selected = selectedTab == HomeTab.LIBRARY && !isSettingsSelected,
                iconRes = R.drawable.ic_uitabbar_library,
                label = stringResource(id = R.string.page_library_title),
                onClick = {
                    FlamingoHaptics.tick(view, hapticEnabled)
                    onSelectTab(HomeTab.LIBRARY)
                }
            )
            if (onOpenSettings != null) {
                Spacer(modifier = Modifier.weight(1f))
                val tint by animateColorAsState(
                    targetValue = if (isSettingsSelected) colors.primary else colors.onBackground.copy(alpha = 0.50f),
                    label = "rail_settings_tint"
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSettingsSelected) colors.primary.copy(alpha = 0.13f) else Color.Transparent
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            FlamingoHaptics.tick(view, hapticEnabled)
                            onOpenSettings()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Rounded.Settings,
                        contentDescription = stringResource(id = R.string.page_settings_title),
                        tint = tint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .width(0.5.dp)
                .fillMaxHeight()
                .background(colors.divider.copy(alpha = 0.65f))
        )
    }
}

@Composable
private fun RailTabItem(
    selected: Boolean,
    iconRes: Int,
    label: String,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val tint by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground.copy(alpha = 0.46f),
        label = "rail_tab_tint"
    )
    val pillColor by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.13f) else Color.Transparent,
        label = "rail_tab_pill"
    )
    val pillWidth by animateDpAsState(
        targetValue = if (selected) 46.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "rail_tab_pill_w"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.05f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "rail_tab_icon_scale"
    )

    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(pillWidth)
                .height(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(pillColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = tint,
                modifier = Modifier
                    .size(21.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
