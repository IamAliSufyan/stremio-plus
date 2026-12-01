import Foundation
import WebKit

/// Serves Stremio's web app (web.stremio.com) at the app's own address, stremioplus://web/,
/// and adds the shared page scripts on the way, like helper/server.js on the Mac and
/// PagePatcher.java on Android TV: index.html gets our scripts at the top of its head,
/// Stremio's worker.js gets worker-hook.js in front, and the page's /__imdb/... calls are
/// answered here (only what iOS supports so far).
///
/// iOS lets an app answer requests only for its own scheme, not for https addresses, which
/// is why the page runs at stremioplus://web/ instead of https://web.stremio.com/.
final class PagePatcher: NSObject, WKURLSchemeHandler {
    static let scheme = "stremioplus"
    static let home = URL(string: "\(scheme)://web/")!
    static let upstream = "https://web.stremio.com"

    static let version: String = {
        let v = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
        return "\(v) (iOS prototype)"
    }()
    private let session = URLSession(configuration: .default)
    private var stopped = Set<ObjectIdentifier>()
    private let lock = NSLock()

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url else { return }
        let path = url.path.isEmpty ? "/" : url.path

        switch path {
        case "/__imdb/mod.js":
            return reply(task, url, "application/javascript", script("mod") + "\n" + script("downloads") + "\n" + script("features"))
        case "/__imdb/carry-login":
            return reply(task, url, "application/json", #"{"items":null}"#)
        default: break
        }
        if path == "/__imdb/settings" || path.hasPrefix("/__imdb/downloads/") || path.hasPrefix("/__imdb/local/") {
            let body = Self.body(of: task.request)
            let full = path + (url.query.map { "?" + $0 } ?? "")
            return Downloads.shared.handle(method: task.request.httpMethod ?? "GET", path: full, body: body) { [weak self] r in
                guard let self, let status = r["status"] as? Int, let data = try? JSONSerialization.data(withJSONObject: r["body"] ?? [:]) else { return }
                self.reply(task, url, "application/json", data, status: status)
            }
        }
        if path.hasPrefix("/__imdb/") {
            return reply(task, url, "application/json", #"{"error":"Not available on iOS yet."}"#, status: 503)
        }
        // No service worker: it would cache the page and serve it without our scripts.
        if path.hasSuffix("service-worker.js") || path.hasSuffix("/sw.js") {
            return reply(task, url, "text/plain", "", status: 404)
        }

        var request = URLRequest(url: URL(string: Self.upstream + path + (url.query.map { "?" + $0 } ?? ""))!)
        request.httpMethod = task.request.httpMethod ?? "GET"
        request.httpBody = task.request.httpBody
        if let lang = task.request.value(forHTTPHeaderField: "Accept-Language") {
            request.setValue(lang, forHTTPHeaderField: "Accept-Language")
        }
        session.dataTask(with: request) { [weak self] data, response, error in
            guard let self else { return }
            guard var data, let http = response as? HTTPURLResponse else {
                return self.fail(task, error ?? URLError(.badServerResponse))
            }
            var type = http.value(forHTTPHeaderField: "Content-Type") ?? "application/octet-stream"
            if path == "/" || path == "/index.html" {
                var html = String(decoding: data, as: UTF8.self)
                if let head = html.range(of: "<head>") {
                    html.replaceSubrange(head, with: #"<head><script src="/__imdb/mod.js"></script>"#)
                }
                data = Data(html.utf8)
                type = "text/html; charset=utf-8"
            } else if path.hasSuffix("/scripts/worker.js") {
                data = Data((self.script("worker-hook") + "\n").utf8) + data
            }
            self.reply(task, url, type, data, status: http.statusCode)
        }.resume()
    }

    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {
        lock.lock(); stopped.insert(ObjectIdentifier(task)); lock.unlock()
    }

    // MARK: - Helpers

    /// A shared page script from the repo's web/ folder, bundled into the app.
    private func script(_ name: String) -> String {
        guard let url = Bundle.main.url(forResource: name, withExtension: "js", subdirectory: "web"),
              let text = try? String(contentsOf: url, encoding: .utf8) else { return "" }
        return text
    }

    private func reply(_ task: WKURLSchemeTask, _ url: URL, _ type: String, _ body: String, status: Int = 200) {
        reply(task, url, type, Data(body.utf8), status: status)
    }

    private func reply(_ task: WKURLSchemeTask, _ url: URL, _ type: String, _ body: Data, status: Int) {
        let headers = ["Content-Type": type, "Cache-Control": "no-store", "Content-Length": String(body.count)]
        let response = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!
        DispatchQueue.main.async {
            guard self.isLive(task) else { return }
            task.didReceive(response)
            task.didReceive(body)
            task.didFinish()
        }
    }

    private func fail(_ task: WKURLSchemeTask, _ error: Error) {
        DispatchQueue.main.async { if self.isLive(task) { task.didFailWithError(error) } }
    }

    /// WebKit crashes the app if a stopped task is answered.
    private func isLive(_ task: WKURLSchemeTask) -> Bool {
        lock.lock(); defer { lock.unlock() }
        return stopped.remove(ObjectIdentifier(task)) == nil
    }

    /// A request's body: WebKit passes a fetch() body to scheme handlers as a stream.
    private static func body(of request: URLRequest) -> String {
        if let data = request.httpBody { return String(decoding: data, as: UTF8.self) }
        guard let stream = request.httpBodyStream else { return "" }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 16384)
        while data.count < 4_000_000 {
            let n = stream.read(&buffer, maxLength: buffer.count)
            if n <= 0 { break }
            data.append(buffer, count: n)
        }
        return String(decoding: data, as: UTF8.self)
    }
}
