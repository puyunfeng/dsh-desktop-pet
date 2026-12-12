package wakelamp.settings

import wakelamp.state.WidgetLayout
import wakelamp.state.QueuePlacement
import wakelamp.state.QueueVisibility
import wakelamp.state.WidgetSize

internal interface WakeLampPreferences {
    fun loadShowFrame(): Boolean
    fun loadGlassOpacity(): Float
    fun loadQueueVisibility(): QueueVisibility
    fun loadLastVisibleQueueVisibility(): QueueVisibility
    fun loadQueuePlacement(): QueuePlacement
    fun loadShowIndex(): Boolean
    fun loadShowTaskTitle(): Boolean
    fun loadLayout(): WidgetLayout
    fun loadWidgetSize(): WidgetSize
    fun loadCustomDotSizePx(): Int?
    fun loadBlinkRunning(): Boolean
    fun loadBlinkAttention(): Boolean
    fun loadBlinkCompleted(): Boolean
    fun saveShowFrame(value: Boolean)
    fun saveGlassOpacity(value: Float)
    fun saveQueueVisibility(value: QueueVisibility)
    fun saveLastVisibleQueueVisibility(value: QueueVisibility)
    fun saveQueuePlacement(value: QueuePlacement)
    fun saveShowIndex(value: Boolean)
    fun saveShowTaskTitle(value: Boolean)
    fun saveLayout(value: WidgetLayout)
    fun saveWidgetSize(value: WidgetSize)
    fun saveCustomDotSizePx(value: Int?)
    fun saveBlinkRunning(value: Boolean)
    fun saveBlinkAttention(value: Boolean)
    fun saveBlinkCompleted(value: Boolean)
}

internal expect fun createWakeLampPreferences(): WakeLampPreferences
