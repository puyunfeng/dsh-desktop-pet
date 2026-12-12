import AppKit

let bundleIdentifier = Bundle.main.bundleIdentifier ?? "dev.dsh.wakelamp.desktop"
let otherInstances = NSRunningApplication
    .runningApplications(withBundleIdentifier: bundleIdentifier)
    .filter { $0.processIdentifier != ProcessInfo.processInfo.processIdentifier }
if let existing = otherInstances.first {
    existing.activate(options: [.activateIgnoringOtherApps])
    exit(0)
}

let application = NSApplication.shared
let delegate = AppDelegate()
application.delegate = delegate
application.setActivationPolicy(.accessory)
application.run()
