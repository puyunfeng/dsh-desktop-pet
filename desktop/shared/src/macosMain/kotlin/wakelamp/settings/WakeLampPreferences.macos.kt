package wakelamp.settings

import platform.Foundation.NSUserDefaults
import wakelamp.state.WidgetLayout
import wakelamp.state.MAX_DOT_SIZE_PX
import wakelamp.state.MIN_DOT_SIZE_PX
import wakelamp.state.QueuePlacement
import wakelamp.state.QueueVisibility
import wakelamp.state.WidgetSize

private class MacWakeLampPreferences : WakeLampPreferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun loadShowFrame(): Boolean = readBoolean("dsh.wakelamp.showFrame", true)
    override fun loadGlassOpacity(): Float = defaults.objectForKey("dsh.wakelamp.glassOpacity")?.let {
        defaults.floatForKey("dsh.wakelamp.glassOpacity").coerceIn(0f, 1f)
    } ?: 0.35f
    override fun loadQueuePlacement(): QueuePlacement {
        return if (defaults.stringForKey("dsh.wakelamp.queuePlacement") == "status") {
            QueuePlacement.StatusBar
        } else {
            QueuePlacement.Floating
        }
    }

    override fun loadQueueVisibility(): QueueVisibility {
        return when (defaults.stringForKey("dsh.wakelamp.queueVisibility")) {
            "attention" -> QueueVisibility.AttentionOnly
            "hidden" -> QueueVisibility.Hidden
            "always" -> QueueVisibility.Always
            else -> if (defaults.objectForKey("dsh.wakelamp.showBadge") != null && !defaults.boolForKey("dsh.wakelamp.showBadge")) {
                QueueVisibility.Hidden
            } else {
                QueueVisibility.Always
            }
        }
    }
    override fun loadLastVisibleQueueVisibility(): QueueVisibility {
        return when (defaults.stringForKey("dsh.wakelamp.queueLastVisible")) {
            "attention" -> QueueVisibility.AttentionOnly
            "always" -> QueueVisibility.Always
            else -> QueueVisibility.Always
        }
    }

    override fun loadShowIndex(): Boolean = readBoolean("dsh.wakelamp.showIndex", false)
    override fun loadShowTaskTitle(): Boolean = readBoolean("dsh.wakelamp.showTitle", false)
    override fun loadLayout(): WidgetLayout {
        return if (defaults.stringForKey("dsh.wakelamp.layout") == "vertical") {
            WidgetLayout.Vertical
        } else {
            WidgetLayout.Horizontal
        }
    }
    override fun loadBlinkRunning(): Boolean = readBoolean("dsh.wakelamp.blink.running", true)
    override fun loadBlinkAttention(): Boolean = readBoolean("dsh.wakelamp.blink.attention", true)
    override fun loadBlinkCompleted(): Boolean = readBoolean("dsh.wakelamp.blink.completed", false)

    override fun loadCustomDotSizePx(): Int? {
        if (defaults.objectForKey("dsh.wakelamp.sizePx") == null) return null
        val value = defaults.integerForKey("dsh.wakelamp.sizePx").toInt()
        return if (value in MIN_DOT_SIZE_PX..MAX_DOT_SIZE_PX) value else null
    }

    override fun loadWidgetSize(): WidgetSize {
        return when (defaults.stringForKey("dsh.wakelamp.size")) {
            "small" -> WidgetSize.Small
            "large" -> WidgetSize.Large
            else -> WidgetSize.Medium
        }
    }

    override fun saveShowFrame(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.wakelamp.showFrame")
    }

    override fun saveGlassOpacity(value: Float) {
        defaults.setFloat(value.coerceIn(0f, 1f), forKey = "dsh.wakelamp.glassOpacity")
    }

    override fun saveQueuePlacement(value: QueuePlacement) {
        defaults.setObject(
            if (value == QueuePlacement.StatusBar) "status" else "floating",
            forKey = "dsh.wakelamp.queuePlacement",
        )
    }

    override fun saveQueueVisibility(value: QueueVisibility) {
        defaults.setObject(
            when (value) {
                QueueVisibility.Always -> "always"
                QueueVisibility.AttentionOnly -> "attention"
                QueueVisibility.Hidden -> "hidden"
            },
            forKey = "dsh.wakelamp.queueVisibility",
        )
    }

    override fun saveLastVisibleQueueVisibility(value: QueueVisibility) {
        defaults.setObject(
            if (value == QueueVisibility.AttentionOnly) "attention" else "always",
            forKey = "dsh.wakelamp.queueLastVisible",
        )
    }

    override fun saveShowIndex(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.wakelamp.showIndex")
    }

    override fun saveShowTaskTitle(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.wakelamp.showTitle")
    }

    override fun saveLayout(value: WidgetLayout) {
        defaults.setObject(
            if (value == WidgetLayout.Vertical) "vertical" else "horizontal",
            forKey = "dsh.wakelamp.layout",
        )
    }

    override fun saveBlinkRunning(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.wakelamp.blink.running")
    }

    override fun saveBlinkAttention(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.wakelamp.blink.attention")
    }

    override fun saveBlinkCompleted(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.wakelamp.blink.completed")
    }

    override fun saveCustomDotSizePx(value: Int?) {
        if (value == null) {
            defaults.removeObjectForKey("dsh.wakelamp.sizePx")
        } else {
            defaults.setInteger(value.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX).toLong(), forKey = "dsh.wakelamp.sizePx")
        }
    }

    override fun saveWidgetSize(value: WidgetSize) {
        defaults.setObject(
            when (value) {
                WidgetSize.Small -> "small"
                WidgetSize.Medium -> "medium"
                WidgetSize.Large -> "large"
            },
            forKey = "dsh.wakelamp.size",
        )
    }

    private fun readBoolean(key: String, fallback: Boolean): Boolean {
        return if (defaults.objectForKey(key) == null) fallback else defaults.boolForKey(key)
    }
}

internal actual fun createWakeLampPreferences(): WakeLampPreferences = MacWakeLampPreferences()
