package com.scriptura.metropulse.ui.theory

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* Unit tests for the Harmonic Spatial Studio engine — the 11 scales,
 * 7th chords, the Circle-of-Fifths relative chords, key signatures and
 * the fretboard MIDI pitches (spec §1 item 7). */
class TheoryEngineTest {

    /* ── the 11 scales ──────────────────────────────────────────────── */

    @Test
    fun elevenModesWithExactSteps() {
        assertEquals(11, TheoryEngine.MODES.size)
        val expected = listOf(
            "Major" to listOf(0, 2, 4, 5, 7, 9, 11),
            "Natural Minor" to listOf(0, 2, 3, 5, 7, 8, 10),
            "Harmonic Minor" to listOf(0, 2, 3, 5, 7, 8, 11),
            "Melodic Minor" to listOf(0, 2, 3, 5, 7, 9, 11),
            "Dorian" to listOf(0, 2, 3, 5, 7, 9, 10),
            "Phrygian" to listOf(0, 1, 3, 5, 7, 8, 10),
            "Lydian" to listOf(0, 2, 4, 6, 7, 9, 11),
            "Mixolydian" to listOf(0, 2, 4, 5, 7, 9, 10),
            "Major Pentatonic" to listOf(0, 2, 4, 7, 9),
            "Minor Pentatonic" to listOf(0, 3, 5, 7, 10),
            "Blues" to listOf(0, 3, 5, 6, 7, 10),
        )
        expected.forEachIndexed { i, (name, steps) ->
            assertEquals(name, TheoryEngine.MODES[i].name)
            assertEquals(steps, TheoryEngine.MODES[i].steps)
        }
        // the exact W/H patterns from the spec
        assertEquals("W • W • H • W • W • W • H", TheoryEngine.MODES[0].pattern)
        assertEquals("W • H • W • W • H • A2 • H", TheoryEngine.MODES[2].pattern)
        assertEquals("m3 • W • H • H • m3 • W", TheoryEngine.MODES[10].pattern)
    }

    /* ── diatonic chords ────────────────────────────────────────────── */

    @Test
    fun cMajorTriadsAndSevenths() {
        val triads = TheoryEngine.diatonicChords(0, TheoryEngine.MODES[0], false, false)
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim"), triads.map { it.symbol })
        assertEquals(listOf("1•I", "2•ii", "3•iii", "4•IV", "5•V", "6•vi", "7•vii°"), triads.map { it.numeral })

        val sevenths = TheoryEngine.diatonicChords(0, TheoryEngine.MODES[0], true, false)
        assertEquals(
            listOf("Cmaj7", "Dm7", "Em7", "Fmaj7", "G7", "Am7", "Bm7b5"),
            sevenths.map { it.symbol },
        )
        assertEquals(TheoryEngine.MAJ7, sevenths[0].quality)
        assertEquals(TheoryEngine.M7B5, sevenths[6].quality)
    }

    @Test
    fun cNaturalMinorTriadsSpellWithFlats() {
        val triads = TheoryEngine.diatonicChords(0, TheoryEngine.MODES[1], false, true)
        assertEquals(listOf("Cm", "Ddim", "Eb", "Fm", "Gm", "Ab", "Bb"), triads.map { it.symbol })
        // the energy nodes adapt to 5/6/7 degrees
        assertEquals(7, TheoryEngine.diatonicChords(2, TheoryEngine.MODES[0], false, false).size)
        assertEquals(5, TheoryEngine.diatonicChords(0, TheoryEngine.MODES[8], false, false).size)
        assertEquals(6, TheoryEngine.diatonicChords(0, TheoryEngine.MODES[10], false, false).size)
    }

    /* ── 7th chord qualities (the 2×2 pills) ────────────────────────── */

    @Test
    fun seventhChordIntervals() {
        assertEquals(listOf(0, 4, 7, 11), TheoryEngine.MAJ7.intervals)
        assertEquals(listOf(0, 3, 7, 10), TheoryEngine.M7.intervals)
        assertEquals(listOf(0, 4, 7, 10), TheoryEngine.DOM7.intervals)
        assertEquals(listOf(0, 3, 6, 10), TheoryEngine.M7B5.intervals)
        assertEquals(listOf("1-3-5-7", "1-b3-5-b7", "1-3-5-b7", "1-b3-b5-b7"), TheoryEngine.SEVENTH_PILLS.map { it.formula })
        assertEquals(listOf("1-3-5", "1-b3-5", "1-b3-b5", "1-4-5"), TheoryEngine.TRIAD_PILLS.map { it.formula })
    }

    /* ── the true Circle-of-Fifths relative chords ──────────────────── */

    @Test
    fun relativeChordsMatchTheSpecPairs() {
        val rel = TheoryEngine::relativeChord
        assertEquals("Am", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.MAJ)), false))
        assertEquals("Am7", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.MAJ7)), false))
        assertEquals("Ebmaj", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.MIN)), false))
        assertEquals("Ebmaj7", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.M7)), false))
        assertEquals("Bm7b5", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.DOM7)), false))
        assertEquals("Am7", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.SUS4)), false))
        // dim ↔ m7b5 complete each other by (b)adding the b7
        assertEquals("Cm7b5", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.DIM)), false))
        assertEquals("Cdim", TheoryEngine.chordSymbol(rel(TheoryEngine.ChordRef(0, TheoryEngine.M7B5)), false))
    }

    /* ── key signatures ─────────────────────────────────────────────── */

    @Test
    fun keySignatures() {
        assertEquals(0, TheoryEngine.keySigOfMajor(0).count)                       // C
        assertEquals(listOf("F#"), TheoryEngine.keySigOfMajor(7).names)            // G — 1 sharp
        assertEquals(listOf("Bb", "Eb", "Ab"), TheoryEngine.keySigOfMajor(3).names) // Eb — 3 flats
        assertTrue(TheoryEngine.keySigOfMajor(3).flats)
        assertEquals(5, TheoryEngine.keySigOfMajor(1).count)                       // Db — 5 flats
        assertEquals(6, TheoryEngine.keySigOfMajor(6).count)                       // F# — 6 sharps
    }

    @Test
    fun signatureReadoutsMatchTheSpec() {
        assertEquals(
            "C Major • Relative Minor: Am • 0 sharps/flats",
            TheoryEngine.signatureText(0, TheoryEngine.MODES[0]),
        )
        assertEquals(
            "G Major • Relative Minor: Em • 1 sharp (F#)",
            TheoryEngine.signatureText(7, TheoryEngine.MODES[0]),
        )
        assertEquals(
            "C Natural Minor • Relative Major: Eb • 3 flats (Bb, Eb, Ab)",
            TheoryEngine.signatureText(0, TheoryEngine.MODES[1]),
        )
    }

    /* ── fretboard MIDI pitches ─────────────────────────────────────── */

    @Test
    fun instrumentOpenStringPitches() {
        assertEquals(listOf(64, 59, 55, 50, 45, 40), TheoryEngine.GUITAR.opens) // E4-B3-G3-D3-A2-E2
        assertEquals(listOf(43, 38, 33, 28), TheoryEngine.BASS.opens)           // G2-D2-A1-E1
        assertEquals(listOf(69, 64, 60, 55), TheoryEngine.UKE.opens)            // A4-E4-C4-G4 (re-entrant)
        assertEquals(64, TheoryEngine.fretMidi(59, 5))   // B3 + 5 frets = E4
        assertEquals(55, TheoryEngine.fretMidi(28, 27))  // bass E1 up two octaves
    }

    /* ── pitch + synth sanity ───────────────────────────────────────── */

    @Test
    fun pitchAndSynthesis() {
        assertEquals(440.0, TheoryEngine.hz(69), 0.0001)
        assertEquals(261.6255653, TheoryEngine.hz(60), 0.001)
        val block = TheorySynth.render(listOf(60, 64, 67, 71), ChordPlaybackStyle.BLOCK)
        val arp = TheorySynth.render(listOf(60, 64, 67, 71), ChordPlaybackStyle.ARPEGGIO)
        assertTrue(block.isNotEmpty() && arp.isNotEmpty())
        assertTrue(arp.size > block.size)  // the 3×155 ms voice stagger adds tail
        assertEquals(0.82f, block.maxOf { kotlin.math.abs(it) }, 0.01f)
    }
}
