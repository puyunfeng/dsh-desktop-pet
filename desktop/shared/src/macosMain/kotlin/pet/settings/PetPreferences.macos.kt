package pet.settings

import platform.Foundation.NSUserDefaults
import pet.state.WidgetLayout
import pet.state.MAX_DOT_SIZE_PX
import pet.state.MIN_DOT_SIZE_PX
import pet.state.QueuePlacement
import pet.state.QueueVisibility
import pet.state.WidgetSize

private class MacPetPreferences : PetPreferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun loadShowFrame(): Boolean = readBoolean("dsh.pet.showFrame", true)
    override fun loadGlassOpacity(): Float = defaults.objectForKey("dsh.pet.glassOpacity")?.let {
        defaults.floatForKey("dsh.pet.glassOpacity").coerceIn(0f, 1f)
    } ?: 0.35f
    override fun loadQueuePlacement(): QueuePlacement {
        return if (defaults.stringForKey("dsh.pet.queuePlacement") == "status") {
            QueuePlacement.StatusBar
        } else {
            QueuePlacement.Floating
        }
    }

    override fun loadQueueVisibility(): QueueVisibility {
        return when (defaults.stringForKey("dsh.pet.queueVisibility")) {
            "attention" -> QueueVisibility.AttentionOnly
            "hidden" -> QueueVisibility.Hidden
            "always" -> QueueVisibility.Always
            else -> if (defaults.objectForKey("dsh.pet.showBadge") != null && !defaults.boolForKey("dsh.pet.showBadge")) {
                QueueVisibility.Hidden
            } else {
                QueueVisibility.Always
            }
        }
    }
    override fun loadShowIndex(): Boolean = readBoolean("dsh.pet.showIndex", false)
    override fun loadShowTaskTitle(): Boolean = readBoolean("dsh.pet.showTitle", false)
    override fun loadLayout(): WidgetLayout {
        return if (defaults.stringForKey("dsh.pet.layout") == "vertical") {
            WidgetLayout.Vertical
        } else {
            WidgetLayout.Horizontal
        }
    }
    override fun loadBlinkRunning(): Boolean = readBoolean("dsh.pet.blink.running", true)
    override fun loadBlinkAttention(): Boolean = readBoolean("dsh.pet.blink.attention", true)
    override fun loadBlinkCompleted(): Boolean = readBoolean("dsh.pet.blink.completed", false)

    override fun loadCustomDotSizePx(): Int? {
        if (defaults.objectForKey("dsh.pet.sizePx") == null) return null
        val value = defaults.integerForKey("dsh.pet.sizePx").toInt()
        return if (value in MIN_DOT_SIZE_PX..MAX_DOT_SIZE_PX) value else null
    }

    override fun loadWidgetSize(): WidgetSize {
        return when (defaults.stringForKey("dsh.pet.size")) {
            "small" -> WidgetSize.Small
            "large" -> WidgetSize.Large
            else -> WidgetSize.Medium
        }
    }

    override fun saveShowFrame(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.pet.showFrame")
    }

    override fun saveGlassOpacity(value: Float) {
        defaults.setFloat(value.coerceIn(0f, 1f), forKey = "dsh.pet.glassOpacity")
    }

    override fun saveQueuePlacement(value: QueuePlacement) {
        defaults.setObject(
            if (value == QueuePlacement.StatusBar) "status" else "floating",
            forKey = "dsh.pet.queuePlacement",
        )
    }

    override fun saveQueueVisibility(value: QueueVisibility) {
        defaults.setObject(
            when (value) {
                QueueVisibility.Always -> "always"
                QueueVisibility.AttentionOnly -> "attention"
                QueueVisibility.Hidden -> "hidden"
            },
            forKey = "dsh.pet.queueVisibility",
        )
    }

    override fun saveShowIndex(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.pet.showIndex")
    }

    override fun saveShowTaskTitle(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.pet.showTitle")
    }

    override fun saveLayout(value: WidgetLayout) {
        defaults.setObject(
            if (value == WidgetLayout.Vertical) "vertical" else "horizontal",
            forKey = "dsh.pet.layout",
        )
    }

    override fun saveBlinkRunning(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.pet.blink.running")
    }

    override fun saveBlinkAttention(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.pet.blink.attention")
    }

    override fun saveBlinkCompleted(value: Boolean) {
        defaults.setBool(value, forKey = "dsh.pet.blink.completed")
    }

    override fun saveCustomDotSizePx(value: Int?) {
        if (value == null) {
            defaults.removeObjectForKey("dsh.pet.sizePx")
        } else {
            defaults.setInteger(value.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX).toLong(), forKey = "dsh.pet.sizePx")
        }
    }

    override fun saveWidgetSize(value: WidgetSize) {
        defaults.setObject(
            when (value) {
                WidgetSize.Small -> "small"
                WidgetSize.Medium -> "medium"
                WidgetSize.Large -> "large"
            },
            forKey = "dsh.pet.size",
        )
    }

    private fun readBoolean(key: String, fallback: Boolean): Boolean {
        return if (defaults.objectForKey(key) == null) fallback else defaults.boolForKey(key)
    }
}

internal actual fun createPetPreferences(): PetPreferences = MacPetPreferences()
