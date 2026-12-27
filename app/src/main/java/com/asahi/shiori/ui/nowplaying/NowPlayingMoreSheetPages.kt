package com.asahi.shiori.ui.nowplaying

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import java.util.Locale

internal fun formatLyricOffsetLabel(offsetMs: Int): String {
    return if (offsetMs > 0) "+$offsetMs ms" else "$offsetMs ms"
}

@Composable
internal fun MoreMenuLyricOffsetContent(
    lyricTimeOffsetMs: Int,
    onAdjustLyricOffset: (Int) -> Unit,
    onResetLyricOffset: () -> Unit
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = formatLyricOffsetLabel(lyricTimeOffsetMs),
            style = TextStyle(
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                color = Color.White.copy(alpha = 0.96f)
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OffsetStepChip(label = "-500", modifier = Modifier.weight(1f)) {
                FlamingoHaptics.tick(view, hapticEnabled)
                onAdjustLyricOffset(-500)
            }
            OffsetStepChip(label = "-100", modifier = Modifier.weight(1f)) {
                FlamingoHaptics.tick(view, hapticEnabled)
                onAdjustLyricOffset(-100)
            }
            OffsetStepChip(label = "+100", modifier = Modifier.weight(1f)) {
                FlamingoHaptics.tick(view, hapticEnabled)
                onAdjustLyricOffset(100)
            }
            OffsetStepChip(label = "+500", modifier = Modifier.weight(1f)) {
                FlamingoHaptics.tick(view, hapticEnabled)
                onAdjustLyricOffset(500)
            }
        }

        if (lyricTimeOffsetMs != 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(
                        width = 0.5.dp,
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(9.dp)
                    )
                    .clickable {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onResetLyricOffset()
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.action_reset),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.92f)
                )
            }
        }
    }
}

@Composable
private fun OffsetStepChip(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Color.White.copy(alpha = 0.13f))
            .border(
                width = 0.5.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
                color = Color.White.copy(alpha = 0.94f)
            )
        )
    }
}

@Composable
internal fun MoreMenuAddToPlaylistContent(
    playlists: List<Playlist>,
    onAddToPlaylist: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    if (playlists.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 26.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(id = R.string.nowplaying_more_no_playlist),
                fontSize = 13.5.sp,
                color = Color.White.copy(alpha = 0.56f)
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
        ) {
            items(playlists, key = { it.id }) { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onAddToPlaylist(playlist.id)
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.nowplaying_more_added_to_playlist,
                                    playlist.name
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = playlist.name,
                        fontSize = 14.5.sp,
                        color = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${playlist.trackCount}",
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.52f)
                    )
                }
                MenuHairlineDivider()
            }
        }
    }
}

@Composable
internal fun MoreMenuTrackDetailsContent(
    track: Track,
    tagDetails: TrackTagDetails?,
    onCopy: (String, String) -> Unit
) {
    val context = LocalContext.current

    val title = tagDetails?.title?.takeIf { it.isNotBlank() } ?: track.title
    val artist = tagDetails?.artist?.takeIf { it.isNotBlank() } ?: track.artist
    val album = tagDetails?.album?.takeIf { it.isNotBlank() } ?: track.album
    val durationStr = formatTime((track.durationMs / 1000L).coerceAtLeast(0L))
    val mime = track.mimeType ?: "-"
    val year = tagDetails?.year?.takeIf { it.isNotBlank() }
        ?: track.year?.takeIf { it > 0 }?.toString()
        ?: "-"
    val qualityStr = buildList {
        tagDetails?.bitrateKbps?.let { add("$it kbps") }
        tagDetails?.sampleRateHz?.let { sr ->
            val khzText = if (sr % 1000 == 0) {
                "${sr / 1000} kHz"
            } else {
                String.format(Locale.US, "%.1f kHz", sr / 1000.0)
            }
            add(khzText)
        }
    }.joinToString(" · ")
    val briefInfo = "$title - $artist"
    val fullInfo = buildString {
        appendLine("Title: $title")
        appendLine("Artist: $artist")
        appendLine("Album: $album")
        appendLine("Duration: $durationStr")
        appendLine("Format: $mime")
        if (qualityStr.isNotEmpty()) appendLine("Quality: $qualityStr")
        if (year != "-") appendLine("Year: $year")
        append("URI: ${track.uri}")
    }
    val copiedMsg = context.getString(R.string.nowplaying_more_copied)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        DetailRow(
            label = stringResource(id = R.string.track_detail_title),
            value = title
        )
        DetailRow(
            label = stringResource(id = R.string.track_detail_artist),
            value = artist
        )
        DetailRow(
            label = stringResource(id = R.string.track_detail_album),
            value = album
        )
        DetailRow(
            label = stringResource(id = R.string.track_detail_duration),
            value = durationStr
        )
        DetailRow(
            label = stringResource(id = R.string.track_detail_format),
            value = if (qualityStr.isNotEmpty()) "$mime ($qualityStr)" else mime
        )
        if (year != "-") {
            DetailRow(
                label = stringResource(id = R.string.track_detail_year),
                value = year
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CopyInfoButton(
                text = stringResource(id = R.string.nowplaying_more_copy_brief),
                modifier = Modifier.weight(1f)
            ) {
                onCopy("track_brief", briefInfo)
                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
            }
            CopyInfoButton(
                text = stringResource(id = R.string.nowplaying_more_copy_full),
                modifier = Modifier.weight(1f)
            ) {
                onCopy("track_full", fullInfo)
                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun GlassMenuActionRow(
    title: String,
    icon: ImageVector,
    iconTint: Color = Color.White.copy(alpha = 0.84f),
    onClick: () -> Unit
) {
    GlassMenuRow(
        title = title,
        trailing = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        },
        onClick = onClick
    )
}

@Composable
internal fun GlassMenuRow(
    title: String,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            color = Color.White.copy(alpha = 0.94f),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(12.dp))
        trailing()
    }
}

@Composable
internal fun MenuHairlineDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.11f))
    )
}

@Composable
internal fun MenuSectionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Color.Black.copy(alpha = 0.20f))
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = Color.White.copy(alpha = 0.52f),
            modifier = Modifier.widthIn(min = 56.dp, max = 92.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = value,
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CopyInfoButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(
                width = 0.5.dp,
                color = Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = ShioriIcons.ContentCopy,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.86f),
            modifier = Modifier.size(13.5.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
