package pet.settings

import pet.state.WidgetLayout
import pet.state.QueuePlacement
import pet.state.QueueVisibility
import pet.state.WidgetSize

internal interface PetPreferences {
    fun loadShowFrame(): Boolean
    fun loadGlassOpacity(): Float
    fun loadQueueVisibility(): QueueVisibility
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

internal expect fun createPetPreferences(): PetPreferences
