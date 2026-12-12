package wakelamp.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.BaseTSD
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import java.awt.Window

private const val WS_EX_TRANSPARENT = 0x00000020
private const val WS_EX_TOOLWINDOW = 0x00000080
private const val WS_EX_LAYERED = 0x00080000
private const val WS_EX_NOACTIVATE = 0x08000000
private const val GWL_EXSTYLE = -20
private const val WCA_ACCENT_POLICY = 19
private const val ACCENT_ENABLE_ACRYLICBLURBEHIND = 4

@Structure.FieldOrder("accentState", "accentFlags", "gradientColor", "animationId")
class AccentPolicy : Structure() {
    @JvmField var accentState: Int = 0
    @JvmField var accentFlags: Int = 0
    @JvmField var gradientColor: Int = 0
    @JvmField var animationId: Int = 0
}

@Structure.FieldOrder("attribute", "data", "sizeOfData")
class WindowCompositionAttributeData : Structure() {
    @JvmField var attribute: Int = 0
    @JvmField var data: Pointer? = null
    @JvmField var sizeOfData: Int = 0
}

private interface User32Composition : User32 {
    fun SetWindowCompositionAttribute(hwnd: WinDef.HWND, data: WindowCompositionAttributeData): Int
    companion object {
        val INSTANCE: User32Composition = Native.load("user32", User32Composition::class.java) as User32Composition
    }
}

/**
 * Applies the Win32 extended styles that make the overlays topmost, out of the
 * taskbar, and (for the frame) fully click-through. No-ops on non-Windows so the
 * JVM UI can still be smoke-tested on macOS.
 */
internal object WindowsOverlay {
    fun clickThrough(window: Window) = applyStyles(window, transparent = true)

    fun toolWindow(window: Window) = applyStyles(window, transparent = false)

    /** Best-effort acrylic blur inside the frame; no-op outside Windows. */
    fun acrylic(window: Window, color: java.awt.Color, opacity: Float) {
        if (!System.getProperty("os.name").lowercase().contains("win")) return
        val alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
        if (alpha <= 0) {
            clearAcrylic(window)
            return
        }
        try {
            val pointer = Native.getWindowPointer(window) ?: return
            if (Pointer.NULL.equals(pointer)) return
            val policy = AccentPolicy().apply {
                accentState = ACCENT_ENABLE_ACRYLICBLURBEHIND
                accentFlags = 2
                gradientColor = (alpha shl 24) or (color.blue shl 16) or (color.green shl 8) or color.red
                write()
            }
            val data = WindowCompositionAttributeData().apply {
                attribute = WCA_ACCENT_POLICY
                this.data = policy.pointer
                sizeOfData = policy.size()
                write()
            }
            User32Composition.INSTANCE.SetWindowCompositionAttribute(WinDef.HWND(pointer), data)
        } catch (_: Throwable) {
            // Acrylic is best effort; the tinted overlay still renders.
        }
    }

    fun clearAcrylic(window: Window) {
        if (!System.getProperty("os.name").lowercase().contains("win")) return
        try {
            val pointer = Native.getWindowPointer(window) ?: return
            if (Pointer.NULL.equals(pointer)) return
            val data = WindowCompositionAttributeData().apply {
                attribute = WCA_ACCENT_POLICY
                this.data = null
                sizeOfData = 0
                write()
            }
            User32Composition.INSTANCE.SetWindowCompositionAttribute(WinDef.HWND(pointer), data)
        } catch (_: Throwable) {
            // Ignore unsupported DWM configurations.
        }
    }

    private fun applyStyles(window: Window, transparent: Boolean) {
        if (!System.getProperty("os.name").lowercase().contains("win")) return
        try {
            val pointer = Native.getWindowPointer(window) ?: return
            if (Pointer.NULL.equals(pointer)) return
            val hwnd = WinDef.HWND(pointer)
            val user32 = User32.INSTANCE
            var style = user32.GetWindowLongPtr(hwnd, GWL_EXSTYLE).toLong()
            style = style or WS_EX_LAYERED.toLong() or WS_EX_TOOLWINDOW.toLong() or WS_EX_NOACTIVATE.toLong()
            if (transparent) style = style or WS_EX_TRANSPARENT.toLong()
            user32.SetWindowLongPtr(hwnd, GWL_EXSTYLE, BaseTSD.LONG_PTR(style).toPointer())
            user32.SetWindowPos(
                hwnd,
                WinDef.HWND(Pointer.NULL),
                0,
                0,
                0,
                0,
                WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or WinUser.SWP_FRAMECHANGED,
            )
        } catch (_: Throwable) {
            // Style application is best effort; the window still works without it.
        }
    }
}
