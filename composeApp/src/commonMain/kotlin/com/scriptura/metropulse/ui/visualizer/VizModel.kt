package com.scriptura.metropulse.ui.visualizer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.scriptura.metropulse.chords.NOTE_NAMES
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.tuner.NoteMath
import com.scriptura.metropulse.tuner.TuningPreset
import com.scriptura.metropulse.tuner.TuningPresets

/* Visualizer model — pure-Kotlin state + theory math behind the Guitar
 * Visualizer screen (the fretboard that lights up). ZERO new assets and
 * ZERO new audio stack: scales/chords are semitone math over chords'
 * NOTE_NAMES, the audible taps reuse the chord library's strum pipeline,
 * and the live-mic loop reuses the tuner's AudioCapture → RingBuffer →
 * TunerEngine (YIN) chain verbatim. All copy is bilingual through ne(). */

/* ───────────────────────────── palette ───────────────────────────── */

object VizColors {
    const val BG = 0xFF0E1115          // screen background / fret-number slot
    const val WOOD_TOP = 0xFF281A11    // rosewood gradient top
    const val WOOD_BOT = 0xFF382519    // rosewood gradient bottom
    const val NUT = 0xFFD8D0C5         // bone nut
    const val FRETS = 0xFF7B756F       // fret wires
    const val STRINGS = 0xFFA8A39D     // string metal
    const val INLAY = 0x28FFFFFF       // pearl dots
    const val FRET_NUM = 0xFF8C929A    // gutter numbers
    const val LABEL = 0xFF0B1318       // dark text on bright markers
    const val LAYER_A = 0xFF27C8E8     // cyan — scale layer
    const val LAYER_B = 0xFFE94E9B     // magenta — chord layer
    const val TARGET = 0xFFF3C64F      // gold — target notes
    const val LIVE = 0xFFFFFFFF        // live-detected white ring
    const val LIVE_TINT = 0xFFB8F2FF   // in-tune ring tint (±6 cents)
    const val OFF = 0xFFFF5C5C         // off-scale coral ghost
    const val CARD = 0xFF12161B        // drawer surface
    const val CARD_2 = 0xFF1C2128      // drawer raised card
    const val CARD_SEL = 0xFF163842    // drawer selected card (cyan wash)
    const val CARD_GOLD = 0xFF3A2D1A   // drawer selected card (gold wash)
    const val CHIP = 0xFF232A31        // unselected chip
    const val DRAWER_TEXT = 0xFFE7EBF0
    const val DRAWER_MUTED = 0xFF8C929A
    const val ACCENT = 0xFF27C8E8
    const val GOLD = 0xFFF5B841
}

/* ───────────────────────────── scales ────────────────────────────── */

/** degree labels by semitone offset (kept in one place so chips, markers
 *  and the DISPLAY "1 2 3" mode all agree) */
fun degreeLabel(semis: Int): String = when (semis % 12) {
    0 -> "1"; 1 -> "♭2"; 2 -> "2"; 3 -> "♭3"; 4 -> "3"; 5 -> "4"
    6 -> "♭5"; 7 -> "5"; 8 -> "♭6"; 9 -> "6"; 10 -> "♭7"; else -> "7"
}

data class VizScale(
    val name: String,
    val steps: List<Int>,          // semitones above the root, ascending
    val group: String,             // SCALE TYPE collapsible group
)

/* 12 scales in the reference's five collapsible groups */
val VIZ_SCALES: List<VizScale> = listOf(
    VizScale("Major", listOf(0, 2, 4, 5, 7, 9, 11), "Major / Minor"),
    VizScale("Natural Minor", listOf(0, 2, 3, 5, 7, 8, 10), "Major / Minor"),
    VizScale("Pentatonic Major", listOf(0, 2, 4, 7, 9), "Pentatonic"),
    VizScale("Pentatonic Minor", listOf(0, 3, 5, 7, 10), "Pentatonic"),
    VizScale("Dorian", listOf(0, 2, 3, 5, 7, 9, 10), "Modes"),
    VizScale("Phrygian", listOf(0, 1, 3, 5, 7, 8, 10), "Modes"),
    VizScale("Lydian", listOf(0, 2, 4, 6, 7, 9, 11), "Modes"),
    VizScale("Mixolydian", listOf(0, 2, 4, 5, 7, 9, 10), "Modes"),
    VizScale("Locrian", listOf(0, 1, 3, 5, 6, 8, 10), "Modes"),
    VizScale("Harmonic Minor", listOf(0, 2, 3, 5, 7, 8, 11), "Minor Variants"),
    VizScale("Melodic Minor", listOf(0, 2, 3, 5, 7, 9, 11), "Minor Variants"),
    VizScale("Blues", listOf(0, 3, 5, 6, 7, 10), "Blues"),
)

val SCALE_GROUPS: List<String> =
    VIZ_SCALES.map { it.group }.distinct()

/* ───────────────────────────── chords ────────────────────────────── */

data class VizChordQuality(
    val name: String,
    val suffix: String,            // chord-symbol suffix ("", "m", "maj7", …)
    val steps: List<Int>,          // semitones above the root
    val group: String,             // CHORD TYPE collapsible group
)

/* 11 qualities × 12 roots — every one spelled from pure semitone math */
val VIZ_CHORD_QUALITIES: List<VizChordQuality> = listOf(
    VizChordQuality("Major", "", listOf(0, 4, 7), "Triads"),
    VizChordQuality("Minor", "m", listOf(0, 3, 7), "Triads"),
    VizChordQuality("Diminished", "dim", listOf(0, 3, 6), "Triads"),
    VizChordQuality("Augmented", "aug", listOf(0, 4, 8), "Triads"),
    VizChordQuality("Power Chord", "5", listOf(0, 7), "Triads"),
    VizChordQuality("Dominant 7th", "7", listOf(0, 4, 7, 10), "Sevenths"),
    VizChordQuality("Major 7th", "maj7", listOf(0, 4, 7, 11), "Sevenths"),
    VizChordQuality("Minor 7th", "m7", listOf(0, 3, 7, 10), "Sevenths"),
    VizChordQuality("Suspended 2nd", "sus2", listOf(0, 2, 7), "Suspended"),
    VizChordQuality("Suspended 4th", "sus4", listOf(0, 5, 7), "Suspended"),
    VizChordQuality("Sixth", "6", listOf(0, 4, 7, 9), "Sevenths"),
)

val CHORD_GROUPS: List<String> =
    VIZ_CHORD_QUALITIES.map { it.group }.distinct()

/* ──────────────────────────── boxes/CAGED ────────────────────────── */

/** fret window [min, max] (inclusive) of a BOX chip, relative to the root's
 *  lowest position on the low string. Index 0 = All (whole neck, null). */
fun boxWindow(boxIdx: Int, rootFretOnLowString: Int, pentatonic: Boolean): IntRange? {
    if (Idx0 == boxIdx) return null
    val r = rootFretOnLowString
    return if (pentatonic) when (boxIdx) {
        1 -> r..(r + 3); 2 -> (r + 3)..(r + 6); 3 -> (r + 6)..(r + 9)
        4 -> (r + 9)..(r + 12); else -> (r - 3)..r      // Box 5 wraps below
    } else when (boxIdx) {                              // CAGED positions
        1 -> (r + 8)..(r + 12)                          // C shape
        2 -> (r + 10)..(r + 14)                         // A shape
        3 -> (r + 3)..(r + 7)                           // G shape
        4 -> r..(r + 4)                                 // E shape
        else -> (r + 5)..(r + 9)                        // D shape
    }
}

private const val Idx0 = 0

/* ─────────────────────── reverse chord finder ────────────────────── */

data class VizChordMatch(
    val name: String,
    val quality: String,
    val rootIndex: Int,            // 0..11 pitch class of the root
    val extras: Int,               // selected notes the chord doesn't use
    val bassIsRoot: Boolean,       // false → slash chord Name/Bass
)

/** Identify the chord formed by [selectedClasses] (pitch classes 0..11 of
 *  the fingered shape). Exact subset matches first, fewest extras first. */
fun identifyChord(selectedClasses: Set<Int>): List<VizChordMatch> {
    if (selectedClasses.size < 2) return emptyList()
    val matches = mutableListOf<VizChordMatch>()
    for (q in VIZ_CHORD_QUALITIES) {
        for (r in 0..11) {
            val classes = q.steps.map { (r + it) % 12 }.toSet()
            if (classes.all { it in selectedClasses }) {
                matches += VizChordMatch(
                    name = NOTE_NAMES[r] + q.suffix,
                    quality = q.name,
                    rootIndex = r,
                    extras = selectedClasses.count { it !in classes },
                    bassIsRoot = true,
                )
            }
        }
    }
    return matches.sortedWith(compareBy({ it.extras }, { it.rootIndex }))
}

/* ─────────────────────────── presets ─────────────────────────────── */

/** One saved Visualizer state (layer stack), encoded as a compact pipe
 *  string in SettingsStore: "name|root|scale|targets|chordRoot|chord" */
data class VizPreset(
    val name: String,
    val rootIdx: Int,
    val scaleIdx: Int,
    val targets: Set<Int>,
    val chordRootIdx: Int,
    val chordIdx: Int,
) {
    fun encode(): String =
        "$name|$rootIdx|$scaleIdx|${targets.joinToString(",")}|$chordRootIdx|$chordIdx"

    companion object {
        fun decode(line: String): VizPreset? {
            val p = line.split("|")
            if (p.size < 6) return null
            val root = p[1].toIntOrNull() ?: return null
            val scale = p[2].toIntOrNull() ?: return null
            val targets = p[3].split(",").mapNotNull { it.toIntOrNull() }.toSet()
            val cr = p[4].toIntOrNull() ?: return null
            val cq = p[5].toIntOrNull() ?: return null
            return VizPreset(p[0], root, scale, targets, cr, cq)
        }
    }
}

/* ───────────────────────── the state holder ──────────────────────── */

enum class VizLayer { A, B }
enum class VizViewMode { SCALE, CHORD }
enum class VizDisplay { CLEAN, NOTES, DEGREES }

class VizModel(private val settings: SettingsStore) {

    /* ── tunings ── */
    var tuning: TuningPreset = TuningPresets.G6_STD
        set(value) {
            field = value
            openMidis = value.strings.map { NoteMath.parseMidi(it) }
        }
    var openMidis: List<Int> = emptyList()
        private set

    init { openMidis = tuning.strings.map { NoteMath.parseMidi(it) } }

    /* ── layers ── */
    var layerAOn by mutableStateOf(true)
    var layerBOn by mutableStateOf(false)
    var viewA by mutableStateOf(VizViewMode.SCALE)
    var viewB by mutableStateOf(VizViewMode.CHORD)
    var rootA by mutableStateOf(9)              // A — the reference's default
    var rootB by mutableStateOf(9)
    var scaleIdxA by mutableStateOf(3)          // Pentatonic Minor
    var chordIdxA by mutableStateOf(0)          // Layer A chord view quality
    var chordIdxB by mutableStateOf(0)          // Major
    var boxIdxA by mutableStateOf(0)            // All
    var display by mutableStateOf(VizDisplay.NOTES)
    var targetsA by mutableStateOf(setOf<Int>())
    var analyzerNotes by mutableStateOf(listOf<Pair<Int, Int>>())   // (string, fret)
    var leftHanded by mutableStateOf(false)
    var preferFlats by mutableStateOf(false)

    /* drawer visibility */
    var drawer by mutableStateOf('N')           // N none, V visualizer, A analyzer

    /* which layer the drawer currently edits */
    var selectedLayer by mutableStateOf(VizLayer.A)

    val activeScale: VizScale
        get() = VIZ_SCALES[scaleIdxA.coerceIn(0, VIZ_SCALES.size - 1)]
    val activeChordQuality: VizChordQuality
        get() = VIZ_CHORD_QUALITIES[chordIdxB.coerceIn(0, VIZ_CHORD_QUALITIES.size - 1)]

    /** "● A Pentatonic Minor" — the drawer subtitle / header line */
    fun scaleTitle(): String {
        val root = spell(rootA)
        return "$root ${activeScale.name}"
    }

    fun chordTitle(): String = NOTE_NAMES[rootB] + activeChordQuality.suffix

    /** spell a pitch class with the user's sharp/flat preference */
    fun spell(pc: Int): String {
        val c = pc.mod(12)
        if (!preferFlats) return NOTE_NAMES[c]
        return when (c) {
            1 -> "D♭"; 3 -> "E♭"; 6 -> "G♭"; 8 -> "A♭"; 10 -> "B♭"
            else -> NOTE_NAMES[c]
        }
    }

    fun spellMidi(midi: Int): String = spell(midi.mod(12))

    /* ── layer math ── */

    /** (pitchClass, degreeSemitone) for the Layer-A scale, ascending from root */
    val scaleClassesA: List<Pair<Int, Int>>
        get() = activeScale.steps.map { (rootA + it) % 12 to it }

    val chordClassesB: Set<Int>
        get() = activeChordQuality.steps.map { (rootB + it) % 12 }.toSet()

    val targetClassesA: Set<Int>
        get() = targetsA.map { (rootA + activeScale.steps[it]) % 12 }.toSet()

    /** root's lowest fret on the LOW string (box anchor) */
    fun rootFretOnLowString(): Int {
        val open = openMidis.firstOrNull() ?: return 0
        return (rootA - open.mod(12) + 12) % 12
    }

    /** active box window for Layer A (null = whole neck) */
    val boxWindowA: IntRange?
        get() = boxWindow(boxIdxA, rootFretOnLowString(), activeScale.steps.size <= 5)

    val boxLabels: List<String>
        get() = if (activeScale.steps.size <= 5)
            listOf("All", "1", "2", "3", "4", "5")
        else listOf("All", "C", "A", "G", "E", "D")

    /** scale markers for one layer config: [string][fret] true when the
     *  note belongs (optionally restricted to [window]) */
    private fun scaleGrid(
        root: Int,
        scaleIdx: Int,
        window: IntRange?,
        strings: Int,
        frets: Int,
    ): List<BooleanArray> {
        val grid = List(strings) { BooleanArray(frets + 1) }
        val classes = VIZ_SCALES[scaleIdx.coerceIn(0, VIZ_SCALES.size - 1)]
            .steps.map { (root + it) % 12 }.toSet()
        for (s in 0 until strings) {
            val open = openMidis.getOrElse(s) { return grid }
            for (f in 0..frets) {
                if (window != null && (f < window.first || f > window.last)) continue
                if ((open + f) % 12 in classes) grid[s][f] = true
            }
        }
        return grid
    }

    /** chord markers for one layer config */
    private fun chordGrid(
        root: Int,
        chordIdx: Int,
        strings: Int,
        frets: Int,
    ): List<BooleanArray> {
        val grid = List(strings) { BooleanArray(frets + 1) }
        val classes = VIZ_CHORD_QUALITIES[chordIdx.coerceIn(0, VIZ_CHORD_QUALITIES.size - 1)]
            .steps.map { (root + it) % 12 }.toSet()
        for (s in 0 until strings) {
            val open = openMidis.getOrElse(s) { return grid }
            for (f in 0..frets) if ((open + f) % 12 in classes) grid[s][f] = true
        }
        return grid
    }

    /** Layer A markers honouring its view mode + box window */
    fun gridA(strings: Int, frets: Int): List<BooleanArray> =
        if (viewA == VizViewMode.SCALE)
            scaleGrid(rootA, scaleIdxA, boxWindowA, strings, frets)
        else chordGrid(rootA, chordIdxA, strings, frets)

    /** Layer B markers honouring its view mode */
    fun gridB(strings: Int, frets: Int): List<BooleanArray> =
        if (viewB == VizViewMode.SCALE)
            scaleGrid(rootB, scaleIdxA, null, strings, frets)
        else chordGrid(rootB, chordIdxB, strings, frets)

    /** pitch classes the Layer-A markers carry (targets filter) */
    fun layerAClasses(): Set<Int> =
        if (viewA == VizViewMode.SCALE)
            VIZ_SCALES[scaleIdxA.coerceIn(0, VIZ_SCALES.size - 1)]
                .steps.map { (rootA + it) % 12 }.toSet()
        else VIZ_CHORD_QUALITIES[chordIdxA.coerceIn(0, VIZ_CHORD_QUALITIES.size - 1)]
            .steps.map { (rootA + it) % 12 }.toSet()

    fun layerBClasses(): Set<Int> =
        if (viewB == VizViewMode.SCALE)
            VIZ_SCALES[scaleIdxA.coerceIn(0, VIZ_SCALES.size - 1)]
                .steps.map { (rootB + it) % 12 }.toSet()
        else VIZ_CHORD_QUALITIES[chordIdxB.coerceIn(0, VIZ_CHORD_QUALITIES.size - 1)]
            .steps.map { (rootB + it) % 12 }.toSet()

    /* ── analyzer ── */

    val analyzerClasses: Set<Int>
        get() = analyzerNotes.mapNotNull { (s, f) ->
            openMidis.getOrNull(s)?.let { (it + f) % 12 }
        }.toSet()

    val analyzerMatches: List<VizChordMatch>
        get() = identifyChord(analyzerClasses)

    fun toggleAnalyzerNote(s: Int, f: Int) {
        val cur = analyzerNotes
        analyzerNotes = if (cur.any { it.first == s && it.second == f })
            cur.filterNot { it.first == s && it.second == f }
        else cur + (s to f)
    }

    /* ── presets (SettingsStore pipe encoding) ── */

    fun presets(): List<VizPreset> =
        (0 until (settings.getString("viz_presets_n")?.toIntOrNull() ?: 0))
            .mapNotNull { settings.getString("viz_presets_$it")?.let(VizPreset::decode) }

    fun savePreset(name: String) {
        val n = settings.getString("viz_presets_n")?.toIntOrNull() ?: 0
        settings.putString(
            "viz_presets_$n",
            VizPreset(name, rootA, scaleIdxA, targetsA, rootB, chordIdxB).encode(),
        )
        settings.putString("viz_presets_n", (n + 1).toString())
    }

    fun applyPreset(p: VizPreset) {
        rootA = p.rootIdx; scaleIdxA = p.scaleIdx; targetsA = p.targets
        rootB = p.chordRootIdx; chordIdxB = p.chordIdx
        layerAOn = true; layerBOn = true
        boxIdxA = 0
    }

    fun presetCount(): Int =
        settings.getString("viz_presets_n")?.toIntOrNull() ?: 0

    /* ── streak pill — UTC-day based, persisted in settings ── */

    fun bumpStreak(): Int {
        val today = com.scriptura.metropulse.core.epochMillis() / 1000 / 86_400
        val last = settings.getString("viz_streak_day")?.toLongOrNull() ?: 0L
        val count = settings.getString("viz_streak_n")?.toIntOrNull() ?: 0
        val next = when (last) {
            today -> count
            today - 1 -> count + 1
            else -> 1
        }
        settings.putString("viz_streak_day", today.toString())
        settings.putString("viz_streak_n", next.toString())
        return next
    }

    /* ── audio: midi of a fretted position ── */

    fun midiAt(s: Int, f: Int): Int? =
        openMidis.getOrNull(s)?.let { it + f }
}
