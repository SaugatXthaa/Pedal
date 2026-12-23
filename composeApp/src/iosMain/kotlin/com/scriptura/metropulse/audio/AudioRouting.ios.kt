package com.scriptura.metropulse.audio

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.AVFAudio.AVAudioEngineConfigurationChangeNotification
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetooth
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothA2DP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.setActive
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile

/* Shared iOS audio-session manager (the single owner of AVAudioSession).
 *
 * ROOT CAUSES THIS FIXES
 * 1. The tuner used to leave the session in play-and-record with the mic
 *    alive after the tuner screen closed → Bluetooth A2DP output was
 *    blocked (songs silent in BT earbuds, BT link churning/disconnecting).
 * 2. The session was DEACTIVATED (setActive(false)) every time the tuner
 *    stopped → iOS released the audio route, which is exactly what makes
 *    Bluetooth earbuds disconnect; the next songs playback then started
 *    from a dead route.
 * 3. No route-change handling → plugging in EarPods / connecting BT after
 *    the tuner started killed the AVAudioEngine silently (stale tap) and
 *    the tuner froze forever.
 *
 * DESIGN
 *  - ONE category for the whole app, switched ONLY between
 *    play-and-record (while a tuner mic session is actually running,
 *    ref-counted) and playback (everything else).
 *  - Bluetooth routes are ALWAYS allowed: AllowBluetooth (HFP — needed so
 *    a BT headset mic can feed the tuner) + AllowBluetoothA2DP (so BT
 *    earbuds without an active mic stream still get high-quality output).
 *    DefaultToSpeaker keeps the built-in speaker as the fallback route.
 *  - The session is activated on demand and NEVER deactivated in the
 *    middle of app usage — no more dropped BT links on tab switches.
 *  - Route-change and engine-configuration notifications are broadcast to
 *    registered watchers (AudioCapture re-taps + restarts its engine,
 *    MetronomeEngine restarts its engine), so plugging/unplugging
 *    earphones mid-session keeps everything working. */

actual fun audioPreparePlayback() = IosAudioSession.activatePlayback()
actual fun audioBeginRecording() = IosAudioSession.beginRecording()
actual fun audioEndRecording() = IosAudioSession.endRecording()

@OptIn(ExperimentalForeignApi::class)
object IosAudioSession {

    @Volatile private var recorders = 0
    @Volatile private var categoryRecord = false
    @Volatile private var sessionConfigured = false
    private val watchers = mutableListOf<() -> Unit>()
    private var observersInstalled = false

    /* Main-thread confined: every entry point (AVPlayer/engine starts,
     * Compose UI, permission callbacks, and the notification blocks —
     * which are dispatched onto the main queue below) runs on the main
     * thread, so plain fields need no locking. */
    fun activatePlayback() {
        if (recorders == 0) setCategory(record = false)
        activate()
    }

    fun beginRecording() {
        recorders++
        setCategory(record = true)
        activate()
    }

    fun endRecording() {
        if (recorders > 0) recorders--
        if (recorders == 0) setCategory(record = false)
        activate()
    }

    /** Registers a route-change watcher (invoked on the main thread).
     *  Returns true when the watcher was newly added so callers can guard
     *  against double registration. */
    fun onRouteChanged(watcher: () -> Unit): Boolean {
        installObserversIfNeeded()
        val already = watchers.any { it === watcher }
        if (!already) watchers.add(watcher)
        return !already
    }

    private fun installObserversIfNeeded() {
        if (observersInstalled) return
        observersInstalled = true
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(AVAudioSessionRouteChangeNotification, null, null) { _ ->
            notifyWatchers()
        }
        center.addObserverForName(AVAudioEngineConfigurationChangeNotification, null, null) { _ ->
            notifyWatchers()
        }
    }

    private fun notifyWatchers() {
        // restarts touch AVAudioEngine — do them on the main queue
        dispatch_async(dispatch_get_main_queue()) {
            val snapshot = watchers.toList()
            snapshot.forEach { w ->
                try { w() } catch (_: Throwable) {}
            }
        }
    }

    private fun setCategory(record: Boolean) {
        if (categoryRecord == record && sessionConfigured) return
        try {
            memScoped {
                val err = alloc<ObjCObjectVar<NSError?>>()
                val session = AVAudioSession.sharedInstance()
                if (record) {
                    session.setCategory(
                        AVAudioSessionCategoryPlayAndRecord,
                        withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker or
                            AVAudioSessionCategoryOptionAllowBluetooth or
                            AVAudioSessionCategoryOptionAllowBluetoothA2DP,
                        error = err.ptr,
                    )
                } else {
                    session.setCategory(
                        AVAudioSessionCategoryPlayback,
                        withOptions = AVAudioSessionCategoryOptionAllowBluetoothA2DP,
                        error = err.ptr,
                    )
                }
            }
            categoryRecord = record
            sessionConfigured = true
        } catch (_: Throwable) {
        }
    }

    private fun activate() {
        try {
            memScoped {
                val err = alloc<ObjCObjectVar<NSError?>>()
                AVAudioSession.sharedInstance().setActive(true, error = err.ptr)
            }
        } catch (_: Throwable) {
        }
    }
}
