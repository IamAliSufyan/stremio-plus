import Foundation
import UIKit
import AVFoundation
import Libmpv

/// The layer mpv draws into (through MoltenVK). MoltenVK briefly sets a 1x1 drawable size to
/// finish a frame, which would flicker; keep the real size.
final class VideoLayer: CAMetalLayer {
    override var drawableSize: CGSize {
        get { super.drawableSize }
        set { if newValue.width > 1 && newValue.height > 1 { super.drawableSize = newValue } }
    }
}

/// A view backed by the video layer; it sits behind the transparent web page.
final class VideoView: UIView {
    override class var layerClass: AnyClass { VideoLayer.self }
    var videoLayer: VideoLayer { layer as! VideoLayer }
    /// Called when the view changes size (the phone was rotated), not on the first layout.
    var onResize: (() -> Void)?
    private var lastSize = CGSize.zero

    override func layoutSubviews() {
        super.layoutSubviews()
        let scale = window?.screen.scale ?? UIScreen.main.scale
        videoLayer.contentsScale = scale
        videoLayer.drawableSize = CGSize(width: bounds.width * scale, height: bounds.height * scale)
        guard bounds.size != lastSize else { return }
        let first = lastSize == .zero
        lastSize = bounds.size
        if !first { onResize?() }
    }
}

/// libmpv, set up for this app. Stremio's page drives it through ShellBridge with the same
/// commands and properties it sends to mpv in Stremio's desktop apps.
final class MPVPlayer {
    enum Format { case string, double, flag, node }

    let handle: OpaquePointer
    /// Called on mpv's event queue for every event.
    var onEvent: ((UnsafePointer<mpv_event>) -> Void)?
    private let queue = DispatchQueue(label: "stremioplus.mpv.events")

    init?(view: VideoView) {
        guard let mpv = mpv_create() else { return nil }
        handle = mpv
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)

        var layer = view.videoLayer
        mpv_set_option(mpv, "wid", MPV_FORMAT_INT64, &layer)
        set("vo", "gpu-next")
        set("gpu-api", "vulkan")
        set("gpu-context", "moltenvk")
        set("hwdec", "videotoolbox")
        set("keep-open", "yes")                 // the page reads the end of a video from eof-reached
        set("idle", "yes")
        set("input-default-bindings", "no")
        set("subs-fallback", "yes")
        set("cache", "yes")
        set("demuxer-max-bytes", "256MiB")
        set("demuxer-readahead-secs", "120")
        mpv_request_log_messages(mpv, "warn")
        guard mpv_initialize(mpv) >= 0 else { mpv_terminate_destroy(mpv); return nil }

        let me = Unmanaged.passUnretained(self).toOpaque()
        mpv_set_wakeup_callback(mpv, { ctx in
            guard let ctx else { return }
            let player = Unmanaged<MPVPlayer>.fromOpaque(ctx).takeUnretainedValue()
            player.queue.async { player.drainEvents() }
        }, me)

        // Stop drawing in the background (iOS ends an app that uses the GPU there).
        NotificationCenter.default.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { [weak self] _ in
            self?.setProperty("vid", "no")
        }
        NotificationCenter.default.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main) { [weak self] _ in
            self?.setProperty("vid", "auto")
        }
        view.onResize = { [weak self] in self?.refreshSize() }
    }

    private var resizeWork: DispatchWorkItem?

    /// mpv's iOS output (MPVKit's moltenvk context) only picks up the view's size when the video
    /// output starts, so after a rotation it would keep drawing at the old size, in a corner.
    /// Turning the video track off and on again restarts the output at the new size. Waits for
    /// the rotation to settle, so it happens once.
    private func refreshSize() {
        resizeWork?.cancel()
        let work = DispatchWorkItem { [weak self] in
            guard let self, let vid = self.get("vid", .string) as? String, vid != "no" else { return }
            self.setProperty("vid", "no")
            self.setProperty("vid", vid)
        }
        resizeWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3, execute: work)
    }

    private func set(_ name: String, _ value: String) { mpv_set_option_string(handle, name, value) }

    private func drainEvents() {
        while true {
            guard let event = mpv_wait_event(handle, 0) else { return }
            if event.pointee.event_id == MPV_EVENT_NONE { return }
            onEvent?(event)
        }
    }

    // MARK: - Commands and properties

    func command(_ args: [String]) {
        var cargs: [UnsafePointer<CChar>?] = args.map { UnsafePointer(strdup($0)) } + [nil]
        defer { cargs.forEach { free(UnsafeMutablePointer(mutating: $0)) } }
        _ = mpv_command_async(handle, 0, &cargs)
    }

    func setProperty(_ name: String, _ value: String) {
        mpv_set_property_string(handle, name, value)
    }

    func observe(_ name: String, _ format: Format) {
        mpv_observe_property(handle, 0, name, Self.mpvFormat(format))
    }

    static func mpvFormat(_ f: Format) -> mpv_format {
        switch f {
        case .string: return MPV_FORMAT_STRING
        case .double: return MPV_FORMAT_DOUBLE
        case .flag: return MPV_FORMAT_FLAG
        case .node: return MPV_FORMAT_NODE
        }
    }

    /// The current value of a property, as JSON-ready Swift values (or NSNull).
    func get(_ name: String, _ format: Format) -> Any {
        switch format {
        case .string:
            guard let c = mpv_get_property_string(handle, name) else { return NSNull() }
            defer { mpv_free(c) }
            return String(cString: c)
        case .double:
            var v = 0.0
            return mpv_get_property(handle, name, MPV_FORMAT_DOUBLE, &v) >= 0 ? v : NSNull()
        case .flag:
            var v: Int32 = 0
            return mpv_get_property(handle, name, MPV_FORMAT_FLAG, &v) >= 0 ? (v != 0) : NSNull()
        case .node:
            var node = mpv_node()
            guard mpv_get_property(handle, name, MPV_FORMAT_NODE, &node) >= 0 else { return NSNull() }
            defer { mpv_free_node_contents(&node) }
            return Self.value(of: node)
        }
    }

    /// An event's property value, as JSON-ready Swift values (or NSNull).
    static func value(of property: mpv_event_property) -> Any {
        guard let data = property.data else { return NSNull() }
        switch property.format {
        case MPV_FORMAT_STRING:
            let p = data.assumingMemoryBound(to: UnsafePointer<CChar>?.self).pointee
            return p.map { String(cString: $0) } ?? NSNull()
        case MPV_FORMAT_DOUBLE: return data.assumingMemoryBound(to: Double.self).pointee
        case MPV_FORMAT_FLAG: return data.assumingMemoryBound(to: Int32.self).pointee != 0
        case MPV_FORMAT_INT64: return data.assumingMemoryBound(to: Int64.self).pointee
        case MPV_FORMAT_NODE: return value(of: data.assumingMemoryBound(to: mpv_node.self).pointee)
        default: return NSNull()
        }
    }

    static func value(of node: mpv_node) -> Any {
        switch node.format {
        case MPV_FORMAT_STRING: return node.u.string.map { String(cString: $0) } ?? NSNull()
        case MPV_FORMAT_FLAG: return node.u.flag != 0
        case MPV_FORMAT_INT64: return node.u.int64
        case MPV_FORMAT_DOUBLE: return node.u.double_
        case MPV_FORMAT_NODE_ARRAY:
            guard let list = node.u.list?.pointee else { return [Any]() }
            return (0..<Int(list.num)).map { value(of: list.values[$0]) }
        case MPV_FORMAT_NODE_MAP:
            guard let list = node.u.list?.pointee else { return [String: Any]() }
            var map = [String: Any]()
            for i in 0..<Int(list.num) {
                if let key = list.keys?[i] { map[String(cString: key)] = value(of: list.values[i]) }
            }
            return map
        default: return NSNull()
        }
    }
}
