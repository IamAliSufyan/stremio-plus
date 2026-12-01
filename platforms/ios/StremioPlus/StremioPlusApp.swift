import SwiftUI

/// Stremio Plus for iPhone and iPad (prototype).
///
/// Shows Stremio's own web app full screen with the shared Stremio Plus page scripts
/// (the repo's web/ folder) added, the same way the Mac and Android TV apps do.
@main
struct StremioPlusApp: App {
    @UIApplicationDelegateAdaptor private var appDelegate: AppDelegate

    init() {
        StreamingServer.start()                    // Stremio's own streaming server, on the phone
        _ = Downloads.shared                       // reconnects to downloads iOS kept going
    }

    var body: some Scene {
        WindowGroup {
            StremioWebView()
                .ignoresSafeArea()                 // ShellView keeps the page inside the safe area itself
                .background(Color("LaunchBackground"))
                .preferredColorScheme(.dark)
        }
    }
}

/// iOS wakes the app when background downloads finish; Downloads saves the files and then
/// calls the handler so iOS can update the app switcher snapshot and suspend it again.
final class AppDelegate: NSObject, UIApplicationDelegate {
    /// Landscape only while the player is full screen (ShellView); otherwise any way up but upside down.
    static var orientations: UIInterfaceOrientationMask = .allButUpsideDown

    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        Self.orientations
    }

    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        guard identifier == Downloads.sessionID else { return completionHandler() }
        Downloads.shared.backgroundCompletion = completionHandler
    }
}
