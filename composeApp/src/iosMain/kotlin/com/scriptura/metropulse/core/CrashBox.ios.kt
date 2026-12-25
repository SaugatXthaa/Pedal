package com.scriptura.metropulse.core

import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.setUnhandledExceptionHook
import kotlin.time.TimeSource

/* iOS crash black box backed by NSUserDefaults (survives process death when
 * synchronized before the abort). The Swift shell (iosApp/Source/CrashBox.swift)
 * captures ObjC NSExceptions, POSIX signal deaths, a heartbeat (session
 * uptime + jetsam headroom) and the lifecycle stage; this side captures
 * uncaught Kotlin exceptions. collect() assembles the forensic verdict. */

private const val KEY_CRASH_KOTLIN = "mp_crash_kotlin"
private const val KEY_CRASH_OBJC = "mp_crash_objc"
private const val KEY_SIG = "mp_sig"
private const val KEY_HB = "mp_hb"
private const val KEY_HB_PREV = "mp_hb_prev"
private const val KEY_PREV_STAGE = "mp_prev_stage"
private const val KEY_HIST = "mp_hist"
private const val KEY_HIST_PREV = "mp_hist_prev"
private const val KEY_T0 = "mp_t0"

/* Stages written by Swift: "boot" (process started), "active" (foreground),
 * "suspended" (clean background). "compose" is written here when the first
 * composition runs, "ui-ready" after the first rendered frame, "ota-net"
 * right before the OTA network request, and "ota-done" when the launch
 * coroutine finished. The framework-free Kotlin entry (KotlinMain.kt) writes
 * "boot-ui" between the UIApplicationMain bootstrap and the first
 * composition. A leftover foreground stage with no crash keys means the
 * process died without leaving an app-level exception trace. */
private val FOREGROUND_STAGES = setOf("boot", "boot-ui", "compose", "active", "ui-ready", "ota-start", "ota-net", "ota-recv", "ota-parse", "ota-parsed", "ota-done")

/* A silent foreground death (SIGKILL class — no exception, no signal) is
 * ROUTINE: the user swiped the app away, the host container was killed
 * (LiveContainer class — the guest dies with the host), or iOS reclaimed
 * memory. None of those are app faults, and the old verdict falsely blamed
 * the re-sign on every single launch. Only an EARLY silent death is
 * diagnostic (signature page-hash enforcement / launch failure): the session
 * must have been alive shorter than this to earn the full forensic banner. */
private const val EARLY_DEATH_MS = 15_000L

@OptIn(ExperimentalNativeApi::class)
actual object CrashBox {

    /* Fallback time base for the stage timeline when the entry point's t0
     * (written by the Swift shell or KotlinMain at process start) is missing
     * — captures this object's load time instead, so relative deltas between
     * stages stay meaningful. */
    private val fallbackMark = TimeSource.Monotonic.markNow()

    actual fun install() {
        /* Uncaught Kotlin exceptions print and abort the process; this hook is
         * the only chance to persist the stack before death. It runs instead
         * of the default termination path, so persist FIRST, synchronously. */
        try {
            setUnhandledExceptionHook { t ->
                val text = buildString {
                    append("Uncaught Kotlin exception: ")
                    append(t::class.simpleName ?: "Throwable")
                    append("\nmessage: ")
                    append(t.message ?: "(none)")
                    append("\n")
                    append(t.stackTraceToString())
                }
                runCatching {
                    NSUserDefaults.standardUserDefaults.setObject(text, KEY_CRASH_KOTLIN)
                    NSUserDefaults.standardUserDefaults.synchronize()
                }
            }
        } catch (_: Throwable) {
            // hook unsupported on this runtime — the Swift side still covers ObjC + signals
        }
    }

    actual fun markStage(stage: String) {
        runCatching {
            val d = NSUserDefaults.standardUserDefaults
            d.setObject(stage, "mp_stage")
            appendStageHistory(d, stage)
            d.synchronize()
        }
    }

    /* Stage timeline — "ota-start@+507ms ota-net@+511ms …". Written by BOTH
     * entry points (Swift stage() and this) into one shared key so the next
     * report shows the exact sequence and spacing of the dying run's startup
     * steps, not just the last one. */
    private fun appendStageHistory(d: NSUserDefaults, stage: String) {
        val t0 = d.doubleForKey(KEY_T0)
        val atMs = if (t0 > 0) {
            // epochMillis() = the proven cinterop helper (Platform.ios.kt,
            // which carries the non-obvious timeIntervalSince1970 extension
            // import) — NSDate().timeIntervalSince1970 inline does NOT
            // resolve without that import and broke the macOS CI build.
            epochMillis() - t0.toLong()
        } else {
            fallbackMark.elapsedNow().inWholeMilliseconds
        }
        val cur = d.stringForKey(KEY_HIST)
        val parts = cur?.split(" ")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
        parts.add("${stage}@+${atMs}ms")
        while (parts.size > 32) parts.removeAt(0)
        d.setObject(parts.joinToString(" "), KEY_HIST)
    }

    actual fun collect(): String? = runCatching {
        val d = NSUserDefaults.standardUserDefaults
        val kt = d.stringForKey(KEY_CRASH_KOTLIN)
        val objc = d.stringForKey(KEY_CRASH_OBJC)
        val sig = d.stringForKey(KEY_SIG)
        /* mp_hb is rotated into mp_hb_prev by install() (Swift shell or
         * KotlinMain) BEFORE this run's heartbeat thread starts ticking —
         * so this key always describes the run that actually died. The
         * mp_hb fallback covers reports stored by older builds. */
        val hb = d.stringForKey(KEY_HB_PREV) ?: d.stringForKey(KEY_HB)
        val prevStage = d.stringForKey(KEY_PREV_STAGE)
        val hist = d.stringForKey(KEY_HIST_PREV) ?: d.stringForKey(KEY_HIST)
        val ver = d.stringForKey("mp_ver") ?: "?"

        if (kt != null || objc != null || sig != null) {
            return@runCatching buildString {
                append("CRASH REPORT — captured from the previous run\n")
                append("(app v$ver — the exception/signal below killed the app)\n")
                append("──────────────────────────────\n")
                if (sig != null) {
                    append("Native signal death: ").append(sig.trim())
                    append("\n→ the app binary itself faulted (Metal/Skia or native code)")
                    append(" — the heartbeat line shows how far it got.\n\n")
                }
                if (hb != null) append("Last heartbeat: ").append(hb).append("\n")
                if (hist != null) append("Stage timeline: ").append(hist).append("\n")
                if (kt != null) append(kt).append("\n\n")
                if (objc != null) append("ObjC NSException:\n").append(objc)
            }
        }
        /* No exception and no signal captured: the previous process was
         * SIGKILLed from outside (uncatchable by design). Classify BEFORE
         * alarming the user:
         *  - container guest (LiveContainer class) → silent kills are the
         *    host's routine behavior; real faults still leave crash keys, so
         *    stay quiet here.
         *  - session survived ≥ EARLY_DEATH_MS → the app launched, rendered
         *    and worked; the kill was the user / host / OS reclaiming it.
         *  - death earlier than that (or no heartbeat at all, i.e. it died
         *    before the first tick) → keep the full forensics: that is the
         *    launch / signature-enforcement signature. */
        if (prevStage != null && prevStage in FOREGROUND_STAGES) {
            if (isContainerGuest()) return@runCatching null
            val uptimeMs = parseHeartbeatUptimeMs(hb)
            if (uptimeMs != null && uptimeMs >= EARLY_DEATH_MS) return@runCatching null

            /* Jetsam headroom at the last-alive instant — the Swift shell and
             * (since v1.9.7) the Kotlin heartbeat record "avail=NNNMB". With
             * GBs of headroom a memory kill is impossible; that single line
             * rules jetsam in or out for good. */
            val availMb = hb?.let { Regex("avail=(\\d+)MB").find(it)?.groupValues?.get(1)?.toLongOrNull() }
            val memoryVerdict = when {
                availMb == null -> "unknown (this build's heartbeat carries no memory figure — use the v1.9.7+ IPA)"
                availMb >= 800 ->
                    "RULED OUT — the system still had ${availMb}MB of jetsam headroom at the last-alive instant. This is NOT a memory kill."
                availMb >= 200 ->
                    "unclear — ${availMb}MB headroom at last alive; a jetsam kill is possible but not typical."
                else ->
                    "LIKELY — only ${availMb}MB of jetsam headroom was left; iOS kills apps that allocate into a full device."
            }

            /* The user's own signing facts, straight from the installed
             * embedded.mobileprovision — an expired profile or a push
             * entitlement is visible directly in the report. */
            val prov = runCatching { readProvisionInfo() }.getOrNull()

            return@runCatching buildString {
                append("NO app-level exception or signal was captured.\n\n")
                append("VERDICT: the app was killed from OUTSIDE — this is NOT an\n")
                append("app crash and no app update can prevent it. Read \"WHY IT\n")
                append("DIES\" below: it is iOS's own code-signing check, and the\n")
                append("fix is to install with your own Apple ID.\n\n")
                append("App version tested: v").append(ver).append("\n\n")
                if (hist != null) {
                    append("Stage timeline of the killed run:\n").append(hist).append("\n\n")
                }
                if (hb != null) {
                    append("Last heartbeat: ").append(hb).append("\n")
                    append("Memory verdict: ").append(memoryVerdict).append("\n\n")
                } else {
                    append("Memory verdict: ").append(memoryVerdict).append("\n\n")
                }
                if (uptimeMs != null) {
                    append("The previous run was killed externally while the app was")
                    append(" in the foreground, ")
                    append(formatUptime(uptimeMs))
                    append(" after launch (last stage: ").append(prevStage).append(").\n\n")
                } else {
                    append("The previous run was killed externally while the app was")
                    append(" in the foreground (last stage: ").append(prevStage).append(").")
                    append("\nIt died before the first heartbeat tick.\n\n")
                }
                if (prov != null) {
                    append(prov.describe()).append("\n\n")
                    if (prov.expired) {
                        append("THE PROFILE EXPIRED — iOS terminates apps whose\n")
                        append("provisioning profile has expired. Re-install the app\n")
                        append("signed with a FRESH profile (new build / new free-Apple-ID\n")
                        append("profile) — no other change can fix an expired profile.\n\n")
                    }
                } else {
                    append("Provisioning profile: could not be read from this bundle.\n\n")
                }
                /* Field evidence for the empty-Maps report: whether the
                 * bundled demo region seeding ran and what it did. */
                d.stringForKey("mp_map_demo")?.let {
                    append("Maps demo region seeding: ").append(it).append("\n\n")
                }
                append("WHY IT DIES — CONFIRMED BY THE AIRPLANE-MODE EXPERIMENT:\n")
                append("If this app ran FINE with Airplane Mode on and got killed\n")
                append("only after reconnecting to the internet, the cause is\n")
                append("settled: iOS validates the app's code-signing certificate\n")
                append("ONLINE right after launch. A certificate that Apple's\n")
                append("servers reject (revoked, blocked, or a shared/bought cert\n")
                append("on Apple's ban list) survives offline and is SIGKILLed the\n")
                append("moment the device is online — exactly the pattern of the\n")
                append("timeline above (healthy memory, no exception, kill within\n")
                append("seconds of the first network window). NO app change can\n")
                append("prevent this kernel-level kill.\n\n")
                append("THE FIX (sign with a certificate Apple accepts):\n")
                append("1. Your own FREE Apple ID — never a shared/bought cert.\n")
                append("   Connect the iPhone to a PC and run xtool\n")
                append("   (https://github.com/xtool-org/xtool):\n")
                append("   ./iosApp/install-with-xtool.sh MetroPulse-").append(ver).append("-kt.ipa\n")
                append("   xtool signs with YOUR Apple ID over USB. AltStore or\n")
                append("   Sideloadly from a PC work the same way.\n")
                append("2. Or add your own .p12 + .mobileprovision to the repo's\n")
                append("   Actions secrets (APPLE_P12_BASE64, APPLE_P12_PASSWORD,\n")
                append("   APPLE_PROFILE_BASE64) — the build then ships a\n")
                append("   MetroPulse-<version>-signed.ipa that installs directly.\n")
                append("   Apps signed with your own (non-shared) certificate pass\n")
                append("   the online validation and stop dying.\n\n")
                if (availMb != null && availMb < 200) {
                    append("Note: memory headroom was also low (").append(availMb)
                    append("MB) — close background apps and retry.\n\n")
                }
                append("Definitive evidence: Settings > Privacy & Security >\n")
                append("Analytics & Improvements > Analytics Data — open the newest\n")
                append("MetroPulse-….ips file and share its TERMINATION REASON line\n")
                append("(\"CODESIGNING\" → signature; \"jetsam/per-process-limit\" →\n")
                append("memory; \"profile expired\" → re-install).\n")
            }
        }
        null
    }.getOrNull()

    actual fun clear() {
        runCatching {
            val d = NSUserDefaults.standardUserDefaults
            d.removeObjectForKey(KEY_CRASH_KOTLIN)
            d.removeObjectForKey(KEY_CRASH_OBJC)
            d.removeObjectForKey(KEY_SIG)
            d.removeObjectForKey(KEY_HB)
            d.removeObjectForKey(KEY_HB_PREV)
            d.removeObjectForKey(KEY_HIST)
            d.removeObjectForKey(KEY_HIST_PREV)
            /* v1.39.3: consume the one-off maps-demo marker too — the stale
             * "Maps demo region seeding" evidence from an old run kept
             * resurfacing in every future crash/kill report. */
            d.removeObjectForKey("mp_map_demo")
            d.setObject("suspended", KEY_PREV_STAGE) // consumed — no repeat banner
            d.synchronize()
        }
    }
}

/* True when this app is a GUEST inside a container host (LiveContainer class).
 * Official installs live directly under /var/containers/Bundle/Application/
 * (or /Applications on jailbroken devices); container hosts copy the guest
 * .app inside their own data container under Documents/Application/, and
 * killing the host kills the guest silently. */
private fun isContainerGuest(): Boolean = runCatching {
    val path = NSBundle.mainBundle.bundlePath
    path.contains("/Documents/Application/") || path.contains("LiveContainer")
}.getOrDefault(false)

/* Heartbeat uptime parser across formats:
 *   "t=41231000ms avail=64MB stage=…" — Swift shell, session uptime in ms
 *   "t=41231ms stage=…"               — KotlinMain v1.9.5+, session uptime in ms
 *   "t=41231s stage=alive"            — KotlinMain < v1.9.5, DEVICE uptime in s
 * Bare numbers are milliseconds. */
private fun parseHeartbeatUptimeMs(hb: String?): Long? {
    if (hb == null) return null
    val m = Regex("""t=(\d+)(ms|s)?""").find(hb) ?: return null
    val n = m.groupValues[1].toLongOrNull() ?: return null
    return when (m.groupValues[2]) {
        "ms" -> n
        "s" -> n * 1000
        else -> n
    }
}

private fun formatUptime(ms: Long): String =
    if (ms < 10_000) {
        "$ms ms"
    } else {
        val secs = ms / 1000
        val tenth = (ms % 1000) / 100
        "$secs.$tenth s"
    }
