package com.scriptura.metropulse.chords

/* Chord progressions — the six degree patterns of the chord-diagrams library
 * (I-IV-V, I-V-vi-IV, ii-V-I, I-vi-IV-V, I-IV-vi-V, ii-IV-I-V) mapped
 * degree-for-degree through the MAJOR scale or the natural MINOR scale of the
 * selected key, for every instrument and every key (user: "add chords
 * progressions in their right places. If C major has chord progression add in
 * major and if in minor then add in minor same way for all instruments and
 * all scales").
 *
 * Major progressions match the library's own pre-baked progression files
 * chord-for-chord (verified: 1,056 chords, identical voicings/names). Minor
 * progressions map the SAME degree patterns through the natural-minor scale
 * (i ii° III iv v VI VII), so "I-V-vi-IV in C major" becomes "i-v-VI-iv in
 * C minor" = Cm Gm G♯ Fm. Every chord these progressions need (maj/min/dim
 * on every root) exists in the bundled data for every instrument. */

enum class ScaleMode(val label: String) { MAJOR("Major"), MINOR("Minor") }

/** One chord of a progression: its scale numeral and the library chord key. */
data class ProgChord(val numeral: String, val root: String, val quality: String)

/** Degree patterns (0-based scale degrees) in the library's own order. */
val PROGRESSION_PATTERNS = listOf(
    listOf(0, 3, 4),       // I-IV-V
    listOf(0, 4, 5, 3),    // I-V-vi-IV
    listOf(1, 4, 0),       // ii-V-I
    listOf(0, 5, 3, 4),    // I-vi-IV-V
    listOf(0, 3, 5, 4),    // I-IV-vi-V
    listOf(1, 3, 0, 4),    // ii-IV-I-V
)

private val MAJOR_LABELS = listOf("I-IV-V", "I-V-vi-IV", "ii-V-I", "I-vi-IV-V", "I-IV-vi-V", "ii-IV-I-V")
private val MINOR_LABELS = listOf("i-iv-v", "i-v-VI-iv", "ii°-v-i", "i-VI-iv-v", "i-iv-VI-v", "ii°-iv-i-v")

private val MAJOR_SEMITONES = listOf(0, 2, 4, 5, 7, 9, 11)
private val MINOR_SEMITONES = listOf(0, 2, 3, 5, 7, 8, 10)

/** Triad quality on each scale degree: major I ii iii IV V vi vii° /
 *  natural minor i ii° III iv v VI VII. */
private val MAJOR_DEGREE_QUALITIES = listOf("maj", "min", "min", "maj", "maj", "min", "dim")
private val MINOR_DEGREE_QUALITIES = listOf("min", "dim", "maj", "min", "min", "maj", "maj")

fun progressionLabel(mode: ScaleMode, patternIndex: Int): String =
    if (mode == ScaleMode.MAJOR) MAJOR_LABELS[patternIndex] else MINOR_LABELS[patternIndex]

private fun numeralOf(degree: Int, quality: String): String {
    val roman = listOf("I", "II", "III", "IV", "V", "VI", "VII")[degree]
    val text = if (quality == "maj") roman else roman.lowercase()
    return if (quality == "dim") "$text°" else text
}

/** The progression for one instrument / key / scale / pattern. Chords are
 *  looked up in the bundled exact library; null when a needed chord has no
 *  bundled diagram (never happens for the bundled quality lists — kept as a
 *  guard so the UI can fall back gracefully). */
fun buildProgression(instId: String, keyRoot: String, mode: ScaleMode, patternIndex: Int): List<ProgChord>? {
    val rootPc = NOTE_NAMES.indexOf(keyRoot)
    if (rootPc < 0 || patternIndex !in PROGRESSION_PATTERNS.indices) return null
    val semitones = if (mode == ScaleMode.MAJOR) MAJOR_SEMITONES else MINOR_SEMITONES
    val degreeQualities = if (mode == ScaleMode.MAJOR) MAJOR_DEGREE_QUALITIES else MINOR_DEGREE_QUALITIES
    val out = mutableListOf<ProgChord>()
    for (d in PROGRESSION_PATTERNS[patternIndex]) {
        val root = NOTE_NAMES[(rootPc + semitones[d]) % 12]
        val quality = degreeQualities[d]
        if (ChordLibrary.load(instId, root, quality) == null) return null
        out.add(ProgChord(numeralOf(d, quality), root, quality))
    }
    return out
}
