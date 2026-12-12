import AppKit

/// Full-screen frosted-glass interior shown beneath the floating queue and
/// beneath the coloured edge. The window is non-interactive; the controller
/// orders it out whenever the edge is hidden.
final class GlassView: NSView {
    private let blur = NSVisualEffectView()
    private let tint = NSView()
    private let maskLayer = CAShapeLayer()

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        wantsLayer = true
        layer?.masksToBounds = true
        maskLayer.fillColor = NSColor.black.cgColor
        layer?.mask = maskLayer

        blur.material = .hudWindow
        blur.blendingMode = .behindWindow
        blur.state = .active
        blur.autoresizingMask = [.width, .height]
        addSubview(blur)

        tint.wantsLayer = true
        tint.autoresizingMask = [.width, .height]
        addSubview(tint)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) is not used")
    }

    override func layout() {
        super.layout()
        blur.frame = bounds
        tint.frame = bounds
        maskLayer.frame = bounds
        maskLayer.path = CGPath(
            roundedRect: bounds.insetBy(dx: 8, dy: 8),
            cornerWidth: 18,
            cornerHeight: 18,
            transform: nil
        )
    }

    func setMode(_ mode: BorderView.Mode, opacity: Float) {
        let color: NSColor
        switch mode {
        case .none:
            color = .clear
        case .attention:
            color = .systemRed
        case .green:
            color = .systemGreen
        }
        tint.layer?.backgroundColor = color.withAlphaComponent(0.45).cgColor
        alphaValue = CGFloat(max(0, min(1, opacity)))
    }
}
