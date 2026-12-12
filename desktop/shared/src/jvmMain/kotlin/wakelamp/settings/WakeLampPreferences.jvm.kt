package wakelamp.settings

import java.util.prefs.Preferences
import wakelamp.state.WidgetLayout
import wakelamp.state.MAX_DOT_SIZE_PX
import wakelamp.state.MIN_DOT_SIZE_PX
import wakelamp.state.QueuePlacement
import wakelamp.state.QueueVisibility
import wakelamp.state.WidgetSize

private class JvmWakeLampPreferences : WakeLampPreferences {
    private val node = Preferences.userRoot().node("dev/dsh/wakelamp")

    override fun loadShowFrame(): Boolean = node.getBoolean("dsh.wakelamp.showFrame", true)
    override fun loadGlassOpacity(): Float = node.getFloat("dsh.wakelamp.glassOpacity", 0.35f).coerceIn(0f, 1f)
    override fun loadQueuePlacement(): QueuePlacement {
        return if (node.get("dsh.wakelamp.queuePlacement", "floating") == "status") {
            QueuePlacement.StatusBar
        } else {
            QueuePlacement.Floating
        }
    }

    override fun loadQueueVisibility(): QueueVisibility {
        return when (node.get("dsh.wakelamp.queueVisibility", "")) {
            "attention" -> QueueVisibility.AttentionOnly
            "hidden" -> QueueVisibility.Hidden
            "always" -> QueueVisibility.Always
            else -> if (node.get("dsh.wakelamp.showBadge", "true") == "false") QueueVisibility.Hidden else QueueVisibility.Always
        }
    }
    override fun loadLastVisibleQueueVisibility(): QueueVisibility {
        return when (node.get("dsh.wakelamp.queueLastVisible", "")) {
            "attention" -> QueueVisibility.AttentionOnly
            "always" -> QueueVisibility.Always
            else -> QueueVisibility.Always
        }
    }

    override fun loadShowIndex(): Boolean = node.getBoolean("dsh.wakelamp.showIndex", false)
    override fun loadShowTaskTitle(): Boolean = node.getBoolean("dsh.wakelamp.showTitle", false)
    override fun loadLayout(): WidgetLayout {
        return if (node.get("dsh.wakelamp.layout", "horizontal") == "vertical") {
            WidgetLayout.Vertical
        } else {
            WidgetLayout.Horizontal
        }
    }
    override fun loadBlinkRunning(): Boolean = node.getBoolean("dsh.wakelamp.blink.running", true)
    override fun loadBlinkAttention(): Boolean = node.getBoolean("dsh.wakelamp.blink.attention", true)
    override fun loadBlinkCompleted(): Boolean = node.getBoolean("dsh.wakelamp.blink.completed", false)

    override fun loadCustomDotSizePx(): Int? {
        val value = node.getInt("dsh.wakelamp.sizePx", 0)
        return if (value in MIN_DOT_SIZE_PX..MAX_DOT_SIZE_PX) value else null
    }

    override fun loadWidgetSize(): WidgetSize {
        return when (node.get("dsh.wakelamp.size", "medium")) {
            "small" -> WidgetSize.Small
            "large" -> WidgetSize.Large
            else -> WidgetSize.Medium
        }
    }

    override fun saveShowFrame(value: Boolean) {
        node.putBoolean("dsh.wakelamp.showFrame", value)
    }

    override fun saveGlassOpacity(value: Float) {
        node.putFloat("dsh.wakelamp.glassOpacity", value.coerceIn(0f, 1f))
    }

    override fun saveQueuePlacement(value: QueuePlacement) {
        node.put("dsh.wakelamp.queuePlacement", if (value == QueuePlacement.StatusBar) "status" else "floating")
    }

    override fun saveQueueVisibility(value: QueueVisibility) {
        node.put(
            "dsh.wakelamp.queueVisibility",
            when (value) {
                QueueVisibility.Always -> "always"
                QueueVisibility.AttentionOnly -> "attention"
                QueueVisibility.Hidden -> "hidden"
            },
        )
    }

    override fun saveLastVisibleQueueVisibility(value: QueueVisibility) {
        node.put(
            "dsh.wakelamp.queueLastVisible",
            if (value == QueueVisibility.AttentionOnly) "attention" else "always",
        )
    }

    override fun saveShowIndex(value: Boolean) {
        node.putBoolean("dsh.wakelamp.showIndex", value)
    }

    override fun saveShowTaskTitle(value: Boolean) {
        node.putBoolean("dsh.wakelamp.showTitle", value)
    }

    override fun saveLayout(value: WidgetLayout) {
        node.put("dsh.wakelamp.layout", if (value == WidgetLayout.Vertical) "vertical" else "horizontal")
    }

    override fun saveBlinkRunning(value: Boolean) {
        node.putBoolean("dsh.wakelamp.blink.running", value)
    }

    override fun saveBlinkAttention(value: Boolean) {
        node.putBoolean("dsh.wakelamp.blink.attention", value)
    }

    override fun saveBlinkCompleted(value: Boolean) {
        node.putBoolean("dsh.wakelamp.blink.completed", value)
    }

    override fun saveCustomDotSizePx(value: Int?) {
        if (value == null) {
            node.remove("dsh.wakelamp.sizePx")
        } else {
            node.putInt("dsh.wakelamp.sizePx", value.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX))
        }
    }

    override fun saveWidgetSize(value: WidgetSize) {
        node.put(
            "dsh.wakelamp.size",
            when (value) {
                WidgetSize.Small -> "small"
                WidgetSize.Medium -> "medium"
                WidgetSize.Large -> "large"
            },
        )
    }
}

internal actual fun createWakeLampPreferences(): WakeLampPreferences = JvmWakeLampPreferences()
