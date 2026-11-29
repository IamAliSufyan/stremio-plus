// Background watcher (run by watcher.sh from a LaunchAgent).
// Spots Stremio a few hundredths of a second after it starts. If Stremio was opened without the mod
// (from the Dock, Spotlight or Finder), it closes it right away, before its window
// appears, and opens "Stremio Plus", which starts Stremio with the mod.
// Exits when the Stremio Plus app is removed (watcher.sh then cleans up).
// Usage: stremio-watch "/Applications/Stremio Plus.app"
import Cocoa

let stremioId = "com.westbridge.stremio5-mac"
let modFlag = "--webui-url=http://127.0.0.1:11480/"
let appPath = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "/Applications/Stremio Plus.app"

// The command line a process was started with (KERN_PROCARGS2: argc, exec path, then args).
func arguments(of pid: pid_t) -> [String] {
    var mib: [Int32] = [CTL_KERN, KERN_PROCARGS2, pid]
    var size = 0
    guard sysctl(&mib, 3, nil, &size, nil, 0) == 0, size > 0 else { return [] }
    var buf = [UInt8](repeating: 0, count: size)
    guard sysctl(&mib, 3, &buf, &size, nil, 0) == 0, size > 4 else { return [] }
    let argc = buf.withUnsafeBytes { $0.load(as: Int32.self) }
    var i = 4
    while i < size && buf[i] != 0 { i += 1 }        // exec path
    while i < size && buf[i] == 0 { i += 1 }        // padding
    var args: [String] = []
    while args.count < argc && i < size {
        let start = i
        while i < size && buf[i] != 0 { i += 1 }
        args.append(String(decoding: buf[start..<i], as: UTF8.self))
        i += 1
    }
    return args
}

// Stremio starts its own streaming server (MacOS/server.js); close that too, or it keeps
// the port the mod's streaming server needs. Matches the one Stremio started, or one left
// behind (parent 1) in the last few seconds; never the mod helper's own server.
func stopStreamingServer(startedBy pid: pid_t) {
    let ps = Process()
    ps.executableURL = URL(fileURLWithPath: "/bin/ps")
    ps.arguments = ["-axo", "pid=,ppid=,etime=,command="]
    let pipe = Pipe()
    ps.standardOutput = pipe
    guard (try? ps.run()) != nil else { return }
    let out = String(decoding: pipe.fileHandleForReading.readDataToEndOfFile(), as: UTF8.self)
    ps.waitUntilExit()
    for line in out.split(separator: "\n") {
        let parts = line.split(separator: " ", maxSplits: 3, omittingEmptySubsequences: true)
        guard parts.count == 4, let child = pid_t(parts[0]), let parent = pid_t(parts[1]),
              parts[3].contains("Stremio.app/Contents/MacOS/server.js") else { continue }
        let fresh = parts[2].hasPrefix("00:0")          // running for under 10 seconds
        if parent == pid || (parent == 1 && fresh) { kill(child, SIGKILL) }
    }
}

// Stremio processes of this user: one system call for the process list, then the program
// path only for processes named Stremio.
func stremioPids() -> [pid_t] {
    var mib: [Int32] = [CTL_KERN, KERN_PROC, KERN_PROC_UID, Int32(getuid())]
    var size = 0
    guard sysctl(&mib, 4, nil, &size, nil, 0) == 0 else { return [] }
    size += 16 * MemoryLayout<kinfo_proc>.stride                      // room for new processes
    var procs = [kinfo_proc](repeating: kinfo_proc(), count: size / MemoryLayout<kinfo_proc>.stride)
    guard sysctl(&mib, 4, &procs, &size, nil, 0) == 0 else { return [] }
    var out: [pid_t] = []
    var path = [CChar](repeating: 0, count: Int(MAXPATHLEN))
    for i in 0..<(size / MemoryLayout<kinfo_proc>.stride) {
        var p = procs[i]
        let name = withUnsafeBytes(of: &p.kp_proc.p_comm) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
        guard name == "Stremio" else { continue }
        let pid = p.kp_proc.p_pid
        if proc_pidpath(pid, &path, UInt32(path.count)) > 0, String(cString: path).hasSuffix(".app/Contents/MacOS/Stremio") { out.append(pid) }
    }
    return out
}

final class Watcher: NSObject {
    var observation: NSKeyValueObservation?
    var launches: DispatchSourceProcess?
    var handled = Set<pid_t>()

    func scan() { stremioPids().forEach { check($0) } }

    func start() {
        // Stremio shows its window about 0.35 s after it starts, but macOS only reports it
        // as a running app about a second later. Apps are started by launchd (process 1),
        // so ask to be told whenever it starts something, and look for Stremio right then.
        let source = DispatchSource.makeProcessSource(identifier: 1, eventMask: .fork, queue: .main)
        source.setEventHandler { [weak self] in
            // launchd first starts a stand-in (xpcproxy) that becomes the app a little later.
            for delay in [0.02, 0.05, 0.08, 0.12, 0.16, 0.2, 0.25, 0.3, 0.35, 0.4, 0.5, 0.6, 0.8] {
                DispatchQueue.main.asyncAfter(deadline: .now() + delay) { self?.scan() }
            }
        }
        source.resume()
        launches = source
        // Backups: the running-apps report, and a slow look every 2 s.
        observation = NSWorkspace.shared.observe(\.runningApplications, options: [.initial, .new]) { [weak self] ws, _ in
            ws.runningApplications.filter { $0.bundleIdentifier == stremioId }.forEach { self?.check($0.processIdentifier) }
        }
        let slow = Timer(timeInterval: 2, repeats: true) { [weak self] _ in self?.scan() }
        RunLoop.main.add(slow, forMode: .common)
        Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { [weak self] _ in
            if !FileManager.default.fileExists(atPath: appPath) { exit(0) }   // Stremio Plus was removed
            self?.handled = self?.handled.filter { kill($0, 0) == 0 } ?? []    // forget processes that ended
        }
    }

    func check(_ pid: pid_t) {
        guard pid > 0, !handled.contains(pid) else { return }
        let args = arguments(of: pid)
        if args.isEmpty { return }                                            // not readable yet: next round
        handled.insert(pid)
        if args.contains(modFlag) { return }                                  // already has the mod
        // Stremio Plus is starting it right now: leave it alone.
        let plusId = Bundle(path: appPath)?.bundleIdentifier ?? "io.github.iamalisufyan.stremio-plus"
        if !NSRunningApplication.runningApplications(withBundleIdentifier: plusId).isEmpty { return }
        stopStreamingServer(startedBy: pid)
        kill(pid, SIGKILL)
        // Its streaming server may start a moment later: look twice more.
        for delay in [0.3, 1.5] {
            DispatchQueue.main.asyncAfter(deadline: .now() + delay) { stopStreamingServer(startedBy: pid) }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
            NSWorkspace.shared.openApplication(at: URL(fileURLWithPath: appPath), configuration: NSWorkspace.OpenConfiguration())
        }
    }
}

let app = NSApplication.shared
app.setActivationPolicy(.prohibited)   // no Dock icon, no menu bar
// Keep timers on time (no App Nap): Stremio has to be caught within a few tenths of a second.
let activity = ProcessInfo.processInfo.beginActivity(options: [.userInitiatedAllowingIdleSystemSleep, .latencyCritical],
                                                     reason: "Catch Stremio opened without the mod")
let watcher = Watcher()
watcher.start()
app.run()
