package com.asahi.shiori.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

@Composable
fun FlamingoGroupedCard(
    modifier: Modifier = Modifier,
    shape: Shape = FlamingoRoundedCornerShape(11.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlamingoTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.5.dp)
            .clip(shape)
            .background(colors.cardBackground, shape),
        content = content
    )
}

@Composable
fun FlamingoDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 18.dp
) {
    val colors = FlamingoTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startIndent)
            .height(0.5.dp)
            .background(colors.divider)
    )
}
