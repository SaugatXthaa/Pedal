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

/* Answers UIKit's orientation query on every rotation attempt, and forces
 * the actual rotation when the Kotlin side flips the gate (v1.39 — user:
 * "Fix the landscape to portrait for all section. Only keep landscape for
 * pedals"). The Kotlin `setLandscapeLock` writes the mp_landscape_lock
 * default and posts mp_orientation_changed; this delegate then answers
 * portrait or landscape accordingly and asks UIKit to re-evaluate, using
 * requestGeometryUpdate on iOS 16+ (the supported, crash-safe API) and the
 * legacy KVC/attemptRotationToDeviceOrientation fallback below that. The
 * framework-free kt IPA enforces the same gate via KotlinMain.kt's
 * MetroAppDelegate (it cannot force a rotation itself, so there the stage
 * renders rotated — FullscreenLandscape in TetradStage.kt). */
final class AppDelegate: NSObject, UIApplicationDelegate {
    private static let lockKey = "mp_landscape_lock"
    private static let changeNotification = Notification.Name("mp_orientation_changed")
    private var observer: NSObjectProtocol?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // the Compose engine may already have flipped the gate between the
        // process start and this delegate's launch — apply it once here
        DispatchQueue.main.async { self.applyOrientation() }
        observer = NotificationCenter.default.addObserver(
            forName: AppDelegate.changeNotification, object: nil, queue: .main
        ) { [weak self] _ in
            self?.applyOrientation()
        }
        return true
    }

    static func mask() -> UIInterfaceOrientationMask {
        UserDefaults.standard.bool(forKey: lockKey)
            ? [.landscapeLeft, .landscapeRight]
            : [.portrait]
    }

    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        return AppDelegate.mask()
    }

    /// Re-evaluate the interface orientation after the gate changed.
    private func applyOrientation() {
        let mask = AppDelegate.mask()
        if #available(iOS 16.0, *) {
            let scenes = UIApplication.shared.connectedScenes
            let windowScene = scenes
                .compactMap { $0 as? UIWindowScene }
                .first { $0.activationState == .foregroundActive }
                ?? scenes.compactMap { $0 as? UIWindowScene }.first
            windowScene?.requestGeometryUpdate(.iOS(interfaceOrientations: mask))
            windowScene?.windows.first?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        } else {
            let orientation: UIDeviceOrientation = mask == .portrait ? .portrait : .landscapeRight
            UIDevice.current.setValue(orientation.rawValue, forKey: "orientation")
            UIViewController.attemptRotationToDeviceOrientation()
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
