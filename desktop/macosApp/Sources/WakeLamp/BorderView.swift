import AppKit

final class BorderView: NSView {
    enum Mode: Equatable {
        case none
        case attention
        case green
    }

    private let glowLayer = CAShapeLayer()
    private let edgeLayer = CAShapeLayer()
    private var mode: Mode = .none
    private var modeApplied = false

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        wantsLayer = true
        layer?.masksToBounds = false
        glowLayer.fillColor = nil
        glowLayer.lineWidth = 14
        glowLayer.opacity = 0.25
        layer?.addSublayer(glowLayer)
        edgeLayer.fillColor = nil
        edgeLayer.lineWidth = 5
        layer?.addSublayer(edgeLayer)
        updatePath()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) is not used")
    }

    override func layout() {
        super.layout()
        updatePath()
    }

    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        updatePath()
    }

    func setMode(_ mode: Mode) {
        // AppDelegate refreshes the frame every 0.5 s; rebuilding the pulse on
        // every identical refresh would restart the 0.9 s animation forever.
        // The first call must still run, even when it is `.none`, to initialize
        // the layer colors/opacity.
        guard !modeApplied || mode != self.mode else { return }
        self.mode = mode
        modeApplied = true
        let color: NSColor
        switch mode {
        case .none:
            color = .clear
        case .attention:
            color = .systemRed
        case .green:
            color = .systemGreen
        }
        edgeLayer.strokeColor = color.cgColor
        glowLayer.strokeColor = color.withAlphaComponent(0.5).cgColor
        edgeLayer.removeAnimation(forKey: "pulse")
        glowLayer.removeAnimation(forKey: "pulse")

        if mode == .attention {
            let animation = CABasicAnimation(keyPath: "opacity")
            animation.fromValue = 0.45
            animation.toValue = 1.0
            animation.duration = 0.9
            animation.autoreverses = true
            animation.repeatCount = .infinity
            edgeLayer.add(animation, forKey: "pulse")
            glowLayer.add(animation, forKey: "pulse")
        } else {
            edgeLayer.opacity = mode == .none ? 0 : 1
            glowLayer.opacity = mode == .none ? 0 : 0.25
        }
    }

    private func updatePath() {
        let rect = bounds.insetBy(dx: 8, dy: 8)
        let path = CGPath(
            roundedRect: rect,
            cornerWidth: 18,
            cornerHeight: 18,
            transform: nil
        )
        glowLayer.path = path
        edgeLayer.path = path
    }
}
