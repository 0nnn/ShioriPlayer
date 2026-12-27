package com.asahi.shiori.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.ui.components.effects.overlayEffect
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

@Composable
fun MusicQualityIndicator(
    quality: AudioQuality,
    modifier: Modifier = Modifier
) {
    val showDetail = quality.isDolby || quality.isHiRes || quality.isLossless
    AnimatedVisibility(
        visible = showDetail,
        enter = fadeIn() + scaleIn(initialScale = 0.85f),
        exit = fadeOut() + scaleOut(targetScale = 0.85f),
        modifier = modifier
    ) {
        Crossfade(targetState = quality.isDolby, label = "audio_quality_badge") { isDolby ->
            if (isDolby) {
                Box(
                    modifier = Modifier.height(22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_nowplaying_dolby_atmos),
                        contentDescription = "Dolby Atmos",
                        tint = Color.White,
                        modifier = Modifier
                            .height(19.dp)
                            .overlayEffect()
                            .alpha(0.55f)
                    )
                }
            } else {
                val badgeText = if (quality.isHiRes) {
                    stringResource(id = R.string.music_quality_hires)
                } else {
                    stringResource(id = R.string.music_quality_lossless)
                }
                Box(
                    modifier = Modifier
                        .background(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = FlamingoRoundedCornerShape(6.dp)
                        )
                        .height(21.dp)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_quality_lossless),
                            contentDescription = badgeText,
                            tint = Color.White.copy(alpha = 0.84f),
                            modifier = Modifier.height(9.5.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        AnimatedContent(targetState = badgeText, label = "quality_label") { label ->
                            Text(
                                text = label,
                                color = Color.White.copy(alpha = 0.84f),
                                fontSize = 11.sp,
                                lineHeight = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
