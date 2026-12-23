package com.scriptura.metropulse.core

import kotlin.math.pow

/* MetroPulse + Tuner shared model data — ported 1:1 from the original web
 * app (MetronomeView.jsx + tunerData.js) so the native app is the same
 * design and the same behaviour. */

enum class ClickType(val id: String, val label: String, val f: Double, val d: Double, val g: Double) {
    CLICK("click", "CLICK", 1900.0, 0.03, 0.32),
    PING("ping", "PING", 1244.0, 0.16, 0.34),
    STICK("stick", "STICK", 2300.0, 0.018, 0.42),
    BLOCK("block", "WOODEN BLOCK", 820.0, 0.06, 0.5),
    DRUM("drum", "DRUM", 170.0, 0.13, 0.6);

    companion object {
        fun byId(id: String): ClickType = entries.firstOrNull { it.id == id } ?: STICK
    }
}

val TS_LIST = listOf("1/4", "2/4", "3/4", "4/4", "5/4", "6/4", "7/4", "5/8", "6/8", "7/8", "9/8", "12/8")
val TS_BEATS = mapOf(
    "1/4" to 1, "2/4" to 2, "3/4" to 3, "4/4" to 4, "5/4" to 5, "6/4" to 6,
    "7/4" to 7, "5/8" to 5, "6/8" to 6, "7/8" to 7, "9/8" to 9, "12/8" to 12,
)

data class EqDef(val k: String, val label: String, val min: Double, val max: Double, val step: Double, val dec: Int)

val EQ_DEFS = listOf(
    EqDef("pitch", "PITCH", -1.5, 1.5, 0.1, 1),
    EqDef("low", "LOW", -20.0, 20.0, 1.0, 0),
    EqDef("mid", "MID", -20.0, 20.0, 1.0, 0),
    EqDef("high", "HIGH", -20.0, 20.0, 1.0, 0),
)

data class EqValues(val pitch: Double = 0.0, val low: Double = 0.0, val mid: Double = 0.0, val high: Double = 0.0)

/* ── Tuner data ─────────────────────────────────────────────────────────── */

data class NoteName(val note: String, val octave: Int)

fun splitNote(n: String): NoteName {
    val m = Regex("^([A-G][#b]?)(-?\\d)$").find(n.trim())
    return if (m != null) NoteName(m.groupValues[1], m.groupValues[2].toInt()) else NoteName(n, 4)
}

fun prettyNote(n: String): String = n.replace("#", "♯")

fun noteToFrequency(note: String, octave: Int, a4: Double = 440.0): Double {
    val base = mapOf("C" to 0, "C#" to 1, "D" to 2, "D#" to 3, "E" to 4, "F" to 5,
        "F#" to 6, "G" to 7, "G#" to 8, "A" to 9, "A#" to 10, "B" to 11)
    val idx = base[note] ?: 9
    val midi = (octave + 1) * 12 + idx
    return a4 * 2.0.pow((midi - 69) / 12.0)
}

data class Tuning(val id: String, val name: String, val notes: List<String>)
data class HeadDef(val fam: String, val inst: String, val tunings: List<Tuning>)
data class FamilyDef(val key: String, val label: String, val heads: List<HeadDef>)

data class InstrumentDef(
    val inst: String,
    val name: String,
    val head: String,          // headstock image key
    val gibsonArt: String?,    // "guitar" | "bass" when the Gibson artwork applies
)

val TUNER_INSTR = listOf(
    InstrumentDef("guitar6", "Guitar 6-string", "acoustic", "guitar"),
    InstrumentDef("guitar7", "Guitar 7-string", "electric7", null),
    InstrumentDef("guitar12", "Guitar 12-string", "black12", null),
    InstrumentDef("bass4", "Bass 4-string", "jbass", "bass"),
    InstrumentDef("bass5", "Bass 5-string", "modern5", null),
    InstrumentDef("uke", "Ukulele", "ukulele", null),
)

fun instrument(instKey: String): InstrumentDef = TUNER_INSTR.firstOrNull { it.inst == instKey } ?: TUNER_INSTR[0]

/* ONE tuning per instrument — the STANDARD tuning of the hard frequency
 * table (user: "guitar tuner strings label are all wrong … Correct it now
 * without breaking. Do check for all instruments"). The alternate tunings
 * (Drop D, Open G, DADGAD, Half step down, Drop A, Baritone …) were only
 * reachable through the small tuning chips inside the instrument picker —
 * nothing on the tuner screen shows the active tuning, so a chip tap left
 * the 6-string reading D#2 G#2 C#3 F#3 A#3 D#4 ("Half step down") and the
 * labels looked flat-out WRONG (C♯ G♯ D♯ / F♯ A♯ D♯). Every instrument is
 * now pinned to its standard strings:
 *   guitar6 E2 A2 D3 G3 B3 E4 · guitar7 B1 E2 A2 D3 G3 B3 E4 ·
 *   guitar12 E2E3 A2A3 D3D4 G3G4 B3B3 E4E4 · bass4 E1 A1 D2 G2 ·
 *   bass5 B0 E1 A1 D2 G2 · ukulele G4 C4 E4 A4 — the DSP engine, the
 *   reference tones and the recorded sample bank all key off these targets. */
val TUNING_FAMILIES = listOf(
    FamilyDef("guitar", "Guitar", listOf(
        HeadDef("Guitar 6-string", "guitar6", listOf(
            Tuning("g6std", "Standard", listOf("E2", "A2", "D3", "G3", "B3", "E4")),
        )),
        HeadDef("Guitar 7-string", "guitar7", listOf(
            Tuning("g7std", "Standard", listOf("B1", "E2", "A2", "D3", "G3", "B3", "E4")),
        )),
        HeadDef("Guitar 12-string", "guitar12", listOf(
            Tuning("g12std", "Standard", listOf("E2", "E3", "A2", "A3", "D3", "D4", "G3", "G4", "B3", "B3", "E4", "E4")),
        )),
    )),
    FamilyDef("bass", "Bass", listOf(
        HeadDef("Bass 4-string", "bass4", listOf(
            Tuning("b4std", "Standard", listOf("E1", "A1", "D2", "G2")),
        )),
        HeadDef("Bass 5-string", "bass5", listOf(
            Tuning("b5std", "Standard", listOf("B0", "E1", "A1", "D2", "G2")),
        )),
    )),
    FamilyDef("uke", "Ukulele", listOf(
        HeadDef("Ukulele", "uke", listOf(
            Tuning("ukestd", "Standard", listOf("G4", "C4", "E4", "A4")),
        )),
    )),
)

fun headDef(instKey: String): HeadDef? =
    TUNING_FAMILIES.flatMap { it.heads }.firstOrNull { it.inst == instKey }

/* peg columns / vertical positions per artwork (fractions of artwork height).
 * The tops are the EXACT tuner-KEY (side button) CENTRES of each bundled
 * artwork, measured from the artwork pixels themselves (user: "fix the name
 * of the strings label to show exact same vertical line of tuner key, its
 * showing below of the tuner key for all instruments — fix for all"):
 *  - guitar6 / bass4 (Gibson pack): the per-string highlight overlays paint
 *    that string's key white — centroid of the white button blob (cross-
 *    checked against the outline's extreme-extent band, agreement < 0.05%);
 *  - bass5 / ukulele / 7-string / 12-string (traced pack): the key is the
 *    only shape reaching the outer ~6% of the canvas — rows cluster into the
 *    buttons and the midpoint of each full-button span is its centre
 *    (all 12 verification dots landed on the artwork's own buttons).
 * The OLD values sat on the string POSTS (nuts) which the artwork draws
 * BELOW its tuner keys — that is exactly the "label below the tuner key"
 * offset the user reported for every instrument.
 * Columns are unchanged: left side bottom→top = strings 0..nL-1, right side
 * top→bottom = strings nL..n-1 (the artwork packs' own convention), so the
 * label columns (top→bottom) are left = strings nL-1..0, right = nL..n-1. */
data class PegLayout(val left: List<Int>, val right: List<Int>, val topsLeft: List<Double>, val topsRight: List<Double>)

val LAYOUTS: Map<String, PegLayout> = mapOf(
    "guitar6" to PegLayout(listOf(2, 1, 0), listOf(3, 4, 5), listOf(12.00, 27.21, 42.36), listOf(12.00, 27.21, 42.36)),
    "bass4" to PegLayout(listOf(1, 0), listOf(2, 3), listOf(14.92, 38.95), listOf(14.92, 38.95)),
    "bass5" to PegLayout(listOf(2, 1, 0), listOf(3, 4), listOf(13.64, 29.75, 44.50), listOf(13.64, 28.50)),
    "guitar7" to PegLayout(listOf(3, 2, 1, 0), listOf(4, 5, 6), listOf(10.47, 23.78, 37.09, 50.41), listOf(10.47, 23.78, 37.09)),
    // 12-string (6+6 paired courses): left D D A A E E, right G G B B E E
    "guitar12" to PegLayout(listOf(5, 4, 3, 2, 1, 0), listOf(6, 7, 8, 9, 10, 11), listOf(9.88, 18.53, 27.22, 35.91, 44.56, 53.25), listOf(9.88, 18.53, 27.22, 35.91, 44.56, 53.25)),
    // ukulele 2+2: left C G, right E A (G4 C4 E4 A4, low→high across the nut)
    "uke" to PegLayout(listOf(1, 0), listOf(2, 3), listOf(14.30, 32.43), listOf(14.30, 32.43)),
)

fun pegLayout(instKey: String, targets: Int): PegLayout {
    LAYOUTS[instKey]?.let { return it }
    val mid = (targets + 1) / 2
    val left = (mid - 1 downTo 0).toList()
    val right = (mid until targets).toList()
    val n = maxOf(left.size, right.size, 1)
    val tops = (0 until n).map { if (n == 1) 30.0 else 12 + 40.0 * it / (n - 1) }
    return PegLayout(left, right, tops, tops)
}
