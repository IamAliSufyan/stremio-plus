import Foundation
import CryptoKit
import NodeMobile
import os

/// Stremio's own streaming server (server.js) running on the phone, at 127.0.0.1:11470 like in
/// Stremio's apps, so torrents play without a computer. It runs in nodejs-mobile (Node as a
/// library in this app).
///
/// server.js is Stremio's own file, so the app doesn't ship it: it downloads it from Stremio on
/// first run (and checks it against a known checksum), then keeps it in Application Support.
enum StreamingServer {
    static let version = "4.21.0"
    private static let url = URL(string: "https://dl.strem.io/server/v\(version)/desktop/server.js")!
    private static let sha256 = "82175d7982bce864df071df93b4b3d567a401e65881a8ac579d7db0ce71dafd7"
    private static let log = Logger(subsystem: "io.github.iamalisufyan.stremioplus", category: "server")
    private static var started = false

    private static var supportDir: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("streaming-server", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }
    private static var scriptURL: URL { supportDir.appendingPathComponent("server-\(version).js") }
    static var logURL: URL { supportDir.appendingPathComponent("server.log") }

    /// Starts the server once per app run, downloading server.js first if needed. Node can't be
    /// restarted inside a running app, so a second call does nothing.
    static func start() {
        guard !started else { return }
        started = true
        if FileManager.default.fileExists(atPath: scriptURL.path) { return run() }
        log.notice("Downloading Stremio's streaming server \(version, privacy: .public)")
        URLSession.shared.downloadTask(with: url) { file, response, error in
            guard let file, (response as? HTTPURLResponse)?.statusCode == 200, let data = try? Data(contentsOf: file) else {
                log.error("Couldn't download server.js: \(error?.localizedDescription ?? "bad response", privacy: .public)")
                started = false                   // try again on the next launch
                return
            }
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            guard digest == sha256 else {
                log.error("server.js checksum doesn't match (\(digest, privacy: .public)); not running it")
                started = false
                return
            }
            do { try data.write(to: scriptURL, options: .atomic) } catch {
                log.error("Couldn't save server.js: \(error.localizedDescription, privacy: .public)")
                started = false
                return
            }
            run()
        }.resume()
    }

    private static func run() {
        let thread = Thread { runNode() }
        thread.name = "stremio-streaming-server"
        thread.stackSize = 8 * 1024 * 1024        // Node needs a big stack
        thread.qualityOfService = .userInitiated
        thread.start()
    }

    private static func runNode() {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        let data = caches.appendingPathComponent("stremio-server", isDirectory: true)
        try? FileManager.default.createDirectory(at: data, withIntermediateDirectories: true)
        // The server keeps its settings and torrent cache under HOME / APP_PATH.
        setenv("HOME", caches.path, 1)
        setenv("APP_PATH", data.path, 1)
        setenv("NO_CORS", "1", 1)
        // Inside an iOS app Node can't start other programs, and multicast doesn't work, so turn
        // off what needs them (as Stremio's own mobile apps do): casting discovery, the HTTPS
        // endpoint and the ffmpeg transcoder. mpv plays the original file, so no transcoding is needed.
        setenv("CASTING_DISABLED", "1", 1)
        setenv("NO_HTTPS_SERVER", "1", 1)
        setenv("HLS_V2_DISABLED", "1", 1)
        setenv("UV_THREADPOOL_SIZE", "16", 1)     // tracker lookups and disk work share this pool
        FileManager.default.changeCurrentDirectoryPath(caches.path)

        // nodejs-mobile doesn't show Node's console, so it goes to a log file (kept short).
        let preload = supportDir.appendingPathComponent("preload.js")
        let preloadJS = """
            var fs = require('fs'), LOG = \(jsString(logURL.path));
            try { if (fs.statSync(LOG).size > 200000) fs.writeFileSync(LOG, ''); } catch (e) {}
            function w(level, args) {
              try { fs.appendFileSync(LOG, new Date().toISOString() + ' ' + level + ' ' + Array.prototype.map.call(args, String).join(' ') + '\\n'); } catch (e) {}
            }
            ['log', 'info', 'warn', 'error'].forEach(function (l) { console[l] = function () { w(l, arguments); }; });
            process.on('uncaughtException', function (e) { w('uncaught', [e && e.stack || e]); });
            process.on('unhandledRejection', function (e) { w('rejection', [e && e.stack || e]); });
            """
        try? preloadJS.write(to: preload, atomically: true, encoding: .utf8)

        log.notice("Starting Stremio's streaming server")
        var argv: [UnsafeMutablePointer<CChar>?] = [strdup("node"), strdup("-r"), strdup(preload.path), strdup(scriptURL.path), nil]
        let code = node_start(4, &argv)
        log.error("Streaming server stopped (\(code))")
    }

    private static func jsString(_ s: String) -> String {
        let data = (try? JSONSerialization.data(withJSONObject: [s])) ?? Data("[\"\"]".utf8)
        return String(String(decoding: data, as: UTF8.self).dropFirst().dropLast())
    }
}
