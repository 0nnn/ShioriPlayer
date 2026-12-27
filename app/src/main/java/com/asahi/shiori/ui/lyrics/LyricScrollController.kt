package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.math.abs

@Stable
class LyricScrollController(
    val listState: LazyListState
) {
    var viewportHeightPx by mutableIntStateOf(0)
    var autoScrollEnabled by mutableStateOf(true)
    var isUserScrolling by mutableStateOf(false)
    var userScrollVersion by mutableIntStateOf(0)

    var lastAnchorIndex by mutableIntStateOf(-1)
    var waveEpoch by mutableIntStateOf(0)
    var waveDirection by mutableIntStateOf(1)
    var waveMagnitudePx by mutableFloatStateOf(0f)

    val targetOffsetPx: Float
        get() = viewportHeightPx * TARGET_WEIGHT

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput) {
                isUserScrolling = true
                autoScrollEnabled = false
                userScrollVersion += 1
            }
            return Offset.Zero
        }
    }

    fun resumeImmediately(anchorIndex: Int) {
        isUserScrolling = false
        autoScrollEnabled = true
        lastAnchorIndex = anchorIndex
    }

    suspend fun scrollToActiveLine(
        activeIndex: Int,
        density: Float,
        animated: Boolean = true
    ) {
        if (activeIndex < 0 || viewportHeightPx <= 0) return
        val itemIndex = activeIndex + 1 // +1 for top spacer item
        val targetItem = listState.layoutInfo.visibleItemsInfo.find { it.index == itemIndex }
        val offset = targetOffsetPx

        if (!animated) {
            lastAnchorIndex = activeIndex
            waveEpoch = 0
            listState.scrollToItem(index = itemIndex, scrollOffset = -offset.toInt())
            return
        }

        val deltaIndex = activeIndex - lastAnchorIndex
        if (deltaIndex != 0 && !isUserScrolling) {
            val rawStepPx = if (targetItem != null) {
                abs(targetItem.offset - offset)
            } else {
                72f * density
            }
            waveMagnitudePx = rawStepPx.coerceIn(18f * density, 64f * density)
            waveDirection = if (deltaIndex > 0) 1 else -1
            waveEpoch += 1
            lastAnchorIndex = activeIndex
        }

        if (targetItem != null) {
            listState.animateScrollBy(
                value = targetItem.offset - offset,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 195f)
            )
        } else {
            listState.animateScrollToItem(
                index = itemIndex,
                scrollOffset = -offset.toInt()
            )
        }
    }

    companion object {
        const val TARGET_WEIGHT = 0.095f
    }
}
