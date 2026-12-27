package com.scriptura.metropulse.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/* Chord strum sound — the chord-diagrams library's audio model (strum.ts)
 * rendered to Int16 PCM through the app's existing synthesis stack:
 *
 *   • notes play LOW→HIGH, each starting `gapMs` after the previous —
 *     piano 30 ms, guitar 40 ms, bass 50 ms, ukulele 35 ms (exact library
 *     values); every note stops after `noteMs` with a 120 ms fade
 *     (piano 1800, guitar 1600, bass 1400, ukulele 900);
 *   • master gain = velocity / sqrt(noteCount) with velocity 0.85;
 *   • bass is lowpassed at 5 kHz, ukulele highpassed at 200 Hz;
 *   • stringed notes use the app's real plucked-string stack
 *     (renderPluckPcm16 → recorded TunerSampleBank note / Karplus–Strong
 *     fallback — the "real guitar sound" the user demanded for the tuner),
 *     peak-normalized exactly like the library's synth buffers;
 *   • piano notes are the library's additive piano synth ported 1:1
 *     (8 harmonics, inharmonicity √(1+0.0004·h²), amp 1/(1.4h),
 *     decay τ = 1.6/(1+0.5h), 400-sample soft attack, peak-normalized).
 *
 * The whole strum mixes into ONE buffer so both platform engines schedule
 * it as a single sample-accurate one-shot (AudioTrack / AVAudioPlayerNode). */

internal data class StrumCfg(
    val gapMs: Int,
    val noteMs: Int,
    val velocity: Double,
    val lowpassHz: Double?,
    val highpassHz: Double?,
)

internal val STRUM: Map<String, StrumCfg> = mapOf(
    "piano" to StrumCfg(gapMs = 30, noteMs = 1800, velocity = 0.85, lowpassHz = null, highpassHz = null),
    "guitar" to StrumCfg(gapMs = 40, noteMs = 1600, velocity = 0.85, lowpassHz = null, highpassHz = null),
    "bass" to StrumCfg(gapMs = 50, noteMs = 1400, velocity = 0.85, lowpassHz = 5000.0, highpassHz = null),
    "ukulele" to StrumCfg(gapMs = 35, noteMs = 900, velocity = 0.85, lowpassHz = null, highpassHz = 200.0),
)

fun midiToHz(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

private fun pluckTimbre(instId: String): String = when (instId) {
    "bass" -> "bass"
    "ukulele" -> "uke"
    else -> "guitar"
}

/** One note as float PCM (−1…1, peak-normalized), trimmed to [noteLen] with
 *  the strum's 120 ms end fade. */
private fun strumNote(instId: String, midi: Int, noteLen: Int): FloatArray {
    val raw: ShortArray = if (instId == "piano") renderPianoNotePcm16(midi)
    else renderPluckPcm16(midiToHz(midi), pluckTimbre(instId))
    val len = minOf(noteLen, raw.size)
    if (len <= 0) return FloatArray(0)
    val out = FloatArray(len)
    var peak = 0.0f
    for (i in 0 until len) {
        val v = raw[i] / 32768f
        out[i] = v
        val a = abs(v)
        if (a > peak) peak = a
    }
    if (peak > 1e-6f) for (i in 0 until len) out[i] /= peak // library synth() peak-normalizes
    val fadeN = minOf((0.12 * SAMPLE_RATE).toInt(), len)    // library env: 120 ms ramp to 0
    for (i in 0 until fadeN) out[len - 1 - i] *= i.toFloat() / fadeN
    return out
}

/** The library's additive piano note, ported 1:1 from strum.ts synth(). */
fun renderPianoNotePcm16(midi: Int): ShortArray {
    val hz = midiToHz(midi)
    val secs = 1800.0 / 1000.0 + 0.2 // piano noteMs + tail
    val total = (secs * SAMPLE_RATE).toInt()
    val d = DoubleArray(total)
    for (h in 1..8) {
        val f = hz * h * sqrt(1.0 + 0.0004 * h * h) // string inharmonicity
        val amp = 1.0 / (h * 1.4)
        val tau = 1.6 / (1.0 + 0.5 * h)
        for (n in 0 until total) {
            d[n] += amp * sin(2.0 * PI * f * n / SAMPLE_RATE) * exp(-n.toDouble() / SAMPLE_RATE / tau)
        }
    }
    val attack = minOf(400, total) // soft attack
    for (n in 0 until attack) d[n] *= n.toDouble() / attack
    var peak = 0.0
    for (v in d) { val a = abs(v); if (a > peak) peak = a }
    val norm = if (peak > 1e-9) 1.0 / peak else 0.0
    val pcm = ShortArray(total)
    for (i in 0 until total) {
        val v = (d[i] * norm).coerceIn(-1.0, 1.0)
        pcm[i] = (v * 32767).toInt().toShort()
    }
    return pcm
}

/** Renders one chord strum (notes sorted low→high by the library's rule) as
 *  a single mixed PCM16 buffer. [midiNotes] order does not matter — the
 *  strum always plays low→high. */
fun renderStrumPcm16(instId: String, midiNotes: List<Int>): ShortArray {
    val cfg = STRUM[instId] ?: STRUM["guitar"]!!
    val notes = midiNotes.filter { it in 21..108 }.sorted()
    if (notes.isEmpty()) return ShortArray(0)

    val gap = cfg.gapMs * SAMPLE_RATE / 1000
    val noteLen = cfg.noteMs * SAMPLE_RATE / 1000
    val total = (notes.size - 1) * gap + noteLen

    val mix = FloatArray(total)
    for ((i, midi) in notes.withIndex()) {
        val note = strumNote(instId, midi, noteLen)
        val off = i * gap
        for (n in note.indices) {
            val idx = off + n
            if (idx >= total) break
            mix[idx] += note[n]
        }
    }

    var filtered = mix
    cfg.lowpassHz?.let { filtered = Biquad(SAMPLE_RATE.toDouble(), it, 0.0, 1.0, 4).process(filtered) }
    cfg.highpassHz?.let { filtered = Biquad(SAMPLE_RATE.toDouble(), it, 0.0, 1.0, 5).process(filtered) }

    // library master gain: velocity / sqrt(noteCount)
    val master = cfg.velocity / sqrt(notes.size.toDouble())
    val pcm = ShortArray(total)
    for (i in 0 until total) {
        val v = (filtered[i] * master).coerceIn(-1.0, 1.0)
        pcm[i] = (v * 32767).toInt().toShort()
    }
    return pcm
}

/* v1.58.0 — one MELODY (sequential notes, the ear-training quiz voice) as a
 * single mixed PCM16 buffer, played through the same one-shot pipeline as a
 * strum (MetronomeEngine.playChordStrum) — no new audio path, no scheduling
 * races between separate one-shots: the question is ONE buffer. Each note
 * is the tuner's own Karplus–Strong plucked string ([renderPluckPcm16]) so
 * the quiz sounds like the app's real guitar, not a beep. */
fun renderMelodyPcm16(
    midiNotes: List<Int>,
    noteMs: Long = 650,
    gapMs: Long = 90,
    timbre: String = "guitar",
    velocity: Double = 0.8,
): ShortArray {
    val notes = midiNotes.filter { it in 21..108 }
    if (notes.isEmpty()) return ShortArray(0)
    val step = (noteMs * SAMPLE_RATE / 1000).toInt().coerceAtLeast(1)
    val noteLen = (noteMs * SAMPLE_RATE / 1000).toInt().coerceAtLeast(1)
    val tail = (gapMs * SAMPLE_RATE / 1000).toInt()
    val total = (notes.size - 1) * (step + tail) + noteLen + SAMPLE_RATE / 4   // ¼ s ring-out tail

    val mix = FloatArray(total)
    for ((i, midi) in notes.withIndex()) {
        val freq = 440.0 * 2.0.pow((midi - 69) / 12.0)
        val note = renderPluckPcm16(freq, timbre)
        val off = i * (step + tail)
        for (n in note.indices) {
            val idx = off + n
            if (idx >= total) break
            mix[idx] += note[n]
        }
    }
    var peak = 0f
    for (v in mix) { val a = abs(v); if (a > peak) peak = a }
    val norm: Float = if (peak > 1e-9f) (velocity / peak).toFloat() else 0f
    val pcm = ShortArray(total)
    for (i in 0 until total) {
        val v = (mix[i] * norm).coerceIn(-1f, 1f)
        pcm[i] = (v * 32767).toInt().toShort()
    }
    return pcm
}
