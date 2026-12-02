import Foundation
import UIKit
import WebKit
import Libmpv
import os

/// Plays video for Stremio's page in mpv, speaking the same messages as Stremio's desktop apps
/// (window.chrome.webview, set up by shell.js), like ShellBridge.java on Android TV. The page sends:
///   {type:3}                         start: we answer with the shell's properties
///   {type:6,args:[method, arg]}      mpv-command, mpv-set-prop, mpv-observe-prop
/// and gets back {type:1,args:[signal, data]}, mostly "mpv-prop-change" {name, data}.
final class ShellBridge: NSObject, WKScriptMessageHandler {
    private static let INIT = 3, INVOKE = 6, SIGNAL = 1
    private static let doubles: Set<String> = ["time-pos", "duration", "volume", "speed", "sub-scale", "sub-pos", "sub-delay",
                                               "demuxer-cache-time", "audio-delay", "cache-buffering-state"]
    private static let flags: Set<String> = ["pause", "paused-for-cache", "seeking", "mute", "eof-reached", "sub-bold"]
    /// The page wants these as objects.
    private static let objects: Set<String> = ["track-list", "video-params", "metadata"]
    /// The desktop apps' window settings; this app has its own video view and no mpv window.
    private static let ignoredProps: Set<String> = ["vo", "osc", "input-default-bindings", "input-vo-keyboard", "wid"]

    weak var web: WKWebView?
    let player: MPVPlayer
    /// The page asked for full screen on (true) or off.
    var onFullscreen: ((Bool) -> Void)?
    private var observed = Set<String>()
    /// The screen's brightness before the player's slider changed it.
    private var brightnessBefore: CGFloat?
    private var opening = false
    private let log = Logger(subsystem: "io.github.iamalisufyan.stremioplus", category: "shell")

    init(player: MPVPlayer) {
        self.player = player
        super.init()
        player.onEvent = { [weak self] event in self?.handle(event) }
    }

    // MARK: page → shell

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let text = message.body as? String,
              let msg = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [String: Any],
              let type = msg["type"] as? Int else { return }
        if type == Self.INIT {
            let props: [Any] = [[0, "shellVersion", 0, PagePatcher.version]]
            toPage(["id": msg["id"] ?? 0, "type": Self.INIT, "data": ["transport": ["properties": props]]])
        } else if type == Self.INVOKE, let args = msg["args"] as? [Any], let method = args.first as? String {
            invoke(method, args.count > 1 ? args[1] : nil)
        }
    }

    private func invoke(_ method: String, _ arg: Any?) {
        switch method {
        case "mpv-command":
            guard let a = arg as? [Any] else { return }
            player.command(a.map { "\($0)" })
        case "mpv-set-prop":
            guard let a = arg as? [Any], a.count > 1, let name = a[0] as? String else { return }
            setProp(name, a[1])
        case "mpv-observe-prop":
            if let name = arg as? String { observe(name) }
        case "win-set-visibility":
            // The player's full screen button. On a phone that means landscape (ShellView).
            if let fullscreen = (arg as? [String: Any])?["fullscreen"] as? Bool {
                DispatchQueue.main.async { [weak self] in self?.onFullscreen?(fullscreen) }
            }
        case "imdbmod-brightness":
            // The player's brightness slider (features.js, through shell.js).
            guard let a = arg as? [String: Any], let id = a["id"] as? Int else { return }
            let value = (a["value"] as? NSNumber)?.doubleValue
            DispatchQueue.main.async { [weak self] in
                guard let self, let screen = self.web?.window?.windowScene?.screen else { return }
                if let value {
                    if self.brightnessBefore == nil { self.brightnessBefore = screen.brightness }
                    screen.brightness = CGFloat(max(0, min(1, value)))
                }
                self.web?.evaluateJavaScript("window.__plusBrightness&&window.__plusBrightness(\(id), \(Double(screen.brightness)))")
            }
        default:
            log.info("Not handled: \(method, privacy: .public)")   // e.g. window calls of the desktop apps
        }
    }

    private func setProp(_ name: String, _ value: Any) {
        if Self.ignoredProps.contains(name) || value is NSNull { return }
        // JSON numbers arrive as NSNumber, which Swift would also accept as a Bool (1 → true): only
        // a real JSON true/false is a flag.
        var v: String
        if let n = value as? NSNumber {
            v = CFGetTypeID(n) == CFBooleanGetTypeID() ? (n.boolValue ? "yes" : "no") : n.stringValue
        } else { v = "\(value)" }
        if name == "hwdec" && v != "no" { v = "videotoolbox" }   // Apple's hardware decoder
        player.setProperty(name, v)
    }

    private func format(of name: String) -> MPVPlayer.Format {
        if Self.doubles.contains(name) { return .double }
        if Self.flags.contains(name) { return .flag }
        if Self.objects.contains(name) { return .node }
        return .string
    }

    private func observe(_ name: String) {
        // Every new player on the page asks again, and waits for some values (mpv-version) before it
        // loads. mpv only reports a value when it changes, so send the current one right away.
        if observed.contains(name) {
            propChange(name, cleaned(name, player.get(name, format(of: name))))
            return
        }
        observed.insert(name)
        player.observe(name, format(of: name))
    }

    // MARK: mpv → page

    private func handle(_ event: UnsafePointer<mpv_event>) {
        switch event.pointee.event_id {
        case MPV_EVENT_PROPERTY_CHANGE:
            let prop = event.pointee.data.assumingMemoryBound(to: mpv_event_property.self).pointee
            let name = String(cString: prop.name)
            let value = cleaned(name, MPVPlayer.value(of: prop))
            propChange(name, value)
            // keep-open=yes: the end of a video shows up here (a stop or a new file doesn't).
            if name == "eof-reached", value as? Bool == true { signal("mpv-event-ended", ["reason": "eof"]) }
        case MPV_EVENT_START_FILE:
            opening = true
        case MPV_EVENT_FILE_LOADED:
            opening = false
        case MPV_EVENT_END_FILE where opening:
            // A file that ends before it ever loaded couldn't be opened (bad link, server down):
            // tell the page, which shows Stremio's own error instead of loading forever.
            opening = false
            signal("mpv-event-ended", ["reason": "error", "error": ["code": 3, "message": "Stream failed to load", "critical": true]])
        case MPV_EVENT_LOG_MESSAGE:
            let m = event.pointee.data.assumingMemoryBound(to: mpv_event_log_message.self).pointee
            log.notice("mpv \(String(cString: m.prefix), privacy: .public): \(String(cString: m.text), privacy: .public)")
        default:
            break
        }
    }

    /// "mpv v0.40.0-dirty" → "0.40.0": the page compares the numbers to pick its loadfile form.
    /// An empty track list is still a list: the page filters it.
    private func cleaned(_ name: String, _ value: Any) -> Any {
        if (name == "mpv-version" || name == "ffmpeg-version"), let s = value as? String,
           let r = s.range(of: #"\d+\.\d+(\.\d+)?"#, options: .regularExpression) {
            return String(s[r])
        }
        if name == "track-list", value is NSNull { return [Any]() }
        return value
    }

    /// Puts the screen's brightness back as it was before the player's slider changed it.
    func restoreBrightness() {
        guard let before = brightnessBefore, let screen = web?.window?.windowScene?.screen else { return }
        screen.brightness = before
        brightnessBefore = nil
    }

    /// Tells the page whether the player is full screen, so its button shows the right icon.
    func reportFullscreen(_ on: Bool) {
        signal("win-visibility-changed", ["visible": true, "visibility": 1, "isFullscreen": on])
    }

    private func propChange(_ name: String, _ data: Any) {
        signal("mpv-prop-change", ["name": name, "data": data])
    }

    private func signal(_ name: String, _ data: Any) {
        toPage(["type": Self.SIGNAL, "args": [name, data]])
    }

    private func toPage(_ message: [String: Any]) {
        guard JSONSerialization.isValidJSONObject(message),
              let data = try? JSONSerialization.data(withJSONObject: message),
              let quoted = try? JSONSerialization.data(withJSONObject: [String(decoding: data, as: UTF8.self)]) else { return }
        let arg = String(decoding: quoted, as: UTF8.self).dropFirst().dropLast()
        DispatchQueue.main.async { [weak self] in
            self?.web?.evaluateJavaScript("window.__plusShell&&window.__plusShell(\(arg))")
        }
    }
}
