package com.scriptura.metropulse.ui.visualizer

import com.scriptura.metropulse.audio.AudioCapture
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.requestMicPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.*
import kotlin.random.Random

/* ═══════════════════════════════════════════════════════════════════════
 * The Guitar Visualizer's audio engine — ported VERBATIM from the user's
 * GuitarVisualizer source (audio/Audio.kt), then bridged onto MetroPulse's
 * proven platform stack so nothing platform-specific leaks into commonMain:
 *
 *   • RATE / AudioIO / SilentAudio / pluck() / detectMidi() — the reference
 *     code, byte for byte: Karplus–Strong plucked strings, YIN pitch
 *     detection on 2048-sample chunks.
 *   • VizAudioIO — the reference's AudioIO contract realized with the app's
 *     audited expect/actual bridges: playback through MetronomeEngine
 *     (playChordStrum — one sample-accurate one-shot that REPLACES the
 *     previous, exactly like the reference's per-play AudioTrack), mic
 *     capture through the tuner's AudioCapture (mic permission dialogs,
 *     play-and-record session routing and Bluetooth resilience all handled
 *     by the same code path the tuner ships). Hardware capture is PCM16 at
 *     the device rate; the loop converts to float and re-clocks to RATE
 *     with the reference's own nearest-sample step, so detectMidi sees the
 *     exact stream shape it was written for. (The reference's Store is
 *     realized by VizStore in VisualizerModel.kt over SettingsStore.)
 *
 * No paywall, no locked anything — every feature is free, as requested.
 * ═══════════════════════════════════════════════════════════════════════ */

const val RATE = 44100

interface AudioIO {
    fun play(samples: FloatArray) {}
    /** Returns false if the mic is unavailable. */
    fun listen(onBuffer: (FloatArray) -> Unit): Boolean = false
    fun stop() {}
    /** fires when live capture dies on its own (permission lost, engine
     *  death, route churn) so the UI can un-light the mic button; plain
     *  implementations ignore it (default accessors, no backing field). */
    var onEnded: (() -> Unit)?
        get() = null
        set(_) {}
}
object SilentAudio : AudioIO

/** Karplus-Strong plucked string. */
fun pluck(midi: Int): FloatArray {
    val period = (RATE / (440.0 * 2.0.pow((midi - 69) / 12.0))).roundToInt()
    val ring = FloatArray(period) { Random.nextFloat() - 0.5f }
    return FloatArray(RATE) { i ->
        val j = i % period
        val out = ring[j]
        ring[j] = 0.498f * (out + ring[(j + 1) % period])
        out
    }
}

/** YIN pitch detection; returns the nearest MIDI note or null. */
fun detectMidi(x: FloatArray, a4: Int = 440): Float? {
    if (sqrt(x.fold(0f) { a, v -> a + v * v } / x.size) < 0.005f) return null
    val half = x.size / 2
    val d = FloatArray(half)
    var sum = 0f
    for (tau in 1 until half) {
        var diff = 0f
        for (i in 0 until half) { val e = x[i] - x[i + tau]; diff += e * e }
        sum += diff
        d[tau] = if (sum == 0f) 1f else diff * tau / sum
    }
    var tau = RATE / 1200
    while (tau < half - 1 && d[tau] > 0.15f) tau++
    while (tau < half - 1 && d[tau + 1] < d[tau]) tau++
    if (tau >= half - 1) return null
    val curve = d[tau - 1] - 2 * d[tau] + d[tau + 1]
    val exact = tau + if (curve == 0f) 0f else (d[tau - 1] - d[tau + 1]) / (2 * curve)
    val hz = RATE / exact
    return if (hz in 70f..1200f) 69 + 12 * log2(hz / a4) else null
}

/* ── the reference's AudioIO over the app's real audio bridges ─────────── */

internal class VizAudioIO(
    private val engine: MetronomeEngine,
    private val scope: CoroutineScope,
) : AudioIO {
    /** fires when capture dies on its own (route churn, permission lost) —
     *  the screen un-lights the mic button; ordinary stop() also fires it,
     *  which is harmless because the caller sets the same state. */
    override var onEnded: (() -> Unit)? = null

    @Volatile private var session = 0
    private var capture: AudioCapture? = null

    override fun play(samples: FloatArray) {
        if (samples.isEmpty()) return
        // render + write off the UI thread; playChordStrum REPLACES the
        // previous one-shot (same semantics as the reference's per-play
        // AudioTrack MODE_STATIC) — rapid taps never stack tracks
        scope.launch(Dispatchers.Default) {
            val pcm = ShortArray(samples.size) { i ->
                (samples[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            }
            engine.playChordStrum(pcm)
        }
    }

    override fun listen(onBuffer: (FloatArray) -> Unit): Boolean {
        stop()
        val cap = AudioCapture()
        val id = ++session
        val started = cap.start {
            // async failure (permission denied, engine death, route churn):
            // bump the session so the reader loop exits and the UI un-lights
            if (id == session) { session++; onEnded?.invoke() }
        }
        if (!started) {
            // Android denies without a dialog — fire the OS prompt like the
            // reference's AndroidAudio does; iOS asks inside cap.start()
            requestMicPermission { }
            return false
        }
        capture = cap
        scope.launch(Dispatchers.Default) {
            val src = ShortArray(2048)
            val chunk = FloatArray(2048)
            var carry = FloatArray(0)
            var pos = 0.0
            // re-clock the hardware stream to RATE (the reference's own
            // IosAudio does the identical nearest-sample step conversion)
            val step = cap.sampleRate.toDouble() / RATE
            while (isActive && id == session) {
                val n = cap.read(src)
                if (n < 0) { onEnded?.invoke(); break }
                if (n > 0) {
                    val stream = if (carry.isEmpty()) FloatArray(n) { src[it] / 32768f }
                    else FloatArray(carry.size + n) {
                        if (it < carry.size) carry[it] else src[it - carry.size] / 32768f
                    }
                    var filled = 0
                    var p = pos
                    while (p < stream.size && filled < chunk.size) {
                        chunk[filled++] = stream[p.toInt()]
                        p += step
                    }
                    val consumed = p.toInt()
                    carry = if (consumed < stream.size) stream.copyOfRange(consumed, stream.size) else FloatArray(0)
                    pos = p - consumed
                    if (filled == chunk.size) onBuffer(chunk.copyOf())
                }
                delay(5)
            }
            if (id == session) cap.stop()
        }
        return true
    }

    override fun stop() {
        session++
        capture?.stop()
        capture = null
    }
}
