import AppKit
import WakeLampShared

final class AppDelegate: NSObject, NSApplicationDelegate {
    private let viewModel = WakeLampViewModel()
    private var border: BorderWindowController!
    private var trafficLight: TrafficLightWindowController!
    private var status: StatusMenuController!
    private var ticker: Timer?

    func applicationDidFinishLaunching(_ notification: Notification) {
        border = BorderWindowController()
        trafficLight = TrafficLightWindowController(viewModel: viewModel)
        status = StatusMenuController(viewModel: viewModel)

        apply(viewModel.state)
        ticker = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.apply(self.viewModel.state)
        }
    }

    func applicationWillTerminate(_ notification: Notification) {
        ticker?.invalidate()
        viewModel.shutdown()
    }

    private func apply(_ state: WakeLampUiState) {
        border.update(state)
        trafficLight.update(state)
        status.update(state)
    }
}
