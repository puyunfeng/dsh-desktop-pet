import AppKit
import WakeLampShared
import KMPObservableViewModelSwiftUI
import SwiftUI
import Foundation

private let queueFramePadding: CGFloat = 5

final class TrafficLightWindowController {
    private let panel: NSPanel
    private var lastHorizontal: Bool?
    private var lastStatusBar: Bool?
    private var floatingOrigin: NSPoint?
    private var restoredPosition = false

    init(viewModel: WakeLampViewModel) {
        panel = NSPanel(
            contentRect: NSRect(origin: .zero, size: NSSize(width: 58, height: 58)),
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.isFloatingPanel = true
        panel.level = NSWindow.Level(rawValue: 26)
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.collectionBehavior = [
            .canJoinAllSpaces,
            .fullScreenAuxiliary,
            .stationary,
            .ignoresCycle,
        ]
        panel.isReleasedWhenClosed = false
        restorePosition()
        floatingOrigin = panel.frame.origin

        let content = TrafficLightView(viewModel: viewModel)
        let hosting = NSHostingView(rootView: content)
        hosting.wantsLayer = true
        hosting.layer?.backgroundColor = NSColor.clear.cgColor
        panel.contentView = hosting
        panel.orderOut(nil)
    }

    func update(_ state: WakeLampUiState) {
        let dot = CGFloat(state.dotSize)
        let count = max(1, state.tasks.count)
        let titleFont = max(6, CGFloat(state.fontSize) * 0.42)
        let hasTitles = state.showTaskTitle && state.tasks.contains { !$0.title.isEmpty }
        let titleHeight: CGFloat = hasTitles ? titleFont + 6 : 0
        let cellHeight = dot + (hasTitles ? titleHeight + 2 : 0)
        let span = dot * CGFloat(count)
        let contentWidth = state.horizontal ? span : dot
        let contentHeight = state.horizontal ? cellHeight : cellHeight * CGFloat(count)
        let width = contentWidth + queueFramePadding * 2
        let height = contentHeight + queueFramePadding * 2
        let placementChanged = lastStatusBar != nil && lastStatusBar != state.statusBarPlacement
        lastStatusBar = state.statusBarPlacement
        if state.statusBarPlacement {
            let screen = NSScreen.main?.frame ?? NSRect(x: 0, y: 0, width: 1920, height: 1080)
            let visible = NSScreen.main?.visibleFrame ?? screen
            panel.setFrame(
                NSRect(
                    x: screen.midX - width / 2,
                    y: visible.maxY - height - 8,
                    width: width,
                    height: height
                ),
                display: true
            )
            lastHorizontal = state.horizontal
        } else {
        let screen = NSScreen.main?.visibleFrame ?? NSRect(x: 0, y: 0, width: 1920, height: 1080)
        let margin: CGFloat = 24
        let layoutChanged = lastHorizontal != nil && lastHorizontal != state.horizontal
        let firstLayout = lastHorizontal == nil && !restoredPosition
        lastHorizontal = state.horizontal
        var frame = panel.frame
        if placementChanged {
            frame.origin = NSPoint(
                x: screen.maxX - margin - width,
                y: screen.minY + margin
            )
            frame.size = NSSize(width: width, height: height)
        } else if layoutChanged || firstLayout {
            // A layout switch re-anchors the stack at the bottom-right corner.
            frame.origin = NSPoint(
                x: screen.maxX - margin - width,
                y: screen.minY + margin
            )
            frame.size = NSSize(width: width, height: height)
        } else if abs(frame.width - width) > 0.5 || abs(frame.height - height) > 0.5 {
            frame.origin.x = frame.maxX - width
            frame.origin.y = frame.minY
            frame.size = NSSize(width: width, height: height)
        }
        if frame.maxX > screen.maxX - margin { frame.origin.x = screen.maxX - margin - frame.width }
        if frame.minX < screen.minX + margin { frame.origin.x = screen.minX + margin }
        if frame.minY < screen.minY + margin { frame.origin.y = screen.minY + margin }
        if frame.maxY > screen.maxY - margin { frame.origin.y = screen.maxY - margin - frame.height }
        if frame.origin != panel.frame.origin || frame.size != panel.frame.size {
            panel.setFrame(frame, display: true)
        }
        floatingOrigin = frame.origin
        }
        if state.widgetVisible {
            panel.orderFrontRegardless()
        } else {
            panel.orderOut(nil)
        }
    }

    private func restorePosition() {
        panel.setFrameAutosaveName("dshWakeLampStack")
        if panel.setFrameUsingName("dshWakeLampStack") {
            restoredPosition = true
            return
        }
        let screen = NSScreen.main?.visibleFrame ?? NSRect(x: 0, y: 0, width: 1920, height: 1080)
        panel.setFrameOrigin(
            NSPoint(x: screen.maxX - 84, y: screen.minY + 40)
        )
    }
}

struct TrafficLightView: View {
    @ObservedViewModel var viewModel: WakeLampViewModel
    @State private var window: NSWindow?
    @State private var dragStart: NSPoint?

    init(viewModel: WakeLampViewModel) {
        _viewModel = ObservedViewModel(wrappedValue: viewModel)
    }

    var body: some View {
        let state = viewModel.state
        let dot = CGFloat(state.dotSize)
        let font = CGFloat(state.fontSize)
        let count = max(1, state.tasks.count)
        let titleFont = max(6, font * 0.42)
        let hasTitles = state.showTaskTitle && state.tasks.contains { !$0.title.isEmpty }
        let titleHeight: CGFloat = hasTitles ? titleFont + 6 : 0
        let cellHeight = dot + (hasTitles ? titleHeight + 2 : 0)
        let span = dot * CGFloat(count)
        let contentWidth = state.horizontal ? span : dot
        let contentHeight = state.horizontal ? cellHeight : cellHeight * CGFloat(count)
        let width = contentWidth + queueFramePadding * 2
        let height = contentHeight + queueFramePadding * 2
        let cornerRadius = (dot + queueFramePadding * 2) * 12 / 49

        Group {
            if state.horizontal {
                HStack(spacing: 0) {
                    ForEach(Array(state.tasks.enumerated()), id: \.element.id) { index, task in
                        TaskCell(
                            task: task,
                            index: index + 1,
                            size: dot,
                            fontSize: font,
                            titleFont: titleFont,
                            titleHeight: titleHeight,
                            showTitle: hasTitles,
                            blink: state.blinkFor(task: task),
                            showIndex: state.showIndex
                        )
                    }
                }
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(state.tasks.enumerated()), id: \.element.id) { index, task in
                        TaskCell(
                            task: task,
                            index: index + 1,
                            size: dot,
                            fontSize: font,
                            titleFont: titleFont,
                            titleHeight: titleHeight,
                            showTitle: hasTitles,
                            blink: state.blinkFor(task: task),
                            showIndex: state.showIndex
                        )
                    }
                }
            }
        }
        .frame(width: contentWidth, height: contentHeight)
        .padding(queueFramePadding)
        .background(
            RoundedRectangle(cornerRadius: cornerRadius)
                .fill(Color(white: 0.24, opacity: 0.9))
        )
        .overlay(
            RoundedRectangle(cornerRadius: cornerRadius)
                .strokeBorder(Color(white: 0.65, opacity: 0.7), lineWidth: 1)
        )
        .frame(width: width, height: height)
        .contentShape(Rectangle())
        .background(WindowAccessor { window = $0 })
        .contextMenu {
            Button((state.showFrame ? "✓ " : "") + "显示边框") { viewModel.toggleFrame() }
            Button((state.queueVisible ? "✓ " : "") + "显示悬浮队列") {
                viewModel.setQueueVisible(visible: !state.queueVisible)
            }
            Button("队列模式：\(state.queueModeLabel)（点击切换）") { viewModel.cycleQueueMode() }
            Button("队列位置：\(state.queuePlacementLabel)（点击切换）") { viewModel.cycleQueuePlacement() }
            Divider()
            Button(state.horizontal ? "改为竖直排列" : "改为横向排列") {
                viewModel.toggleLayout()
            }
            Button("圆灯大小：\(state.sizeLabel)（点击切换）") {
                viewModel.cycleSize()
            }
            Divider()
            Button("立即重连") { viewModel.refresh() }
            Divider()
            Button("退出") { NSApp.terminate(nil) }
        }
        .gesture(
            DragGesture(minimumDistance: 2)
                .onChanged { value in
                    guard !state.statusBarPlacement, let window else { return }
                    if dragStart == nil {
                        dragStart = window.frame.origin
                    }
                    guard let start = dragStart else { return }
                    window.setFrameOrigin(
                        NSPoint(
                            x: start.x + value.translation.width,
                            y: start.y - value.translation.height
                        )
                    )
                }
                .onEnded { _ in
                    dragStart = nil
                    if !state.statusBarPlacement {
                        window?.saveFrame(usingName: "dshWakeLampStack")
                    }
                }
        )
    }
}

private struct TaskCell: View {
    let task: TaskLamp
    let index: Int
    let size: CGFloat
    let fontSize: CGFloat
    let titleFont: CGFloat
    let titleHeight: CGFloat
    let showTitle: Bool
    let blink: Bool
    let showIndex: Bool

    var body: some View {
        VStack(spacing: showTitle ? 2 : 0) {
            if showTitle {
                if task.title.isEmpty {
                    Color.clear.frame(width: size, height: titleHeight)
                } else {
                    Text(task.title)
                        .font(.system(size: titleFont, weight: .medium))
                        .foregroundColor(.white)
                        .lineLimit(1)
                        .truncationMode(.tail)
                        .padding(.horizontal, 2)
                        .frame(width: size, height: titleHeight)
                        .background(Capsule().fill(Color.black.opacity(0.72)))
                }
            }
            TaskDot(task: task, index: index, size: size, fontSize: fontSize, blink: blink, showIndex: showIndex).id(blink)
        }
        .frame(width: size)
    }
}

private struct TaskDot: View {
    let task: TaskLamp
    let index: Int
    let size: CGFloat
    let fontSize: CGFloat
    let blink: Bool
    let showIndex: Bool

    var body: some View {
        let style = LampStyle(task)
        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !blink)) { timeline in
            let time = timeline.date.timeIntervalSinceReferenceDate
            let phase = 0.55 + 0.45 * (0.5 + 0.5 * sin(time * 2 * .pi / 1.6))
            ZStack {
                Circle()
                    .fill(
                        LinearGradient(
                            colors: [style.light, style.base, style.dark],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [Color.white.opacity(0.50), Color.white.opacity(0)],
                            center: UnitPoint(x: 0.32, y: 0.27),
                            startRadius: 0,
                            endRadius: size * 0.59
                        )
                    )
                Circle()
                    .fill(
                        LinearGradient(
                            colors: [Color.clear, Color.black.opacity(0.26)],
                            startPoint: .center,
                            endPoint: .bottom
                        )
                    )
                Ellipse()
                    .fill(Color.white.opacity(0.26))
                    .frame(width: size * 0.29, height: size * 0.155)
                    .blur(radius: size * 0.043)
                    .offset(x: -size * 0.22, y: -size * 0.29)
                if showIndex {
                    Text("\(index)")
                        .font(.system(size: fontSize, weight: .medium))
                        .foregroundColor(style.onColor)
                }
            }
            .frame(width: size, height: size)
            .clipShape(Circle())
            .opacity(blink ? phase : 1.0)
        }
        .frame(width: size, height: size)
    }
}

private struct LampStyle {
    let light: Color
    let base: Color
    let dark: Color
    let onColor: Color

    init(_ task: TaskLamp) {
        if task.red {
            light = Color(red: 0.941, green: 0.478, blue: 0.451)
            base = Color(red: 0.702, green: 0.149, blue: 0.118)
            dark = Color(red: 0.353, green: 0.039, blue: 0.024)
            onColor = .white
        } else if task.yellow {
            light = Color(red: 1.0, green: 0.906, blue: 0.604)
            base = Color(red: 0.949, green: 0.718, blue: 0.02)
            dark = Color(red: 0.659, green: 0.416, blue: 0.0)
            onColor = Color(red: 0.11, green: 0.106, blue: 0.122)
        } else {
            light = Color(red: 0.498, green: 0.878, blue: 0.518)
            base = Color(red: 0.18, green: 0.49, blue: 0.196)
            dark = Color(red: 0.071, green: 0.239, blue: 0.082)
            onColor = .white
        }
    }
}

private struct WindowAccessor: NSViewRepresentable {
    let callback: (NSWindow?) -> Void

    func makeNSView(context: Context) -> NSView {
        let view = NSView()
        DispatchQueue.main.async { callback(view.window) }
        return view
    }

    func updateNSView(_ nsView: NSView, context: Context) {
        DispatchQueue.main.async { callback(nsView.window) }
    }
}
