package com.asahi.shiori.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.FlamingoSwitch
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics

@Composable
private fun isShortLandscapeWindow(): Boolean {
    val metrics = LocalWindowMetrics.current
    return metrics.isLandscape && metrics.heightDp < 520.dp
}

@Composable
fun SettingsSectionHeader(
    text: String,
    valueText: String? = null
) {
    val colors = FlamingoTheme.colors
    val compact = isShortLandscapeWindow()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .padding(top = if (compact) 4.dp else 8.dp, bottom = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        if (!valueText.isNullOrBlank()) {
            Text(
                text = valueText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
fun SettingsSectionFooter(text: String) {
    val colors = FlamingoTheme.colors
    Text(
        text = text,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        color = colors.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
fun SettingsGroupSpacer(height: Dp = Dp.Unspecified) {
    val resolvedHeight = when {
        height.isSpecified -> height
        isShortLandscapeWindow() -> 13.dp
        else -> 18.dp
    }
    Spacer(modifier = Modifier.height(resolvedHeight))
}

@Composable
fun SettingsNavigationRow(
    title: String,
    desc: String? = null,
    badgeText: String? = null,
    selected: Boolean = false,
    accentTitle: Boolean = false,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val compact = isShortLandscapeWindow()
    val rowBg = if (selected) {
        colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    } else {
        Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.background(rowBg) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = if (compact) 11.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    selected -> colors.primary
                    accentTitle -> colors.primary
                    else -> colors.onBackground
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!desc.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = desc,
                    fontSize = 12.5.sp,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailing()
        } else {
            if (!badgeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = badgeText,
                    fontSize = 14.sp,
                    color = if (selected) colors.primary.copy(alpha = 0.85f) else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!accentTitle) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    painter = painterResource(id = R.drawable.ic_action_next),
                    contentDescription = null,
                    tint = if (selected) colors.primary else colors.onBackground,
                    modifier = Modifier
                        .height(12.dp)
                        .alpha(if (selected) 0.72f else 0.30f)
                )
            }
        }
    }
}

@Composable
fun SettingsInfoRow(
    title: String,
    desc: String
) {
    val colors = FlamingoTheme.colors
    val compact = isShortLandscapeWindow()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = if (compact) 11.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                color = colors.onBackground
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                fontSize = 13.sp,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    desc: String? = null
) {
    val colors = FlamingoTheme.colors
    val compact = isShortLandscapeWindow()
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) {
                FlamingoHaptics.click(view, hapticEnabled)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 18.dp, vertical = if (compact) 9.5.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                color = colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!desc.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = desc,
                    fontSize = 12.5.sp,
                    color = colors.textSecondary
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        FlamingoSwitch(
            checked = checked,
            enabled = enabled,
            applyDisabledAlpha = false,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun <T> SettingsSelectRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true
) {
    val colors = FlamingoTheme.colors
    val compact = isShortLandscapeWindow()
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second.orEmpty()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded && enabled) 90f else 0f,
        animationSpec = tween(180),
        label = "select_row_chevron"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.45f)
                .clickable(enabled = enabled) {
                    FlamingoHaptics.tick(view, hapticEnabled)
                    expanded = !expanded
                }
                .padding(horizontal = 18.dp, vertical = if (compact) 11.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                color = colors.onBackground,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = selectedLabel,
                fontSize = 14.5.sp,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(id = R.drawable.ic_action_next),
                contentDescription = null,
                tint = colors.onBackground,
                modifier = Modifier
                    .height(12.dp)
                    .rotate(chevronRotation)
                    .alpha(0.30f)
            )
        }

        AnimatedVisibility(
            visible = expanded && enabled,
            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    FlamingoDivider(startIndent = 32.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                FlamingoHaptics.click(view, hapticEnabled)
                                expanded = false
                                onSelect(value)
                            }
                            .padding(start = 32.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                            color = if (isSelected) colors.primary else colors.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (intent.resolveActivity(context.packageManager) != null) {
            ContextCompat.startActivity(context, intent, null)
        } else {
            Toast.makeText(context, R.string.tip_intent_resolve_failed, Toast.LENGTH_SHORT).show()
        }
    }.onFailure {
        Toast.makeText(context, R.string.tip_intent_resolve_failed, Toast.LENGTH_SHORT).show()
    }
}
