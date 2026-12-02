import BackgroundTasks
import Foundation
import CryptoKit
import UIKit
import UniformTypeIdentifiers
import os

/// The Files app's folder picker, for the Library's "Add folder". Calls done once, with the
/// chosen folder or nil if it was cancelled.
final class FolderPicker: NSObject, UIDocumentPickerDelegate {
    let controller = UIDocumentPickerViewController(forOpeningContentTypes: [.folder])
    private var done: ((URL?) -> Void)?

    init(_ done: @escaping (URL?) -> Void) {
        self.done = done
        super.init()
        controller.delegate = self
        controller.allowsMultipleSelection = false
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) { finish(urls.first) }
    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { finish(nil) }
    private func finish(_ url: URL?) { done?(url); done = nil }
}

/// Downloads on iPhone and iPad. Answers the same /__imdb/downloads/... and /__imdb/local/...
/// requests as the Mac helper (helper/server.js) and the Android TV app (Downloads.java), so the
/// shared web/downloads.js and the Library's Local files work as they are; shell.js passes the
/// page's requests here.
///
/// Files go to the app's Documents/Downloads folder, which the Files app shows under
/// On My iPhone › Stremio Plus. Transfers run in an iOS background session: the system keeps a
/// direct link downloading while the app is in the background or closed. A torrent comes from
/// the streaming server inside this app, so it only moves while the app is running; on iOS 26 a
/// continued processing task keeps the app running after the user leaves it (see the end).
final class Downloads: NSObject, URLSessionDownloadDelegate {
    static let shared = Downloads()
    static let sessionID = "io.github.iamalisufyan.stremioplus.downloads"
    /// Set by the app delegate when iOS wakes the app for finished background transfers.
    var backgroundCompletion: (() -> Void)?

    private struct Item: Codable {
        var id, url, name, file, status, error: String
        var total, downloaded: Int64
        var speed: Int64 = 0
    }
    private struct Episode: Codable { var url, title, state: String; var downloadId: String? }
    private struct Group: Codable { var id, name, poster: String; var paused: Bool; var episodes: [Episode] }
    private struct State: Codable { var items: [Item] = []; var queue: [Group] = [] }

    private struct Failure: Error { let status: Int; let message: String }

    private let q = DispatchQueue(label: "stremioplus.downloads")
    private var state = State()
    private var lastTick: [String: (time: Date, bytes: Int64)] = [:]
    private var localFiles: [String: URL] = [:]
    private var session: URLSession!
    private let log = Logger(subsystem: "io.github.iamalisufyan.stremioplus", category: "downloads")

    let dir: URL = {
        let d = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("Downloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()
    private let support: URL = {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("downloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: d.appendingPathComponent("resume"), withIntermediateDirectories: true)
        return d
    }()
    private var stateURL: URL { support.appendingPathComponent("downloads.json") }
    private func resumeURL(_ id: String) -> URL { support.appendingPathComponent("resume/\(id)") }
    private static let dirLabel = "On My iPhone › Stremio Plus › Downloads"

    private override init() {
        super.init()
        if let data = try? Data(contentsOf: stateURL), let s = try? JSONDecoder().decode(State.self, from: data) { state = s }
        q.async { self.loadFolders() }
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionID)
        config.sessionSendsLaunchEvents = true
        config.isDiscretionary = false
        config.timeoutIntervalForResource = 7 * 24 * 3600
        let ops = OperationQueue()
        ops.underlyingQueue = q
        ops.maxConcurrentOperationCount = 1
        session = URLSession(configuration: config, delegate: self, delegateQueue: ops)
        // Downloads that were running when the app stopped carry on (iOS may still have them going).
        session.getAllTasks { tasks in
            self.q.async {
                let live = Set(tasks.compactMap { $0.taskDescription })
                for d in self.state.items where d.status == "running" && !live.contains(d.id) { self.start(d.id) }
                self.runQueue()
            }
        }
        // A torrent left running (the app was reopened, or iOS refused while it wasn't in front)
        // gets its background task once the app is in front.
        for (name, value) in [(UIApplication.protectedDataWillBecomeUnavailableNotification, true),
                              (UIApplication.protectedDataDidBecomeAvailableNotification, false)] {
            NotificationCenter.default.addObserver(forName: name, object: nil, queue: nil) { _ in
                self.q.async { self.locked = value; self.updateBackgroundTask() }
            }
        }
        NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: nil) { _ in
            self.q.async { if self.state.items.contains(where: { $0.status == "running" && self.isTorrent($0) }) { self.keepRunning() } }
        }
    }

    // MARK: - Requests from the page

    /// Handles one request; replies {"status": http status, "body": json} on the main queue.
    func handle(method: String, path: String, body: String, reply: @escaping ([String: Any]) -> Void) {
        if path.hasPrefix("/__imdb/local/add-folder") { return q.async { self.addFolder(reply) } }   // waits for the picker
        q.async {
            var status = 200
            var out: Any
            do {
                let u = URLComponents(string: "https://local" + path)
                let p = u?.path ?? ""
                let query = Dictionary((u?.queryItems ?? []).map { ($0.name, $0.value ?? "") }, uniquingKeysWith: { a, _ in a })
                if p == "/__imdb/settings" { out = self.settings() }
                else if p.hasPrefix("/__imdb/downloads/") { out = try self.downloads(String(p.dropFirst("/__imdb/downloads/".count)), query, body) }
                else if p == "/__imdb/local/for-download" { out = try self.forDownload(query["id"]) }
                else if p.hasPrefix("/__imdb/local/") { out = try self.local(String(p.dropFirst("/__imdb/local/".count)), query) }
                else { throw Failure(status: 404, message: "Not available on iPhone yet.") }
            } catch let f as Failure {
                status = f.status
                out = ["error": f.message]
            } catch {
                status = 500
                out = ["error": "Something went wrong."]
            }
            DispatchQueue.main.async { reply(["status": status, "body": out]) }
        }
    }

    private func settings() -> [String: Any] {
        ["version": PagePatcher.version, "downloadsDir": dir.path, "downloadsDirLabel": Self.dirLabel]
    }

    private func downloads(_ op: String, _ query: [String: String], _ body: String) throws -> Any {
        let id = query["id"]
        switch op {
        case "list": return list()
        case "status": return ["player": ["state": "none"], "downloads": [Any](), "queued": queuedCount()]
        case "season": return try season(body)
        case "queue-pause", "queue-resume", "queue-cancel", "queue-remove": return try queueOp(op, query["group"], query["index"])
        case "player": return ["success": true]         // only the Mac's menu bar icon uses it
        case "add": return try add(query["url"])
        case "pause": return try pause(id)
        case "resume": return try resume(id)
        case "remove": return try remove(id)
        default: throw Failure(status: 404, message: "Not available on iPhone.")
        }
    }

    private func list() -> [String: Any] {
        let items: [[String: Any]] = state.items.map { d in
            var o = json(d)
            if d.status == "finished" { o["missing"] = !FileManager.default.fileExists(atPath: dir.appendingPathComponent(d.file).path) }
            return o
        }
        var started: [String: Any] = [:]
        for g in state.queue { for e in g.episodes { if let id = e.downloadId { started[id] = ["title": e.title, "poster": g.poster] } } }
        return ["chosen": true, "dir": dir.path, "dirLabel": Self.dirLabel, "items": items, "queue": queueSummary(), "started": started]
    }

    private func json(_ d: Item) -> [String: Any] {
        let progress = d.total > 0 ? min(100.0, Double(d.downloaded) * 100 / Double(d.total)) : 0
        return ["id": d.id, "url": d.url, "name": d.name, "fileName": d.file, "status": d.status, "progress": progress,
                "downloaded": d.downloaded, "total": d.total, "speed": d.status == "running" ? d.speed : 0, "error": d.error]
    }

    private func index(_ id: String?) throws -> Int {
        guard let id, let i = state.items.firstIndex(where: { $0.id == id }) else {
            throw Failure(status: 404, message: "That download isn't in the list any more.")
        }
        return i
    }

    private func add(_ url: String?) throws -> [String: Any] {
        guard let url, url.hasPrefix("http://") || url.hasPrefix("https://"), URL(string: url) != nil else {
            throw Failure(status: 400, message: "This stream can't be downloaded.")
        }
        let id = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(16))
        let d = Item(id: id, url: url, name: "", file: fileName(url), status: "running", error: "", total: 0, downloaded: 0)
        state.items.append(d)
        save()
        start(id)
        return json(d)
    }

    private func start(_ id: String) {
        guard let i = state.items.firstIndex(where: { $0.id == id }), let url = URL(string: state.items[i].url) else { return }
        let task: URLSessionDownloadTask
        if let data = try? Data(contentsOf: resumeURL(id)) {
            task = session.downloadTask(withResumeData: data)
            try? FileManager.default.removeItem(at: resumeURL(id))
        } else {
            task = session.downloadTask(with: url)
        }
        task.taskDescription = id
        state.items[i].status = "running"
        state.items[i].error = ""
        task.resume()
        if isTorrent(state.items[i]) { keepRunning() }
    }

    private func withTask(_ id: String, _ body: @escaping (URLSessionDownloadTask) -> Void) {
        session.getAllTasks { tasks in
            if let t = tasks.first(where: { $0.taskDescription == id }) as? URLSessionDownloadTask { body(t) }
        }
    }

    private func pause(_ id: String?) throws -> [String: Any] {
        let i = try index(id)
        guard state.items[i].status == "running" else { return ["success": true] }
        state.items[i].status = "paused"
        state.items[i].speed = 0
        let did = state.items[i].id
        withTask(did) { task in
            task.cancel(byProducingResumeData: { data in
                if let data { try? data.write(to: self.resumeURL(did)) }
            })
        }
        save()
        return ["success": true]
    }

    private func resume(_ id: String?) throws -> [String: Any] {
        let i = try index(id)
        if state.items[i].status == "running" || state.items[i].status == "finished" { return ["success": true] }
        start(state.items[i].id)
        save()
        return ["success": true]
    }

    /// Stops the download (if it's running), deletes its file and forgets it.
    private func remove(_ id: String?) throws -> [String: Any] {
        let i = try index(id)
        let d = state.items.remove(at: i)
        withTask(d.id) { $0.cancel() }
        try? FileManager.default.removeItem(at: resumeURL(d.id))
        if d.status == "finished" { try? FileManager.default.removeItem(at: dir.appendingPathComponent(d.file)) }
        save()
        runQueue()
        return ["success": true]
    }

    private func forDownload(_ id: String?) throws -> [String: Any] {
        let d = state.items[try index(id)]
        let file = dir.appendingPathComponent(d.file)
        guard d.status == "finished", FileManager.default.fileExists(atPath: file.path) else {
            throw Failure(status: 404, message: "Couldn't find the file: it was moved or deleted.")
        }
        return ["url": file.absoluteString, "name": d.file]
    }

    // MARK: - Transfers (URLSession delegate, on q)

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let id = downloadTask.taskDescription, let i = state.items.firstIndex(where: { $0.id == id }) else { return }
        state.items[i].downloaded = totalBytesWritten
        if totalBytesExpectedToWrite > 0 { state.items[i].total = totalBytesExpectedToWrite }
        let now = Date()
        if let last = lastTick[id] {
            let dt = now.timeIntervalSince(last.time)
            if dt >= 1 {
                state.items[i].speed = Int64(Double(totalBytesWritten - last.bytes) / dt)
                lastTick[id] = (now, totalBytesWritten)
            }
        } else {
            lastTick[id] = (now, totalBytesWritten)
        }
        updateBackgroundTask()
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let id = downloadTask.taskDescription, let i = state.items.firstIndex(where: { $0.id == id }) else { return }
        if let http = downloadTask.response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            fail(i, "The server answered with an error (\(http.statusCode)).")
            return
        }
        // The file has to be moved before this method returns: iOS deletes it afterwards.
        var name = state.items[i].file
        if name == "Video.mp4" {
            // The streaming server may not have known the torrent yet when the download started.
            let again = fileName(state.items[i].url)
            name = again != "Video.mp4" ? again : downloadTask.response?.suggestedFilename.map(safe) ?? name
        }
        let dest = unique(name)
        do {
            try FileManager.default.moveItem(at: location, to: dest)
        } catch {
            fail(i, "Couldn't save the video: \(error.localizedDescription)")
            return
        }
        let size = ((try? FileManager.default.attributesOfItem(atPath: dest.path))?[.size] as? Int64) ?? state.items[i].downloaded
        state.items[i].file = dest.lastPathComponent
        state.items[i].status = "finished"
        state.items[i].downloaded = size
        state.items[i].total = size
        state.items[i].speed = 0
        lastTick[id] = nil
        save()
        runQueue()
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let id = task.taskDescription, let i = state.items.firstIndex(where: { $0.id == id }) else { return }
        let ns = error as NSError
        // A lost connection leaves resume data: keep it, so Resume carries on where it stopped.
        if let data = ns.userInfo[NSURLSessionDownloadTaskResumeData] as? Data { try? data.write(to: resumeURL(id)) }
        if ns.code == NSURLErrorCancelled { return }           // paused or removed by the user
        fail(i, ns.code == NSURLErrorCannotConnectToHost && state.items[i].url.contains("127.0.0.1")
             ? "The streaming server stopped. Open the app and press Resume." : "The download stopped. Press Resume to try again.")
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        DispatchQueue.main.async {
            self.backgroundCompletion?()
            self.backgroundCompletion = nil
        }
    }

    private func fail(_ i: Int, _ message: String) {
        log.error("Download \(self.state.items[i].id, privacy: .public) failed: \(message, privacy: .public)")
        state.items[i].status = "error"
        state.items[i].error = message
        state.items[i].speed = 0
        save()
        runQueue()
    }

    // MARK: - File names

    /// The video's file name: for a torrent, from Stremio's server; otherwise from the link.
    private func fileName(_ url: String) -> String {
        guard let u = URL(string: url) else { return "Video.mp4" }
        let parts = u.path.split(separator: "/").map(String.init)
        if parts.count >= 2, parts[0].count == 40, parts[0].allSatisfy(\.isHexDigit), let idx = Int(parts[1]),
           let host = u.host, let stats = URL(string: "\(u.scheme ?? "http")://\(host)\(u.port.map { ":\($0)" } ?? "")/\(parts[0])/stats.json") {
            let sem = DispatchSemaphore(value: 0)
            var name: String?
            URLSession.shared.dataTask(with: stats) { data, _, _ in
                defer { sem.signal() }
                guard let data, let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let files = o["files"] as? [[String: Any]], !files.isEmpty else { return }
                // -1 is what Stremio's player links use: the torrent's largest file.
                let file = idx < 0 ? files.max { ($0["length"] as? Double ?? 0) < ($1["length"] as? Double ?? 0) } : (idx < files.count ? files[idx] : nil)
                name = file?["name"] as? String
            }.resume()
            _ = sem.wait(timeout: .now() + 8)
            if let name, !name.isEmpty { return safe(name) }
        }
        let last = u.lastPathComponent.removingPercentEncoding ?? u.lastPathComponent
        if last.range(of: #"\.[A-Za-z0-9]{2,4}$"#, options: .regularExpression) != nil { return safe(last) }
        return "Video.mp4"
    }

    private func safe(_ name: String) -> String {
        let s = name.replacingOccurrences(of: #"[\\/:*?"<>|\x00-\x1f]"#, with: "_", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        return s.isEmpty || s.hasPrefix(".") ? "Video" + s : s
    }

    /// "Name.mp4", or "Name (2).mp4" if that's taken.
    private func unique(_ name: String) -> URL {
        let ext = (name as NSString).pathExtension, stem = (name as NSString).deletingPathExtension
        var f = dir.appendingPathComponent(name)
        var n = 2
        while FileManager.default.fileExists(atPath: f.path) {
            f = dir.appendingPathComponent(ext.isEmpty ? "\(stem) (\(n))" : "\(stem) (\(n)).\(ext)")
            n += 1
        }
        return f
    }

    // MARK: - Season queue: every episode queued, downloaded one at a time, in order

    private func season(_ body: String) throws -> [String: Any] {
        let b = (try? JSONSerialization.jsonObject(with: Data(body.utf8))) as? [String: Any] ?? [:]
        let eps: [Episode] = (b["episodes"] as? [[String: Any]] ?? []).compactMap { e in
            guard let url = e["url"] as? String, url.hasPrefix("http") else { return nil }
            return Episode(url: url, title: String((e["title"] as? String ?? "Episode").prefix(200)), state: "queued", downloadId: nil)
        }
        if eps.isEmpty { throw Failure(status: 400, message: "No episodes to download.") }
        let poster = b["poster"] as? String ?? ""
        state.queue.append(Group(id: String(Int(Date().timeIntervalSince1970 * 1000), radix: 36),
                                 name: String((b["name"] as? String ?? "Season").prefix(200)),
                                 poster: poster.hasPrefix("http") ? poster : "", paused: false, episodes: eps))
        save()
        runQueue()
        return ["queued": eps.count]
    }

    private func queueOp(_ op: String, _ group: String?, _ index: String?) throws -> [String: Any] {
        guard let g = state.queue.firstIndex(where: { $0.id == group }) else { throw Failure(status: 404, message: "That season is no longer queued.") }
        switch op {
        case "queue-pause": state.queue[g].paused = true
        case "queue-resume": state.queue[g].paused = false
        case "queue-cancel":   // drop the episodes still waiting; the one downloading now keeps its own row
            for e in state.queue[g].episodes.indices where state.queue[g].episodes[e].state == "queued" { state.queue[g].episodes[e].state = "skipped" }
        default:
            if let i = index.flatMap(Int.init), state.queue[g].episodes.indices.contains(i), state.queue[g].episodes[i].state == "queued" {
                state.queue[g].episodes[i].state = "skipped"
            }
        }
        save()
        runQueue()
        return ["success": true]
    }

    /// Starts the next queued episode when no episode the queue started is still running or paused.
    private func runQueue() {
        var active = false
        for g in state.queue.indices {
            for e in state.queue[g].episodes.indices where state.queue[g].episodes[e].state == "started" {
                let d = state.items.first { $0.id == state.queue[g].episodes[e].downloadId }
                if let d, d.status == "running" || d.status == "paused" { active = true } else { state.queue[g].episodes[e].state = "done" }
            }
        }
        if !active {
            outer: for g in state.queue.indices where !state.queue[g].paused {
                guard let e = state.queue[g].episodes.firstIndex(where: { $0.state == "queued" }) else { continue }
                let url = state.queue[g].episodes[e].url
                if let existing = state.items.first(where: { $0.url == url && $0.status != "error" }) {
                    state.queue[g].episodes[e].downloadId = existing.id
                    state.queue[g].episodes[e].state = "started"
                } else if let added = try? add(url), let id = added["id"] as? String {
                    state.queue[g].episodes[e].downloadId = id
                    state.queue[g].episodes[e].state = "started"
                } else {
                    state.queue[g].episodes[e].state = "skipped"
                }
                break outer
            }
        }
        // Seasons with nothing left to download leave the list.
        state.queue.removeAll { g in !g.episodes.contains { $0.state == "queued" || $0.state == "started" } }
        save()
    }

    private func queuedCount() -> Int {
        state.queue.filter { !$0.paused }.reduce(0) { $0 + $1.episodes.filter { $0.state == "queued" }.count }
    }

    private func queueSummary() -> [[String: Any]] {
        state.queue.map { g in
            let waiting: [[String: Any]] = g.episodes.enumerated().compactMap { i, e in
                e.state == "queued" ? ["i": i, "title": e.title, "state": e.state] : nil
            }
            return ["id": g.id, "name": g.name, "poster": g.poster, "paused": g.paused, "total": g.episodes.count,
                    "done": g.episodes.filter { $0.state == "done" }.count, "queued": waiting]
        }
    }

    // MARK: - The Library's Local files: the Downloads folder and the folders added with "Add folder"

    private static let videoExt: Set<String> = ["mp4", "m4v", "mkv", "webm", "mov", "avi", "wmv", "flv", "ts", "m2ts", "mpg", "mpeg", "ogv", "3gp"]

    /// A folder chosen in the Files picker (anywhere: On My iPhone, iCloud Drive, a USB drive).
    /// iOS only lets the app read it through the bookmark saved when it was chosen.
    private struct Folder: Codable { var path, name: String; var bookmark: Data }
    private var folders: [Folder] = []
    private var openFolders: [String: URL] = [:]           // path -> the folder, readable while the app runs
    private var foldersURL: URL { support.appendingPathComponent("folders.json") }
    private var picking: FolderPicker?

    private func local(_ op: String, _ query: [String: String]) throws -> Any {
        switch op {
        case "list": return localList()
        case "delete": return try deleteLocal(query["id"])
        case "remove-folder": return removeFolder(query["path"] ?? "")
        default: throw Failure(status: 404, message: "Not available on iPhone.")
        }
    }

    /// Opens the folders added before, so their videos can be listed and played.
    private func loadFolders() {
        if let data = try? Data(contentsOf: foldersURL), let f = try? JSONDecoder().decode([Folder].self, from: data) { folders = f }
        for (i, f) in folders.enumerated() {
            var stale = false
            guard let url = try? URL(resolvingBookmarkData: f.bookmark, options: [], relativeTo: nil, bookmarkDataIsStale: &stale) else { continue }
            _ = url.startAccessingSecurityScopedResource()
            openFolders[f.path] = url
            if stale, let fresh = try? url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil) {
                folders[i].bookmark = fresh
            }
        }
        saveFolders()
    }

    private func saveFolders() {
        if let data = try? JSONEncoder().encode(folders) { try? data.write(to: foldersURL, options: .atomic) }
    }

    /// "Add folder": shows the Files folder picker, then adds the chosen folder (replies when done).
    private func addFolder(_ reply: @escaping ([String: Any]) -> Void) {
        DispatchQueue.main.async {
            guard self.picking == nil, let top = Self.topController() else {
                return reply(["status": 409, "body": ["error": "The folder picker is already open."]])
            }
            let picker = FolderPicker { url in
                self.picking = nil                             // on the main queue, like where it's set
                self.q.async {
                    guard let url else { return DispatchQueue.main.async { reply(["status": 200, "body": ["cancelled": true]]) } }
                    var out: [String: Any] = ["success": true], status = 200
                    _ = url.startAccessingSecurityScopedResource()
                    if let bookmark = try? url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil) {
                        if url.standardizedFileURL.path != self.dir.standardizedFileURL.path {
                            self.folders.removeAll { $0.path == url.path }
                            self.folders.append(Folder(path: url.path, name: url.lastPathComponent, bookmark: bookmark))
                            self.openFolders[url.path] = url
                            self.saveFolders()
                        }
                    } else {
                        url.stopAccessingSecurityScopedResource()
                        status = 500
                        out = ["error": "Couldn't open that folder."]
                    }
                    DispatchQueue.main.async { reply(["status": status, "body": out]) }
                }
            }
            self.picking = picker
            top.present(picker.controller, animated: true)
        }
    }

    private func removeFolder(_ path: String) -> [String: Any] {
        openFolders.removeValue(forKey: path)?.stopAccessingSecurityScopedResource()
        folders.removeAll { $0.path == path }
        saveFolders()
        return ["success": true]
    }

    private static func topController() -> UIViewController? {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first { $0.activationState == .foregroundActive }
            ?? UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        var top = scene?.windows.first { $0.isKeyWindow }?.rootViewController ?? scene?.windows.first?.rootViewController
        while let shown = top?.presentedViewController { top = shown }
        return top
    }

    private func localList() -> [String: Any] {
        let unfinished = Set(state.items.filter { $0.status != "finished" }.map { $0.file })
        var files: [[String: Any]] = []
        localFiles = [:]
        let keys: [URLResourceKey] = [.fileSizeKey, .contentModificationDateKey, .isRegularFileKey]
        var list: [[String: Any]] = [["path": dir.path, "downloads": true, "name": "Downloads", "missing": false]]
        var roots: [(url: URL, path: String, downloads: Bool)] = [(dir, dir.path, true)]
        for f in folders {
            let url = openFolders[f.path]
            let missing = url.map { !FileManager.default.fileExists(atPath: $0.path) } ?? true
            list.append(["path": f.path, "downloads": false, "name": f.name, "missing": missing])
            if let url, !missing { roots.append((url, f.path, false)) }
        }
        for root in roots {
            guard let e = FileManager.default.enumerator(at: root.url, includingPropertiesForKeys: keys, options: [.skipsHiddenFiles]) else { continue }
            for case let f as URL in e where Self.videoExt.contains(f.pathExtension.lowercased()) {
                guard files.count < 5000, let v = try? f.resourceValues(forKeys: Set(keys)), v.isRegularFile == true,
                      let size = v.fileSize, size > 0, !(root.downloads && unfinished.contains(f.lastPathComponent)) else { continue }
                let id = SHA256.hash(data: Data(f.path.utf8)).prefix(8).map { String(format: "%02x", $0) }.joined()
                localFiles[id] = f
                let parent = f.deletingLastPathComponent().path, base = root.url.path
                let sub = parent.count > base.count && parent.hasPrefix(base) ? String(parent.dropFirst(base.count + 1)) : ""
                files.append(["id": id, "name": f.lastPathComponent, "folder": root.path, "sub": sub, "size": size,
                              "mtime": Int64((v.contentModificationDate ?? Date()).timeIntervalSince1970 * 1000), "url": f.absoluteString])
            }
        }
        return ["folders": list, "files": files]
    }

    /// Deletes a video for good (the page asks first), and its finished download.
    private func deleteLocal(_ id: String?) throws -> [String: Any] {
        if id.flatMap({ localFiles[$0] }) == nil { _ = localList() }
        guard let id, let f = localFiles[id], FileManager.default.fileExists(atPath: f.path) else {
            throw Failure(status: 404, message: "This video was already moved or deleted.")
        }
        do { try FileManager.default.removeItem(at: f) } catch { throw Failure(status: 500, message: "Couldn't delete the video.") }
        localFiles[id] = nil
        state.items.removeAll { $0.status == "finished" && $0.file == f.lastPathComponent }
        save()
        return ["success": true]
    }

    private func save() {
        if let data = try? JSONEncoder().encode(state) { try? data.write(to: stateURL, options: .atomic) }
        updateBackgroundTask()
    }

    // MARK: - Torrents after leaving the app (iOS 26, on q)

    // A torrent download reads from the streaming server inside this app, so iOS suspending the
    // app stops it. A continued processing task, started while the user is in the app, keeps the
    // app running after they leave it; iOS shows its progress (and a stop button) on the Lock
    // Screen and in the Dynamic Island. Swiping the app away still stops it.
    private static let taskPrefix = "io.github.iamalisufyan.stremioplus.torrent."   // Info.plist: ...torrent.*
    private var bgTask: AnyObject?          // the running BGContinuedProcessingTask
    private var bgAsking = false
    private var bgShown = ""
    private var bgShownAt = Date.distantPast
    private var locked = false              // the phone is locked (its files are locked too)

    private func isTorrent(_ d: Item) -> Bool { URL(string: d.url)?.host == "127.0.0.1" }

    /// Asks iOS for a task, unless one is running or being asked for. Only works while the app is
    /// in front, which is when the user starts or resumes a download.
    private func keepRunning() {
        guard #available(iOS 26, *), bgTask == nil, !bgAsking else { return }
        bgAsking = true
        let id = Self.taskPrefix + UUID().uuidString
        DispatchQueue.main.async {
            let registered = BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: nil) { task in
                guard let task = task as? BGContinuedProcessingTask else { return task.setTaskCompleted(success: false) }
                self.q.async { self.began(task) }
            }
            let request = BGContinuedProcessingTaskRequest(identifier: id, title: "Downloading", subtitle: "Starting")
            request.strategy = .fail
            do {
                guard registered else { throw Failure(status: 500, message: "not registered") }
                try BGTaskScheduler.shared.submit(request)
            } catch {
                self.log.error("No background task for torrents: \(String(describing: error), privacy: .public)")
                self.q.async { self.bgAsking = false }
            }
        }
    }

    @available(iOS 26, *)
    private func began(_ task: BGContinuedProcessingTask) {
        bgAsking = false
        bgTask = task
        bgShown = ""
        task.progress.totalUnitCount = 1000
        task.expirationHandler = { self.q.async { self.expired(task) } }
        updateBackgroundTask()
    }

    /// iOS ended the task, or the user pressed its stop button: pause the torrents (Resume carries
    /// on later) rather than let them fail when the app is suspended.
    @available(iOS 26, *)
    private func expired(_ task: BGContinuedProcessingTask) {
        guard bgTask === task else { return }
        bgTask = nil
        for d in state.items where d.status == "running" && isTorrent(d) { _ = try? pause(d.id) }
        task.setTaskCompleted(success: false)
    }

    /// Shows the torrents' progress on the task, and ends it when none is left to download.
    private func updateBackgroundTask() {
        guard #available(iOS 26, *), let task = bgTask as? BGContinuedProcessingTask else { return }
        let running = state.items.filter { $0.status == "running" && isTorrent($0) }
        if running.isEmpty && queuedCount() == 0 {
            bgTask = nil
            task.setTaskCompleted(success: !state.items.contains { $0.status == "error" && isTorrent($0) })
            return
        }
        guard !running.isEmpty else { return }       // between two episodes of a season
        let total = running.reduce(Int64(0)) { $0 + $1.total }, done = running.reduce(Int64(0)) { $0 + $1.downloaded }
        if total > 0 { task.progress.completedUnitCount = min(1000, done * 1000 / total) }
        // The bar shows the progress. While the phone is unlocked the text changes only when the
        // videos or the size do, since each new text opens the Dynamic Island wide again. While it's
        // locked, the Lock Screen card also shows what's downloaded and the speed.
        let title = running.count == 1 ? running[0].file : "\(running.count) videos"
        let size = { ByteCountFormatter.string(fromByteCount: $0, countStyle: .file) }
        var subtitle = total > 0 ? size(total) : "Starting"
        if locked {
            let speed = running.reduce(Int64(0)) { $0 + $1.speed }
            subtitle = (total > 0 ? "\(size(done)) of \(size(total))" : size(done)) + " · \(size(speed))/s"
            if Date().timeIntervalSince(bgShownAt) < 2 { return }
        }
        if title + subtitle != bgShown {
            bgShown = title + subtitle
            bgShownAt = Date()
            task.updateTitle(title, subtitle: subtitle)
        }
    }
}
