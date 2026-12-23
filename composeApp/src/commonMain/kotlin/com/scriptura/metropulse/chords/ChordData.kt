package com.scriptura.metropulse.chords

import com.scriptura.metropulse.core.JsonNode
import com.scriptura.metropulse.core.bundledBinaryAsset
import com.scriptura.metropulse.core.parseJson
import com.scriptura.metropulse.core.str
import com.scriptura.metropulse.core.int
import com.scriptura.metropulse.core.asArrItems
import com.scriptura.metropulse.core.asObjMap
import com.scriptura.metropulse.core.get

/* Exact chord library — the app's own DFS chord engine REPLACED by the
 * chord-diagrams.zip library (user: "fully remove the existing chords diagram
 * for all instruments and use this chords diagram for all instruments and
 * their chords sound"). Every chord is now the library's EXACT diagram:
 *
 *   guitar 456 · piano 456 · bass 264 · ukulele 360  (1,536 chords)
 *
 * bundled as minified JSON (assets/chords/<inst>/<file>.json on Android,
 * the bundle's chords/<inst>/ directory on iOS) and parsed on demand with
 * the platform JSON parsers — no voicing computation anymore, the shipped
 * data IS the source of truth (fingering, barre, root string, position,
 * alternate positions / piano inversions). File names follow the library's
 * slug rule: '#'→'s', '/'→'_', parentheses dropped → "Cs_maj7.json". */

/** One fretboard fingering. frets: -1 = muted, 0 = open, n>0 = fret.
 *  Index 0 is the LEFT-most string (low E on guitar, G on ukulele). */
data class FretVoicing(
    val frets: List<Int>,
    val fingers: List<Int>,
    val rootString: Int,
    val barre: ChordBarre?,
    val position: Int, // 1 = nut visible (open strings allowed); n>1 = first visible fret
)

data class ChordBarre(val fret: Int, val fromString: Int, val toString: Int)

data class FrettedChordData(
    val root: String,
    val quality: String,
    val name: String,
    val main: FretVoicing,
    val alts: List<FretVoicing>,
) : ChordData {
    val voicings: List<FretVoicing> get() = listOf(main) + alts
}

/** One pressed-key set for the piano diagram (the chord or one inversion). */
data class PianoVoicingData(
    val notes: List<Int>,
    val degrees: List<String>, // chord-degree badge per note ("1", "♭3", "5", …)
    val rootMidi: Int,
    val label: String,
)

data class PianoChordData(
    val root: String,
    val quality: String,
    val name: String,
    val voicing: String,
    val voicings: List<PianoVoicingData>, // root position first, then inversions
) : ChordData

data class ChordInstrument(val id: String, val label: String)

/** A loaded chord — either a fretted diagram or a piano key set. */
sealed interface ChordData

val CHORD_INSTRUMENTS: List<ChordInstrument> = listOf(
    ChordInstrument("guitar", "Guitar"),
    ChordInstrument("ukulele", "Ukulele"),
    ChordInstrument("bass", "Bass"),
    ChordInstrument("piano", "Piano"),
)

fun chordInstrument(id: String): ChordInstrument =
    CHORD_INSTRUMENTS.firstOrNull { it.id == id } ?: CHORD_INSTRUMENTS[0]

val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

/* The library's exact quality lists (guitar = piano = 38, bass 22, ukulele 30). */
val GUITAR_QUALITIES = listOf(
    "maj", "min", "dim", "aug", "sus2", "sus4", "5", "6", "min6", "7", "maj7", "min7", "dim7",
    "7b5", "7#5", "aug7", "min(maj7)", "add9", "min(add9)", "9", "maj9", "min9", "7sus9",
    "7b9", "7#9", "7alt", "11", "maj11", "min11", "13", "maj13", "min13", "7#11", "7b13",
    "6/9", "9/6", "7sus2", "7sus4",
)
val BASS_QUALITIES = listOf(
    "maj", "min", "7", "maj7", "min7", "dim", "dim7", "7b5", "sus2", "sus4", "5", "6",
    "min6", "add9", "9", "maj9", "min9", "7sus4", "7b9", "7#9", "13", "7#11",
)
val UKE_QUALITIES = listOf(
    "maj", "min", "dim", "aug", "sus2", "sus4", "5", "6", "min6", "7", "maj7", "min7", "dim7",
    "7b5", "7#5", "aug7", "min(maj7)", "add9", "min(add9)", "9", "maj9", "min9", "7sus9",
    "7b9", "7#9", "11", "maj11", "min11", "13", "min13",
)

/** The qualities shipped for [instId] (every one has a bundled diagram). */
fun qualitiesFor(instId: String): List<String> = when (instId) {
    "bass" -> BASS_QUALITIES
    "ukulele" -> UKE_QUALITIES
    else -> GUITAR_QUALITIES // guitar and piano share the full 38
}

/** Display suffix per the library's chord naming: C, Cm7, Cm(maj7), Cadd9… */
fun qualitySuffix(q: String): String = when {
    q == "maj" -> ""
    q.startsWith("min") -> "m" + q.drop(3)
    else -> q
}

/** Chip label: the suffix, with ♯/♭ prettified for display only. */
fun qualityDisplay(q: String): String = qualitySuffix(q)
    .replace("#", "♯")
    .replace(Regex("(?<=[0-9])b"), "♭")
    .ifEmpty { "maj" }

/** Open-string MIDI numbers, left→right as drawn. Ukulele is re-entrant
 *  (G4 above C4). Exact library values — chord sounds derive from these. */
val TUNING_MIDI: Map<String, List<Int>> = mapOf(
    "guitar" to listOf(40, 45, 50, 55, 59, 64), // E2 A2 D3 G3 B3 E4
    "bass" to listOf(40, 45, 50, 55),           // E2 A2 D3 G3 (the library's bass octave)
    "ukulele" to listOf(67, 60, 64, 69),        // G4 C4 E4 A4
)

/** Sounding MIDI notes of a fretted voicing, low→high. */
fun voicingMidiNotes(instId: String, v: FretVoicing): List<Int> {
    val open = TUNING_MIDI[instId] ?: return emptyList()
    return v.frets.mapIndexed { s, f -> if (f >= 0 && s < open.size) open[s] + f else null }
        .filterNotNull()
        .sorted()
}

/** Position caption per the library: "Open position" / "Fret N". */
fun voicingLabel(v: FretVoicing): String = if (v.position > 1) "Fret ${v.position}" else "Open position"

private fun slug(s: String): String =
    s.replace("#", "s").replace("/", "_").replace("(", "").replace(")", "")

private fun numInt(n: JsonNode?): Int? = (n as? JsonNode.Num)?.value?.toInt()

private fun numList(node: JsonNode?, key: String): List<Int>? =
    node?.get(key)?.asArrItems()?.map { numInt(it) ?: return null }

private fun strList(node: JsonNode?, key: String): List<String>? =
    node?.get(key)?.asArrItems()?.map { (it as? JsonNode.Str)?.value ?: return null }

/** Loads and caches the bundled exact chords. Null = file missing/corrupt
 *  (the UI falls back to its "diagram unavailable" caption). */
object ChordLibrary {
    private val cache = HashMap<String, ChordData?>()

    fun load(instId: String, root: String, quality: String): ChordData? {
        val key = "$instId:$root:$quality"
        // accessed from the Compose UI thread only (remember blocks) — a plain
        // HashMap; kotlin.synchronized is JVM-only and breaks Kotlin/Native
        cache[key]?.let { return it }
        val data = parse(instId, root, quality)
        cache[key] = data
        return data
    }

    private fun parse(instId: String, root: String, quality: String): ChordData? {
        if (root !in NOTE_NAMES || quality !in qualitiesFor(instId)) return null
        val file = "${slug(root)}_${slug(quality)}.json"
        val bytes = bundledBinaryAsset("chords/$instId/$file") ?: return null
        val node = parseJson(bytes.decodeToString()) ?: return null
        val name = node.str("name") ?: (root + qualitySuffix(quality))
        return if (instId == "piano") parsePiano(node, root, quality, name)
        else parseFretted(instId, node, root, quality, name)
    }

    private fun parseFretted(
        instId: String,
        node: JsonNode,
        root: String,
        quality: String,
        name: String,
    ): ChordData? {
        val strings = if (instId == "guitar") 6 else 4
        val main = parseVoicing(node, strings) ?: return null
        val alts = node["alt_positions"]?.asArrItems()
            ?.mapNotNull { parseVoicing(it, strings) }
            .orEmpty()
        return FrettedChordData(root, quality, name, main, alts)
    }

    private fun parseVoicing(node: JsonNode, strings: Int): FretVoicing? {
        val frets = numList(node, "frets") ?: return null
        val fingers = numList(node, "fingers") ?: return null
        if (frets.size != strings || fingers.size != strings) return null
        val rootString = node.int("rootString") ?: 0
        val position = node.int("position")?.coerceAtLeast(1) ?: 1
        val barre = node["barre"]?.takeIf { it.asObjMap() != null }?.let { b ->
            val fret = b.int("fret") ?: return@let null
            val from = b.int("fromString") ?: return@let null
            val to = b.int("toString") ?: return@let null
            ChordBarre(fret, from, to)
        }
        return FretVoicing(frets, fingers, rootString, barre, position)
    }

    private fun parsePiano(
        node: JsonNode,
        root: String,
        quality: String,
        name: String,
    ): ChordData? {
        val notes = numList(node, "notes") ?: return null
        val degrees = strList(node, "degrees") ?: return null
        val rootMidi = node.int("rootMidi") ?: notes.firstOrNull() ?: return null
        val voicingName = node.str("voicing") ?: "root position"
        val inversions = node["inversions"]?.asArrItems()?.mapNotNull { inv ->
            val invNotes = numList(inv, "notes") ?: return@mapNotNull null
            val invDegrees = strList(inv, "degrees") ?: return@mapNotNull null
            PianoVoicingData(
                notes = invNotes,
                degrees = invDegrees,
                rootMidi = inv.int("rootMidi") ?: invNotes.firstOrNull() ?: rootMidi,
                label = inv.str("label") ?: "inversion",
            )
        }.orEmpty()
        return PianoChordData(
            root = root,
            quality = quality,
            name = name,
            voicing = voicingName,
            voicings = listOf(PianoVoicingData(notes, degrees, rootMidi, "Root position")) + inversions,
        )
    }
}
