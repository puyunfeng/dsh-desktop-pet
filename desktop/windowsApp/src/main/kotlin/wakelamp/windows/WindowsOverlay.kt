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
            if (Pointer.nativeValue(pointer) == 0L) return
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
            if (Pointer.nativeValue(pointer) == 0L) return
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
            if (Pointer.nativeValue(pointer) == 0L) return
            val user32 = User32.INSTANCE
            val original = WinDef.HWND(pointer)
            // `Native.getWindowPointer` can return the AWT child canvas rather
            // than the top-level frame. Click-through must be set on the root
            // frame as well, otherwise the non-transparent frame still receives
            // hits inside the glass area. Walk GetParent rather than relying on
            // a single GetAncestor call so every AWT/Compose wrapper is covered.
            val root = rootOf(user32, original)
            applyWindowStyle(user32, root, transparent, topLevel = true)
            if (root.pointer != original.pointer) {
                applyWindowStyle(user32, original, transparent, topLevel = false)
            }

            if (transparent) {
                val targets = LinkedHashMap<Long, WinDef.HWND>()
                targets[Pointer.nativeValue(original.pointer)] = original
                try {
                    user32.EnumChildWindows(root, object : WinUser.WNDENUMPROC {
                        override fun callback(hwnd: WinDef.HWND, lParam: Pointer?): Boolean {
                            targets[Pointer.nativeValue(hwnd.pointer)] = hwnd
                            return true
                        }
                    }, null)
                } catch (_: Throwable) {
                    // Child enumeration is best effort; the root style is the
                    // important one.
                }
                for (target in targets.values) {
                    if (target.pointer != root.pointer) {
                        applyWindowStyle(user32, target, transparent = true, topLevel = false)
                    }
                }
            }
        } catch (_: Throwable) {
            // Style application is best effort; the window still works without it.
        }
    }

    private fun rootOf(user32: User32, hwnd: WinDef.HWND): WinDef.HWND {
        var current = hwnd
        repeat(16) {
            val parent = user32.GetParent(current)
            if (parent == null || Pointer.nativeValue(parent.pointer) == 0L) return current
            current = parent
        }
        return current
    }

    private fun applyWindowStyle(
        user32: User32,
        hwnd: WinDef.HWND,
        transparent: Boolean,
        topLevel: Boolean,
    ) {
        var style = user32.GetWindowLongPtr(hwnd, GWL_EXSTYLE).toLong()
        if (topLevel) {
            style = style or WS_EX_LAYERED.toLong() or WS_EX_TOOLWINDOW.toLong() or WS_EX_NOACTIVATE.toLong()
        }
        if (transparent) style = style or WS_EX_TRANSPARENT.toLong()
        user32.SetWindowLongPtr(hwnd, GWL_EXSTYLE, BaseTSD.LONG_PTR(style).toPointer())
        user32.SetWindowPos(
            hwnd,
            WinDef.HWND(Pointer(0)),
            0,
            0,
            0,
            0,
            WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or WinUser.SWP_FRAMECHANGED,
        )
    }
}
