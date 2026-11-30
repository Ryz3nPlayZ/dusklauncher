// Mouse event probe: how often, how evenly and how late mouse motion reaches an app.
// Captures the cursor the way Minecraft does, then runs three 6-second phases while
// you move the mouse in circles:
//   1. NSEvent with macOS mouse coalescing on (the default; what GLFW gets)
//   2. NSEvent with coalescing off
//   3. GCMouse (GameController raw motion)
// Build: swiftc -O tools/mouseprobe/mouseprobe.swift -o /tmp/mouseprobe   Run: /tmp/mouseprobe
// Esc quits early. Compare a run with Karabiner running against one with it quit.
import AppKit
import GameController

let phaseSeconds = 6.0

final class Stats {
    var times: [Double] = []      // arrival time of each event (uptime seconds)
    var lags: [Double] = []       // arrival minus the event's own timestamp
    var dist = 0.0
    func add(now: Double, stamp: Double?, dx: Double, dy: Double) {
        times.append(now)
        if let s = stamp { lags.append(now - s) }
        dist += (dx * dx + dy * dy).squareRoot()
    }
    func report(_ name: String) {
        guard times.count > 10, let first = times.first, let last = times.last, last > first else {
            print(String(format: "%-28@ no motion recorded", name as NSString)); return
        }
        var gaps: [Double] = []
        for i in 1..<times.count { gaps.append((times[i] - times[i - 1]) * 1000) }
        gaps.sort()
        func pct(_ a: [Double], _ p: Double) -> Double { a[min(a.count - 1, Int(Double(a.count) * p))] }
        let rate = Double(times.count - 1) / (last - first)
        var line = String(format: "%-28@ %6.0f events/s   gap median %5.2f ms  p95 %5.2f ms  max %6.2f ms",
                          name as NSString, rate, pct(gaps, 0.5), pct(gaps, 0.95), gaps.last!)
        if !lags.isEmpty {
            let l = lags.map { $0 * 1000 }.sorted()
            line += String(format: "   delivery lag median %5.2f ms  p95 %5.2f ms", pct(l, 0.5), pct(l, 0.95))
        }
        print(line)
    }
}

final class ProbeView: NSView {
    override var acceptsFirstResponder: Bool { true }
    override func draw(_ dirtyRect: NSRect) {
        NSColor.black.setFill(); dirtyRect.fill()
        let text = probe.label as NSString
        text.draw(at: NSPoint(x: 40, y: bounds.midY),
                  withAttributes: [.font: NSFont.systemFont(ofSize: 26, weight: .medium), .foregroundColor: NSColor.white])
    }
    override func mouseMoved(with e: NSEvent) { probe.nsEvent(e) }
    override func mouseDragged(with e: NSEvent) { probe.nsEvent(e) }
    override func keyDown(with e: NSEvent) { if e.keyCode == 53 { probe.finish() } }
}

final class Probe {
    var phase = -1 // -1 waiting for first motion, 0..2 phases, 3 done
    var phaseStart = 0.0
    let stats = [Stats(), Stats(), Stats()]
    let names = ["NSEvent, coalescing on", "NSEvent, coalescing off", "GCMouse (raw)"]
    var label = "Click here, then move the mouse in circles"
    var view: ProbeView!
    var timer: Timer?

    func start(view: ProbeView) {
        self.view = view
        NSEvent.isMouseCoalescingEnabled = true
        NotificationCenter.default.addObserver(forName: .GCMouseDidConnect, object: nil, queue: .main) { [weak self] n in
            (n.object as? GCMouse).map { self?.hook($0) }
        }
        GCMouse.mice().forEach(hook)
        timer = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { [weak self] _ in self?.tick() }
    }

    func hook(_ m: GCMouse) {
        m.mouseInput?.mouseMovedHandler = { [weak self] _, dx, dy in
            guard let self, self.phase == 2 else { return }
            self.stats[2].add(now: ProcessInfo.processInfo.systemUptime, stamp: nil, dx: Double(dx), dy: Double(dy))
        }
    }

    func capture() {
        CGAssociateMouseAndMouseCursorPosition(0)
        NSCursor.hide()
    }

    func nsEvent(_ e: NSEvent) {
        let now = ProcessInfo.processInfo.systemUptime
        if phase == -1 { capture(); begin(0, now) }
        if phase == 0 || phase == 1 {
            stats[phase].add(now: now, stamp: e.timestamp, dx: e.deltaX, dy: e.deltaY)
        }
    }

    func begin(_ p: Int, _ now: Double) {
        phase = p; phaseStart = now
        if p == 1 { NSEvent.isMouseCoalescingEnabled = false }
        if p == 2 { NSEvent.isMouseCoalescingEnabled = true }
    }

    func tick() {
        guard phase >= 0 && phase < 3 else { view.needsDisplay = true; return }
        let now = ProcessInfo.processInfo.systemUptime
        let left = phaseSeconds - (now - phaseStart)
        label = String(format: "Phase %d/3: %@ — keep moving in circles (%.0fs)", phase + 1, names[phase], max(0, left))
        view.needsDisplay = true
        if left <= 0 {
            if phase < 2 { begin(phase + 1, now) } else { finish() }
        }
    }

    func finish() {
        phase = 3
        CGAssociateMouseAndMouseCursorPosition(1)
        NSCursor.unhide()
        print("mouse probe — \(ProcessInfo.processInfo.operatingSystemVersionString)")
        for i in 0..<3 { stats[i].report(names[i]) }
        NSApp.terminate(nil)
    }
}

/// Borderless windows can't take key focus by default, which would block mouse-moved events and Esc.
final class KeyWindow: NSWindow {
    override var canBecomeKey: Bool { true }
    override var canBecomeMain: Bool { true }
}

let probe = Probe()
let app = NSApplication.shared
app.setActivationPolicy(.regular)
// Never leave the screen captured: give up after a minute either way.
DispatchQueue.main.asyncAfter(deadline: .now() + 60) { if probe.phase < 3 { probe.finish() } }
let screen = NSScreen.main!.frame
let window = KeyWindow(contentRect: screen, styleMask: [.borderless], backing: .buffered, defer: false)
window.level = .mainMenu + 1
window.acceptsMouseMovedEvents = true
let view = ProbeView(frame: screen)
window.contentView = view
window.makeKeyAndOrderFront(nil)
window.makeFirstResponder(view)
app.activate(ignoringOtherApps: true)
probe.start(view: view)
app.run()
