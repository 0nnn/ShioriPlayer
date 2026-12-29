package com.asahi.shiori.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Track

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val recommendations by viewModel.recommendations.collectAsState()
    val recentTracks by viewModel.recentTracks.collectAsState()
    val listenHistoryEnabled by viewModel.listenHistoryEnabled.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val hasTracks by viewModel.hasTracks.collectAsState()

    val recByUri = remember(recommendations) { recommendations.associateBy { it.uri.toString() } }
    val recentByUri = remember(recentTracks) { recentTracks.associateBy { it.uri.toString() } }
    val mediaRecs = remember(recommendations) { recommendations.map(Track::toMediaTrack) }
    val mediaRecent = remember(recentTracks) { recentTracks.map(Track::toMediaTrack) }

    HomeContent(
        recommendations = mediaRecs,
        recentTracks = mediaRecent,
        listenHistoryEnabled = listenHistoryEnabled,
        isScanning = isScanning,
        hasTracks = hasTracks,
        onRefreshRecommendations = viewModel::refreshRecommendations,
        onPlayTrack = { mediaTrack, queue ->
            val target = recByUri[mediaTrack.uri] ?: recentByUri[mediaTrack.uri] ?: return@HomeContent
            val androidQueue = queue.mapNotNull { recByUri[it.uri] ?: recentByUri[it.uri] }
            viewModel.playTrack(target, androidQueue.ifEmpty { listOf(target) })
        },
        onOpenRecentlyPlayed = onOpenRecentlyPlayed,
        onOpenSettings = onOpenSettings
    )
}
