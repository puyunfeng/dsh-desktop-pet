import AppKit
import WakeLampShared

private final class FullScreenBorderWindow: NSWindow {
    override func constrainFrameRect(_ frameRect: NSRect, to screen: NSScreen?) -> NSRect {
        frameRect
    }
}

final class BorderWindowController {
    private let window: NSWindow
    private let borderView: BorderView
    private let glassWindow: NSWindow
    private let glassView: GlassView
    private var currentMode: BorderView.Mode = .none
    private var greenGlassSuppressed = false
    private var lastMouseLocation: NSPoint?
    private var mouseTimer: Timer?

    init() {
        let frame = NSScreen.main?.frame ?? NSRect(x: 0, y: 0, width: 1920, height: 1080)
        borderView = BorderView(frame: NSRect(origin: .zero, size: frame.size))
        window = FullScreenBorderWindow(
            contentRect: frame,
            styleMask: [.borderless],
            backing: .buffered,
            defer: false
        )
        window.contentView = borderView
        window.isOpaque = false
        window.backgroundColor = .clear
        window.hasShadow = false
        window.ignoresMouseEvents = true
        window.level = .statusBar
        window.collectionBehavior = [
            .canJoinAllSpaces,
            .fullScreenAuxiliary,
            .stationary,
            .ignoresCycle,
        ]
        window.isReleasedWhenClosed = false
        window.orderOut(nil)

        glassView = GlassView(frame: NSRect(origin: .zero, size: frame.size))
        glassWindow = FullScreenBorderWindow(
            contentRect: frame,
            styleMask: [.borderless],
            backing: .buffered,
            defer: false
        )
        glassWindow.contentView = glassView
        glassWindow.isOpaque = false
        glassWindow.backgroundColor = .clear
        glassWindow.hasShadow = false
        glassWindow.ignoresMouseEvents = true
        glassWindow.level = NSWindow.Level(rawValue: 24)
        glassWindow.collectionBehavior = [
            .canJoinAllSpaces,
            .fullScreenAuxiliary,
            .stationary,
            .ignoresCycle,
        ]
        glassWindow.isReleasedWhenClosed = false
        glassWindow.orderOut(nil)

        lastMouseLocation = NSEvent.mouseLocation
        mouseTimer = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { [weak self] _ in
            self?.watchMouse()
        }

        NotificationCenter.default.addObserver(
            self,
            selector: #selector(screenParametersChanged),
            name: NSApplication.didChangeScreenParametersNotification,
            object: nil
        )
    }

    func update(_ state: WakeLampUiState) {
        let mode = state.redFrame ? BorderView.Mode.attention : state.greenFrame ? BorderView.Mode.green : BorderView.Mode.none
        if mode != currentMode {
            // A fresh green completion may show the glass again; mouse movement
            // then dismisses only this green interior.
            greenGlassSuppressed = false
            currentMode = mode
        }
        borderView.setMode(mode)
        glassView.setMode(mode, opacity: state.glassOpacity)
        let glassAllowed = !(mode == .green && greenGlassSuppressed)
        if state.frameVisible && mode != .none && state.glassOpacity > 0.001 && glassAllowed {
            glassWindow.orderFrontRegardless()
        } else {
            glassWindow.orderOut(nil)
        }
        if state.frameVisible {
            window.orderFrontRegardless()
        } else {
            window.orderOut(nil)
        }
    }

    private func watchMouse() {
        let location = NSEvent.mouseLocation
        defer { lastMouseLocation = location }
        guard let last = lastMouseLocation else { return }
        let moved = abs(location.x - last.x) > 0.5 || abs(location.y - last.y) > 0.5
        guard moved, currentMode == .green, !greenGlassSuppressed else { return }
        greenGlassSuppressed = true
        glassWindow.orderOut(nil)
    }

    deinit {
        mouseTimer?.invalidate()
    }

    @objc private func screenParametersChanged() {
        let frame = NSScreen.main?.frame ?? NSRect(x: 0, y: 0, width: 1920, height: 1080)
        window.setFrame(frame, display: true)
        borderView.frame = NSRect(origin: .zero, size: frame.size)
        borderView.needsLayout = true
        borderView.needsDisplay = true
        glassWindow.setFrame(frame, display: true)
        glassView.frame = NSRect(origin: .zero, size: frame.size)
        glassView.needsLayout = true
        glassView.needsDisplay = true
    }
}
