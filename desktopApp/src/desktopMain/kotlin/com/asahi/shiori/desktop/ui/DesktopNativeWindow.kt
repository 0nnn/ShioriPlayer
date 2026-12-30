package com.asahi.shiori.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Frame
import java.awt.Window
import javax.swing.SwingUtilities

/**
 * Native desktop window fullscreen & titlebar-theme controller.
 *
 * Keeps the OS's real decorated window (`undecorated = false`) so Windows 11 rounded corners,
 * DWM drop shadows, Snap Layouts, and native titlebars remain 100% intact.
 *
 * On Windows, fullscreen uses Raymond Chen's Win32 style-toggle algorithm (`SetWindowLongW` +
 * `GetWindowPlacement` / `SetWindowPlacement` + `GetMonitorInfoW` + `SetWindowPos`) via JNA:
 * - Never enters AWT/Direct3D exclusive fullscreen (so `Win` key, `Alt+Tab`, and `Win+Shift+S`
 *   Snipping Tool work seamlessly without conflict).
 * - Never calls `window.dispose()` (so Skiko's GPU surface and Compose state stay intact).
 * - Restores exact pre-fullscreen floating bounds or maximized state deterministically.
 *
 * On Linux/other platforms, uses AWT `GraphicsDevice.setFullScreenWindow` (EWMH
 * `_NET_WM_STATE_FULLSCREEN` on X11/Wayland) with explicit maximized-state restoration.
 */
class DesktopFullscreenController {
    var isFullscreen by mutableStateOf(false)
        private set

    private var savedWinStyle: Int = 0
    private var savedWinExStyle: Int = 0
    private var savedWinPlacement: Win32User32.WindowPlacement? = null
    private var savedLinuxExtendedState: Int = Frame.NORMAL
    private var lastAppliedDark: Boolean? = null

    fun toggleFullscreen(window: Window, useDarkTitleBar: Boolean) {
        lastAppliedDark = useDarkTitleBar
        if (isWindowsOs()) {
            if (!toggleWindowsNativeFullscreen(window, useDarkTitleBar)) {
                toggleAwtFullscreen(window)
            }
        } else {
            toggleAwtFullscreen(window)
        }
    }

    fun applyTitleBarTheme(window: Window, useDark: Boolean) {
        lastAppliedDark = useDark
        if (isWindowsOs()) {
            applyWindowsDarkTitleBar(window, useDark)
        }
    }

    private fun toggleWindowsNativeFullscreen(window: Window, useDarkTitleBar: Boolean): Boolean {
        if (!window.isDisplayable) return false
        return runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return false
            val user32 = Win32User32.INSTANCE

            if (!isFullscreen) {
                val style = user32.GetWindowLongW(hwnd, GWL_STYLE)
                val exStyle = user32.GetWindowLongW(hwnd, GWL_EXSTYLE)
                val placement = Win32User32.WindowPlacement().apply { length = size() }
                if (!user32.GetWindowPlacement(hwnd, placement)) return false

                val monitor = user32.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST) ?: return false
                val monitorInfo = Win32User32.MonitorInfo().apply { cbSize = size() }
                if (!user32.GetMonitorInfoW(monitor, monitorInfo)) return false

                savedWinStyle = style
                savedWinExStyle = exStyle
                savedWinPlacement = placement

                val borderlessStyle = style and (WS_OVERLAPPEDWINDOW or WS_MAXIMIZE).inv()
                val borderlessExStyle = exStyle and FULLSCREEN_STRIP_EX_STYLES.inv()

                user32.SetWindowLongW(hwnd, GWL_STYLE, borderlessStyle)
                user32.SetWindowLongW(hwnd, GWL_EXSTYLE, borderlessExStyle)
                user32.SetWindowPos(
                    hwnd,
                    HWND_TOP,
                    monitorInfo.monitorLeft,
                    monitorInfo.monitorTop,
                    monitorInfo.monitorRight - monitorInfo.monitorLeft,
                    monitorInfo.monitorBottom - monitorInfo.monitorTop,
                    SWP_NOOWNERZORDER or SWP_FRAMECHANGED or SWP_SHOWWINDOW
                )

                isFullscreen = true
                SwingUtilities.invokeLater {
                    window.invalidate()
                    window.validate()
                    window.repaint()
                }
                true
            } else {
                val restoreStyle = if (savedWinStyle != 0) {
                    savedWinStyle and WS_MAXIMIZE.inv()
                } else {
                    user32.GetWindowLongW(hwnd, GWL_STYLE) or WS_OVERLAPPEDWINDOW
                }
                user32.SetWindowLongW(hwnd, GWL_STYLE, restoreStyle)
                if (savedWinStyle != 0) {
                    user32.SetWindowLongW(hwnd, GWL_EXSTYLE, savedWinExStyle)
                }

                savedWinPlacement?.let { placement ->
                    user32.SetWindowPlacement(hwnd, placement)
                }
                user32.SetWindowPos(
                    hwnd,
                    null,
                    0,
                    0,
                    0,
                    0,
                    SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOOWNERZORDER or SWP_FRAMECHANGED
                )

                isFullscreen = false
                applyWindowsDarkTitleBar(window, lastAppliedDark ?: useDarkTitleBar)
                SwingUtilities.invokeLater {
                    window.invalidate()
                    window.validate()
                    window.repaint()
                }
                true
            }
        }.getOrElse { false }
    }

    private fun toggleAwtFullscreen(window: Window) {
        val device = window.graphicsConfiguration?.device ?: return
        if (!isFullscreen) {
            if (window is Frame) {
                savedLinuxExtendedState = window.extendedState
            }
            device.fullScreenWindow = window
            isFullscreen = true
        } else {
            device.fullScreenWindow = null
            isFullscreen = false
            if (window is Frame && (savedLinuxExtendedState and Frame.MAXIMIZED_BOTH) != 0) {
                SwingUtilities.invokeLater {
                    window.extendedState = savedLinuxExtendedState
                }
            }
        }
    }

    private fun applyWindowsDarkTitleBar(window: Window, useDark: Boolean) {
        if (!window.isDisplayable) return
        runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return
            val dwmapi = Win32Dwmapi.INSTANCE
            val flag = IntByReference(if (useDark) 1 else 0)
            // Windows 11 & Windows 10 2004+ (attribute 20); fallback to attribute 19 for older Win10
            val hr = dwmapi.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, flag, 4)
            if (hr != 0) {
                dwmapi.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_LEGACY, flag, 4)
            }
        }
    }

    companion object {
        private const val GWL_STYLE = -16
        private const val GWL_EXSTYLE = -20

        private const val WS_OVERLAPPEDWINDOW = 0x00CF0000
        private const val WS_MAXIMIZE = 0x01000000

        private const val WS_EX_DLGMODALFRAME = 0x00000001
        private const val WS_EX_WINDOWEDGE = 0x00000100
        private const val WS_EX_CLIENTEDGE = 0x00000200
        private const val WS_EX_STATICEDGE = 0x00020000
        private const val FULLSCREEN_STRIP_EX_STYLES =
            WS_EX_DLGMODALFRAME or WS_EX_WINDOWEDGE or WS_EX_CLIENTEDGE or WS_EX_STATICEDGE

        private const val MONITOR_DEFAULTTONEAREST = 2

        private const val SWP_NOSIZE = 0x0001
        private const val SWP_NOMOVE = 0x0002
        private const val SWP_NOZORDER = 0x0004
        private const val SWP_FRAMECHANGED = 0x0020
        private const val SWP_SHOWWINDOW = 0x0040
        private const val SWP_NOOWNERZORDER = 0x0200

        private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
        private const val DWMWA_USE_IMMERSIVE_DARK_MODE_LEGACY = 19

        private val HWND_TOP: Pointer? = null

        private fun isWindowsOs(): Boolean =
            System.getProperty("os.name").orEmpty().lowercase().contains("win")
    }
}

internal interface Win32User32 : StdCallLibrary {
    fun GetWindowLongW(hWnd: Pointer, nIndex: Int): Int
    fun SetWindowLongW(hWnd: Pointer, nIndex: Int, dwNewLong: Int): Int
    fun GetWindowPlacement(hWnd: Pointer, lpwndpl: WindowPlacement): Boolean
    fun SetWindowPlacement(hWnd: Pointer, lpwndpl: WindowPlacement): Boolean
    fun MonitorFromWindow(hWnd: Pointer, dwFlags: Int): Pointer?
    fun GetMonitorInfoW(hMonitor: Pointer, lpmi: MonitorInfo): Boolean
    fun SetWindowPos(
        hWnd: Pointer,
        hWndInsertAfter: Pointer?,
        x: Int,
        y: Int,
        cx: Int,
        cy: Int,
        uFlags: Int
    ): Boolean

    @Structure.FieldOrder(
        "cbSize",
        "monitorLeft",
        "monitorTop",
        "monitorRight",
        "monitorBottom",
        "workLeft",
        "workTop",
        "workRight",
        "workBottom",
        "dwFlags"
    )
    open class MonitorInfo : Structure() {
        @JvmField var cbSize: Int = 40
        @JvmField var monitorLeft: Int = 0
        @JvmField var monitorTop: Int = 0
        @JvmField var monitorRight: Int = 0
        @JvmField var monitorBottom: Int = 0
        @JvmField var workLeft: Int = 0
        @JvmField var workTop: Int = 0
        @JvmField var workRight: Int = 0
        @JvmField var workBottom: Int = 0
        @JvmField var dwFlags: Int = 0
    }

    @Structure.FieldOrder(
        "length",
        "flags",
        "showCmd",
        "minX",
        "minY",
        "maxX",
        "maxY",
        "normalLeft",
        "normalTop",
        "normalRight",
        "normalBottom"
    )
    open class WindowPlacement : Structure() {
        @JvmField var length: Int = 44
        @JvmField var flags: Int = 0
        @JvmField var showCmd: Int = 0
        @JvmField var minX: Int = 0
        @JvmField var minY: Int = 0
        @JvmField var maxX: Int = 0
        @JvmField var maxY: Int = 0
        @JvmField var normalLeft: Int = 0
        @JvmField var normalTop: Int = 0
        @JvmField var normalRight: Int = 0
        @JvmField var normalBottom: Int = 0
    }

    companion object {
        val INSTANCE: Win32User32 by lazy {
            Native.load("user32", Win32User32::class.java)
        }
    }
}

internal interface Win32Dwmapi : StdCallLibrary {
    fun DwmSetWindowAttribute(
        hwnd: Pointer,
        dwAttribute: Int,
        pvAttribute: IntByReference,
        cbAttribute: Int
    ): Int

    companion object {
        val INSTANCE: Win32Dwmapi by lazy {
            Native.load("dwmapi", Win32Dwmapi::class.java)
        }
    }
}
