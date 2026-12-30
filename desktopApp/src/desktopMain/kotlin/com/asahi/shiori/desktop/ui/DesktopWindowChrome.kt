package com.asahi.shiori.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowScope
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.theme.FlamingoTheme
import java.awt.Cursor
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window

/**
 * Deterministic borderless-windowed fullscreen & maximize controller for Compose Desktop.
 *
 * Deliberately avoids AWT's exclusive fullscreen (`GraphicsDevice.setFullScreenWindow` /
 * `WindowPlacement.Fullscreen`), which conflicts with Windows DWM (`Win` key, `Win+Shift+S`
 * screenshots, Alt+Tab) and desyncs exit state. Instead, fullscreen simply resizes the
 * undecorated window to the active monitor's exact bounds and restores saved bounds on exit.
 */
class DesktopWindowController {
    var isFullscreen by mutableStateOf(false)
        private set

    var isMaximized by mutableStateOf(false)
        private set

    private var savedNormalBounds: Rectangle? = null
    private var wasMaximizedBeforeFullscreen: Boolean = false
    private var lastProgrammaticChangeNanos: Long = 0L

    fun toggleFullscreen(window: Window) {
        lastProgrammaticChangeNanos = System.nanoTime()
        if (!isFullscreen) {
            wasMaximizedBeforeFullscreen = isMaximized
            if (!isMaximized) {
                val current = Rectangle(window.bounds)
                if (current.width >= 680 && current.height >= 540) {
                    savedNormalBounds = current
                }
            }
            isMaximized = false
            isFullscreen = true
            clearFrameExtendedState(window)
            window.bounds = activeScreenBounds(window)
            window.toFront()
            window.requestFocus()
            window.validate()
            window.repaint()
        } else {
            isFullscreen = false
            clearFrameExtendedState(window)
            if (wasMaximizedBeforeFullscreen) {
                isMaximized = true
                window.bounds = activeUsableBounds(window)
            } else {
                isMaximized = false
                window.bounds = savedNormalBounds ?: defaultCenteredBounds(window)
            }
            window.validate()
            window.repaint()
        }
    }

    fun toggleMaximize(window: Window) {
        lastProgrammaticChangeNanos = System.nanoTime()
        if (isFullscreen) {
            isFullscreen = false
            wasMaximizedBeforeFullscreen = false
        }
        clearFrameExtendedState(window)
        if (!isMaximized) {
            val current = Rectangle(window.bounds)
            if (current.width >= 680 && current.height >= 540) {
                savedNormalBounds = current
            }
            isMaximized = true
            window.bounds = activeUsableBounds(window)
        } else {
            isMaximized = false
            window.bounds = savedNormalBounds ?: defaultCenteredBounds(window)
        }
        window.validate()
        window.repaint()
    }

    fun minimize(window: Window) {
        if (window is Frame) {
            window.extendedState = window.extendedState or Frame.ICONIFIED
        }
    }

    fun onUserDraggedWindow(window: Window) {
        if (System.nanoTime() - lastProgrammaticChangeNanos < 250_000_000L) return
        if (isMaximized && !isFullscreen) {
            val usable = activeUsableBounds(window)
            val dx = kotlin.math.abs(window.x - usable.x)
            val dy = kotlin.math.abs(window.y - usable.y)
            if (dx > 8 || dy > 8) {
                isMaximized = false
            }
        }
    }

    private fun clearFrameExtendedState(window: Window) {
        if (window is Frame && window.extendedState != Frame.NORMAL) {
            window.extendedState = Frame.NORMAL
        }
    }

    private fun activeScreenBounds(window: Window): Rectangle {
        val gc = window.graphicsConfiguration
            ?: GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        return Rectangle(gc.bounds)
    }

    private fun activeUsableBounds(window: Window): Rectangle {
        val gc = window.graphicsConfiguration
            ?: GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val screen = gc.bounds
        val insets = runCatching { Toolkit.getDefaultToolkit().getScreenInsets(gc) }.getOrNull()
        return if (insets != null) {
            Rectangle(
                screen.x + insets.left,
                screen.y + insets.top,
                (screen.width - insets.left - insets.right).coerceAtLeast(680),
                (screen.height - insets.top - insets.bottom).coerceAtLeast(540)
            )
        } else {
            Rectangle(screen)
        }
    }

    private fun defaultCenteredBounds(window: Window): Rectangle {
        val usable = activeUsableBounds(window)
        val w = 1260.coerceAtMost(usable.width)
        val h = 840.coerceAtMost(usable.height)
        return Rectangle(
            usable.x + (usable.width - w) / 2,
            usable.y + (usable.height - h) / 2,
            w,
            h
        )
    }
}

/**
 * Slim native-feeling desktop titlebar for the undecorated Compose window.
 * Automatically matches light/dark theme and hides completely during borderless fullscreen.
 */
@Composable
fun WindowScope.DesktopTitleBar(
    isMaximized: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val barBg = if (colors.isDark) Color(0xFF121214) else Color(0xFFF3F3F7)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(barBg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WindowDraggableArea(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = ShioriIcons.ShioriMark,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Shiori",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground.copy(alpha = 0.72f)
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        WindowCaptionButton(
            isClose = false,
            onClick = onMinimize
        ) { tint ->
            Canvas(modifier = Modifier.size(10.dp)) {
                val y = size.height * 0.55f
                drawLine(
                    color = tint,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.25.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        WindowCaptionButton(
            isClose = false,
            onClick = onToggleMaximize
        ) { tint ->
            Canvas(modifier = Modifier.size(10.dp)) {
                val sw = 1.15.dp.toPx()
                val stroke = Stroke(width = sw)
                if (isMaximized) {
                    val backOffset = 2.dp.toPx()
                    val boxW = size.width - backOffset
                    val boxH = size.height - backOffset
                    // Front square
                    drawRect(
                        color = tint,
                        topLeft = Offset(0.5f, backOffset),
                        size = Size(boxW - 0.5f, boxH - 0.5f),
                        style = stroke
                    )
                    // Back L-edges (top and right) so hover background shows cleanly through
                    drawLine(
                        color = tint,
                        start = Offset(backOffset, 0.5f),
                        end = Offset(size.width - 0.5f, 0.5f),
                        strokeWidth = sw,
                        cap = StrokeCap.Square
                    )
                    drawLine(
                        color = tint,
                        start = Offset(size.width - 0.5f, 0.5f),
                        end = Offset(size.width - 0.5f, boxH),
                        strokeWidth = sw,
                        cap = StrokeCap.Square
                    )
                    drawLine(
                        color = tint,
                        start = Offset(backOffset, 0.5f),
                        end = Offset(backOffset, backOffset),
                        strokeWidth = sw,
                        cap = StrokeCap.Square
                    )
                    drawLine(
                        color = tint,
                        start = Offset(boxW, boxH),
                        end = Offset(size.width - 0.5f, boxH),
                        strokeWidth = sw,
                        cap = StrokeCap.Square
                    )
                } else {
                    drawRect(
                        color = tint,
                        topLeft = Offset(0.5f, 0.5f),
                        size = Size(size.width - 1f, size.height - 1f),
                        style = stroke
                    )
                }
            }
        }

        WindowCaptionButton(
            isClose = true,
            onClick = onClose
        ) { tint ->
            Canvas(modifier = Modifier.size(10.dp)) {
                val strokeW = 1.25.dp.toPx()
                drawLine(
                    color = tint,
                    start = Offset(0.5f, 0.5f),
                    end = Offset(size.width - 0.5f, size.height - 0.5f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(size.width - 0.5f, 0.5f),
                    end = Offset(0.5f, size.height - 0.5f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun WindowCaptionButton(
    isClose: Boolean,
    onClick: () -> Unit,
    iconContent: @Composable (tint: Color) -> Unit
) {
    val colors = FlamingoTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor by animateColorAsState(
        targetValue = when {
            hovered && isClose -> Color(0xFFE81123)
            hovered -> colors.onBackground.copy(alpha = if (colors.isDark) 0.11f else 0.08f)
            else -> Color.Transparent
        },
        animationSpec = tween(120),
        label = "caption_btn_bg"
    )
    val tint = if (hovered && isClose) Color.White else colors.onBackground.copy(alpha = 0.80f)

    Box(
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight()
            .background(bgColor)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        iconContent(tint)
    }
}

private enum class ResizeEdge(
    val left: Boolean,
    val right: Boolean,
    val top: Boolean,
    val bottom: Boolean,
    val cursorType: Int
) {
    LEFT(true, false, false, false, Cursor.W_RESIZE_CURSOR),
    RIGHT(false, true, false, false, Cursor.E_RESIZE_CURSOR),
    TOP(false, false, true, false, Cursor.N_RESIZE_CURSOR),
    BOTTOM(false, false, false, true, Cursor.S_RESIZE_CURSOR),
    TOP_LEFT(true, false, true, false, Cursor.NW_RESIZE_CURSOR),
    TOP_RIGHT(false, true, true, false, Cursor.NE_RESIZE_CURSOR),
    BOTTOM_LEFT(true, false, false, true, Cursor.SW_RESIZE_CURSOR),
    BOTTOM_RIGHT(false, true, false, true, Cursor.SE_RESIZE_CURSOR)
}

/**
 * Lightweight 8-direction invisible edge resize handles for an undecorated Compose Desktop window.
 * Uses screen-space pointer coordinates (`MouseInfo.getPointerInfo().location`) so resizing never
 * jitters as the window origin changes.
 */
@Composable
fun BoxScope.DesktopWindowResizeHandles(
    window: Window,
    enabled: Boolean
) {
    if (!enabled) return
    val edgeThickness = 5.dp
    val cornerSize = 11.dp

    // 4 straight edges
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.TOP,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = cornerSize)
            .height(edgeThickness)
    )
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.BOTTOM,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = cornerSize)
            .height(edgeThickness)
    )
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.LEFT,
        modifier = Modifier
            .align(Alignment.CenterStart)
            .fillMaxHeight()
            .padding(vertical = cornerSize)
            .width(edgeThickness)
    )
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.RIGHT,
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(vertical = cornerSize)
            .width(edgeThickness)
    )

    // 4 corners
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.TOP_LEFT,
        modifier = Modifier.align(Alignment.TopStart).size(cornerSize)
    )
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.TOP_RIGHT,
        modifier = Modifier.align(Alignment.TopEnd).size(cornerSize)
    )
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.BOTTOM_LEFT,
        modifier = Modifier.align(Alignment.BottomStart).size(cornerSize)
    )
    ResizeHandleStrip(
        window = window,
        edge = ResizeEdge.BOTTOM_RIGHT,
        modifier = Modifier.align(Alignment.BottomEnd).size(cornerSize)
    )
}

@Composable
private fun ResizeHandleStrip(
    window: Window,
    edge: ResizeEdge,
    modifier: Modifier = Modifier
) {
    val cursorIcon = remember(edge) { PointerIcon(Cursor.getPredefinedCursor(edge.cursorType)) }
    Box(
        modifier = modifier
            .pointerHoverIcon(cursorIcon)
            .pointerInput(window, edge) {
                var dragActive = false
                var startScreenX = 0
                var startScreenY = 0
                var startBounds = Rectangle()
                detectDragGestures(
                    onDragStart = {
                        val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                        if (pt != null) {
                            dragActive = true
                            startScreenX = pt.x
                            startScreenY = pt.y
                            startBounds = Rectangle(window.bounds)
                        } else {
                            dragActive = false
                        }
                    },
                    onDragEnd = { dragActive = false },
                    onDragCancel = { dragActive = false },
                    onDrag = { change, _ ->
                        if (!dragActive) return@detectDragGestures
                        change.consume()
                        val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                            ?: return@detectDragGestures
                        val dx = pt.x - startScreenX
                        val dy = pt.y - startScreenY
                        val minW = window.minimumSize.width.coerceAtLeast(680)
                        val minH = window.minimumSize.height.coerceAtLeast(540)

                        var x = startBounds.x
                        var y = startBounds.y
                        var w = startBounds.width
                        var h = startBounds.height

                        if (edge.right) {
                            w = (startBounds.width + dx).coerceAtLeast(minW)
                        }
                        if (edge.bottom) {
                            h = (startBounds.height + dy).coerceAtLeast(minH)
                        }
                        if (edge.left) {
                            val nextW = (startBounds.width - dx).coerceAtLeast(minW)
                            x = startBounds.x + (startBounds.width - nextW)
                            w = nextW
                        }
                        if (edge.top) {
                            val nextH = (startBounds.height - dy).coerceAtLeast(minH)
                            y = startBounds.y + (startBounds.height - nextH)
                            h = nextH
                        }
                        window.setBounds(x, y, w, h)
                    }
                )
            }
    )
}
