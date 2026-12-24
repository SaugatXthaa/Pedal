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
 * supported; every other screen keeps free portrait + landscape rotation.
 * The delegate ALSO performs the immediate rotation snap when the Kotlin
 * side flips the flag — the Kotlin/Native UIKit bindings expose neither
 * KVC setValue:forKey:, attemptRotationToDeviceOrientation,
 * requestGeometryUpdate nor setNeedsUpdateOfSupportedInterfaceOrientations,
 * so the snap can only be done from this Swift shell (the framework IPA).
 * The framework-free kt IPA (pure Kotlin entry) keeps the same gate via
 * KotlinMain.kt's MetroAppDelegate and rotates on the next physical tilt. */
final class AppDelegate: NSObject, UIApplicationDelegate {
    static let lockKey = "mp_landscape_lock"
    private static var lastAppliedLock = false

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // Kotlin setLandscapeLock() writes NSUserDefaults; didChange fires on
        // every defaults write, so the handler de-dupes on the lock value.
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(lockDefaultsChanged),
            name: UserDefaults.didChangeNotification,
            object: nil
        )
        Self.lastAppliedLock = UserDefaults.standard.bool(forKey: Self.lockKey)
        return true
    }

    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        if UserDefaults.standard.bool(forKey: Self.lockKey) {
            return [.landscapeLeft, .landscapeRight]
        }
        return [.portrait, .landscapeLeft, .landscapeRight]
    }

    @objc private func lockDefaultsChanged() {
        let locked = UserDefaults.standard.bool(forKey: Self.lockKey)
        guard locked != Self.lastAppliedLock else { return }
        Self.lastAppliedLock = locked
        // unlock: hand the rotation straight back to the system policy
        guard locked else { return }

        // snap into landscape immediately — classic KVC device-orientation
        // nudge: faking UIDevice.orientation makes UIKit re-run the rotation
        // decision against the delegate's (now landscape-only) mask
        UIDevice.current.setValue(UIInterfaceOrientation.landscapeRight.rawValue,
                                  forKey: "orientation")
        if #available(iOS 16.0, *) {
            // sanctioned re-evaluation trigger on the key window's root VC
            UIApplication.shared.connectedScenes
                .compactMap { $0 as? UIWindowScene }
                .flatMap { $0.windows }
                .first { $0.isKeyWindow }?
                .rootViewController?
                .setNeedsUpdateOfSupportedInterfaceOrientations()
        } else {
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
