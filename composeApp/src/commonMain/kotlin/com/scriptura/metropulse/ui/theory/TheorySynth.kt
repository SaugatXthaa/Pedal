package com.scriptura.metropulse.ui.theory

import com.scriptura.metropulse.audio.MetronomeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.PI

/* ═══════════════════════════════════════════════════════════════════════
 * The studio's native polyphonic voice — pure commonMain additive
 * synthesis exactly as the master spec fixes it:
 *
 *   • f = 440 × 2^((m − 69)/12)
 *   • per voice: fundamental + 0.25·sin(2ωt) + 0.08·sin(3ωt)
 *   • 14 ms linear attack × exponential decay (d = 2.2 Arp, 2.8 Block/Strum)
 *   • each voice starts v·staggerSec later (Block 0 ms, Strum 42 ms,
 *     Arp 155 ms) with its own local clock t_local = t − v·staggerSec
 *
 * Playback rides MetroPulse's audited native stack — the rendered buffer
 * is handed to MetronomeEngine.playChordStrum (sample-accurate one-shot
 * that replaces the previous one, so rapid taps never stack tracks),
 * which is android.media.AudioTrack on Android and AVAudioEngine on iOS.
 * No WebView, no third-party audio wrapper anywhere.
 * ═══════════════════════════════════════════════════════════════════════ */

enum class ChordPlaybackStyle(val label: String, val staggerMs: Int) {
    BLOCK("Block", 0),
    STRUM("Strum", 42),
    ARPEGGIO("Arp", 155),
}

object TheorySynth {

    const val SR = 44100

    private const val ATTACK = 0.014     // 14 ms linear attack
    private const val TAIL = 2.6         // ring-out seconds per voice

    /** Render one chord voicing; every voice staggered per [style]. */
    fun render(midis: List<Int>, style: ChordPlaybackStyle): FloatArray {
        if (midis.isEmpty()) return FloatArray(0)
        val staggerSec = style.staggerMs / 1000.0
        val decay = if (style == ChordPlaybackStyle.ARPEGGIO) 2.2 else 2.8
        val last = midis.size - 1
        val total = ((TAIL + last * staggerSec) * SR).toInt() + 1
        val out = FloatArray(total)
        midis.forEachIndexed { v, midi ->
            val w = 2.0 * PI * TheoryEngine.hz(midi)
            val offset = (v * staggerSec * SR).toInt()
            val local = total - offset
            for (i in 0 until local) {
                val t = i.toDouble() / SR
                val env = min(1.0, t / ATTACK) * exp(-decay * t)
                out[offset + i] += (sin(w * t) + 0.25 * sin(2 * w * t) + 0.08 * sin(3 * w * t)).toFloat() * env.toFloat()
            }
        }
        val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(0.001f)
        val gain = 0.82f / peak
        for (i in out.indices) out[i] *= gain
        return out
    }
}

/** The bridge: spec synthesis over the app's real native audio engine. */
class TheoryAudio(private val engine: MetronomeEngine, private val scope: CoroutineScope) {

    /** Render + write off the UI thread; one-shot semantics (replaces). */
    fun play(midis: List<Int>, style: ChordPlaybackStyle) {
        if (midis.isEmpty()) return
        scope.launch(Dispatchers.Default) {
            val samples = TheorySynth.render(midis, style)
            val pcm = ShortArray(samples.size) { i ->
                (samples[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            }
            engine.playChordStrum(pcm)
        }
    }
}
