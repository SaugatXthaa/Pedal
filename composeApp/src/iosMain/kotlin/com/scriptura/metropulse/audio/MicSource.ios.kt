package com.scriptura.metropulse.audio

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlin.concurrent.Volatile
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionDenied
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.Foundation.NSError

/* iOS mic source — a dedicated AVAudioEngine tapping the input node.
 * Mic permission is requested on first start; when granted the shared
 * IosAudioSession switches to play-and-record (with Bluetooth HFP/A2DP
 * routes allowed) and frames stream at the hardware sample rate to the
 * tuner's pitch detector. The AVAudioEngine itself is lazy: the
 * constructor allocates nothing native, so app startup (which builds a
 * MicSource for the tuner UI) never touches the audio stack — inputNode is
 * only accessed inside setupAndRun(), i.e. after the user explicitly starts
 * the tuner.
 *
 * Earphone/Bluetooth resilience: audio-route changes (EarPods plugged,
 * BT connected) stop the engine and change the input format, which used
 * to kill the tuner silently. The shared IosAudioSession broadcasts those
 * changes here, and restartForRouteChange() re-taps the input node with
 * the NEW format and restarts the engine — the tuner keeps working when
 * headphones come and go. Stopping no longer deactivates the session
 * (deactivation is what disconnected Bluetooth earbuds). */
@OptIn(ExperimentalForeignApi::class)
actual class MicSource actual constructor() {

    actual var onFrame: ((FloatArray, Int) -> Unit)? = null

    private val engine: AVAudioEngine by lazy { AVAudioEngine() }
    @Volatile private var tapped = false
    @Volatile private var started = false
    @Volatile private var sessionBegun = false
    @Volatile private var routeWatcherRegistered = false

    actual val running: Boolean get() = started

    /* stable identity so IosAudioSession can dedupe it */
    private val routeWatcher: () -> Unit = { restartForRouteChange() }

    private fun setupAndRun(onError: (String) -> Unit) {
        if (!sessionBegun) {
            audioBeginRecording()   // shared session: play-and-record + BT routes
            sessionBegun = true
        }
        try {
            val input = engine.inputNode
            val rate = input.outputFormatForBus(0uL).sampleRate.toInt().takeIf { it > 0 } ?: 44100
            if (!tapped) {
                tapped = true
                // 1024 frames ≈ 23 ms @ 44.1 kHz — the old 4096 tap delivered
                // pitch data in ~93 ms chunks, adding a visible constant lag
                // between a pluck and the needle move (GuitarTuna uses small
                // taps for exactly this reason)
                input.installTapOnBus(0uL, 1024u, null) { buf, _ ->
                    val b = buf ?: return@installTapOnBus
                    val frames = b.frameLength.toInt()
                    if (frames <= 0) return@installTapOnBus
                    val channels = b.floatChannelData ?: return@installTapOnBus
                    val ch = channels[0] ?: return@installTapOnBus
                    val out = FloatArray(frames)
                    for (i in 0 until frames) out[i] = ch[i]
                    try { onFrame?.invoke(out, rate) } catch (_: Exception) {}
                }
            }
            engine.prepare()
            val ok = memScoped {
                val err = alloc<ObjCObjectVar<NSError?>>()
                engine.startAndReturnError(err.ptr)
            }
            if (!ok) {
                started = false
                onError("Tap to enable the microphone")
                return
            }
            started = true
        } catch (_: Exception) {
            started = false
            onError("Tap to enable the microphone")
        }
    }

    /* Route changed (EarPods plugged/unplugged, BT connect/disconnect):
     * rebuild the tap with the new input format and restart the engine. */
    fun restartForRouteChange() {
        if (!started) return
        try {
            if (tapped) engine.inputNode.removeTapOnBus(0uL)
        } catch (_: Exception) {}
        tapped = false
        try { engine.stop() } catch (_: Exception) {}
        setupAndRun { } // silent restart — the tuner UI keeps its state
    }

    actual fun start(onError: (String) -> Unit): Boolean {
        if (started) return true
        if (!routeWatcherRegistered) {
            routeWatcherRegistered = IosAudioSession.onRouteChanged(routeWatcher)
        }
        when (AVAudioSession.sharedInstance().recordPermission) {
            AVAudioSessionRecordPermissionGranted -> setupAndRun(onError)
            AVAudioSessionRecordPermissionDenied ->
                onError("Microphone blocked — allow it in system settings, then tap here")
            else -> {
                // undetermined: ask; setup continues from the callback
                AVAudioSession.sharedInstance().requestRecordPermission { granted ->
                    if (granted) {
                        setupAndRun(onError)
                    } else {
                        onError("Microphone blocked — allow it in system settings, then tap here")
                    }
                }
            }
        }
        return true
    }

    actual fun stop() {
        started = false
        /* only unwind the native graph when start() actually wired it up —
         * stop() before start() must not touch AVAudioEngine at all */
        if (tapped) {
            try { engine.inputNode.removeTapOnBus(0uL) } catch (_: Exception) {}
            tapped = false
            try { engine.stop() } catch (_: Exception) {}
        }
        if (sessionBegun) {
            // release the play-and-record ref; the shared session drops
            // back to playback WITHOUT ever being deactivated, so Bluetooth
            // stays connected
            sessionBegun = false
            audioEndRecording()
        }
    }
}
