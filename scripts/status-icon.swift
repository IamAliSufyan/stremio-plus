// Menu bar icon. Started by the helper (server.js) and quits with it.
// Shows what Stremio is doing: a play / pause symbol while watching, a spinner
// while buffering, and a progress ring while downloading. Hidden when idle.
// macOS only lets an app change its own Dock icon, so this lives in the menu bar.
import Cocoa

struct Download { let title: String; let status: String; let progress: Double }
struct Status {
    var player = "none"          // playing | paused | buffering | none
    var title = ""
    var downloads: [Download] = []
    var active: [Download] { downloads.filter { $0.status == "running" || $0.status == "paused" } }
    var running: Bool { downloads.contains { $0.status == "running" } }
}

final class StatusIcon: NSObject, NSApplicationDelegate, NSMenuDelegate {
    let base = "http://127.0.0.1:\(ProcessInfo.processInfo.environment["PORT"] ?? "11480")/__imdb/downloads/"
    let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
    var status = Status()
    var phase: CGFloat = 0
    var animation: Timer?
    var lastContact = Date()

    func applicationDidFinishLaunching(_ note: Notification) {
        item.isVisible = false
        let menu = NSMenu()
        menu.delegate = self
        item.menu = menu
        Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.poll() }
        poll()
    }

    // MARK: State from the helper

    func request(_ op: String, method: String = "GET", done: ((Data?) -> Void)? = nil) {
        var req = URLRequest(url: URL(string: base + op)!, timeoutInterval: 3)
        req.httpMethod = method
        req.setValue("1", forHTTPHeaderField: "x-imdbmod")
        URLSession.shared.dataTask(with: req) { data, response, _ in
            let ok = (response as? HTTPURLResponse)?.statusCode == 200
            DispatchQueue.main.async { done?(ok ? data : nil) }
        }.resume()
    }

    func poll() {
        request("status") { [weak self] data in
            guard let self = self else { return }
            guard let data = data, let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                // The helper is gone (it quits after Stremio closes and downloads finish).
                if Date().timeIntervalSince(self.lastContact) > 15 { NSApp.terminate(nil) }
                return
            }
            self.lastContact = Date()
            var s = Status()
            let player = json["player"] as? [String: Any] ?? [:]
            s.player = player["state"] as? String ?? "none"
            s.title = player["title"] as? String ?? ""
            s.downloads = (json["downloads"] as? [[String: Any]] ?? []).map {
                Download(title: $0["title"] as? String ?? "Video", status: $0["status"] as? String ?? "",
                         progress: ($0["progress"] as? NSNumber)?.doubleValue ?? 0)
            }
            self.status = s
            self.update()
        }
    }

    func update() {
        let show = status.player != "none" || !status.active.isEmpty
        item.isVisible = show
        let animate = show && (status.player == "buffering" || (status.running && status.player == "none"))
        if animate && animation == nil {
            animation = Timer.scheduledTimer(withTimeInterval: 1.0 / 30, repeats: true) { [weak self] _ in
                guard let self = self else { return }
                self.phase += 1.0 / 30
                self.draw()
            }
        } else if !animate {
            animation?.invalidate()
            animation = nil
        }
        draw()
        item.button?.toolTip = tooltip()
    }

    // MARK: Drawing

    func overallProgress() -> Double {
        let active = status.active
        guard !active.isEmpty else { return 0 }
        return active.map { $0.progress }.reduce(0, +) / Double(active.count)
    }

    func draw() {
        guard item.isVisible else { return }
        let st = status, phase = self.phase, progress = overallProgress()
        let image = NSImage(size: NSSize(width: 18, height: 18), flipped: false) { rect in
            NSColor.black.set()
            let c = NSPoint(x: rect.midX, y: rect.midY)
            let ring = !st.active.isEmpty
            if ring {
                // Track + progress arc, starting at 12 o'clock, clockwise.
                let track = NSBezierPath(); track.appendArc(withCenter: c, radius: 7.5, startAngle: 0, endAngle: 360)
                track.lineWidth = 1.6
                NSColor.black.withAlphaComponent(0.3).setStroke(); track.stroke()
                let arc = NSBezierPath()
                arc.appendArc(withCenter: c, radius: 7.5, startAngle: 90, endAngle: 90 - CGFloat(max(progress, 2) / 100 * 360), clockwise: true)
                arc.lineWidth = 1.6; arc.lineCapStyle = .round
                NSColor.black.setStroke(); arc.stroke()
            }
            let r: CGFloat = ring ? 4.2 : 7         // glyph size: smaller inside the ring
            switch st.player {
            case "playing":
                let p = NSBezierPath()
                p.move(to: NSPoint(x: c.x - r * 0.55, y: c.y + r * 0.8))
                p.line(to: NSPoint(x: c.x + r * 0.85, y: c.y))
                p.line(to: NSPoint(x: c.x - r * 0.55, y: c.y - r * 0.8))
                p.close(); p.fill()
            case "paused":
                let w = r * 0.42, h = r * 1.5
                NSBezierPath(roundedRect: NSRect(x: c.x - r * 0.6, y: c.y - h / 2, width: w, height: h), xRadius: 0.6, yRadius: 0.6).fill()
                NSBezierPath(roundedRect: NSRect(x: c.x + r * 0.18, y: c.y - h / 2, width: w, height: h), xRadius: 0.6, yRadius: 0.6).fill()
            case "buffering":
                let start = -phase * 360
                let s = NSBezierPath()
                s.appendArc(withCenter: c, radius: r * 0.85, startAngle: start, endAngle: start - 260, clockwise: true)
                s.lineWidth = ring ? 1.4 : 1.8; s.lineCapStyle = .round; s.stroke()
            default:
                // Downloading: an arrow that gently bobs while data is coming in.
                let bob = st.running ? CGFloat(sin(Double(phase) * 4)) * 0.8 : 0
                let a = NSBezierPath()
                a.move(to: NSPoint(x: c.x, y: c.y + r * 0.9 + bob)); a.line(to: NSPoint(x: c.x, y: c.y - r * 0.7 + bob))
                a.move(to: NSPoint(x: c.x - r * 0.6, y: c.y - r * 0.1 + bob)); a.line(to: NSPoint(x: c.x, y: c.y - r * 0.75 + bob))
                a.line(to: NSPoint(x: c.x + r * 0.6, y: c.y - r * 0.1 + bob))
                a.lineWidth = 1.5; a.lineCapStyle = .round; a.lineJoinStyle = .round; a.stroke()
            }
            return true
        }
        image.isTemplate = true                 // follows the menu bar's light / dark look
        item.button?.image = image
    }

    func describePlayer() -> String? {
        let name = ["playing": "Playing", "paused": "Paused", "buffering": "Buffering"][status.player]
        guard let label = name else { return nil }
        return label + (status.title.isEmpty ? "" : ": " + status.title)
    }

    func tooltip() -> String {
        var lines: [String] = []
        if let p = describePlayer() { lines.append(p) }
        let active = status.active
        if !active.isEmpty {
            lines.append((active.count == 1 ? "Downloading 1 video" : "Downloading \(active.count) videos") + ", \(Int(overallProgress()))%")
        }
        return lines.joined(separator: "\n")
    }

    // MARK: Menu

    func menuNeedsUpdate(_ menu: NSMenu) {
        menu.removeAllItems()
        func info(_ text: String) { let m = NSMenuItem(title: text, action: nil, keyEquivalent: ""); m.isEnabled = false; menu.addItem(m) }
        if let p = describePlayer() { info(p) }
        let active = status.active
        if !active.isEmpty {
            if status.player != "none" { menu.addItem(.separator()) }
            info("Downloads")
            for d in active {
                info("  " + d.title + " — \(Int(d.progress))%" + (d.status == "paused" ? " (paused)" : ""))
            }
        }
        menu.addItem(.separator())
        let open = NSMenuItem(title: "Open Stremio", action: #selector(openStremio), keyEquivalent: ""); open.target = self; menu.addItem(open)
        let folder = NSMenuItem(title: "Show Downloads Folder", action: #selector(showFolder), keyEquivalent: ""); folder.target = self; menu.addItem(folder)
    }

    @objc func openStremio() {
        // Stremio 5 for macOS; the mod's watcher reopens it with the mod.
        if let url = NSWorkspace.shared.urlForApplication(withBundleIdentifier: "com.westbridge.stremio5-mac") {
            NSWorkspace.shared.openApplication(at: url, configuration: NSWorkspace.OpenConfiguration())
        }
    }
    @objc func showFolder() { request("folder", method: "POST") }
}

let app = NSApplication.shared
app.setActivationPolicy(.accessory)                 // menu bar only, no Dock icon
let delegate = StatusIcon()
app.delegate = delegate
app.run()
