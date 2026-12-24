import SwiftUI
import ComposeApp

/* MetroPulse — Scriptura music tools, native iOS shell around the shared
 * Compose Multiplatform UI (same design as the web app). */

@main
struct MetroPulseApp: App {
    // landscape-only shell — supportedInterfaceOrientationsFor answers
    // landscape unconditionally (see AppDelegate below)
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    init() {
        // install the crash black box BEFORE any Compose code runs
        CrashBox.install()
    }

    var body: some Scene {
        WindowGroup {
            ComposeRoot()
                .ignoresSafeArea(.all)
        }
    }
}

/* Answers UIKit's orientation query on every rotation attempt. Since
 * v1.38.3 the app is LANDSCAPE-ONLY (user request: "open in full landscape
 * screen") — the mask is unconditional landscape and the Info.plist carries
 * no portrait entries, so the app opens straight into full landscape on
 * iPhone and iPad and never rotates to portrait. (The pedals-only gate of
 * v1.38.1/v1.38.2 is gone; the framework-free kt IPA enforces the same via
 * KotlinMain.kt's MetroAppDelegate.) */
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        return true
    }

    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        return [.landscapeLeft, .landscapeRight]
    }
}

/* Tracks foreground/background so a death "while foreground-active" with no
 * captured exception can be reported as an external termination. */
struct ComposeRoot: View {
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ComposeHost()
            .onChange(of: scenePhase) { phase in
                CrashBox.stage(phase == .background ? "suspended" : "active")
            }
    }
}

struct ComposeHost: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
    }
}
