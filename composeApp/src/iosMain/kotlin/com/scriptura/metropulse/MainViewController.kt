package com.scriptura.metropulse

import androidx.compose.ui.window.ComposeUIViewController
import com.scriptura.metropulse.core.CrashBox
import com.scriptura.metropulse.core.LANDSCAPE_LOCK_KEY
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

/* iOS entry point — hosts the shared Compose UI. The dynamic Kotlin framework
 * exposes this via MainViewControllerKt.MainViewController(); the Swift app embeds it. */
fun MainViewController(): UIViewController {
    // before anything else can throw: persist uncaught Kotlin exceptions to
    // NSUserDefaults (Swift already handles ObjC NSExceptions)
    CrashBox.install()
    /* v1.39.3 cold-launch fix: the landscape flag persists in NSUserDefaults —
     * a process killed while the pedal stage was up relaunched with
     * supportedInterfaceOrientationsFor answering LANDSCAPE, opening the
     * DAILY tab sideways (on the kt IPA — no Swift shell — it stayed that
     * way until the device was physically rotated). Every launch now starts
     * portrait; App()'s LaunchedEffect(tab) re-asserts the correct value the
     * moment composition begins. This runs BEFORE the Swift shell's launch
     * applyOrientation() read, so both IPA variants are covered. */
    runCatching {
        NSUserDefaults.standardUserDefaults.removeObjectForKey(LANDSCAPE_LOCK_KEY)
    }
    return ComposeUIViewController(
        configure = {
            // Prevents Compose Multiplatform from calling abort() when NSBundle.mainBundle
            // is spoofed by container environments like LiveContainer.
            enforceStrictPlistSanityCheck = false
        }
    ) {
        CrashBox.markStage("compose")
        App()
    }
}
