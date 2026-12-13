package wakelamp

import wakelamp.state.FrameMode
import wakelamp.state.WakeLampUiState
import wakelamp.state.QueueVisibility
import wakelamp.state.TaskLamp
import wakelamp.state.WidgetLayout
import wakelamp.state.WidgetSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeLampUiStateTest {
    @Test
    fun defaultsTo39PixelsAndHidesTheBallNumber() {
        val state = WakeLampUiState()
        assertEquals(10, state.dotSize)
        assertFalse(state.showIndex)
        assertFalse(state.showTaskTitle)
        assertEquals("10 px", state.sizeLabel)
    }

    @Test
    fun sizeLabelShowsPresetNameOnlyAtPresetSize() {
        assertEquals("中号", WakeLampUiState(customDotSizePx = 58, widgetSize = WidgetSize.Medium).sizeLabel)
        assertEquals("小号", WakeLampUiState(customDotSizePx = 44, widgetSize = WidgetSize.Small).sizeLabel)
        assertEquals("96 px", WakeLampUiState(customDotSizePx = 96, widgetSize = WidgetSize.Medium).sizeLabel)
    }

    @Test
    fun oneLampPerTaskAndRedFrameStillWorks() {
        val state = WakeLampUiState(
            frameMode = FrameMode.Attention,
            runningCount = 2,
            attentionCount = 1,
            tasks = listOf(
                TaskLamp(id = "a", yellow = true),
                TaskLamp(id = "b", red = true),
            ),
        )
        assertTrue(state.frameVisible)
        assertTrue(state.redFrame)
        assertFalse(state.greenFrame)
        assertTrue(state.widgetVisible)
        assertEquals(2, state.tasks.size)
        assertEquals("a", state.tasks[0].id)
        assertTrue(state.tasks[0].yellow)
        assertTrue(state.tasks[1].red)
    }

    @Test
    fun layoutDefaultIsHorizontalAndCanBeVertical() {
        val state = WakeLampUiState(tasks = listOf(TaskLamp(id = "a", yellow = true)))
        assertTrue(state.horizontal)
        assertEquals(WidgetLayout.Horizontal, state.layout)
        assertFalse(state.copy(layout = WidgetLayout.Vertical).horizontal)
    }

    @Test
    fun completionLampsCanAppearWithoutRunningTasks() {
        val state = WakeLampUiState(
            frameMode = FrameMode.Completed,
            tasks = listOf(TaskLamp(id = "done", green = true)),
        )
        assertTrue(state.frameVisible)
        assertTrue(state.greenFrame)
        assertTrue(state.widgetVisible)
        assertTrue(state.tasks.single().green)
    }

    @Test
    fun noTasksHidesTheFloatingLamps() {
        val state = WakeLampUiState(frameMode = FrameMode.None)
        assertFalse(state.widgetVisible)
        assertEquals(emptyList(), state.tasks)
    }

    @Test
    fun queueVisibilityHasAlwaysAttentionOnlyAndHiddenModes() {
        val running = WakeLampUiState(
            tasks = listOf(TaskLamp(id = "a", yellow = true)),
            queueVisibility = QueueVisibility.Always,
        )
        assertTrue(running.widgetVisible)
        assertFalse(running.copy(queueVisibility = QueueVisibility.AttentionOnly).widgetVisible)
        assertFalse(running.copy(queueVisibility = QueueVisibility.Hidden).widgetVisible)

        val attention = running.copy(tasks = listOf(TaskLamp(id = "a", red = true)))
        assertTrue(attention.copy(queueVisibility = QueueVisibility.Always).widgetVisible)
        assertTrue(attention.copy(queueVisibility = QueueVisibility.AttentionOnly).widgetVisible)
        assertFalse(attention.copy(queueVisibility = QueueVisibility.Hidden).widgetVisible)
        assertEquals("仅介入时", attention.copy(queueVisibility = QueueVisibility.AttentionOnly).queueVisibilityLabel)
    }

    @Test
    fun borderAndQueueVisibleFlagsAreIndependent() {
        val state = WakeLampUiState(
            frameMode = FrameMode.Attention,
            tasks = listOf(TaskLamp(id = "a", red = true)),
        )
        assertTrue(state.frameVisible)
        assertTrue(state.queueVisible)
        assertTrue(state.widgetVisible)

        // Border only.
        assertTrue(state.copy(queueVisibility = QueueVisibility.Hidden).let {
            it.frameVisible && !it.queueVisible && !it.widgetVisible
        })
        // Queue only.
        assertTrue(state.copy(showFrame = false).let {
            !it.frameVisible && it.queueVisible && it.widgetVisible
        })
        // Neither.
        assertTrue(state.copy(showFrame = false, queueVisibility = QueueVisibility.Hidden).let {
            !it.frameVisible && !it.queueVisible && !it.widgetVisible
        })
    }
}
