package com.scriptura.metropulse.core

/* Android: crashes are surfaced by the platform (logcat / ANR dialogs), and
 * the in-app black box is iOS-only forensics. Everything is a no-op here. */

actual object CrashBox {
    actual fun install() {}
    actual fun markStage(stage: String) {}
    actual fun collect(): String? = null
    actual fun clear() {}
}
