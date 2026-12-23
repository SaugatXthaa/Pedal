package com.scriptura.metropulse.audio

import com.scriptura.metropulse.tuner.AudioChunkSource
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
import platform.posix.usleep

/* iOS AudioCapture — the spec's AudioChunkSource implementation.
 * A dedicated AVAudioEngine taps the input node; the render callback converts
 * Float32 → PCM16 (spec: "convert to ShortArray before passing to YIN") and
 * pushes the shorts into a lock-free SPSC ring. read() drains that ring on
 * the tuner's analysis thread (Dispatchers.Default), so NO YIN work ever runs on
 * the audio render thread — the previous MicSource ran the whole pitch
 * pipeline inside the tap, which is where latency and audio glitches came
 * from. Mic permission UX and earphone/Bluetooth resilience are carried over
 * from MicSource verbatim (shared IosAudioSession play-and-record, route
 * watchers re-tap the input and restart the engine transparently).
 *
 * The engine handle is lazy: the constructor allocates nothing native, so
 * app startup never touches the audio stack (inputNode is only accessed
 * after the user explicitly starts the tuner). */
@OptIn(ExperimentalForeignApi::class)
actual class AudioCapture actual constructor() : AudioChunkSource {

    /* actual hardware input rate, discovered when the engine starts */
    @Volatile private var rateNow = 44100
    actual override val sampleRate: Int get() = rateNow
    actual override val channels: Int get() = 1

    actual var onError: ((String) -> Unit)? = null

    private val engine: AVAudioEngine by lazy { AVAudioEngine() }
    @Volatile private var tapped = false
    @Volatile private var started = false
    @Volatile private var sessionBegun = false
    @Volatile private var routeWatcherRegistered = false
    @Volatile private var stopped = true

    /* SPSC PCM16 ring: render tap (producer) → read() (consumer) */
    private val ring = ShortArray(RING_CAP)
    @Volatile private var writeIdx = 0L // total shorts written (monotonic)
    @Volatile private var readIdx = 0L  // total shorts consumed (monotonic)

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
            rateNow = rate
            if (!tapped) {
                tapped = true
                // 1024 frames ≈ 23 ms @ 44.1 kHz — small taps keep the
                // pluck→needle latency low; the callback only converts and
                // queues (analysis happens off the render thread)
                input.installTapOnBus(0uL, 1024u, null) { buf, _ ->
                    val b = buf ?: return@installTapOnBus
                    val frames = b.frameLength.toInt()
                    if (frames <= 0) return@installTapOnBus
                    val channels = b.floatChannelData ?: return@installTapOnBus
                    val ch = channels[0] ?: return@installTapOnBus
                    // Float32 → PCM16 into the SPSC ring (drop the newest
                    // samples if the consumer stalled — a gap beats a stale
                    // window and never happens in practice: the analysis
                    // thread consumes ~10× faster than the tap produces)
                    for (i in 0 until frames) {
                        val space = (readIdx + RING_CAP - writeIdx).toInt()
                        if (space <= 0) break
                        var v = ch[i] * 32767.0f
                        if (v > 32767.0f) v = 32767.0f
                        if (v < -32768.0f) v = -32768.0f
                        ring[(writeIdx % RING_CAP).toInt()] = v.toInt().toShort()
                        writeIdx++
                    }
                }
            }
            engine.prepare()
            val ok = memScoped {
                val err = alloc<ObjCObjectVar<NSError?>>()
                engine.startAndReturnError(err.ptr)
            }
            if (!ok) {
                started = false
                stopped = true
                onError("Tap to enable the microphone")
                return
            }
            started = true
            stopped = false
        } catch (_: Exception) {
            started = false
            stopped = true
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
        this.onError = onError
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
        // iOS permission/engine setup resolves asynchronously — report the
        // request as accepted (failures arrive through onError)
        return true
    }

    actual override fun start() {
        // interface entry point: failures surface through the onError hook
        start(onError ?: { })
    }

    actual override fun stop() {
        stopped = true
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

    /* Drain PCM16 samples for the analysis thread. Blocks (2 ms posix naps)
     * until the requested count, READ_WAIT_MS elapses, or capture stops.
     * Returns -1 once capture has stopped AND nothing is left. */
    actual override fun read(buffer: ShortArray): Int {
        if (buffer.isEmpty()) return 0
        var filled = 0
        var waitedMs = 0
        while (filled < buffer.size) {
            val avail = (writeIdx - readIdx).toInt()
            if (avail <= 0) {
                if (stopped) return if (filled == 0) -1 else filled
                if (waitedMs >= READ_WAIT_MS) return filled
                usleep(2000u) // 2 ms
                waitedMs += 2
                continue
            }
            val n = minOf(avail, buffer.size - filled)
            val idx = (readIdx % RING_CAP).toInt()
            val first = minOf(n, RING_CAP - idx)
            for (i in 0 until first) buffer[filled + i] = ring[idx + i]
            for (i in first until n) buffer[filled + i] = ring[i - first]
            readIdx += n
            filled += n
        }
        return filled
    }

    private companion object {
        /* ~0.74 s of audio at 44100 Hz — ample slack for the analysis loop */
        const val RING_CAP = 32768
        const val READ_WAIT_MS = 250
    }
}
