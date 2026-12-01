import SwiftUI
import WebKit
import os

/// Stremio's web app with mpv's video behind it. Pages load through PagePatcher's own address
/// (stremioplus://web/...), which adds our scripts; everything else (addons, Stremio's API,
/// the streaming server) loads normally.
struct StremioWebView: UIViewRepresentable {
    func makeUIView(context: Context) -> ShellView { ShellView() }
    func updateUIView(_ uiView: ShellView, context: Context) {}
}

/// The app's one screen: the video view at the back, the transparent web page in front. The page
/// stays inside the safe area (clear of the notch and the home bar) except in the player, where
/// the video and its controls use the whole screen.
final class ShellView: UIView, WKNavigationDelegate, WKScriptMessageHandler {
    let video = VideoView()
    let web: WKWebView
    private let patcher = PagePatcher()
    private var bridge: ShellBridge?
    private var safeConstraints: [NSLayoutConstraint] = []
    private var fullConstraints: [NSLayoutConstraint] = []
    private var urlObservation: NSKeyValueObservation?
    private let log = Logger(subsystem: "io.github.iamalisufyan.stremioplus", category: "page")

    init() {
        let config = WKWebViewConfiguration()
        config.setURLSchemeHandler(patcher, forURLScheme: PagePatcher.scheme)
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = .default()
        // The iOS app's part of the page: the player bridge, the platform and what it can't do.
        if let shell = Bundle.main.url(forResource: "shell", withExtension: "js"),
           let source = try? String(contentsOf: shell, encoding: .utf8) {
            config.userContentController.addUserScript(WKUserScript(source: source, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        }
        web = WKWebView(frame: .zero, configuration: config)
        super.init(frame: .zero)
        backgroundColor = UIColor(named: "LaunchBackground")
        video.isHidden = true                  // shown in the player only

        #if DEBUG
        // The page's console goes to the app's log, so it can be read from the Mac while testing.
        config.userContentController.add(self, name: "log")
        config.userContentController.addUserScript(WKUserScript(source: """
            ['log', 'warn', 'error'].forEach(function (level) {
              var original = console[level];
              console[level] = function () {
                try { window.webkit.messageHandlers.log.postMessage(level + ': ' + Array.prototype.map.call(arguments, String).join(' ')); } catch (e) {}
                return original.apply(console, arguments);
              };
            });
            window.addEventListener('error', function (e) { console.error(e.message + ' @ ' + e.filename + ':' + e.lineno); });
            """, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        web.isInspectable = true
        #endif

        video.translatesAutoresizingMaskIntoConstraints = false
        addSubview(video)
        NSLayoutConstraint.activate([
            video.leadingAnchor.constraint(equalTo: leadingAnchor), video.trailingAnchor.constraint(equalTo: trailingAnchor),
            video.topAnchor.constraint(equalTo: topAnchor), video.bottomAnchor.constraint(equalTo: bottomAnchor),
        ])
        if let player = MPVPlayer(view: video) {
            let bridge = ShellBridge(player: player)
            bridge.web = web
            config.userContentController.add(bridge, name: "shell")
            self.bridge = bridge
            bridge.onFullscreen = { [weak self] on in self?.setFullscreen(on) }
        } else {
            log.error("mpv didn't start")
        }

        web.isOpaque = false
        web.backgroundColor = .clear
        web.scrollView.backgroundColor = .clear
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.allowsBackForwardNavigationGestures = true
        web.navigationDelegate = self
        web.translatesAutoresizingMaskIntoConstraints = false
        addSubview(web)
        let safe = safeAreaLayoutGuide
        safeConstraints = [
            web.leadingAnchor.constraint(equalTo: safe.leadingAnchor), web.trailingAnchor.constraint(equalTo: safe.trailingAnchor),
            web.topAnchor.constraint(equalTo: safe.topAnchor), web.bottomAnchor.constraint(equalTo: safe.bottomAnchor),
        ]
        fullConstraints = [
            web.leadingAnchor.constraint(equalTo: leadingAnchor), web.trailingAnchor.constraint(equalTo: trailingAnchor),
            web.topAnchor.constraint(equalTo: topAnchor), web.bottomAnchor.constraint(equalTo: bottomAnchor),
        ]
        NSLayoutConstraint.activate(safeConstraints)
        // Hash changes (Stremio's page moves between screens without loading a new page) update the URL too.
        urlObservation = web.observe(\.url, options: [.new]) { [weak self] web, _ in self?.updateLayout(for: web.url) }
        var start = PagePatcher.home
        #if DEBUG
        // Testing: `xcrun simctl launch <device> <bundle id> -startHash '#/detail/...'` opens that page.
        if let hash = UserDefaults.standard.string(forKey: "startHash"), let url = URL(string: PagePatcher.home.absoluteString + hash) { start = url }
        #endif
        web.load(URLRequest(url: start))
    }

    required init?(coder: NSCoder) { fatalError("not used") }

    private var inPlayer = false
    private var reportedFullscreen: Bool?

    private func updateLayout(for url: URL?) {
        inPlayer = url?.fragment?.hasPrefix("/player/") == true
        if !inPlayer && AppDelegate.orientations == .landscape { setFullscreen(false) }   // left the player
        reportFullscreen()
        guard inPlayer != fullConstraints.first?.isActive else { return }
        NSLayoutConstraint.deactivate(inPlayer ? safeConstraints : fullConstraints)
        NSLayoutConstraint.activate(inPlayer ? fullConstraints : safeConstraints)
        backgroundColor = inPlayer ? .black : UIColor(named: "LaunchBackground")
        video.isHidden = !inPlayer
    }

    /// The player already fills the screen, so on a phone "full screen" means landscape, held
    /// there (even if the phone is turned) until full screen is turned off or the player closes.
    private func setFullscreen(_ on: Bool) {
        guard let scene = window?.windowScene else { return }
        AppDelegate.orientations = on ? .landscape : .allButUpsideDown
        window?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: on ? .landscapeRight : .portrait)) { [weak self] error in
            self?.log.error("Couldn't rotate: \(error.localizedDescription, privacy: .public)")
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        reportFullscreen()
    }

    /// The player counts as full screen in landscape (turned by the button or by hand), so the
    /// page's full screen button shows the matching icon.
    private func reportFullscreen() {
        let on = inPlayer && bounds.width > bounds.height
        guard on != reportedFullscreen else { return }
        reportedFullscreen = on
        bridge?.reportFullscreen(on)
    }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        log.notice("\(String(describing: message.body), privacy: .public)")
    }

    // Only Stremio's web app runs in this app. Links to other sites open in Safari or their own app.
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url, action.targetFrame?.isMainFrame ?? true,
              url.scheme != PagePatcher.scheme, url.scheme != "about", url.scheme != "blob" else {
            return decisionHandler(.allow)
        }
        decisionHandler(.cancel)
        UIApplication.shared.open(url)
    }
}
