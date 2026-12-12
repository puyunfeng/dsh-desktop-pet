import AppKit
import WakeLampShared

final class StatusMenuController {
    private let statusItem: NSStatusItem
    private let viewModel: WakeLampViewModel
    private let frameItem = NSMenuItem(title: "显示边框", action: nil, keyEquivalent: "")
    private let queueVisibleItem = NSMenuItem(title: "显示悬浮队列", action: nil, keyEquivalent: "")
    private let queueItem = NSMenuItem(title: "队列模式：一直显示", action: nil, keyEquivalent: "")
    private let placementItem = NSMenuItem(title: "队列位置：悬浮", action: nil, keyEquivalent: "")
    private let layoutItem = NSMenuItem(title: "改为竖直排列", action: nil, keyEquivalent: "")
    private let sizeItem = NSMenuItem(title: "圆灯大小：中号", action: nil, keyEquivalent: "")
    private let connectionItem = NSMenuItem(title: "未连接 DSH", action: nil, keyEquivalent: "")
    private let retryItem = NSMenuItem(title: "立即重连", action: nil, keyEquivalent: "")

    init(viewModel: WakeLampViewModel) {
        self.viewModel = viewModel
        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        if let button = statusItem.button {
            button.image = NSImage(
                systemSymbolName: "lightbulb.fill",
                accessibilityDescription: "DSH Wake Lamp"
            ) ?? NSImage(
                systemSymbolName: "lightbulb",
                accessibilityDescription: "DSH Wake Lamp"
            )
        }

        let menu = NSMenu()
        frameItem.target = self
        frameItem.action = #selector(toggleFrame)
        queueVisibleItem.target = self
        queueVisibleItem.action = #selector(toggleQueueVisible)
        queueItem.target = self
        queueItem.action = #selector(cycleQueueMode)
        placementItem.target = self
        placementItem.action = #selector(cycleQueuePlacement)
        layoutItem.target = self
        layoutItem.action = #selector(toggleLayout)
        sizeItem.target = self
        sizeItem.action = #selector(cycleSize)
        retryItem.target = self
        retryItem.action = #selector(refresh)
        connectionItem.isEnabled = false

        menu.addItem(frameItem)
        menu.addItem(queueVisibleItem)
        menu.addItem(queueItem)
        menu.addItem(placementItem)
        menu.addItem(layoutItem)
        menu.addItem(sizeItem)
        menu.addItem(NSMenuItem.separator())
        menu.addItem(connectionItem)
        menu.addItem(retryItem)
        menu.addItem(NSMenuItem.separator())
        let quit = NSMenuItem(title: "退出", action: #selector(quit), keyEquivalent: "q")
        quit.target = self
        menu.addItem(quit)
        statusItem.menu = menu
    }

    func update(_ state: WakeLampUiState) {
        frameItem.state = state.showFrame ? .on : .off
        queueVisibleItem.state = state.queueVisible ? .on : .off
        queueItem.title = "队列模式：\(state.queueModeLabel)（点击切换）"
        placementItem.title = "队列位置：\(state.queuePlacementLabel)（点击切换）"
        layoutItem.title = state.horizontal ? "改为竖直排列" : "改为横向排列"
        sizeItem.title = "圆灯大小：\(state.sizeLabel)（点击切换）"
        connectionItem.title = state.isConnected ? "已连接 DSH" : "未连接 DSH"
        statusItem.button?.toolTip = state.isConnected ? "DSH Wake Lamp · 已连接" : "DSH Wake Lamp · 未连接"
    }

    @objc private func toggleFrame() {
        viewModel.toggleFrame()
    }

    @objc private func cycleQueueVisibility() {
        viewModel.cycleQueueVisibility()
    }

    @objc private func toggleQueueVisible() {
        viewModel.setQueueVisible(visible: !viewModel.state.queueVisible)
    }

    @objc private func cycleQueueMode() {
        viewModel.cycleQueueMode()
    }

    @objc private func cycleQueuePlacement() {
        viewModel.cycleQueuePlacement()
    }

    @objc private func toggleLayout() {
        viewModel.toggleLayout()
    }

    @objc private func cycleSize() {
        viewModel.cycleSize()
    }

    @objc private func refresh() {
        viewModel.refresh()
    }

    @objc private func quit() {
        NSApp.terminate(nil)
    }
}
