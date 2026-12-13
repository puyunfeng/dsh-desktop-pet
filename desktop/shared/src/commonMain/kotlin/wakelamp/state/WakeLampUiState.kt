package wakelamp.state

import kotlin.math.roundToInt

const val MIN_DOT_SIZE_PX = 10
const val MAX_DOT_SIZE_PX = 160

enum class ConnectionState {
    Disconnected,
    Connected,
}

enum class FrameMode {
    None,
    Attention,
    Completed,
}

enum class WidgetLayout {
    Horizontal,
    Vertical,
}

enum class WidgetSize {
    Small,
    Medium,
    Large,
}

enum class QueueVisibility {
    Always,
    AttentionOnly,
    Hidden,
}

enum class QueuePlacement {
    Floating,
    StatusBar,
}

/** One floating task lamp. Only one colour flag is expected to be true. */
data class TaskLamp(
    val id: String = "",
    val title: String = "",
    val red: Boolean = false,
    val yellow: Boolean = false,
    val green: Boolean = false,
)

data class WakeLampUiState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val frameMode: FrameMode = FrameMode.None,
    val runningCount: Int = 0,
    val attentionCount: Int = 0,
    val tasks: List<TaskLamp> = emptyList(),
    val layout: WidgetLayout = WidgetLayout.Horizontal,
    val widgetSize: WidgetSize = WidgetSize.Medium,
    val customDotSizePx: Int? = 10,
    val blinkRunning: Boolean = true,
    val blinkAttention: Boolean = true,
    val blinkCompleted: Boolean = false,
    val showFrame: Boolean = true,
    val glassOpacity: Float = 0.35f,
    val queueVisibility: QueueVisibility = QueueVisibility.Always,
    val queuePlacement: QueuePlacement = QueuePlacement.Floating,
    val showIndex: Boolean = false,
    val showTaskTitle: Boolean = false,
) {
    val isConnected: Boolean
        get() = connection == ConnectionState.Connected

    val frameVisible: Boolean
        get() = showFrame && frameMode != FrameMode.None

    val redFrame: Boolean
        get() = frameMode == FrameMode.Attention

    val greenFrame: Boolean
        get() = frameMode == FrameMode.Completed

    /**
     * One floating lamp per active task. The edge frame remains a separate,
     * independently toggled layer.
     */
    val widgetVisible: Boolean
        get() = queueVisible && when (queueVisibility) {
            QueueVisibility.Always -> tasks.isNotEmpty()
            QueueVisibility.AttentionOnly -> tasks.any { it.red }
            QueueVisibility.Hidden -> false
        }

    /** The queue layer on its own. It is independent from the edge border. */
    val queueVisible: Boolean
        get() = queueVisibility != QueueVisibility.Hidden

    val queueVisibilityLabel: String
        get() = when (queueVisibility) {
            QueueVisibility.Always -> "一直显示"
            QueueVisibility.AttentionOnly -> "仅介入时"
            QueueVisibility.Hidden -> "隐藏"
        }

    /** Mode label without the "hidden" state, used by the layer switch. */
    val queueModeLabel: String
        get() = if (queueVisibility == QueueVisibility.AttentionOnly) "仅介入时" else "一直显示"

    val statusBarPlacement: Boolean
        get() = queuePlacement == QueuePlacement.StatusBar

    val queuePlacementLabel: String
        get() = if (statusBarPlacement) "状态栏中间" else "悬浮"

    val horizontal: Boolean
        get() = layout == WidgetLayout.Horizontal

    val dotSize: Int
        get() = customDotSizePx?.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX) ?: when (widgetSize) {
            WidgetSize.Small -> 44
            WidgetSize.Medium -> 58
            WidgetSize.Large -> 72
        }

    val fontSize: Int
        get() = maxOf(6, (dotSize * 0.38f).roundToInt())

    val isSmall: Boolean
        get() = widgetSize == WidgetSize.Small

    val isMedium: Boolean
        get() = widgetSize == WidgetSize.Medium

    val isLarge: Boolean
        get() = widgetSize == WidgetSize.Large

    fun blinkFor(task: TaskLamp): Boolean = when {
        task.red -> blinkAttention
        task.yellow -> blinkRunning
        task.green -> blinkCompleted
        else -> false
    }

    val sizeLabel: String
        get() {
            val preset = when (widgetSize) {
                WidgetSize.Small -> 44
                WidgetSize.Medium -> 58
                WidgetSize.Large -> 72
            }
            val px = customDotSizePx?.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX) ?: preset
            return if (px == preset) {
                when (widgetSize) {
                    WidgetSize.Small -> "小号"
                    WidgetSize.Medium -> "中号"
                    WidgetSize.Large -> "大号"
                }
            } else {
                "$px px"
            }
        }
}
