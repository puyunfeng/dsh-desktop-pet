package wakelamp

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import wakelamp.bridge.BridgeDiscovery
import wakelamp.bridge.BridgeUnauthorized
import wakelamp.bridge.ClientInfo
import wakelamp.bridge.ClientSettings
import wakelamp.bridge.WakeLampBridge
import wakelamp.protocol.BridgeInfo
import wakelamp.protocol.CommandWire
import wakelamp.protocol.CompletionWire
import wakelamp.protocol.StateWire
import wakelamp.protocol.TaskWire
import wakelamp.settings.WakeLampPreferences
import wakelamp.state.ConnectionState
import wakelamp.state.FrameMode
import wakelamp.state.MAX_DOT_SIZE_PX
import wakelamp.state.MIN_DOT_SIZE_PX
import wakelamp.state.WakeLampController
import wakelamp.state.QueuePlacement
import wakelamp.state.QueueVisibility
import wakelamp.state.WidgetLayout
import wakelamp.state.WidgetSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class FakeDiscovery(var info: BridgeInfo?) : BridgeDiscovery {
    var reads = 0
    override fun read(): BridgeInfo? {
        reads += 1
        return info
    }
}

private class FakePreferences(
    var frame: Boolean = true,
    var glass: Float = 0.35f,
    var queueVisibility: QueueVisibility = QueueVisibility.Always,
    var lastVisibleQueueVisibility: QueueVisibility = QueueVisibility.Always,
    var queuePlacement: QueuePlacement = QueuePlacement.Floating,
    var layout: WidgetLayout = WidgetLayout.Horizontal,
    var size: WidgetSize = WidgetSize.Medium,
    var customDotSizePx: Int? = null,
    var showIndex: Boolean = false,
    var showTaskTitle: Boolean = false,
    var blinkRunning: Boolean = true,
    var blinkAttention: Boolean = true,
    var blinkCompleted: Boolean = false,
) : WakeLampPreferences {
    override fun loadShowFrame(): Boolean = frame
    override fun loadGlassOpacity(): Float = glass
    override fun loadQueueVisibility(): QueueVisibility = queueVisibility
    override fun loadLastVisibleQueueVisibility(): QueueVisibility = lastVisibleQueueVisibility
    override fun loadQueuePlacement(): QueuePlacement = queuePlacement
    override fun loadShowIndex(): Boolean = showIndex
    override fun loadShowTaskTitle(): Boolean = showTaskTitle
    override fun loadLayout(): WidgetLayout = layout
    override fun loadWidgetSize(): WidgetSize = size
    override fun loadCustomDotSizePx(): Int? = customDotSizePx
    override fun loadBlinkRunning(): Boolean = blinkRunning
    override fun loadBlinkAttention(): Boolean = blinkAttention
    override fun loadBlinkCompleted(): Boolean = blinkCompleted
    override fun saveShowFrame(value: Boolean) { frame = value }
    override fun saveGlassOpacity(value: Float) { glass = value }
    override fun saveQueueVisibility(value: QueueVisibility) { queueVisibility = value }
    override fun saveLastVisibleQueueVisibility(value: QueueVisibility) { lastVisibleQueueVisibility = value }
    override fun saveQueuePlacement(value: QueuePlacement) { queuePlacement = value }
    override fun saveShowIndex(value: Boolean) { showIndex = value }
    override fun saveShowTaskTitle(value: Boolean) { showTaskTitle = value }
    override fun saveLayout(value: WidgetLayout) { layout = value }
    override fun saveWidgetSize(value: WidgetSize) { size = value }
    override fun saveCustomDotSizePx(value: Int?) { customDotSizePx = value }
    override fun saveBlinkRunning(value: Boolean) { blinkRunning = value }
    override fun saveBlinkAttention(value: Boolean) { blinkAttention = value }
    override fun saveBlinkCompleted(value: Boolean) { blinkCompleted = value }
}

private class FakeBridge : WakeLampBridge {
    var helloCalls = 0
    var stateCalls = 0
    var goodbyeCalls = 0
    var ackCalls = mutableListOf<String>()
    var helloCommands: List<CommandWire> = emptyList()
    var nextState: StateWire = StateWire(protocol = 1)
    var nextError: Exception? = null
    var lastSettings: ClientSettings? = null

    override suspend fun hello(info: BridgeInfo, client: ClientInfo): List<CommandWire> {
        helloCalls += 1
        return helloCommands
    }

    override suspend fun state(info: BridgeInfo, clientId: String, settings: ClientSettings): StateWire {
        stateCalls += 1
        lastSettings = settings
        nextError?.let { throw it }
        return nextState
    }

    override suspend fun goodbye(info: BridgeInfo, clientId: String) {
        goodbyeCalls += 1
    }

    override suspend fun acknowledge(info: BridgeInfo, clientId: String, commandId: String) {
        ackCalls.add(commandId)
    }

    override fun close() = Unit
}

private fun bridgeInfo(port: Int = 47821) = BridgeInfo(
    version = 1,
    host = "127.0.0.1",
    port = port,
    token = "token",
)

@OptIn(ExperimentalCoroutinesApi::class)
class WakeLampControllerTest {
    private fun controller(
        scope: kotlinx.coroutines.CoroutineScope,
        discovery: FakeDiscovery,
        bridge: FakeBridge,
        preferences: FakePreferences = FakePreferences(),
    ) = WakeLampController(
        scope = scope,
        discovery = discovery,
        bridge = bridge,
        preferences = preferences,
        clientInfo = ClientInfo("client-1", "1.0", "test"),
        pollIntervalMs = 500,
        retryDelayMs = 1_000,
        shutdownScope = scope,
    )

    @Test
    fun pollsRunningCountAndConnects() = runTest {
        val discovery = FakeDiscovery(bridgeInfo())
        val bridge = FakeBridge().apply {
            nextState = StateWire(protocol = 1, runningCount = 2, attentionCount = 0)
        }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()

        assertEquals(ConnectionState.Connected, controller.state.value.connection)
        assertEquals(2, controller.state.value.runningCount)
        assertEquals(1, bridge.helloCalls)
        controller.stop()
    }

    @Test
    fun attentionWinsEvenWhenACompletionWindowIsPresent() = runTest {
        val discovery = FakeDiscovery(bridgeInfo())
        val bridge = FakeBridge().apply {
            nextState = StateWire(
                protocol = 1,
                runningCount = 1,
                attentionCount = 1,
                completion = CompletionWire(at = 1, remainingMs = 5_000),
            )
        }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()

        assertEquals(FrameMode.Attention, controller.state.value.frameMode)
        controller.stop()
    }

    @Test
    fun mapsPerTaskLampsFromTheBridge() = runTest {
        val discovery = FakeDiscovery(bridgeInfo())
        val bridge = FakeBridge().apply {
            nextState = StateWire(
                protocol = 1,
                runningCount = 2,
                attentionCount = 1,
                tasks = listOf(
                    TaskWire(id = "a", title = "任务 A", state = "running"),
                    TaskWire(id = "b", state = "attention"),
                ),
            )
        }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()

        val tasks = controller.state.value.tasks
        assertEquals(2, tasks.size)
        assertEquals("a", tasks[0].id)
        assertEquals("任务 A", tasks[0].title)
        assertTrue(tasks[0].yellow)
        assertEquals("b", tasks[1].id)
        assertTrue(tasks[1].red)
        controller.stop()
    }

    @Test
    fun layoutToggleIsPersisted() = runTest {
        val preferences = FakePreferences()
        val controller = controller(backgroundScope, FakeDiscovery(null), FakeBridge(), preferences)
        controller.start()
        runCurrent()
        assertEquals(WidgetLayout.Horizontal, controller.state.value.layout)
        controller.toggleLayout()
        assertEquals(WidgetLayout.Vertical, controller.state.value.layout)
        assertEquals(WidgetLayout.Vertical, preferences.layout)
        controller.stop()
    }

    @Test
    fun customPixelSizeIsClampedPersistedAndReported() = runTest {
        val preferences = FakePreferences()
        val bridge = FakeBridge().apply {
            nextState = StateWire(
                protocol = 1,
                commands = listOf(CommandWire(id = "s1", type = "set-size", value = "96")),
            )
        }
        val controller = controller(backgroundScope, FakeDiscovery(bridgeInfo()), bridge, preferences)
        controller.start()
        runCurrent()

        assertEquals(96, controller.state.value.dotSize)
        assertEquals(96, preferences.customDotSizePx)
        assertEquals("96 px", controller.state.value.sizeLabel)

        controller.setDotSizePx(999)
        assertEquals(MAX_DOT_SIZE_PX, controller.state.value.dotSize)
        controller.setDotSizePx(1)
        assertEquals(MIN_DOT_SIZE_PX, controller.state.value.dotSize)

        advanceTimeBy(600)
        runCurrent()
        val settings = bridge.lastSettings
        assertNotNull(settings)
        assertEquals(MIN_DOT_SIZE_PX, settings.sizePx)
        controller.stop()
    }

    @Test
    fun appliesBlinkConfigurationAndReportsItBack() = runTest {
        val preferences = FakePreferences()
        val bridge = FakeBridge().apply {
            nextState = StateWire(
                protocol = 1,
                commands = listOf(
                    CommandWire(
                        id = "b1",
                        type = "set-blink",
                        blinkRunning = false,
                        blinkAttention = true,
                        blinkCompleted = true,
                    ),
                ),
            )
        }
        val controller = controller(backgroundScope, FakeDiscovery(bridgeInfo()), bridge, preferences)
        controller.start()
        runCurrent()

        assertEquals(false, controller.state.value.blinkRunning)
        assertEquals(true, controller.state.value.blinkAttention)
        assertEquals(true, controller.state.value.blinkCompleted)
        assertEquals(false, preferences.blinkRunning)
        assertEquals(true, preferences.blinkCompleted)

        advanceTimeBy(600)
        runCurrent()
        val settings = bridge.lastSettings
        assertNotNull(settings)
        assertEquals(false, settings.blinkRunning)
        assertEquals(true, settings.blinkAttention)
        assertEquals(true, settings.blinkCompleted)
        controller.stop()
    }

    @Test
    fun appliesAdminCommandsFromTheWebConsole() = runTest {
        val bridge = FakeBridge().apply {
            nextState = StateWire(
                protocol = 1,
                commands = listOf(
                    CommandWire(id = "c1", type = "set-layout", value = "vertical"),
                    CommandWire(id = "c2", type = "set-size", value = "large"),
                    CommandWire(id = "c3", type = "toggle-frame"),
                    CommandWire(id = "c4", type = "set-queue-visibility", value = "hidden"),
                    CommandWire(id = "c5", type = "set-index", showIndex = false),
                    CommandWire(id = "c6", type = "set-glass-opacity", value = "0.8"),
                    CommandWire(id = "c7", type = "set-queue-placement", value = "status"),
                    CommandWire(id = "c8", type = "set-task-title", showTitle = true),
                ),
            )
        }
        val controller = controller(backgroundScope, FakeDiscovery(bridgeInfo()), bridge)
        controller.start()
        runCurrent()

        assertEquals(WidgetLayout.Vertical, controller.state.value.layout)
        assertEquals(WidgetSize.Large, controller.state.value.widgetSize)
        assertEquals(false, controller.state.value.showFrame)
        assertEquals(QueueVisibility.Hidden, controller.state.value.queueVisibility)
        assertEquals(false, controller.state.value.showIndex)
        assertEquals(0.8f, controller.state.value.glassOpacity)
        assertEquals(QueuePlacement.StatusBar, controller.state.value.queuePlacement)
        assertEquals(true, controller.state.value.showTaskTitle)
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5", "c6", "c7", "c8"), bridge.ackCalls)
        controller.stop()
    }

    @Test
    fun sizeCyclesThroughSmallMediumLargeAndPersists() = runTest {
        val preferences = FakePreferences()
        val controller = controller(backgroundScope, FakeDiscovery(null), FakeBridge(), preferences)
        controller.start()
        runCurrent()
        assertEquals(WidgetSize.Medium, controller.state.value.widgetSize)
        controller.cycleSize()
        assertEquals(WidgetSize.Large, controller.state.value.widgetSize)
        controller.cycleSize()
        assertEquals(WidgetSize.Small, controller.state.value.widgetSize)
        controller.cycleSize()
        assertEquals(WidgetSize.Medium, controller.state.value.widgetSize)
        assertEquals(WidgetSize.Medium, preferences.size)
        controller.stop()
    }

    @Test
    fun completionWindowBecomesNoneAfterItExpires() = runTest {
        val discovery = FakeDiscovery(bridgeInfo())
        val bridge = FakeBridge().apply {
            nextState = StateWire(protocol = 1, runningCount = 0, completion = CompletionWire(at = 1, remainingMs = 1_000))
        }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()
        assertEquals(FrameMode.Completed, controller.state.value.frameMode)

        bridge.nextState = StateWire(protocol = 1, runningCount = 0, completion = null)
        advanceTimeBy(500)
        runCurrent()
        assertEquals(FrameMode.None, controller.state.value.frameMode)
        controller.stop()
    }

    @Test
    fun networkFailureDisconnectsAndRetriesDiscovery() = runTest {
        val discovery = FakeDiscovery(bridgeInfo())
        val bridge = FakeBridge().apply { nextError = IllegalStateException("offline") }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()
        assertEquals(ConnectionState.Disconnected, controller.state.value.connection)

        bridge.nextError = null
        bridge.nextState = StateWire(protocol = 1, runningCount = 1)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(ConnectionState.Connected, controller.state.value.connection)
        assertEquals(1, controller.state.value.runningCount)
        controller.stop()
    }

    @Test
    fun unauthorizedForcesRediscovery() = runTest {
        val discovery = FakeDiscovery(bridgeInfo(port = 1))
        val bridge = FakeBridge().apply { nextError = BridgeUnauthorized("rotated") }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()
        assertEquals(ConnectionState.Disconnected, controller.state.value.connection)

        discovery.info = bridgeInfo(port = 2)
        bridge.nextError = null
        bridge.nextState = StateWire(protocol = 1, runningCount = 3)
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(discovery.reads >= 2)
        assertEquals(3, controller.state.value.runningCount)
        controller.stop()
    }

    @Test
    fun commandIsAcknowledgedAndReconnectForcesRediscovery() = runTest {
        val discovery = FakeDiscovery(bridgeInfo())
        val bridge = FakeBridge().apply {
            helloCommands = listOf(CommandWire(id = "cmd-1", type = "reconnect"))
            nextState = StateWire(protocol = 1, runningCount = 1)
        }
        val controller = controller(backgroundScope, discovery, bridge)
        controller.start()
        runCurrent()

        assertEquals(listOf("cmd-1"), bridge.ackCalls)
        assertTrue(discovery.reads >= 1)

        bridge.helloCommands = emptyList()
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(discovery.reads >= 2)
        assertEquals(1, controller.state.value.runningCount)
        controller.stop()
    }

    @Test
    fun togglesArePersistedAndIndependent() = runTest {
        val preferences = FakePreferences(frame = true, queueVisibility = QueueVisibility.Always)
        val controller = controller(backgroundScope, FakeDiscovery(null), FakeBridge(), preferences)
        controller.start()
        runCurrent()

        controller.toggleFrame()
        assertEquals(false, controller.state.value.showFrame)
        assertEquals(false, preferences.frame)
        assertEquals(QueueVisibility.Always, controller.state.value.queueVisibility)

        controller.cycleQueueVisibility()
        assertEquals(QueueVisibility.AttentionOnly, controller.state.value.queueVisibility)
        assertEquals(QueueVisibility.AttentionOnly, preferences.queueVisibility)
        controller.stop()
    }

    @Test
    fun borderAndQueueLayersToggleIndependently() = runTest {
        val preferences = FakePreferences(
            frame = true,
            queueVisibility = QueueVisibility.AttentionOnly,
            lastVisibleQueueVisibility = QueueVisibility.AttentionOnly,
        )
        val controller = controller(backgroundScope, FakeDiscovery(null), FakeBridge(), preferences)
        controller.start()
        runCurrent()

        // Queue off, border stays on.
        controller.setQueueVisible(false)
        assertEquals(QueueVisibility.Hidden, controller.state.value.queueVisibility)
        assertEquals(false, controller.state.value.queueVisible)
        assertEquals(true, controller.state.value.showFrame)

        // Border off too: both layers are now off.
        controller.toggleFrame()
        assertEquals(false, controller.state.value.showFrame)

        // Turning the queue back on restores the previous visible mode.
        controller.setQueueVisible(true)
        assertEquals(QueueVisibility.AttentionOnly, controller.state.value.queueVisibility)
        assertEquals(QueueVisibility.AttentionOnly, preferences.lastVisibleQueueVisibility)
        controller.stop()
    }

    @Test
    fun appliesSetQueueVisibleCommandAndRemembersMode() = runTest {
        val preferences = FakePreferences(queueVisibility = QueueVisibility.Always)
        val bridge = FakeBridge().apply {
            nextState = StateWire(
                protocol = 1,
                commands = listOf(
                    CommandWire(id = "q1", type = "set-queue-visibility", value = "attention"),
                    CommandWire(id = "q2", type = "set-queue-visible", showQueue = false),
                ),
            )
        }
        val controller = controller(backgroundScope, FakeDiscovery(bridgeInfo()), bridge, preferences)
        controller.start()
        runCurrent()
        assertEquals(QueueVisibility.Hidden, controller.state.value.queueVisibility)
        assertEquals(QueueVisibility.AttentionOnly, preferences.lastVisibleQueueVisibility)

        bridge.nextState = StateWire(
            protocol = 1,
            commands = listOf(CommandWire(id = "q3", type = "set-queue-visible", showQueue = true)),
        )
        advanceTimeBy(600)
        runCurrent()
        assertEquals(QueueVisibility.AttentionOnly, controller.state.value.queueVisibility)
        assertEquals(
            listOf("q1", "q2", "q3"),
            bridge.ackCalls,
        )
        controller.stop()
    }

    @Test
    fun stopSendsGoodbye() = runTest {
        val bridge = FakeBridge()
        val controller = controller(backgroundScope, FakeDiscovery(bridgeInfo()), bridge)
        controller.start()
        runCurrent()
        controller.stop()
        runCurrent()
        assertEquals(1, bridge.goodbyeCalls)
    }
}
