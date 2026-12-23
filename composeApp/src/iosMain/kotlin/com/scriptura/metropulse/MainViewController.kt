package com.scriptura.metropulse

import androidx.compose.ui.window.ComposeUIViewController
import com.scriptura.metropulse.core.CrashBox
import platform.UIKit.UIViewController

/* iOS entry point — hosts the shared Compose UI. The dynamic Kotlin framework
 * exposes this via MainViewControllerKt.MainViewController(); the Swift app embeds it. */
fun MainViewController(): UIViewController {
    // before anything else can throw: persist uncaught Kotlin exceptions to
    // NSUserDefaults (Swift already handles ObjC NSExceptions)
    CrashBox.install()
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
