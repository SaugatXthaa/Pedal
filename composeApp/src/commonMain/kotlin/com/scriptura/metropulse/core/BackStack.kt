package com.scriptura.metropulse.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/* ── shared in-app back stack (user: back side gestures must work the SAME on
 * Android and iOS, for the WHOLE app) ─────────────────────────────────────
 *
 * The problem this fixes: screen-level handlers were Android-only
 * (PlatformBackHandler wraps androidx BackHandler there and is a no-op on
 * iOS), so the iOS edge-swipe observer at the App root could only walk the
 * APP-level states (sidebar → settings/search → overlays → tabs) and jumped
 * straight to Home from inside any tab — from the songs lyrics it never
 * returned to the list at its exact scroll.
 *
 * The fix: every screen-level handler registers into ONE ordered stack.
 * The Android system back AND the iOS edge swipe both pop the SAME stack —
 * topmost (most recently registered, i.e. deepest screen) first — and only
 * when the stack is empty does the App root fall back to its own walk
 * (sidebar → header screens → overlays → tabs → Home / exit confirm).
 *
 * Ordering matches the old Android behaviour exactly: handlers register in
 * composition order (parent before child, earlier before later), so the
 * deepest layer is always the topmost entry. Re-enabled handlers move to
 * the top — the newest layer (a just-opened sheet/menu/popup) always pops
 * first. */

object BackStack {

    /** One registered handler. Returns true when it consumed the back event. */
    class Entry internal constructor(val handle: () -> Boolean)

    private val entries = mutableListOf<Entry>()

    /** (Re)registers [entry] — re-registration moves it to the TOP. */
    fun push(entry: Entry) {
        entries.remove(entry)
        entries.add(entry)
    }

    fun remove(entry: Entry) {
        entries.remove(entry)
    }

    /** Pops the TOPMOST handler. True = some screen consumed the event. */
    fun pop(): Boolean {
        for (i in entries.indices.reversed()) {
            if (entries[i].handle()) return true
        }
        return false
    }
}

/** Screen-level back handler, identical on BOTH platforms: it registers
 *  into [BackStack] while composed and enabled, so the Android system back
 *  gesture/button AND the iOS left-edge swipe walk the same in-app stack —
 *  songs lyrics → songs list at the exact scroll, metronome/tuner sheets,
 *  bible pickers, settings sheets, notes editor layers, everything.
 *
 *  Replaces the per-screen PlatformBackHandler calls (Android-only by
 *  definition); the App root keeps the single platform handler that drives
 *  [BackStack.pop] on both platforms. */
@Composable
fun ScBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    // always-current callback: re-compositions update the captured lambda
    // without re-registering the entry
    val current by rememberUpdatedState(onBack)
    if (enabled) {
        val entry = remember { BackStack.Entry { current(); true } }
        DisposableEffect(Unit) {
            BackStack.push(entry)
            onDispose { BackStack.remove(entry) }
        }
    }
}
