package com.scriptura.metropulse.ui.theory

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/* ═══════════════════════════════════════════════════════════════════════
 * "Harmonic Spatial Studio" — the pure music-theory engine behind the
 * rebuilt Music Theory dashboard (v1.65.0). No Compose, no platform code:
 * every value the UI shows is computed here from semitone math so it can
 * be unit-tested in commonTest.
 *
 *   • 11 scale modes with exact step arrays and W/H/m3/A2 patterns.
 *   • Chord qualities — the 4 triads + 4 sevenths the voicing pills use,
 *     plus extra qualities (aug/sus2/6/dim7/…) needed to NAME every
 *     diatonic chord of every mode (scale-tone snapping, so pentatonic
 *     and blues modes still produce sensible chords).
 *   • Circle of Fifths — the 12 outer majors / 12 inner relative minors,
 *     key signatures with exact sharp/flat lists, the key readout line.
 *   • Relative chords (the true Circle-of-Fifths pairs from the spec:
 *     Cmaj↔Am, Cmaj7↔Am7, Cm↔Ebmaj, Cm7↔Ebmaj7, C7↔Bm7b5, Csus4↔Am7,
 *     and the natural add/remove-b7 completions for dim/m7b5).
 *   • Instruments — guitar E4-B3-G3-D3-A2-E2, bass G2-D2-A1-E1,
 *     ukulele re-entrant A4-E4-C4-G4, all as open-string MIDI arrays.
 *   • Interval telemetry — the 8 rows with their Perfect / Consonant /
 *     Dissonant classification and semitone offsets.
 * ═══════════════════════════════════════════════════════════════════════ */

object TheoryEngine {

    /* ── note spelling ──────────────────────────────────────────────── */

    val SHARP_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val FLAT_NAMES = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    fun noteName(pc: Int, useFlats: Boolean) =
        (if (useFlats) FLAT_NAMES else SHARP_NAMES)[pc.mod(12)]

    /* ── the 11 scale modes (spec order, exact patterns) ────────────── */

    data class ScaleMode(val name: String, val steps: List<Int>, val pattern: String)

    val MODES = listOf(
        ScaleMode("Major", listOf(0, 2, 4, 5, 7, 9, 11), "W • W • H • W • W • W • H"),
        ScaleMode("Natural Minor", listOf(0, 2, 3, 5, 7, 8, 10), "W • H • W • W • H • W • W"),
        ScaleMode("Harmonic Minor", listOf(0, 2, 3, 5, 7, 8, 11), "W • H • W • W • H • A2 • H"),
        ScaleMode("Melodic Minor", listOf(0, 2, 3, 5, 7, 9, 11), "W • H • W • W • W • W • H"),
        ScaleMode("Dorian", listOf(0, 2, 3, 5, 7, 9, 10), "W • H • W • W • W • H • W"),
        ScaleMode("Phrygian", listOf(0, 1, 3, 5, 7, 8, 10), "H • W • W • W • H • W • W"),
        ScaleMode("Lydian", listOf(0, 2, 4, 6, 7, 9, 11), "W • W • W • H • W • W • H"),
        ScaleMode("Mixolydian", listOf(0, 2, 4, 5, 7, 9, 10), "W • W • H • W • W • H • W"),
        ScaleMode("Major Pentatonic", listOf(0, 2, 4, 7, 9), "W • W • m3 • W • m3"),
        ScaleMode("Minor Pentatonic", listOf(0, 3, 5, 7, 10), "m3 • W • W • m3 • W"),
        ScaleMode("Blues", listOf(0, 3, 5, 6, 7, 10), "m3 • W • H • H • m3 • W"),
    )

    const val MAJOR_IDX = 0
    const val NATURAL_MINOR_IDX = 1

    /* ── chord qualities ────────────────────────────────────────────── */

    data class ChordQuality(
        val id: String,
        val intervals: List<Int>,
        val displaySuffix: String,   // how a diatonic symbol is built (major = bare letter)
        val pillSuffix: String,      // how the voicing pill labels it ([R]maj)
        val formula: String,         // the 1-3-5 style formula under the pill
        val sevenths: Boolean,
    )

    val MAJ = ChordQuality("maj", listOf(0, 4, 7), "", "maj", "1-3-5", false)
    val MIN = ChordQuality("m", listOf(0, 3, 7), "m", "m", "1-b3-5", false)
    val DIM = ChordQuality("dim", listOf(0, 3, 6), "dim", "dim", "1-b3-b5", false)
    val SUS4 = ChordQuality("sus4", listOf(0, 5, 7), "sus4", "sus4", "1-4-5", false)
    val AUG = ChordQuality("aug", listOf(0, 4, 8), "aug", "aug", "1-3-#5", false)
    val SUS2 = ChordQuality("sus2", listOf(0, 2, 7), "sus2", "sus2", "1-2-5", false)
    val P5 = ChordQuality("5", listOf(0, 7), "5", "5", "1-5", false)
    val MAJ7 = ChordQuality("maj7", listOf(0, 4, 7, 11), "maj7", "maj7", "1-3-5-7", true)
    val M7 = ChordQuality("m7", listOf(0, 3, 7, 10), "m7", "m7", "1-b3-5-b7", true)
    val DOM7 = ChordQuality("7", listOf(0, 4, 7, 10), "7", "7", "1-3-5-b7", true)
    val M7B5 = ChordQuality("m7b5", listOf(0, 3, 6, 10), "m7b5", "m7b5", "1-b3-b5-b7", true)
    val DIM7 = ChordQuality("dim7", listOf(0, 3, 6, 9), "dim7", "dim7", "1-b3-b5-bb7", true)
    val MAJ6 = ChordQuality("maj6", listOf(0, 4, 7, 9), "maj6", "maj6", "1-3-5-6", true)

    /** The 2×2 voicing pills exactly as the spec fixes them. */
    val TRIAD_PILLS = listOf(MAJ, MIN, DIM, SUS4)
    val SEVENTH_PILLS = listOf(MAJ7, M7, DOM7, M7B5)
    fun pills(sevenths: Boolean) = if (sevenths) SEVENTH_PILLS else TRIAD_PILLS

    private val ALL_QUALITIES = TRIAD_PILLS + SEVENTH_PILLS + listOf(AUG, SUS2, P5, DIM7, MAJ6)

    fun qualityById(id: String): ChordQuality = ALL_QUALITIES.firstOrNull { it.id == id } ?: MAJ

    /* ── diatonic chords via scale-tone snapping ────────────────────── */

    data class DiatonicChord(
        val degree: Int,          // 0-based scale degree
        val chordRootPc: Int,     // absolute pitch class of the chord root
        val quality: ChordQuality,
        val symbol: String,       // e.g. "Cmaj7", "Bm7b5", "F", "Bdim"
        val numeral: String,      // e.g. "1•I", "7•viiø"
    )

    private val ROMAN = listOf("I", "II", "III", "IV", "V", "VI", "VII")

    fun numeralFor(degree: Int, q: ChordQuality): String {
        val base = ROMAN[degree % 7]
        return when (q.id) {
            MAJ.id -> base
            MIN.id -> base.lowercase()
            DIM.id -> base.lowercase() + "°"
            AUG.id -> base + "+"
            SUS4.id -> base + "sus4"
            SUS2.id -> base.lowercase() + "sus2"
            P5.id -> base + "5"
            MAJ7.id -> base + "maj7"
            M7.id -> base.lowercase()
            DOM7.id -> base + "7"
            M7B5.id -> base.lowercase() + "ø"
            DIM7.id -> base.lowercase() + "°7"
            MAJ6.id -> base + "6"
            else -> base
        }
    }

    /** Pitch classes the scale covers. */
    fun scalePcs(rootPc: Int, mode: ScaleMode) =
        mode.steps.map { (rootPc + it).mod(12) }.toSet()

    /**
     * Build the diatonic chord of [degree] by snapping to scale tones:
     * third = nearest scale tone 2..5 semitones above the chord root
     * (preferring 3rd/4th), fifth = nearest 6..8 (giving dim when only 6
     * exists), seventh = nearest 9..11. Works for every mode including
     * the pentatonics and blues.
     */
    fun diatonicAt(rootPc: Int, mode: ScaleMode, sevenths: Boolean, degree: Int, useFlats: Boolean): DiatonicChord {
        val pcs = scalePcs(rootPc, mode)
        val n = mode.steps.size
        val d = degree.mod(n)
        val chordRootPc = (rootPc + mode.steps[d]).mod(12)
        val above = (1..11).filter { (chordRootPc + it).mod(12) in pcs }
        val third = above.firstOrNull { it in 3..4 }
            ?: above.firstOrNull { it in 2..5 } ?: 3
        val fifth = above.firstOrNull { it in 6..8 } ?: (third + 3).coerceAtMost(8)
        val seventh = above.firstOrNull { it in 9..11 } ?: 10
        val q = if (sevenths) seventhQuality(third, fifth, seventh) else triadQuality(third, fifth)
        val symbol = noteName(chordRootPc, useFlats) + q.displaySuffix
        return DiatonicChord(d, chordRootPc, q, symbol, "${d + 1}•${numeralFor(d, q)}")
    }

    private fun triadQuality(third: Int, fifth: Int): ChordQuality = when (third to fifth) {
        4 to 7 -> MAJ
        3 to 7 -> MIN
        3 to 6 -> DIM
        4 to 8 -> AUG
        5 to 7 -> SUS4
        2 to 7 -> SUS2
        else -> if (third == 4) MAJ else MIN
    }

    private fun seventhQuality(third: Int, fifth: Int, seventh: Int): ChordQuality =
        when (third to fifth) {
            4 to 7 -> if (seventh == 11) MAJ7 else if (seventh == 10) DOM7 else MAJ6
            3 to 7 -> if (seventh == 10) M7 else M7
            3 to 6 -> if (seventh == 10) M7B5 else DIM7
            else -> DOM7
        }

    fun diatonicChords(rootPc: Int, mode: ScaleMode, sevenths: Boolean, useFlats: Boolean) =
        (0 until mode.steps.size).map { diatonicAt(rootPc, mode, sevenths, it, useFlats) }

    /* ── circle of fifths, key signatures ───────────────────────────── */

    /** Outer ring, clockwise from 12 o'clock. */
    val COF_MAJORS = listOf("C", "G", "D", "A", "E", "B", "F#", "Db", "Ab", "Eb", "Bb", "F")
    val COF_MAJOR_PCS = listOf(0, 7, 2, 9, 4, 11, 6, 1, 8, 3, 10, 5)
    /** Inner ring — the relative minors at the same angular slots. */
    val COF_MINORS = listOf("Am", "Em", "Bm", "F#m", "C#m", "G#m", "D#m", "Bbm", "Fm", "Cm", "Gm", "Dm")
    val COF_MINOR_ROOT_PCS = listOf(9, 4, 11, 6, 1, 8, 3, 10, 5, 0, 7, 2)

    private val SHARP_ORDER = listOf("F#", "C#", "G#", "D#", "A#", "E#", "B#")
    private val FLAT_ORDER = listOf("Bb", "Eb", "Ab", "Db", "Gb", "Cb", "Fb")

    data class KeySig(val count: Int, val flats: Boolean, val names: List<String>)

    /** Key signature of the MAJOR key built on [majorRootPc]. */
    fun keySigOfMajor(majorRootPc: Int): KeySig {
        val idx = COF_MAJOR_PCS.indexOf(majorRootPc.mod(12))
        if (idx < 0) return KeySig(0, false, emptyList())
        return if (idx <= 6) KeySig(idx, false, SHARP_ORDER.take(idx))
        else KeySig(12 - idx, true, FLAT_ORDER.take(12 - idx))
    }

    /** Which accidental family a key spells its notes with. */
    fun usesFlats(rootPc: Int, mode: ScaleMode): Boolean =
        if (mode.name == "Major") keySigOfMajor(rootPc).flats
        else keySigOfMajor((rootPc + 3).mod(12)).flats

    /** The readout line under the orb, e.g.
     *  "C Natural Minor • Relative Major: Eb • 3 flats (Bb, Eb, Ab)". */
    fun signatureText(rootPc: Int, mode: ScaleMode): String {
        val flats = usesFlats(rootPc, mode)
        val name = noteName(rootPc, flats)
        val tail: String
        val rel: String
        if (mode.name == "Major") {
            val sig = keySigOfMajor(rootPc)
            rel = noteName((rootPc + 9).mod(12), flats) + "m"
            tail = accidentalTail(sig)
        } else {
            val sig = keySigOfMajor((rootPc + 3).mod(12))
            rel = noteName((rootPc + 3).mod(12), flats)
            tail = accidentalTail(sig)
        }
        return "$name ${mode.name} • Relative ${if (mode.name == "Major") "Minor" else "Major"}: $rel • $tail"
    }

    private fun accidentalTail(sig: KeySig): String = when {
        sig.count == 0 -> "0 sharps/flats"
        sig.flats && sig.count == 1 -> "1 flat (${sig.names.joinToString(", ")})"
        sig.flats -> "${sig.count} flats (${sig.names.joinToString(", ")})"
        sig.count == 1 -> "1 sharp (${sig.names.joinToString(", ")})"
        else -> "${sig.count} sharps (${sig.names.joinToString(", ")})"
    }

    /* ── relative chords (the true Circle-of-Fifths pairs) ──────────── */

    data class ChordRef(val rootPc: Int, val quality: ChordQuality) {
        fun midis(baseMidi: Int = 60): List<Int> {
            val rootMidi = baseMidi + (rootPc - baseMidi).mod(12)
            return quality.intervals.map { rootMidi + it }
        }
    }

    /** maj↔min +9, maj7↔m7 +9, min↔maj +3, m7↔maj7 +3, 7↔m7b5 −1,
     *  sus4↔m7 +9 — dim/m7b5 complete each other by (b)adding the b7. */
    fun relativeChord(ref: ChordRef): ChordRef = when (ref.quality.id) {
        MAJ.id -> ChordRef((ref.rootPc + 9).mod(12), MIN)
        MAJ7.id -> ChordRef((ref.rootPc + 9).mod(12), M7)
        MIN.id -> ChordRef((ref.rootPc + 3).mod(12), MAJ)
        M7.id -> ChordRef((ref.rootPc + 3).mod(12), MAJ7)
        DOM7.id -> ChordRef((ref.rootPc + 11).mod(12), M7B5)
        SUS4.id -> ChordRef((ref.rootPc + 9).mod(12), M7)
        DIM.id -> ChordRef(ref.rootPc, M7B5)
        M7B5.id -> ChordRef(ref.rootPc, DIM)
        else -> ChordRef((ref.rootPc + 9).mod(12), MIN)
    }

    /** true when the relative chord lives on the orb's inner minor ring. */
    fun relativeIsMinor(q: ChordQuality) = q.id in listOf(MIN.id, M7.id, M7B5.id, DIM.id)

    fun chordSymbol(ref: ChordRef, useFlats: Boolean) =
        noteName(ref.rootPc, useFlats) + ref.quality.displaySuffix

    /* ── instruments ────────────────────────────────────────────────── */

    data class Instrument(val id: String, val label: String, val opens: List<Int>)

    // open string MIDI, listed high string first (top row of the deck)
    val GUITAR = Instrument("guitar", "Guitar", listOf(64, 59, 55, 50, 45, 40)) // E4 B3 G3 D3 A2 E2
    val BASS = Instrument("bass", "Bass", listOf(43, 38, 33, 28))               // G2 D2 A1 E1
    val UKE = Instrument("uke", "Uke", listOf(69, 64, 60, 55))                  // A4 E4 C4 G4
    val STRING_INSTRUMENTS = listOf(GUITAR, BASS, UKE)

    /** Fret spans the deck cycles through: inclusive fret ranges. */
    val FRET_SPANS = listOf(1..5, 5..9, 9..12)
    fun spanLabel(span: IntRange) = "Frets ${span.first}–${span.last}"

    fun fretMidi(openMidi: Int, fret: Int) = openMidi + fret

    /* ── interval telemetry ─────────────────────────────────────────── */

    enum class Kind { PERFECT, CONSONANT, DISSONANT }

    data class TelemetryRow(val abbr: String, val quality: String, val semitones: Int, val kind: Kind)

    val TELEMETRY = listOf(
        TelemetryRow("P1", "Perfect", 0, Kind.PERFECT),
        TelemetryRow("m2", "Dissonant", 1, Kind.DISSONANT),
        TelemetryRow("M2", "Dissonant", 2, Kind.DISSONANT),
        TelemetryRow("m3", "Consonant", 3, Kind.CONSONANT),
        TelemetryRow("M3", "Consonant", 4, Kind.CONSONANT),
        TelemetryRow("P4", "Perfect", 5, Kind.PERFECT),
        TelemetryRow("P5", "Perfect", 7, Kind.PERFECT),
        TelemetryRow("M7", "Consonant", 11, Kind.CONSONANT),
    )

    /* ── pitch helpers ──────────────────────────────────────────────── */

    /** f = 440 × 2^((m − 69) / 12) — the spec's conversion. */
    fun hz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)
}
