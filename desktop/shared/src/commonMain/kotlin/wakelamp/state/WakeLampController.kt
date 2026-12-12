package wakelamp.state

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import wakelamp.bridge.BridgeDiscovery
import wakelamp.bridge.BridgeProtocolException
import wakelamp.bridge.BridgeUnauthorized
import wakelamp.bridge.ClientInfo
import wakelamp.bridge.ClientSettings
import wakelamp.bridge.WakeLampBridge
import wakelamp.protocol.BridgeInfo
import wakelamp.protocol.CommandWire
import wakelamp.protocol.StateWire
import wakelamp.settings.WakeLampPreferences

/**
 * Owns the polling loop and the product-state reduction. It deliberately has no
 * UI or ViewModel dependency so common tests can drive it with virtual time.
 */
internal class WakeLampController(
    private val scope: CoroutineScope,
    private val discovery: BridgeDiscovery,
    private val bridge: WakeLampBridge,
    private val preferences: WakeLampPreferences,
    private val clientInfo: ClientInfo,
    private val pollIntervalMs: Long = 500,
    private val retryDelayMs: Long = 1_000,
    private val shutdownScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<WakeLampUiState> = _state.asStateFlow()

    private var loop: Job? = null
    private var forceRediscovery = false
    private var lastInfo: BridgeInfo? = null

    /**
     * Remembers the queue mode to restore after the queue layer is switched
     * back on. Hiding the queue must not silently reset "attention only".
     */
    private var lastVisibleQueueVisibility: QueueVisibility =
        runCatching { preferences.loadLastVisibleQueueVisibility() }
            .getOrDefault(QueueVisibility.Always)
            .takeIf { it != QueueVisibility.Hidden } ?: QueueVisibility.Always

    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch { runLoop() }
    }

    fun stop() {
        loop?.cancel()
        loop = null
        val info = lastInfo
        lastInfo = null
        if (info == null) {
            bridge.close()
            return
        }
        shutdownScope.launch {
            withTimeoutOrNull(700) {
                runCatching { bridge.goodbye(info, clientInfo.clientId) }
            }
            bridge.close()
        }
    }

    fun toggleFrame() {
        setShowFrame(!_state.value.showFrame)
    }

    fun cycleQueuePlacement() {
        setQueuePlacement(
            if (_state.value.queuePlacement == QueuePlacement.Floating) {
                QueuePlacement.StatusBar
            } else {
                QueuePlacement.Floating
            },
        )
    }

    fun setQueuePlacement(value: QueuePlacement) {
        if (_state.value.queuePlacement == value) return
        _state.value = _state.value.copy(queuePlacement = value)
        runCatching { preferences.saveQueuePlacement(value) }
    }

    fun cycleQueueVisibility() {
        val next = when (_state.value.queueVisibility) {
            QueueVisibility.Always -> QueueVisibility.AttentionOnly
            QueueVisibility.AttentionOnly -> QueueVisibility.Hidden
            QueueVisibility.Hidden -> QueueVisibility.Always
        }
        setQueueVisibility(next)
    }

    /** Cycles only the two "visible" modes; the layer switch owns hiding. */
    fun cycleQueueMode() {
        val next = when (_state.value.queueVisibility) {
            QueueVisibility.Always -> QueueVisibility.AttentionOnly
            QueueVisibility.AttentionOnly, QueueVisibility.Hidden -> QueueVisibility.Always
        }
        setQueueVisibility(next)
    }

    /**
     * Independent queue layer switch, mirroring [setShowFrame] for the border.
     * Turning it back on restores the last visible mode (always/attention only).
     */
    fun setQueueVisible(visible: Boolean) {
        if (visible) {
            if (_state.value.queueVisibility == QueueVisibility.Hidden) {
                setQueueVisibility(lastVisibleQueueVisibility)
            }
        } else if (_state.value.queueVisibility != QueueVisibility.Hidden) {
            setQueueVisibility(QueueVisibility.Hidden)
        }
    }

    fun toggleQueueVisible() {
        setQueueVisible(!_state.value.queueVisible)
    }

    fun setShowFrame(value: Boolean) {
        if (_state.value.showFrame == value) return
        _state.value = _state.value.copy(showFrame = value)
        runCatching { preferences.saveShowFrame(value) }
    }

    fun setGlassOpacity(value: Float) {
        val next = value.coerceIn(0f, 1f)
        if (_state.value.glassOpacity == next) return
        _state.value = _state.value.copy(glassOpacity = next)
        runCatching { preferences.saveGlassOpacity(next) }
    }

    fun setQueueVisibility(value: QueueVisibility) {
        if (value != QueueVisibility.Hidden && lastVisibleQueueVisibility != value) {
            lastVisibleQueueVisibility = value
            runCatching { preferences.saveLastVisibleQueueVisibility(value) }
        }
        if (_state.value.queueVisibility == value) return
        _state.value = _state.value.copy(queueVisibility = value)
        runCatching { preferences.saveQueueVisibility(value) }
    }

    fun setShowIndex(value: Boolean) {
        if (_state.value.showIndex == value) return
        _state.value = _state.value.copy(showIndex = value)
        runCatching { preferences.saveShowIndex(value) }
    }

    fun setShowTaskTitle(value: Boolean) {
        if (_state.value.showTaskTitle == value) return
        _state.value = _state.value.copy(showTaskTitle = value)
        runCatching { preferences.saveShowTaskTitle(value) }
    }

    fun toggleLayout() {
        setLayout(
            if (_state.value.layout == WidgetLayout.Horizontal) {
                WidgetLayout.Vertical
            } else {
                WidgetLayout.Horizontal
            },
        )
    }

    fun setLayout(value: WidgetLayout) {
        if (_state.value.layout == value) return
        _state.value = _state.value.copy(layout = value)
        runCatching { preferences.saveLayout(value) }
    }

    fun cycleSize() {
        val next = when (_state.value.widgetSize) {
            WidgetSize.Small -> WidgetSize.Medium
            WidgetSize.Medium -> WidgetSize.Large
            WidgetSize.Large -> WidgetSize.Small
        }
        setWidgetSize(next)
    }

    fun setWidgetSize(value: WidgetSize) {
        val px = when (value) {
            WidgetSize.Small -> 44
            WidgetSize.Medium -> 58
            WidgetSize.Large -> 72
        }
        if (_state.value.widgetSize == value && _state.value.customDotSizePx == px) return
        _state.value = _state.value.copy(widgetSize = value, customDotSizePx = px)
        runCatching { preferences.saveWidgetSize(value) }
        runCatching { preferences.saveCustomDotSizePx(px) }
    }

    fun setDotSizePx(value: Int) {
        val px = value.coerceIn(MIN_DOT_SIZE_PX, MAX_DOT_SIZE_PX)
        if (_state.value.customDotSizePx == px) return
        _state.value = _state.value.copy(customDotSizePx = px)
        runCatching { preferences.saveCustomDotSizePx(px) }
    }

    fun setBlinkRunning(value: Boolean) {
        if (_state.value.blinkRunning == value) return
        _state.value = _state.value.copy(blinkRunning = value)
        runCatching { preferences.saveBlinkRunning(value) }
    }

    fun setBlinkAttention(value: Boolean) {
        if (_state.value.blinkAttention == value) return
        _state.value = _state.value.copy(blinkAttention = value)
        runCatching { preferences.saveBlinkAttention(value) }
    }

    fun setBlinkCompleted(value: Boolean) {
        if (_state.value.blinkCompleted == value) return
        _state.value = _state.value.copy(blinkCompleted = value)
        runCatching { preferences.saveBlinkCompleted(value) }
    }

    fun refreshNow() {
        forceRediscovery = true
    }

    private fun initialState(): WakeLampUiState {
        val showFrame = runCatching { preferences.loadShowFrame() }.getOrDefault(true)
        val queueVisibility = runCatching { preferences.loadQueueVisibility() }.getOrDefault(QueueVisibility.Always)
        val queuePlacement = runCatching { preferences.loadQueuePlacement() }.getOrDefault(QueuePlacement.Floating)
        val layout = runCatching { preferences.loadLayout() }.getOrDefault(WidgetLayout.Horizontal)
        val widgetSize = runCatching { preferences.loadWidgetSize() }.getOrDefault(WidgetSize.Medium)
        return WakeLampUiState(
            showFrame = showFrame,
            glassOpacity = runCatching { preferences.loadGlassOpacity() }.getOrDefault(0.35f),
            queueVisibility = queueVisibility,
            queuePlacement = queuePlacement,
            showIndex = runCatching { preferences.loadShowIndex() }.getOrDefault(false),
            showTaskTitle = runCatching { preferences.loadShowTaskTitle() }.getOrDefault(false),
            layout = layout,
            widgetSize = widgetSize,
            customDotSizePx = runCatching { preferences.loadCustomDotSizePx() }.getOrNull() ?: 10,
            blinkRunning = runCatching { preferences.loadBlinkRunning() }.getOrDefault(true),
            blinkAttention = runCatching { preferences.loadBlinkAttention() }.getOrDefault(true),
            blinkCompleted = runCatching { preferences.loadBlinkCompleted() }.getOrDefault(false),
        )
    }

    private suspend fun runLoop() {
        var info: BridgeInfo? = null
        var connected = false

        while (scope.isActive) {
            if (info == null || forceRediscovery) {
                forceRediscovery = false
                info = discovery.read()
                if (info == null) {
                    publishDisconnected()
                    delay(retryDelayMs)
                    continue
                }
                lastInfo = info
            }

            try {
                if (!connected) {
                    val helloCommands = bridge.hello(info, clientInfo)
                    connected = true
                    if (handleCommands(info, helloCommands)) {
                        info = null
                        connected = false
                        lastInfo = null
                        delay(retryDelayMs)
                        continue
                    }
                }

                val snapshot = bridge.state(info, clientInfo.clientId, settingsOf(_state.value))
                if (snapshot.protocol != 1) {
                    throw BridgeProtocolException("unsupported bridge protocol ${snapshot.protocol}")
                }
                if (handleCommands(info, snapshot.commands)) {
                    info = null
                    connected = false
                    lastInfo = null
                    delay(retryDelayMs)
                    continue
                }
                applySnapshot(snapshot)
                delay(pollIntervalMs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (unauthorized: BridgeUnauthorized) {
                connected = false
                info = null
                lastInfo = null
                publishDisconnected()
                delay(retryDelayMs)
            } catch (error: Exception) {
                connected = false
                info = null
                lastInfo = null
                publishDisconnected()
                delay(retryDelayMs)
            }
        }
    }

    private suspend fun handleCommands(info: BridgeInfo, commands: List<CommandWire>): Boolean {
        var reconnect = false
        for (command in commands) {
            if (command.id.isBlank()) continue
            applyCommand(command)
            runCatching { bridge.acknowledge(info, clientInfo.clientId, command.id) }
            if (command.type == "reconnect") reconnect = true
        }
        return reconnect
    }

    private fun settingsOf(state: WakeLampUiState): ClientSettings = ClientSettings(
        layout = if (state.horizontal) "horizontal" else "vertical",
        size = when (state.widgetSize) {
            WidgetSize.Small -> "small"
            WidgetSize.Medium -> "medium"
            WidgetSize.Large -> "large"
        },
        sizePx = state.dotSize,
        showFrame = state.showFrame,
        glassOpacity = state.glassOpacity,
        queueVisibility = when (state.queueVisibility) {
            QueueVisibility.Always -> "always"
            QueueVisibility.AttentionOnly -> "attention"
            QueueVisibility.Hidden -> "hidden"
        },
        queuePlacement = if (state.statusBarPlacement) "status" else "floating",
        showIndex = state.showIndex,
        showTaskTitle = state.showTaskTitle,
        blinkRunning = state.blinkRunning,
        blinkAttention = state.blinkAttention,
        blinkCompleted = state.blinkCompleted,
    )

    private fun applyCommand(command: CommandWire) {
        when (command.type) {
            "set-layout" -> setLayout(
                if (command.value == "vertical") WidgetLayout.Vertical else WidgetLayout.Horizontal,
            )
            "set-size" -> {
                val px = command.value?.toIntOrNull()
                if (px != null) {
                    setDotSizePx(px)
                } else {
                    setWidgetSize(
                        when (command.value) {
                            "small" -> WidgetSize.Small
                            "large" -> WidgetSize.Large
                            else -> WidgetSize.Medium
                        },
                    )
                }
            }
            "set-visibility" -> command.showFrame?.let(::setShowFrame)
            "set-queue-visible" -> command.showQueue?.let(::setQueueVisible)
            "set-glass-opacity" -> command.value?.toFloatOrNull()?.let(::setGlassOpacity)
            "set-queue-placement" -> when (command.value) {
                "status", "statusbar" -> setQueuePlacement(QueuePlacement.StatusBar)
                "floating" -> setQueuePlacement(QueuePlacement.Floating)
                else -> Unit
            }
            "cycle-queue-placement" -> cycleQueuePlacement()
            "set-queue-visibility" -> when (command.value) {
                "always" -> setQueueVisibility(QueueVisibility.Always)
                "attention" -> setQueueVisibility(QueueVisibility.AttentionOnly)
                "hidden" -> setQueueVisibility(QueueVisibility.Hidden)
                else -> Unit
            }
            "toggle-frame" -> toggleFrame()
            "cycle-queue-visibility", "toggle-badge" -> cycleQueueVisibility()
            "set-index" -> command.showIndex?.let(::setShowIndex)
            "set-task-title" -> command.showTitle?.let(::setShowTaskTitle)
            "set-blink" -> {
                command.blinkRunning?.let(::setBlinkRunning)
                command.blinkAttention?.let(::setBlinkAttention)
                command.blinkCompleted?.let(::setBlinkCompleted)
            }
            else -> Unit
        }
    }

    private fun applySnapshot(snapshot: StateWire) {
        val attention = snapshot.attentionCount > 0
        val completed = (snapshot.completion?.remainingMs ?: 0) > 0
        val frameMode = when {
            attention -> FrameMode.Attention
            completed -> FrameMode.Completed
            else -> FrameMode.None
        }
        val mapped = snapshot.tasks.mapNotNull { task ->
            when (task.state) {
                "attention" -> TaskLamp(
                    id = task.id.ifBlank { "task-attention-${snapshot.seq}" },
                    title = task.title,
                    red = true,
                )
                "running" -> TaskLamp(
                    id = task.id.ifBlank { "task-running-${snapshot.seq}" },
                    title = task.title,
                    yellow = true,
                )
                "completed" -> TaskLamp(
                    id = task.id.ifBlank { "task-completed-${snapshot.seq}" },
                    title = task.title,
                    green = true,
                )
                else -> null
            }
        }
        _state.value = _state.value.copy(
            connection = ConnectionState.Connected,
            frameMode = frameMode,
            runningCount = snapshot.runningCount.coerceAtLeast(0),
            attentionCount = snapshot.attentionCount.coerceAtLeast(0),
            tasks = if (mapped.isNotEmpty()) mapped else legacyTasks(snapshot),
        )
    }

    private fun legacyTasks(snapshot: StateWire): List<TaskLamp> {
        val tasks = mutableListOf<TaskLamp>()
        val running = snapshot.runningCount.coerceAtLeast(0)
        val attention = snapshot.attentionCount.coerceAtLeast(0)
        repeat(running) { index ->
            tasks += TaskLamp(id = "legacy-running-$index", yellow = true)
        }
        if (attention > 0) {
            if (tasks.isEmpty()) {
                tasks += TaskLamp(id = "legacy-attention", red = true)
            } else {
                val index = (attention - 1).coerceIn(0, tasks.lastIndex)
                tasks[index] = tasks[index].copy(red = true, yellow = false)
            }
        }
        if ((snapshot.completion?.remainingMs ?: 0) > 0 && tasks.isEmpty()) {
            tasks += TaskLamp(id = "legacy-completed", green = true)
        }
        return tasks
    }

    private fun publishDisconnected() {
        _state.value = _state.value.copy(
            connection = ConnectionState.Disconnected,
            frameMode = FrameMode.None,
            runningCount = 0,
            attentionCount = 0,
            tasks = emptyList(),
        )
    }
}
