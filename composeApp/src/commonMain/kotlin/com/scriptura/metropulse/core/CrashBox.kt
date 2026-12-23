package com.scriptura.metropulse.core

/* In-app crash black box — the device-only iOS crash discriminator (v2).
 *
 * The iOS app dies on the user's device while the CI simulator (diagnose-ios.yml)
 * survives on the same code. Death classes that leave NO Kotlin exception and
 * NO ObjC NSException — POSIX signal faults (Metal/Skia, std::terminate),
 * jetsam, and external kills (broken re-sign page enforcement, watchdog) —
 * are captured by the v2 Swift shell:
 *
 *   - ObjC NSExceptions → persisted under "mp_crash_objc" (Swift)
 *   - POSIX signal deaths (SIGSEGV/SIGABRT/SIGBUS/…) → "mp_sig" via an
 *     async-signal-safe handler, then re-raised so the system still logs .ips
 *   - A 1 Hz heartbeat: "t=<uptime>s avail=<jetsam headroom>MB" → "mp_hb"
 *   - Lifecycle stage ("boot"/"compose"/"active"/"suspended") → "mp_stage"
 *
 * and by the v2 Kotlin hook:
 *
 *   - Uncaught Kotlin exceptions → "mp_crash_kotlin"
 *
 * [collect] assembles the verdict: a captured exception/signal + heartbeat,
 * or — when a run died in the foreground with no trace — the external-kill
 * report with the heartbeat numbers that discriminate a broken re-sign
 * (1-3 s uptime, healthy memory) from a jetsam kill (shrinking headroom).
 * The report is shown once at the next launch and cleared on dismiss.
 *
 * Android is unaffected: the actual is a no-op (null report, ever). */

expect object CrashBox {
    /** Installs platform crash capture. Call once before any UI is created. */
    fun install()

    /** Marks a startup stage (boot/compose/...) for external-kill forensics. */
    fun markStage(stage: String)

    /** Report text from the previous run, or null when nothing to report. */
    fun collect(): String?

    /** Clears the stored report (called when the user dismisses it). */
    fun clear()
}
