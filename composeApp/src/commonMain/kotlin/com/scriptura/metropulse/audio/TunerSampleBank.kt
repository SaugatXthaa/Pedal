package com.scriptura.metropulse.audio

import com.scriptura.metropulse.core.bundledBinaryAsset
import kotlin.math.ln
import kotlin.math.pow

/* Real recorded reference tones for the tuner (user: "strings sound
 * is not a real guitar sound ... do fix all instruments strings sounds as
 * real" / "Make sure ... for all guitar tuner, bass tuner, ukulele tuners
 * strings real audio sounds ... for both android and ios app").
 *
 * Every standard-tuning note of every instrument ships as a REAL RECORDED
 * plucked-string note (not synthesis): steel-string acoustic guitar and
 * electric bass recordings from the University of Iowa Electronic Music
 * Studios (via tonejs-instruments, samples CC-by 3.0) and the Mahalo Hano
 * Ukulele recordings by Simone Piervergili (NeoSoundFonts, CC0); the
 * ukulele BARITONE tuning's low D3/G3/B3 come from the Iowa nylon-guitar
 * recordings (the ukulele pack has no recordings that low — nylon strings
 * are the closest real timbre). Each file is pitch-corrected to the EXACT
 * spec-table frequency (guitar_6 E2 82.41 … ukulele A4 440.00) and trimmed
 * to a natural decay. The PCM data lives inside the app bundle
 * (assets/tuner on Android, the bundle's tuner/ directory on iOS), so the
 * sounds work fully OFFLINE.
 *
 * Alternate tunings (Drop D, Open G, DADGAD, half-step-down, bass Drop D…)
 * play the nearest recorded note of the same instrument resampled by the
 * pitch ratio (±3 semitones keeps the timbre genuine), exactly like a
 * hardware sampler. Beyond that window the per-note synthesis fallback
 * (SampleSynth.renderPluckPcm16's waveguide) still produces the instrument's
 * own timbre — never a shared beep. */

object TunerSampleBank {

    /* timbre (SampleSynth's PLUCK_TIMBRES keys) → bundled instrument set name */
    private val TIMBRE_TO_SET = mapOf(
        "guitar" to "guitar",
        "guitar7" to "guitar7",
        "guitar12" to "guitar12",
        "bass" to "bass",
        "uke" to "uke",
    )

    /* the notes bundled per set — nearest-neighbour lookup keys */
    private val SET_NOTES: Map<String, List<Pair<String, Int>>> = mapOf(
        "guitar" to listOf(("E" to 2), ("A" to 2), ("D" to 3), ("G" to 3), ("B" to 3), ("E" to 4)),
        "guitar7" to listOf(("B" to 1), ("E" to 2), ("A" to 2), ("D" to 3), ("G" to 3), ("B" to 3), ("E" to 4)),
        // the 12-string also carries its octave-course partner notes (the
        // thin bright second string of the E/A/D/G courses) so every one of
        // its 12 targets plays a real recorded string
        "guitar12" to listOf(
            ("E" to 2), ("E" to 3), ("A" to 2), ("A" to 3), ("D" to 3), ("D" to 4),
            ("G" to 3), ("G" to 4), ("B" to 3), ("E" to 4),
        ),
        "bass" to listOf(("B" to 0), ("E" to 1), ("A" to 1), ("D" to 2), ("G" to 2)),
        "uke" to listOf(("D" to 3), ("G" to 3), ("B" to 3), ("C" to 4), ("E" to 4), ("G" to 4), ("A" to 4)),
    )

    private val SEMITONES = mapOf(
        "C" to 0, "C#" to 1, "Db" to 1, "D" to 2, "D#" to 3, "Eb" to 3,
        "E" to 4, "F" to 5, "F#" to 6, "Gb" to 6, "G" to 7, "G#" to 8,
        "Ab" to 8, "A" to 9, "A#" to 10, "Bb" to 10, "B" to 11,
    )

    fun midiOf(note: String, octave: Int): Int =
        12 * (octave + 1) + (SEMITONES[note] ?: 0)

    fun freqOf(note: String, octave: Int): Double =
        440.0 * 2.0.pow((midiOf(note, octave) - 69) / 12.0)

    /* v1.39.3: the cache was a plain HashMap written from BOTH the main
       thread (tuner reference tones) and Dispatchers.Default (chord strums)
       — a data race that could corrupt the map. Compose snapshot state is
       thread-safe on every target (atomic per-snapshot writes), so it guards
       the swap without extra dependencies. */
    private val cache = androidx.compose.runtime.mutableStateOf<Map<String, ShortArray?>>(emptyMap())

    /** The recorded PCM (44.1 kHz mono 16-bit LE) for a bundled note, or null. */
    fun sample(set: String, note: String, octave: Int): ShortArray? {
        val key = "$set|$note|$octave"
        val current = cache.value
        if (current.containsKey(key)) return current[key]
        val bytes = bundledBinaryAsset("tuner/${set}_${note}${octave}.pcm")
        val pcm = bytes?.let(::pcm16FromBytes)
        cache.value = cache.value + (key to pcm)
        return pcm
    }

    /** Nearest recorded note for [freqHz] in [timbre]'s instrument, with the
     *  resample ratio the caller must apply (sampleFreq / targetFreq). Returns
     *  null when the timbre has no recorded set or the nearest note sits
     *  outside the ±300-cent resample window. */
    fun nearestSample(timbre: String, freqHz: Double): Pair<ShortArray, Double>? {
        val set = TIMBRE_TO_SET[timbre] ?: return null
        val notes = SET_NOTES[set] ?: return null
        var best: Pair<String, Int>? = null
        var bestCents = Double.MAX_VALUE
        for ((n, o) in notes) {
            val f = freqOf(n, o)
            val cents = 1200.0 * ln(freqHz / f) / ln(2.0)
            if (kotlin.math.abs(cents) < kotlin.math.abs(bestCents)) {
                bestCents = cents
                best = n to o
            }
        }
        val (n, o) = best ?: return null
        if (kotlin.math.abs(bestCents) > 300.0) return null
        val pcm = sample(set, n, o) ?: return null
        val ratio = freqOf(n, o) / freqHz // >1 → recorded pitch higher → shrink
        return pcm to ratio
    }

    /** Raw little-endian 16-bit PCM bytes → ShortArray. */
    fun pcm16FromBytes(bytes: ByteArray): ShortArray {
        val n = bytes.size / 2
        val out = ShortArray(n)
        var i = 0
        var j = 0
        while (j < n) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() shl 8
            out[j] = (lo or hi).toShort()
            i += 2
            j++
        }
        return out
    }

    /** Linear resample of PCM by [ratio] (ratio = recordedFreq / targetFreq):
     *  ratio > 1 → fewer samples (pitch up), ratio < 1 → more (pitch down).
     *  Duration changes by the same factor — natural for a reference tone. */
    fun resample(pcm: ShortArray, ratio: Double): ShortArray {
        // ratio = recordedFreq / targetFreq (>1: the target pitch is LOWER —
        // stretch the sample out, reading it slower, exactly like a sampler)
        if (kotlin.math.abs(ratio - 1.0) < 1e-4 || pcm.size < 2) return pcm
        val outLen = (pcm.size * ratio).toInt().coerceIn(2, pcm.size * 3)
        val out = ShortArray(outLen)
        val step = 1.0 / ratio
        var pos = 0.0
        for (i in 0 until outLen) {
            val i0 = pos.toInt()
            val frac = pos - i0
            val a = pcm[i0.coerceIn(0, pcm.size - 1)]
            val b = pcm[(i0 + 1).coerceIn(0, pcm.size - 1)]
            out[i] = (a + (b - a) * frac).toInt().toShort()
            pos += step
        }
        return out
    }
}
