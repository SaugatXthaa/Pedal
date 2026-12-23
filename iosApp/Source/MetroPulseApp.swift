import SwiftUI
import ComposeApp

/* MetroPulse — Scriptura music tools, native iOS shell around the shared
 * Compose Multiplatform UI (same design as the web app). */

@main
struct MetroPulseApp: App {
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
