import SwiftUI

/// Stremio Plus for iPhone and iPad (prototype).
///
/// Shows Stremio's own web app full screen with the shared Stremio Plus page scripts
/// (the repo's web/ folder) added, the same way the Mac and Android TV apps do.
@main
struct StremioPlusApp: App {
    var body: some Scene {
        WindowGroup {
            StremioWebView()
                .ignoresSafeArea()                 // ShellView keeps the page inside the safe area itself
                .background(Color("LaunchBackground"))
                .preferredColorScheme(.dark)
        }
    }
}
