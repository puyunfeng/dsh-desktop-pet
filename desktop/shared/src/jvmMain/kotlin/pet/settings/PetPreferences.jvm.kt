package pet.settings

import java.util.prefs.Preferences
import pet.state.WidgetLayout
import pet.state.MAX_DOT_SIZE_PX
import pet.state.MIN_DOT_SIZE_PX
import pet.state.QueuePlacement
import pet.state.QueueVisibility
import pet.state.WidgetSize

private class JvmPetPreferences : PetPreferences {
    private val node = Preferences.userRoot().node("dev/dsh/pet")

    override fun loadShowFrame(): Boolean = node.getBoolean("dsh.pet.showFrame", true)
    override fun loadGlassOpacity(): Float = node.getFloat("dsh.pet.glassOpacity", 0.35f).coerceIn(0f, 1f)
    override fun loadQueuePlacement(): QueuePlacement {
        return if (node.get("dsh.pet.queuePlacement", "floating") == "status") {
            QueuePlacement.StatusBar
        } else {
            QueuePlacement.Floating
        }
    }

    override fun loadQueueVisibility(): QueueVisibility {
        return when (node.get("dsh.pet.queueVisibility", "")) {
            "attention" -> QueueVisibility.AttentionOnly
            "hidden" -> QueueVisibility.Hidden
            "always" -> QueueVisibility.Always
            else -> if (node.get("dsh.pet.showBadge", "true") == "false") QueueVisibility.Hidden else QueueVisibility.Always
        }
    }
    override fun loadShowIndex(): Boolean = node.getBoolean("dsh.pet.showIndex", false)
    override fun loadShowTaskTitle(): Boolean = node.getBoolean("dsh.pet.showTitle", false)
    override fun loadLayout(): WidgetLayout {
        return if (node.get("dsh.pet.layout", "horizontal") == "vertical") {
            WidgetLayout.Vertical
        } else {
            WidgetLayout.Horizontal
        }
    }
    override fun loadBlinkRunning(): Boolean = node.getBoolean("dsh.pet.blink.running", true)
    override fun loadBlinkAttention(): Boolean = node.getBoolean("dsh.pet.blink.attention", true)
    override fun loadBlinkCompleted(): Boolean = node.getBoolean("dsh.pet.blink.completed", false)

    override fun loadCustomDotSizePx(): Int? {
        val value = node.getInt("dsh.pet.sizePx", 0)
        return if (value in MIN_DOT_SIZE_PX..MAX_DOT_SIZE_PX) value else null
    }

    override fun loadWidgetSize(): WidgetSize {
        return when (node.get("dsh.pet.size", "medium")) {
            "small" -> WidgetSize.Small
            "large" -> WidgetSize.Large
            else -> WidgetSize.Medium
        }
    }

    override fun saveShowFrame(value: Boolean) {
        node.putBoolean("dsh.pet.showFrame", value)
    }

    override fun saveGlassOpacity(value: Float) {
        node.putFloat("dsh.pet.glassOpacity", value.coerceIn(0f, 1f))
    }

    override fun saveQueuePlacement(value: QueuePlacement) {
        node.put("dsh.pet.queuePlacement", if (value == QueuePlacement.StatusBar) "status" else "floating")
    }

    override fun saveQueueVisibility(value: QueueVisibility) {
        node.put(
            "dsh.pet.queueVisibility",
            when (value) {
                QueueVisibility.Always -> "always"
                QueueVisibility.AttentionOnly -> "attention"
                QueueVisibility.Hidden -> "hidden"
            },
        )
    }

    override fun saveShowIndex(value: Boolean) {
        node.putBoolean("dsh.pet.showIndex", value)
    }

    override fun saveShowTaskTitle(value: Boolean) {
        node.putBoolean("dsh.pet.showTitle", value)
    }

    override fun saveLayout(value: WidgetLayout) {
        node.put("dsh.pet.layout", if (value == WidgetLayout.Vertical) "vertical" else "horizontal")
    }

    override fun saveBlinkRunning(value: Boolean) {
        node.putBoolean("dsh.pet.blink.running", value)
    }

    override fun saveBlinkAttention(value: Boolean) {
        node.putBoolean("dsh.pet.blink.attention", value)
    }

    override fun saveBlinkCompleted(value: Boolean) {
        node.putBoolean("dsh.pet.blink.completed", value)
    }

    override fun saveCustomDotSizePx(value: Int?) {
        if (value == null) {
            node.remove("dsh.pet.sizePx")
        } else {
            node.putInt("dsh.pet.sizePx", value.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX))
        }
    }

    override fun saveWidgetSize(value: WidgetSize) {
        node.put(
            "dsh.pet.size",
            when (value) {
                WidgetSize.Small -> "small"
                WidgetSize.Medium -> "medium"
                WidgetSize.Large -> "large"
            },
        )
    }
}

internal actual fun createPetPreferences(): PetPreferences = JvmPetPreferences()
