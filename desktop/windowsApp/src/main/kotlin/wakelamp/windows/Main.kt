package wakelamp.windows

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import wakelamp.WakeLampViewModel
import wakelamp.state.WakeLampUiState
import wakelamp.state.TaskLamp
import java.awt.GraphicsEnvironment
import java.awt.Point
import javax.swing.JCheckBoxMenuItem
import javax.swing.JMenuItem
import javax.swing.JPopupMenu
import javax.swing.SwingUtilities

private val Red = Color(0xFFB3261E)
private val Yellow = Color(0xFFF2B705)
private val Green = Color(0xFF2E7D32)
private val OnYellow = Color(0xFF1C1B1F)

fun main() {
    val singleInstance = SingleInstance.tryLock() ?: return
    try {
        application {
            val viewModel = remember { WakeLampViewModel() }
            val state by viewModel.state.collectAsState()
            val positions = remember { BadgePositionStore() }
            val hasSavedPosition = remember { positions.exists() }

            Tray(
                icon = painterResource("tray.png"),
                tooltip = "DSH Wake Lamp",
                menu = {
                    CheckboxItem(
                        "显示边框",
                        checked = state.showFrame,
                        onCheckedChange = { viewModel.toggleFrame() },
                    )
                    CheckboxItem(
                        "显示悬浮队列",
                        checked = state.queueVisible,
                        onCheckedChange = { viewModel.setQueueVisible(it) },
                    )
                    Item("队列模式：${state.queueModeLabel}（点击切换）") {
                        viewModel.cycleQueueMode()
                    }
                    Item("队列位置：${state.queuePlacementLabel}（点击切换）") {
                        viewModel.cycleQueuePlacement()
                    }
                    Item(if (state.horizontal) "改为竖直排列" else "改为横向排列") {
                        viewModel.toggleLayout()
                    }
                    Item("圆灯大小：${state.sizeLabel}（点击切换）") {
                        viewModel.cycleSize()
                    }
                    Separator()
                    Item(if (state.isConnected) "已连接 DSH" else "未连接 DSH") { viewModel.refresh() }
                    Item("立即重连") { viewModel.refresh() }
                    Separator()
                    Item("退出") {
                        viewModel.shutdown()
                        exitApplication()
                    }
                },
            )

            BorderWindow(state)
            TrafficLightWindow(
                state = state,
                initialPosition = positions.load(),
                hasSavedPosition = hasSavedPosition,
                onPositionChanged = positions::save,
                onToggleFrame = viewModel::toggleFrame,
                onCycleQueueMode = viewModel::cycleQueueMode,
                onSetQueueVisible = viewModel::setQueueVisible,
                onCycleQueuePlacement = viewModel::cycleQueuePlacement,
                onToggleLayout = viewModel::toggleLayout,
                onCycleSize = viewModel::cycleSize,
                onRefresh = viewModel::refresh,
                onQuit = {
                    viewModel.shutdown()
                    exitApplication()
                },
            )
        }
    } finally {
        singleInstance.release()
    }
}

@Composable
private fun BorderWindow(state: WakeLampUiState) {
    val screen = GraphicsEnvironment.getLocalGraphicsEnvironment()
        .defaultScreenDevice
        .defaultConfiguration
        .bounds
    val borderState = rememberWindowState(
        position = WindowPosition(0.dp, 0.dp),
        // AWT reports user-space (logical) pixels; Compose dp uses the same
        // 1280x720 logical size at 150% DPI. Do NOT divide by density again:
        // 1280 dp * 1.5 = 1920 physical, which is the actual screen width.
        size = DpSize((screen.width + 1).dp, (screen.height + 1).dp),
    )
    var greenGlassSuppressed by remember { mutableStateOf(false) }
    LaunchedEffect(state.greenFrame) {
        greenGlassSuppressed = false
        if (!state.greenFrame) return@LaunchedEffect
        var last = try { java.awt.MouseInfo.getPointerInfo()?.location } catch (_: Throwable) { null }
        while (true) {
            delay(50)
            val current = try { java.awt.MouseInfo.getPointerInfo()?.location } catch (_: Throwable) { null }
            if (current != null && last != null && current != last) {
                greenGlassSuppressed = true
                break
            }
            last = current
        }
    }
    Window(
        onCloseRequest = {},
        visible = state.frameVisible,
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
        focusable = false,
        state = borderState,
        title = "DSH Wake Lamp Frame",
    ) {
        LaunchedEffect(Unit) {
            window.background = java.awt.Color(0, 0, 0, 0)
            window.isAlwaysOnTop = true
            window.focusableWindowState = false
            window.setBounds(primaryScreenBounds())
            WindowsOverlay.clickThrough(window)
        }
        LaunchedEffect(state.frameVisible) {
            if (!state.frameVisible) return@LaunchedEffect
            // Compose/AWT can re-apply window styles when the frame is shown, so
            // keep the click-through bit latched.
            repeat(20) {
                WindowsOverlay.clickThrough(window)
                delay(50)
            }
            while (true) {
                WindowsOverlay.clickThrough(window)
                delay(1_000)
            }
        }
        val glassVisible = !(state.greenFrame && greenGlassSuppressed)

        val pulse by rememberInfiniteTransition(label = "frame-pulse").animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "frame-alpha",
        )
        val color = when {
            state.redFrame -> Red.copy(alpha = 0.55f + 0.45f * pulse)
            state.greenFrame -> Green.copy(alpha = 0.85f)
            else -> Color.Transparent
        }
        Canvas(Modifier.fillMaxSize()) {
            if (color.alpha <= 0.01f) return@Canvas
            val stroke = 5.dp.toPx()
            // Keep the outer edge of the 5 dp stroke flush with the screen edge.
            val inset = stroke / 2f
            val corner = CornerRadius(18f, 18f)
            val size = Size(size.width - stroke, size.height - stroke)
            if (state.glassOpacity > 0.001f && glassVisible) {
                // Keep the glass as a very light full-screen tint. The DWM acrylic
                // blur is intentionally not used on Windows: it made the content
                // behind the frame unreadable. The console slider controls this
                // tint from 0 (clear) to 1 (still only 8% colour).
                drawRoundRect(
                    color = color.copy(alpha = state.glassOpacity * 0.08f),
                    topLeft = Offset(inset, inset),
                    size = size,
                    cornerRadius = corner,
                    style = Fill,
                )
            }
            drawRoundRect(
                color = color.copy(alpha = color.alpha * 0.25f),
                topLeft = Offset(inset, inset),
                size = size,
                cornerRadius = corner,
                style = Stroke(stroke * 3.2f),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, inset),
                size = size,
                cornerRadius = corner,
                style = Stroke(stroke),
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TrafficLightWindow(
    state: WakeLampUiState,
    initialPosition: Point,
    hasSavedPosition: Boolean,
    onPositionChanged: (Point) -> Unit,
    onToggleFrame: () -> Unit,
    onCycleQueueMode: () -> Unit,
    onSetQueueVisible: (Boolean) -> Unit,
    onCycleQueuePlacement: () -> Unit,
    onToggleLayout: () -> Unit,
    onCycleSize: () -> Unit,
    onRefresh: () -> Unit,
    onQuit: () -> Unit,
) {
    var position by remember { mutableStateOf(initialPosition) }
    var lastHorizontal by remember { mutableStateOf<Boolean?>(null) }
    var lastStatusBar by remember { mutableStateOf<Boolean?>(null) }
    val count = state.tasks.size.coerceAtLeast(1)
    val horizontal = state.horizontal
    val dot = state.dotSize
    val hasTitles = state.showTaskTitle && state.tasks.any { it.title.isNotEmpty() }
    val titleFont = maxOf(6, (state.fontSize * 0.42f).toInt())
    val titleHeight = if (hasTitles) titleFont + 6 else 0
    val cellHeight = dot + if (hasTitles) titleHeight + 2 else 0
    val span = dot * count
    val contentWidth = if (horizontal) span else dot
    val contentHeight = if (horizontal) cellHeight else cellHeight * count
    val width = contentWidth + 10
    val height = contentHeight + 10
    val cornerDp = ((dot + 10) * 12f / 49f).dp
    val trafficWindowState = rememberWindowState(size = DpSize(width.dp, height.dp))
    Window(
        onCloseRequest = {},
        visible = state.widgetVisible,
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
        focusable = false,
        state = trafficWindowState,
        title = "DSH Wake Lamp Traffic Light",
    ) {
        LaunchedEffect(Unit) {
            window.background = java.awt.Color(0, 0, 0, 0)
            window.isAlwaysOnTop = true
            window.focusableWindowState = false
            // In status-bar mode the placement effect owns the position; the
            // saved floating position must not overwrite the top-centre anchor.
            if (!state.statusBarPlacement) {
                window.setLocation(position.x, position.y)
                trafficWindowState.position = WindowPosition(position.x.dp, position.y.dp)
            }
            WindowsOverlay.toolWindow(window)
        }
        LaunchedEffect(width, height, horizontal, state.statusBarPlacement) {
            // AWT window bounds are logical user-space units; width/height are
            // already in dp. Do not convert them with roundToPx() here.
            val targetWidth = width
            val targetHeight = height
            val old = window.bounds
            val work = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val margin = 24
            val layoutChanged = lastHorizontal != null && lastHorizontal != horizontal
            val placementChanged = lastStatusBar != null && lastStatusBar != state.statusBarPlacement
            val firstLayout = lastHorizontal == null
            lastHorizontal = horizontal
            lastStatusBar = state.statusBarPlacement
            // A restored position must survive the first layout pass; only a fresh
            // install (or a placement/layout change) re-anchors at the corner.
            val keepSavedPosition = firstLayout && hasSavedPosition && !state.statusBarPlacement
            val targetX: Int
            val targetY: Int
            when {
                state.statusBarPlacement -> {
                    // "Status bar middle" is the top center on Windows (below the
                    // taskbar when the taskbar is docked at the top).
                    targetX = work.x + (work.width - targetWidth) / 2
                    targetY = work.y + 8
                }
                keepSavedPosition -> {
                    targetX = initialPosition.x.coerceIn(work.x, maxOf(work.x, work.x + work.width - targetWidth))
                    targetY = initialPosition.y.coerceIn(work.y, maxOf(work.y, work.y + work.height - targetHeight))
                }
                placementChanged || layoutChanged || firstLayout -> {
                    targetX = work.x + work.width - margin - targetWidth
                    targetY = work.y + work.height - margin - targetHeight
                }
                else -> {
                    targetX = minOf(old.x + old.width - targetWidth, work.x + work.width - margin - targetWidth)
                        .coerceAtLeast(work.x + margin)
                    targetY = minOf(old.y + old.height - targetHeight, work.y + work.height - margin - targetHeight)
                        .coerceAtLeast(work.y + margin)
                }
            }
            if (old.x != targetX || old.y != targetY || old.width != targetWidth || old.height != targetHeight) {
                trafficWindowState.position = WindowPosition(targetX.dp, targetY.dp)
                if (state.statusBarPlacement) delay(50)
                window.setBounds(targetX, targetY, targetWidth, targetHeight)
            } else if (state.statusBarPlacement) {
                trafficWindowState.position = WindowPosition(targetX.dp, targetY.dp)
            }
        }
        LaunchedEffect(state.widgetVisible) {
            if (state.widgetVisible) WindowsOverlay.toolWindow(window)
        }

        val pulse by rememberInfiniteTransition(label = "lamp-pulse").animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            // 800 ms per leg = 1.6 s round trip, matching the documented rhythm.
            animationSpec = infiniteRepeatable(
                tween(800, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
                RepeatMode.Reverse,
            ),
            label = "lamp-alpha",
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE63A3A3E), RoundedCornerShape(cornerDp))
                .border(1.dp, Color(0xFFA5A5AA), RoundedCornerShape(cornerDp))
                .pointerInput(state.statusBarPlacement) {
                    detectDragGestures(
                        onDrag = { change, drag ->
                            change.consume()
                            if (state.statusBarPlacement) return@detectDragGestures
                            val next = Point(window.x + drag.x.toInt(), window.y + drag.y.toInt())
                            position = next
                            window.setLocation(next.x, next.y)
                            trafficWindowState.position = WindowPosition(next.x.dp, next.y.dp)
                        },
                        onDragEnd = {
                            if (!state.statusBarPlacement) onPositionChanged(position)
                        },
                    )
                }
                .onPointerEvent(PointerEventType.Press) { event ->
                    if (event.buttons.isSecondaryPressed) {
                        SwingUtilities.invokeLater {
                            showTrafficLightMenu(
                                window,
                                state,
                                onToggleFrame,
                                onCycleQueueMode,
                                onSetQueueVisible,
                                onCycleQueuePlacement,
                                onToggleLayout,
                                onCycleSize,
                                onRefresh,
                                onQuit,
                            )
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (state.widgetVisible) {
                Box(Modifier.padding(5.dp), contentAlignment = Alignment.Center) {
                if (horizontal) {
                    Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                        state.tasks.forEachIndexed { index, task ->
                            TaskCell(
                                task = task,
                                index = index + 1,
                                pulse = pulse,
                                sizeDp = dot,
                                fontSizeSp = state.fontSize,
                                titleFontSp = titleFont,
                                titleHeightDp = titleHeight,
                                showTitle = hasTitles,
                                blink = state.blinkFor(task),
                                showIndex = state.showIndex,
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        state.tasks.forEachIndexed { index, task ->
                            TaskCell(
                                task = task,
                                index = index + 1,
                                pulse = pulse,
                                sizeDp = dot,
                                fontSizeSp = state.fontSize,
                                titleFontSp = titleFont,
                                titleHeightDp = titleHeight,
                                showTitle = hasTitles,
                                blink = state.blinkFor(task),
                                showIndex = state.showIndex,
                            )
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun TaskCell(
    task: TaskLamp,
    index: Int,
    pulse: Float,
    sizeDp: Int,
    fontSizeSp: Int,
    titleFontSp: Int,
    titleHeightDp: Int,
    showTitle: Boolean,
    blink: Boolean,
    showIndex: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (showTitle) 2.dp else 0.dp),
        modifier = Modifier.width(sizeDp.dp),
    ) {
        if (showTitle) {
            if (task.title.isEmpty()) {
                Spacer(Modifier.height(titleHeightDp.dp))
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(titleHeightDp.dp)
                        .background(Color.Black.copy(alpha = 0.72f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = task.title,
                        color = Color.White,
                        fontSize = titleFontSp.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
        TaskDot(task, index, pulse, sizeDp, fontSizeSp, blink, showIndex)
    }
}

@Composable
private fun TaskDot(
    task: TaskLamp,
    index: Int,
    pulse: Float,
    sizeDp: Int,
    fontSizeSp: Int,
    blink: Boolean,
    showIndex: Boolean,
) {
    val style = lampStyle(task)
    val alpha = if (blink) pulse else 1f
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .alpha(alpha),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .clip(CircleShape),
        ) {
            val radius = size.minDimension / 2f
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(style.light, style.base, style.dark),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                radius = radius,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0f)),
                    center = Offset(size.width * 0.32f, size.height * 0.27f),
                    radius = size.width * 0.64f,
                ),
                radius = radius,
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.26f)),
                    startY = size.height * 0.30f,
                    endY = size.height,
                ),
                radius = radius,
            )
        }
        if (showIndex) {
            Text(
                text = "$index",
                color = style.onColor,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private data class LampStyle(
    val light: Color,
    val base: Color,
    val dark: Color,
    val onColor: Color,
)

private fun lampStyle(task: TaskLamp): LampStyle = when {
    task.red -> LampStyle(
        light = Color(0xFFF07A73),
        base = Red,
        dark = Color(0xFF5A0A06),
        onColor = Color.White,
    )
    task.yellow -> LampStyle(
        light = Color(0xFFFFE79A),
        base = Yellow,
        dark = Color(0xFFA86A00),
        onColor = OnYellow,
    )
    else -> LampStyle(
        light = Color(0xFF7FE084),
        base = Green,
        dark = Color(0xFF123D15),
        onColor = Color.White,
    )
}

private fun showTrafficLightMenu(
    window: java.awt.Window,
    state: WakeLampUiState,
    onToggleFrame: () -> Unit,
    onCycleQueueMode: () -> Unit,
    onSetQueueVisible: (Boolean) -> Unit,
    onCycleQueuePlacement: () -> Unit,
    onToggleLayout: () -> Unit,
    onCycleSize: () -> Unit,
    onRefresh: () -> Unit,
    onQuit: () -> Unit,
) {
    val menu = JPopupMenu()
    menu.add(JCheckBoxMenuItem("显示边框", state.showFrame).apply {
        addActionListener { onToggleFrame() }
    })
    menu.add(JCheckBoxMenuItem("显示悬浮队列", state.queueVisible).apply {
        addActionListener { onSetQueueVisible(!state.queueVisible) }
    })
    menu.add(JMenuItem("队列模式：${state.queueModeLabel}（点击切换）").apply {
        addActionListener { onCycleQueueMode() }
    })
    menu.add(JMenuItem("队列位置：${state.queuePlacementLabel}（点击切换）").apply {
        addActionListener { onCycleQueuePlacement() }
    })
    menu.add(JMenuItem(if (state.horizontal) "改为竖直排列" else "改为横向排列").apply {
        addActionListener { onToggleLayout() }
    })
    menu.add(JMenuItem("圆灯大小：${state.sizeLabel}（点击切换）").apply {
        addActionListener { onCycleSize() }
    })
    menu.addSeparator()
    menu.add(JMenuItem("立即重连").apply {
        addActionListener { onRefresh() }
    })
    menu.add(JMenuItem("退出").apply {
        addActionListener { onQuit() }
    })
    menu.show(window, 16, 16)
}

private fun primaryScreenBounds(): java.awt.Rectangle {
    return GraphicsEnvironment.getLocalGraphicsEnvironment()
        .defaultScreenDevice
        .defaultConfiguration
        .bounds
}
