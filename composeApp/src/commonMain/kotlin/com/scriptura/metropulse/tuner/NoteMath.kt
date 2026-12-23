package com.scriptura.metropulse.tuner

import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/* NoteMath — frequency ↔ MIDI ↔ note-name ↔ cents conversions for the tuner
 * engine (pure Kotlin, common code).
 *
 * Calibration: A4 defaults to 440 Hz and is adjustable 415–466 Hz. All
 * target frequencies scale by the same factor:
 *   targetFreq   = 440.0 * 2^((midi - 69) / 12)
 *   calibratedFreq = targetFreq * (calibration / 440.0)
 * which folds into midiToFreq(midi, calibration) = calibration · 2^((midi-69)/12).
 */
object NoteMath {

    /** chromatic note names, indexed by pitch class (C = 0 … B = 11) */
    val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private val LETTER_SEMITONE = mapOf(
        'C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11,
    )

    /** MIDI note → frequency in Hz, with A4 = `calibration` Hz (440 default). */
    fun midiToFreq(midi: Int, calibration: Double = 440.0): Double =
        calibration * 2.0.pow((midi - 69) / 12.0)

    /** Frequency → (fractional) MIDI note number, A4 = `calibration` Hz. */
    fun freqToMidi(freq: Double, calibration: Double = 440.0): Double =
        69.0 + 12.0 * log2(freq / calibration)

    /** Frequency → nearest integer MIDI note number. */
    fun nearestMidi(freq: Double, calibration: Double = 440.0): Int =
        freqToMidi(freq, calibration).roundToInt()

    /** pitch class name ("C", "C#", …) for a MIDI note number. */
    fun noteName(midi: Int): String = NOTE_NAMES[midi.mod(12)]

    /** scientific octave number for a MIDI note number (midi 69 → octave 4). */
    fun octaveOf(midi: Int): Int = midi.floorDiv(12) - 1

    /** MIDI note → "E2", "A4", "Bb1" … (name + scientific octave). */
    fun noteWithOctave(midi: Int): String = noteName(midi) + octaveOf(midi)

    /** MIDI cents between two frequencies (100 cents = one semitone). */
    fun centsBetween(freq: Double, target: Double): Double = 1200.0 * log2(freq / target)

    /**
     * Parse a note name like "E2", "A4", "F#3", "Bb1", "Gb3" into its MIDI
     * number. Supports sharp (#) and flat (b) accidentals. Enharmonics map
     * to the same MIDI number (Eb2 == D#2 == 39).
     */
    fun parseMidi(note: String): Int {
        val s = note.trim()
        if (s.isEmpty()) throw IllegalArgumentException("empty note name")
        val letter = s[0].uppercaseChar()
        val base = LETTER_SEMITONE[letter]
            ?: throw IllegalArgumentException("not a note letter: $note")
        var i = 1
        var semitone = base
        while (i < s.length && (s[i] == '#' || s[i] == 'b')) {
            semitone += if (s[i] == '#') 1 else -1
            i++
        }
        if (i >= s.length) throw IllegalArgumentException("missing octave: $note")
        val octave = s.substring(i).toIntOrNull()
            ?: throw IllegalArgumentException("bad octave: $note")
        return (octave + 1) * 12 + semitone
    }
}
