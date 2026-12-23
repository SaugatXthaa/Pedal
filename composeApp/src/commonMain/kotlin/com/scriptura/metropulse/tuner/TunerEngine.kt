package com.scriptura.metropulse.tuner

import com.scriptura.metropulse.tuner.yin.YinConfig
import com.scriptura.metropulse.tuner.yin.YinDetector
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/* TunerEngine — the platform-agnostic tuner brain (spec entry point).
 *
 * One instance per tuner session. process() receives a PCM16 analysis
 * window (the RingBuffer's newest 4096 samples) plus the actual device
 * sample rate and returns a TuningResult per frame:
 *
 *   1. RMS on the normalized window — silence (RMS < 0.002) returns a
 *      zeroed result (freq = 0) per the spec's edge case.
 *   2. YinDetector (spec Steps 1–7) — fundamental + confidence.
 *   3. Octave correction is inside the detector (30–500 Hz).
 *   4. Matching against the ACTIVE preset (see below).
 *   5. TuningResult assembled with note/midi of the DETECTED pitch and
 *      target/cents/stringIndex of the MATCHED string.
 *
 * MATCHING LOGIC (spec, exact):
 *   1. compute cents for EVERY string: cents_i = 1200·log2(freq/targetFreq_i)
 *      (targets are calibration-scaled: targetFreq = 440·2^((midi-69)/12)
 *      · (calibration/440))
 *   2. pick the string with the minimum |cents_i|
 *   3. if min |cents_i| > 50 → no match (stringIndex = -1)
 *   4. octave-ambiguous ties (two strings equal |cents|): prefer the string
 *      the user last tapped (manual mode, [manualStringIndex]), else the
 *      lowest string (auto mode — presets list low→high so the lower index
 *      is the lower string)
 *
 * PRESET SWITCHING: assigning [preset] mid-stream rebuilds the targets, so
 * the NEXT processed window already uses the new tuning's targets.
 *
 * The engine is pure Kotlin: it compiles for Android (JVM) and iOS (Kotlin/
 * Native) with zero external dependencies, and it holds no audio hardware —
 * capture is injected as an AudioChunkSource by the host (TunerController).
 */
class TunerEngine(
    preset: TuningPreset = TuningPresets.DEFAULT,
    /** concert-pitch calibration, A4 = 415–466 Hz (default 440) */
    val calibration: Double = 440.0,
    config: YinConfig = YinConfig.forSampleRate(44100),
) {

    private val detector = YinDetector(config)

    /** the active tuning — reassigning it switches targets mid-stream */
    var preset: TuningPreset = preset
        set(value) {
            field = value
            rebuildTargets()
        }

    /** 0-based index of the string the user last tapped (MANUAL mode) or
     *  null for AUTO — breaks octave-ambiguous matching ties per spec. */
    var manualStringIndex: Int? = null

    private var targetFreqs = DoubleArray(0)
    private var targetNotes: List<String> = emptyList()

    init {
        rebuildTargets()
    }

    private fun rebuildTargets() {
        val strings = preset.strings
        targetFreqs = DoubleArray(strings.size) { i ->
            NoteMath.midiToFreq(NoteMath.parseMidi(strings[i]), calibration)
        }
        targetNotes = strings
    }

    /** calibration-scaled target frequency of each preset string, low→high */
    fun targetFrequencies(): List<Double> = targetFreqs.toList()

    /**
     * Analyze one PCM16 window. `chunk` must hold at least the detector's
     * window (4096 samples); a larger array's first `window` samples are used.
     */
    fun process(chunk: ShortArray, sampleRate: Int): TuningResult {
        if (chunk.isEmpty() || sampleRate <= 0) return TuningResult.SILENT

        // normalized RMS (±1.0 scale) — spec edge case: RMS < 0.002 is silence
        var sum = 0.0
        for (i in chunk.indices) {
            val v = chunk[i] / 32768.0
            sum += v * v
        }
        val rms = sqrt(sum / chunk.size)
        if (rms < RMS_SILENCE) return TuningResult.SILENT.copy(rms = rms)

        val detection = detector.detect(chunk, sampleRate)
            ?: return TuningResult.SILENT.copy(rms = rms)
        val freq = detection.freq

        // detected pitch as note name / midi ("" and 0 when unmappable)
        val midi = NoteMath.nearestMidi(freq, calibration)
        val note = if (midi in 12..108) NoteMath.noteWithOctave(midi) else ""

        // MATCHING: min |cents| across the active preset's strings
        var bestIdx = -1
        var bestCents = Double.MAX_VALUE
        for (i in targetFreqs.indices) {
            val c = NoteMath.centsBetween(freq, targetFreqs[i])
            val a = abs(c)
            if (a < bestCents - 1e-9) {
                bestCents = a
                bestIdx = i
            } else if (abs(a - bestCents) <= 1e-9) {
                // tie (octave ambiguity): prefer the user's tapped string,
                // else the lowest string (lower index = lower pitch)
                val manual = manualStringIndex
                if (bestIdx != manual && (manual == i || i < bestIdx)) {
                    bestCents = a
                    bestIdx = i
                }
            }
        }
        if (bestIdx < 0 || bestCents > MATCH_CENTS) {
            // spec step 3: min |cents| > 50 → no match
            return TuningResult(
                freq = freq, midi = midi, note = note, cents = 0,
                targetNote = "", targetFreq = 0.0, stringIndex = -1,
                confidence = detection.confidence, rms = rms,
            )
        }

        val targetFreq = targetFreqs[bestIdx]
        val cents = NoteMath.centsBetween(freq, targetFreq).roundToInt().coerceIn(-50, 50)
        return TuningResult(
            freq = freq, midi = midi, note = note, cents = cents,
            targetNote = targetNotes[bestIdx], targetFreq = targetFreq,
            stringIndex = bestIdx, confidence = detection.confidence, rms = rms,
        )
    }

    companion object {
        /** spec edge case: windows below this RMS are silence */
        const val RMS_SILENCE = 0.002

        /** spec step 3: no match when the nearest string is off by > 50 cents */
        const val MATCH_CENTS = 50.0
    }
}
