// Menu bar icon. Started by the helper (server.js) and quits with it.
// Shows what Stremio is doing: a play / pause symbol while watching, a spinner
// while buffering, and a progress ring while downloading. Hidden when idle.
// macOS only lets an app change its own Dock icon, so this lives in the menu bar.
import Cocoa

struct Download { let title: String; let status: String; let progress: Double; let downloaded: Double; let total: Double; let speed: Double }
struct Status {
    var player = "none"          // playing | paused | buffering | none
    var title = ""
    var downloads: [Download] = []
    var queued = 0               // season episodes waiting their turn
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
    var menuOpen = false

    func applicationDidFinishLaunching(_ note: Notification) {
        item.isVisible = false
        let menu = NSMenu()
        menu.delegate = self
        item.menu = menu
        // .common so the icon and the open menu keep updating while the menu is shown.
        RunLoop.main.add(Timer(timeInterval: 1, repeats: true) { [weak self] _ in self?.poll() }, forMode: .common)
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
            s.queued = (json["queued"] as? NSNumber)?.intValue ?? 0
            s.downloads = (json["downloads"] as? [[String: Any]] ?? []).map {
                Download(title: $0["title"] as? String ?? "Video", status: $0["status"] as? String ?? "",
                         progress: ($0["progress"] as? NSNumber)?.doubleValue ?? 0,
                         downloaded: ($0["downloaded"] as? NSNumber)?.doubleValue ?? 0,
                         total: ($0["total"] as? NSNumber)?.doubleValue ?? 0,
                         speed: ($0["speed"] as? NSNumber)?.doubleValue ?? 0)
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
            let t = Timer(timeInterval: 1.0 / 30, repeats: true) { [weak self] _ in
                guard let self = self else { return }
                self.phase += 1.0 / 30
                self.draw()
            }
            RunLoop.main.add(t, forMode: .common)
            animation = t
        } else if !animate {
            animation?.invalidate()
            animation = nil
        }
        draw()
        item.button?.toolTip = tooltip()
        if menuOpen, let menu = item.menu { menuNeedsUpdate(menu) }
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

    func menuWillOpen(_ menu: NSMenu) { menuOpen = true }
    func menuDidClose(_ menu: NSMenu) { menuOpen = false }

    // Same wording as the Downloads panel in Stremio.
    func size(_ bytes: Double) -> String {
        guard bytes > 0 else { return "0 MB" }
        let gb = bytes / 1_073_741_824
        return gb >= 1 ? String(format: "%.2f GB", gb) : "\(max(1, Int((bytes / 1_048_576).rounded()))) MB"
    }
    func timeLeft(_ d: Download) -> String {
        guard d.speed > 0, d.total > 0 else { return "" }
        let s = Int(((d.total - d.downloaded) / d.speed).rounded())
        if s >= 3600 { return "\(s / 3600) h \(Int((Double(s % 3600) / 60).rounded())) min left" }
        return s >= 60 ? "\(Int((Double(s) / 60).rounded())) min left" : "\(s) s left"
    }
    func detail(_ d: Download) -> String {
        let amounts = size(d.downloaded) + (d.total > 0 ? " of " + size(d.total) : "")
        if d.status == "paused" { return "Paused · \(Int(d.progress))% · " + amounts }
        let rate = d.speed > 0 ? " · " + size(d.speed) + "/s · " + timeLeft(d) : " · Starting…"
        return "\(Int(d.progress))% · " + amounts + rate
    }

    func menuNeedsUpdate(_ menu: NSMenu) {
        menu.removeAllItems()
        func info(_ text: String) { let m = NSMenuItem(title: text, action: nil, keyEquivalent: ""); m.isEnabled = false; menu.addItem(m) }
        if let p = describePlayer() { info(p) }
        let active = status.active
        if !active.isEmpty {
            if status.player != "none" { menu.addItem(.separator()) }
            info("Downloads")
            for d in active {
                // Running downloads read as normal (clickable: opens Stremio); paused ones are greyed out.
                let m = NSMenuItem(title: d.title, action: d.status == "running" ? #selector(openStremio) : nil, keyEquivalent: "")
                m.target = self
                m.isEnabled = d.status == "running"
                let title = NSMutableAttributedString(string: d.title + "\n", attributes: [.font: NSFont.menuFont(ofSize: 0)])
                let color: NSColor = d.status == "running" ? .secondaryLabelColor : .tertiaryLabelColor
                title.append(NSAttributedString(string: detail(d), attributes: [
                    .font: NSFont.monospacedDigitSystemFont(ofSize: NSFont.smallSystemFontSize, weight: .regular), .foregroundColor: color]))
                m.attributedTitle = title
                m.image = NSImage(systemSymbolName: d.status == "running" ? "arrow.down.circle" : "pause.circle", accessibilityDescription: nil)
                menu.addItem(m)
            }
            if status.queued > 0 { info(status.queued == 1 ? "1 more episode waiting" : "\(status.queued) more episodes waiting") }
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
