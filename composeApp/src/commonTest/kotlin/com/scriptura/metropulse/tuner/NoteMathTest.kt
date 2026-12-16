package com.scriptura.metropulse.tuner

import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* NoteMathTest — frequency ↔ MIDI ↔ note name ↔ cents round trips,
 * accidental parsing for every preset note name, calibration scaling. */
class NoteMathTest {

    @Test
    fun midi69_isA4_440Hz() {
        assertEquals(440.0, NoteMath.midiToFreq(69), 1e-9)
        assertEquals(69, NoteMath.nearestMidi(440.0))
        assertEquals("A4", NoteMath.noteWithOctave(69))
    }

    @Test
    fun openStringFrequencies_matchTheirNoteNames() {
        // the spec frequency table
        val table = listOf(
            "E2" to 82.41, "A2" to 110.0, "D3" to 146.83, "G3" to 196.0, "B3" to 246.94, "E4" to 329.63,
            "B1" to 61.74, "G4" to 392.0, "A4" to 440.0,
            "E1" to 41.20, "A1" to 55.0, "D2" to 73.42, "G2" to 98.0,
            "B0" to 30.87, "C4" to 261.63,
        )
        for ((name, freq) in table) {
            val target = NoteMath.midiToFreq(NoteMath.parseMidi(name))
            assertTrue(abs(NoteMath.centsBetween(freq, target)) < 1.5,
                "$name table value $freq Hz vs equal-tempered $target Hz")
        }
    }

    @Test
    fun everyPresetNoteNameParses() {
        for (preset in TuningPresets.ALL) {
            assertTrue(preset.strings.isNotEmpty(), "${preset.id} has strings")
            for (s in preset.strings) {
                val midi = NoteMath.parseMidi(s) // must parse (sharps AND flats)
                assertTrue(midi in 20..96, "${preset.id}: '$s' in the plausible instrument range")
                // the engine's guarantee: parse → frequency → detect round trips
                assertEquals(midi, NoteMath.nearestMidi(NoteMath.midiToFreq(midi)),
                    "${preset.id}: '$s' survives the frequency round trip")
            }
        }
        assertEquals(22, TuningPresets.ALL.size, "spec: 22 presets")
    }

    @Test
    fun enharmonicsMapToSameMidi() {
        assertEquals(NoteMath.parseMidi("D#2"), NoteMath.parseMidi("Eb2"))
        assertEquals(NoteMath.parseMidi("G#3"), NoteMath.parseMidi("Ab3"))
        assertEquals(39, NoteMath.parseMidi("Eb2"))
        assertEquals(77.78, NoteMath.midiToFreq(39), 0.01)
    }

    @Test
    fun centsBetween_semitoneIs100Cents() {
        val up = 440.0 * 2.0.pow(1.0 / 12.0)
        assertEquals(100.0, NoteMath.centsBetween(up, 440.0), 1e-6)
        assertEquals(-100.0, NoteMath.centsBetween(440.0, up), 1e-6)
    }

    @Test
    fun calibration_scalesEveryTarget() {
        // spec: calibratedFreq = targetFreq * (calibration / 440)
        assertEquals(435.0, NoteMath.midiToFreq(69, calibration = 435.0), 1e-9)
        val e2_435 = NoteMath.midiToFreq(NoteMath.parseMidi("E2"), calibration = 435.0)
        assertEquals(82.41 * (435.0 / 440.0), e2_435, 0.01)
        // round trip
        assertEquals(69.0, NoteMath.freqToMidi(435.0, calibration = 435.0), 1e-9)
    }

    @Test
    fun frequencyToMidiRoundTrip_acrossTheWholeRange() {
        for (midi in 28..88) {
            assertEquals(midi, NoteMath.nearestMidi(NoteMath.midiToFreq(midi)), "round trip midi $midi")
        }
    }

    @Test
    fun octaveNumbers_followScientificNotation() {
        assertEquals(2, NoteMath.octaveOf(NoteMath.parseMidi("E2")))
        assertEquals(1, NoteMath.octaveOf(NoteMath.parseMidi("B1")))
        assertEquals(4, NoteMath.octaveOf(NoteMath.parseMidi("G4")))
        assertEquals(-1, NoteMath.octaveOf(NoteMath.parseMidi("B0") - 12)) // C0
        assertEquals(0, NoteMath.centsBetween(82.41, 82.41).toInt())
    }
}
