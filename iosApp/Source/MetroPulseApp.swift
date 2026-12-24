import SwiftUI
import ComposeApp

/* MetroPulse — Scriptura music tools, native iOS shell around the shared
 * Compose Multiplatform UI (same design as the web app). */

@main
struct MetroPulseApp: App {
    // landscape gate — the pedalboard is the ONLY landscape screen; the
    // flag is written from the shared Kotlin code (setLandscapeLock)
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

/* Answers UIKit's orientation query on every rotation attempt: when the
 * pedalboard is open (Kotlin setLandscapeLock(true)) only landscape is
 * supported; every other screen keeps free portrait + landscape rotation. */
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        if UserDefaults.standard.bool(forKey: "mp_landscape_lock") {
            return [.landscapeLeft, .landscapeRight]
        }
        return [.portrait, .landscapeLeft, .landscapeRight]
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
