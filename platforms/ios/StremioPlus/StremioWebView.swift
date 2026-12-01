import SwiftUI
import WebKit
import os

/// The web view that runs Stremio's web app. Pages load through PagePatcher's own address
/// (stremioplus://web/...), which adds our scripts; everything else (addons, Stremio's API,
/// the streaming server) loads normally.
struct StremioWebView: UIViewRepresentable {
    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.setURLSchemeHandler(context.coordinator.patcher, forURLScheme: PagePatcher.scheme)
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = .default()
        // The iOS app's part of the page: which platform this is, and what it can't do.
        if let shell = Bundle.main.url(forResource: "shell", withExtension: "js"),
           let source = try? String(contentsOf: shell, encoding: .utf8) {
            config.userContentController.addUserScript(WKUserScript(source: source, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        }
        #if DEBUG
        // The page's console goes to the app's log, so it can be read from the Mac while testing.
        config.userContentController.add(context.coordinator, name: "log")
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
        #endif

        let web = WKWebView(frame: .zero, configuration: config)
        web.isOpaque = false
        web.backgroundColor = .clear
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.allowsBackForwardNavigationGestures = true
        web.navigationDelegate = context.coordinator
        #if DEBUG
        web.isInspectable = true
        #endif
        web.load(URLRequest(url: PagePatcher.home))
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        let patcher = PagePatcher()
        private let log = Logger(subsystem: "io.github.iamalisufyan.stremioplus", category: "page")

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
}
