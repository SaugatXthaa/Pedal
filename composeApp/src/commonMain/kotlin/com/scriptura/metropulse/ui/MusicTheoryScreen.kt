package com.scriptura.metropulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.audio.renderStrumPcm16
import com.scriptura.metropulse.chords.NOTE_NAMES
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/* Music Theory — the Home → Quick Access "Music Theory" tile's full-page
 * reference (AppScreen.THEORY, same full-screen shape as the chord library):
 *
 *   • Scales    — 13 scales with step patterns + tap-to-hear note chips
 *   • Intervals — the 13 semitone distances with quality colouring, tap a
 *                 row to hear it built from the selected root
 *   • Chords    — 14 chord formulas spelled from the selected root, tap to
 *                 strum the exact notes
 *   • Circle of Fifths — interactive wheel (outer majors / inner relative
 *                 minors) + the selected key's signature and its seven
 *                 diatonic chords with numerals, tap a chord to hear it
 *
 * Everything is derived from pure-Kotlin semitone math — no assets, no new
 * audio stack: the audible rows reuse the chord library's strum pipeline
 * (renderStrumPcm16 → MetronomeEngine.playChordStrum), and every spelling
 * stays consistent with chords.NOTE_NAMES and the tuner's NoteMath.
 * Copy is bilingual through ne() like every other screen. */

/* ──────────────────────────── theory data ──────────────────────────── */

private data class MtScale(
    val en: String,
    val ne: String,
    val steps: List<Int>,          // semitones above the root, ascending
    val descEn: String,
    val descNe: String,
)

private data class MtInterval(
    val semis: Int,
    val en: String,
    val ne: String,
    val abbr: String,
    val qualityEn: String,
    val qualityNe: String,
)

private data class MtChord(
    val en: String,
    val ne: String,
    val suffix: String,            // chord-symbol suffix ("m7", "maj7", …)
    val semis: List<Int>,          // semitones above the root, low → high
    val formula: String,           // degree formula ("1 – ♭3 – 5")
)

private data class MtCircleKey(
    val major: String,             // outer-ring label
    val minor: String,             // inner-ring label (relative minor)
    val acc: Int,                  // key-signature accidental count
    val flats: Boolean,            // sharps or flats
    val signature: String,         // the actual accidentals, e.g. "F♯ C♯"
    val chords: List<String>,      // the seven diatonic chords, correctly spelled
)

private val MT_SCALES = listOf(
    MtScale("Major", "मेजर", listOf(0, 2, 4, 5, 7, 9, 11),
        "Bright and resolved — the do-re-mi scale most worship songs live in.",
        "उज्यालो र पूर्ण — धेरैजसो भक्तिगीतहरू यही स्केलमा बज्छन्।"),
    MtScale("Natural Minor", "नेचुरल माइनर", listOf(0, 2, 3, 5, 7, 8, 10),
        "Soft, dark melancholy — the relative-minor view of its major key.",
        "मुलायम, गाढ़ा विषाद — यही कीको रिलेटिभ माइनर रूप।"),
    MtScale("Harmonic Minor", "हार्मोनिक माइनर", listOf(0, 2, 3, 5, 7, 8, 11),
        "Natural minor with a raised 7th — the dramatic, classical colour.",
        "सातौं सुर उठाइएको माइनर — नाटकीय, शास्त्रीय रङ।"),
    MtScale("Melodic Minor", "मेलोडिक माइनर", listOf(0, 2, 3, 5, 7, 9, 11),
        "Minor with a raised 6th — smooth jazz and neo-soul colour.",
        "छैठौं सुर उठाइएको माइनर — स्मुथ जाज रङ।"),
    MtScale("Dorian", "डोरियन", listOf(0, 2, 3, 5, 7, 9, 10),
        "Minor with a bright 6th — groovy, hopeful minor mode.",
        "छैठौं सुर उज्यालो भएको माइनर — ग्रुभी, आशावादी।"),
    MtScale("Phrygian", "फ्रिजियन", listOf(0, 1, 3, 5, 7, 8, 10),
        "Minor with a flat 2nd — Spanish and metal tension.",
        "दोस्रो सुर तल भएको माइनर — स्पेनिस/मेटल तनाव।"),
    MtScale("Lydian", "लिडियन", listOf(0, 2, 4, 6, 7, 9, 11),
        "Major with a sharp 4th — dreamy, floating colour.",
        "चौथो सुर उठेको मेजर — सपनिलो, उड्ने जस्तो रङ।"),
    MtScale("Mixolydian", "मिक्सोलिडियन", listOf(0, 2, 4, 5, 7, 9, 10),
        "Major with a flat 7th — the dominant blues/rock colour.",
        "सातौं सुर तल भएको मेजर — ब्लुज/रक डोमिनेन्ट रङ।"),
    MtScale("Major Pentatonic", "मेजर पेन्टाटोनिक", listOf(0, 2, 4, 7, 9),
        "Five notes, zero tension — melodies that never sound wrong.",
        "५ सुर, कुनै तनाव छैन — मेलोडीका लागि सुरक्षित।"),
    MtScale("Minor Pentatonic", "माइनर पेन्टाटोनिक", listOf(0, 3, 5, 7, 10),
        "The five-note soloing scale of blues and rock.",
        "ब्लुज र रक सोलोको ५-सुर स्केल।"),
    MtScale("Blues", "ब्लुज", listOf(0, 3, 5, 6, 7, 10),
        "Minor pentatonic plus the blue note (♭5) — the classic blues colour.",
        "माइनर पेन्टाटोनिक + ब्लु नोट (♭५) — क्लासिक ब्लुज रङ।"),
    MtScale("Whole Tone", "होल टोन", listOf(0, 2, 4, 6, 8, 10),
        "All whole steps — dreamlike and unsettled.",
        "सबै सुर एक-एक टोन — सपनाजस्तो, अस्थिर।"),
    MtScale("Chromatic", "क्रोमेटिक", listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
        "All twelve semitones — every possible note in one line.",
        "सबै १२ सेमिटोन — एकै लाइनमा सबै सम्भव सुर।"),
)

private val MT_INTERVALS = listOf(
    MtInterval(0, "Perfect Unison", "पर्फेक्ट युनिजन", "P1", "Perfect", "पर्फेक्ट"),
    MtInterval(1, "Minor 2nd", "माइनर सेकन्ड", "m2", "Dissonant", "डिसोनेन्ट"),
    MtInterval(2, "Major 2nd", "मेजर सेकन्ड", "M2", "Dissonant", "डिसोनेन्ट"),
    MtInterval(3, "Minor 3rd", "माइनर थर्ड", "m3", "Consonant", "कन्सोनेन्ट"),
    MtInterval(4, "Major 3rd", "मेजर थर्ड", "M3", "Consonant", "कन्सोनेन्ट"),
    MtInterval(5, "Perfect 4th", "पर्फेक्ट फोर्थ", "P4", "Perfect", "पर्फेक्ट"),
    MtInterval(6, "Tritone", "ट्राइटोन", "TT", "Dissonant", "डिसोनेन्ट"),
    MtInterval(7, "Perfect 5th", "पर्फेक्ट फिफ्थ", "P5", "Perfect", "पर्फेक्ट"),
    MtInterval(8, "Minor 6th", "माइनर सिक्स्थ", "m6", "Consonant", "कन्सोनेन्ट"),
    MtInterval(9, "Major 6th", "मेजर सिक्स्थ", "M6", "Consonant", "कन्सोनेन्ट"),
    MtInterval(10, "Minor 7th", "माइनर सेभेन्थ", "m7", "Dissonant", "डिसोनेन्ट"),
    MtInterval(11, "Major 7th", "मेजर सेभेन्थ", "M7", "Dissonant", "डिसोनेन्ट"),
    MtInterval(12, "Octave", "अक्टेभ", "P8", "Perfect", "पर्फेक्ट"),
)

private val MT_CHORDS = listOf(
    MtChord("Major", "मेजर", "maj", listOf(0, 4, 7), "1 – 3 – 5"),
    MtChord("Minor", "माइनर", "m", listOf(0, 3, 7), "1 – ♭3 – 5"),
    MtChord("Diminished", "डिमिनिस्ड", "dim", listOf(0, 3, 6), "1 – ♭3 – ♭5"),
    MtChord("Augmented", "अग्मेन्टेड", "aug", listOf(0, 4, 8), "1 – 3 – ♯5"),
    MtChord("Suspended 2nd", "सस्पेन्डेड 2", "sus2", listOf(0, 2, 7), "1 – 2 – 5"),
    MtChord("Suspended 4th", "सस्पेन्डेड 4", "sus4", listOf(0, 5, 7), "1 – 4 – 5"),
    MtChord("Sixth", "सिक्स्थ", "6", listOf(0, 4, 7, 9), "1 – 3 – 5 – 6"),
    MtChord("Minor Sixth", "माइनर सिक्स्थ", "m6", listOf(0, 3, 7, 9), "1 – ♭3 – 5 – 6"),
    MtChord("Major 7th", "मेजर सेभेन्थ", "maj7", listOf(0, 4, 7, 11), "1 – 3 – 5 – 7"),
    MtChord("Minor 7th", "माइनर सेभेन्थ", "m7", listOf(0, 3, 7, 10), "1 – ♭3 – ♭7"),
    MtChord("Dominant 7th", "डोमिनेन्ट सेभेन्थ", "7", listOf(0, 4, 7, 10), "1 – 3 – 5 – ♭7"),
    MtChord("Half-Diminished", "हाफ-डिमिनिस्ड", "m7♭5", listOf(0, 3, 6, 10), "1 – ♭3 – ♭5 – ♭7"),
    MtChord("Diminished 7th", "डिमिनिस्ड सेभेन्थ", "dim7", listOf(0, 3, 6, 9), "1 – ♭3 – ♭5 – ♭♭7"),
    MtChord("Added 9th", "एडेड नाइन्थ", "add9", listOf(0, 4, 7, 14), "1 – 3 – 5 – 9"),
)

/* Clockwise from 12 o'clock — each step is one perfect 5th: moving right
 * adds a sharp, moving left adds a flat. Inner ring = relative minor. */
private val MT_CIRCLE = listOf(
    MtCircleKey("C", "Am", 0, false, "", listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim")),
    MtCircleKey("G", "Em", 1, false, "F♯", listOf("G", "Am", "Bm", "C", "D", "Em", "F♯dim")),
    MtCircleKey("D", "Bm", 2, false, "F♯ C♯", listOf("D", "Em", "F♯m", "G", "A", "Bm", "C♯dim")),
    MtCircleKey("A", "F♯m", 3, false, "F♯ C♯ G♯", listOf("A", "Bm", "C♯m", "D", "E", "F♯m", "G♯dim")),
    MtCircleKey("E", "C♯m", 4, false, "F♯ C♯ G♯ D♯", listOf("E", "F♯m", "G♯m", "A", "B", "C♯m", "D♯dim")),
    MtCircleKey("B", "G♯m", 5, false, "F♯ C♯ G♯ D♯ A♯", listOf("B", "C♯m", "D♯m", "E", "F♯", "G♯m", "A♯dim")),
    MtCircleKey("F♯", "D♯m", 6, false, "F♯ C♯ G♯ D♯ A♯ E♯", listOf("F♯", "G♯m", "A♯m", "B", "C♯", "D♯m", "E♯dim")),
    MtCircleKey("D♭", "B♭m", 6, true, "B♭ E♭ A♭ D♭ G♭ C♭", listOf("D♭", "E♭m", "Fm", "G♭", "A♭", "B♭m", "Cdim")),
    MtCircleKey("A♭", "Fm", 5, true, "B♭ E♭ A♭ D♭ G♭", listOf("A♭", "B♭m", "Cm", "D♭", "E♭", "Fm", "Gdim")),
    MtCircleKey("E♭", "Cm", 4, true, "B♭ E♭ A♭ D♭", listOf("E♭", "Fm", "Gm", "A♭", "B♭", "Cm", "Ddim")),
    MtCircleKey("B♭", "Gm", 3, true, "B♭ E♭ A♭", listOf("B♭", "Cm", "Dm", "E♭", "F", "Gm", "Adim")),
    MtCircleKey("F", "Dm", 1, true, "B♭", listOf("F", "Gm", "Am", "B♭", "C", "Dm", "Edim")),
)

private val MT_MAJOR_STEPS = listOf(0, 2, 4, 5, 7, 9, 11)
private val MT_MAJOR_NUMERALS = listOf("I", "ii", "iii", "IV", "V", "vi", "vii°")

private val MT_SECTIONS = listOf(
    "scales" to { ne("Scales", "स्केलहरू") },
    "intervals" to { ne("Intervals", "अन्तरालहरू") },
    "chords" to { ne("Chord Building", "कोर्ड निर्माण") },
    "circle" to { ne("Circle of Fifths", "सर्कल अफ फिफ्थ्स") },
)

/* neighbour gaps of a scale in whole/half shorthand: 1 → H, 2 → W, 3 → 1½ */
private fun mtStepPattern(steps: List<Int>): String {
    fun gap(d: Int) = when (d) {
        1 -> "H"; 2 -> "W"; 3 -> "1½"; 4 -> "2W"; else -> "$d"
    }
    val out = mutableListOf<String>()
    for (i in 1 until steps.size) out.add(gap(steps[i] - steps[i - 1]))
    out.add(gap(12 - steps.last()))
    return out.joinToString(" – ")
}

/* "D♯dim" → pitch class 3 (letter + ♯/♭ spelling, like NoteMath.parseMidi
 * without the octave) — lets the diatonic-chord chips play their triad. */
private fun mtNameToPc(name: String): Int {
    val base = when (name[0].uppercaseChar()) {
        'C' -> 0; 'D' -> 2; 'E' -> 4; 'F' -> 5; 'G' -> 7; 'A' -> 9; 'B' -> 11
        else -> return -1
    }
    var pc = base
    for (i in 1 until name.length) {
        when (name[i]) {
            '#', '♯' -> pc++
            'b', '♭' -> pc--
            else -> break
        }
    }
    return pc.mod(12)
}

/** root-third-fifth MIDI triad for a spelled chord name ("B♭m", "E♯dim"). */
private fun mtChordMidis(name: String, octaveBase: Int = 48): List<Int>? {
    val pc = mtNameToPc(name)
    if (pc < 0) return null
    val third: Int
    val fifth: Int
    when {
        name.endsWith("dim") -> { third = 3; fifth = 6 }
        name.endsWith("m") -> { third = 3; fifth = 7 }
        else -> { third = 4; fifth = 7 }
    }
    return listOf(octaveBase + pc, octaveBase + pc + third, octaveBase + pc + fifth)
}

/** one strum through the chord library's own sound pipeline */
private fun mtPlay(scope: CoroutineScope, engine: MetronomeEngine, midis: List<Int>) {
    val notes = midis.filter { it in 21..108 }
    if (notes.isEmpty()) return
    scope.launch(Dispatchers.Default) {
        engine.playChordStrum(renderStrumPcm16("guitar", notes))
    }
}

private fun mtIntervalColor(q: String): Color = when (q) {
    "Perfect" -> Color(0xFFD99726)          // the theme's gold accent
    "Consonant" -> Color(0xFF34D399)        // calm green
    else -> Color(0xFFF87171)               // tension red
}

/* ───────────────────────────── screen ─────────────────────────────── */

@Composable
fun MusicTheoryScreen(
    engine: MetronomeEngine,
    onOpenEarTraining: () -> Unit = {},
    onClose: () -> Unit,
) {
    var section by remember { mutableStateOf("scales") }
    var rootPc by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    Column(
        // status bar is padded at the App root — no extra inset here
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 100.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        // header — back · title
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScIconButton({ m2, c2 -> BackArrowIcon(m2, c2) }, onClose, size = 30.dp, tint = scColors().mutedFg)
            Spacer(Modifier.width(4.dp))
            Text(
                ne("Music Theory", "सङ्गीत सिद्धान्त"),
                fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = scColors().foreground,
            )
        }
        Text(
            ne(
                "Scales · intervals · chord building · circle of fifths — tap anything to hear it.",
                "स्केल · अन्तराल · कोर्ड निर्माण · सर्कल अफ फिफ्थ्स — सुन्न कुनै पनि चीजमा ट्याप गर्नुहोस्।",
            ),
            fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(12.dp))

        // v1.58.0 — the Ear Training quiz, one banner above the reference:
        // the theory page teaches, the quiz TESTS the same material
        ScCard(Modifier.clickable { onOpenEarTraining() }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF97316).copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) { ScEarIcon(Modifier.size(20.dp), Color(0xFFF97316)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        ne("Ear Training", "कान तालिम"),
                        fontFamily = ScDisplay, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = scColors().foreground,
                    )
                    Text(
                        ne("Test your ear — intervals, chords, scales", "कान परीक्ष — अन्तराल, कोर्ड, स्केल"),
                        fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                    )
                }
                ScChevronRight(Modifier.size(16.dp), scColors().mutedFg)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MT_SECTIONS.forEach { (id, label) -> ScChip(label(), section == id) { section = id } }
        }
        Spacer(Modifier.height(14.dp))

        // the wheel picks its own key — the root chips only serve the other three
        if (section != "circle") {
            MtRootPicker(rootPc) { rootPc = it }
            Spacer(Modifier.height(14.dp))
        }

        when (section) {
            "scales" -> MtScalesSection(rootPc, scope, engine)
            "intervals" -> MtIntervalsSection(rootPc, scope, engine)
            "chords" -> MtChordsSection(rootPc, scope, engine)
            else -> MtCircleSection(scope, engine)
        }
    }
}

/* ── shared root picker — two rows of six semitone chips ───────────── */

@Composable
private fun MtRootPicker(rootPc: Int, onPick: (Int) -> Unit) {
    Column {
        ScGoldLabel(ne("Root", "रूट"))
        Spacer(Modifier.height(8.dp))
        for (i in NOTE_NAMES.indices step 6) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (j in i until minOf(i + 6, NOTE_NAMES.size)) {
                    val active = j == rootPc
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) scColors().primary else scColors().muted.copy(alpha = 0.5f))
                            .clickable { onPick(j) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            NOTE_NAMES[j],
                            fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = if (active) scColors().primaryFg else scColors().mutedFg,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/* ── Scales ─────────────────────────────────────────────────────────── */

@Composable
private fun MtScalesSection(rootPc: Int, scope: CoroutineScope, engine: MetronomeEngine) {
    var sel by remember { mutableIntStateOf(0) }
    val scale = MT_SCALES[sel]

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MT_SCALES.forEachIndexed { i, s -> ScChip(ne(s.en, s.ne), i == sel) { sel = i } }
    }
    Spacer(Modifier.height(14.dp))

    ScCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                ne(scale.en, scale.ne),
                fontFamily = ScDisplay, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().foreground,
            )
            Text(
                ne(scale.descEn, scale.descNe),
                fontFamily = ScBody, fontSize = 12.sp, lineHeight = 18.sp,
                color = scColors().mutedFg,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            ScGoldLabel(ne("Pattern", "प्याटर्न") + "  ·  H " + ne("half", "आधा") + " · W " + ne("whole", "पूरा"))
            Text(
                mtStepPattern(scale.steps),
                fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().foreground,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            ScGoldLabel(ne("Notes", "नोटहरू"))
            Spacer(Modifier.height(8.dp))
            val base = 60 + rootPc
            scale.steps.forEachIndexed { stepIdx, st ->
                if (stepIdx % 6 == 0) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (k in stepIdx until minOf(stepIdx + 6, scale.steps.size)) {
                            val midi = base + scale.steps[k]
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(scColors().accent.copy(alpha = 0.10f))
                                    .clickable { mtPlay(scope, engine, listOf(midi)) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        NOTE_NAMES[(rootPc + scale.steps[k]) % 12],
                                        fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        color = scColors().foreground,
                                    )
                                    Text(
                                        "${k + 1}",
                                        fontFamily = ScBody, fontSize = 9.sp,
                                        color = scColors().mutedFg,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            Text(
                ne("Tap a note to hear it", "सुन्न नोटमा ट्याप गर्नुहोस्"),
                fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg,
            )
        }
    }
}

/* ── Intervals ──────────────────────────────────────────────────────── */

@Composable
private fun MtIntervalsSection(rootPc: Int, scope: CoroutineScope, engine: MetronomeEngine) {
    Text(
        ne(
            "The distance between two notes, counted in semitones — every chord and scale is a stack of intervals. Tap a row to hear it from the selected root.",
            "दुई सुरबीचको दूरी, सेमिटोनमा गनिन्छ — हरेक कोर्ड र स्केल अन्तरालकै थुप्रो हो। रूटबाट सुन्न पङ्क्तिमा ट्याप गर्नुहोस्।",
        ),
        fontFamily = ScBody, fontSize = 12.sp, lineHeight = 18.sp, color = scColors().mutedFg,
    )
    Spacer(Modifier.height(12.dp))

    val base = 60 + rootPc
    ScCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            MT_INTERVALS.forEachIndexed { i, it ->
                val qc = mtIntervalColor(it.qualityEn)
                val example = NOTE_NAMES[(rootPc + it.semis) % 12]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { mtPlay(scope, engine, listOf(base, base + it.semis)) }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(qc.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(it.abbr, fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = qc)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            ne(it.en, it.ne),
                            fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().foreground, maxLines = 1,
                        )
                        Text(
                            "${it.semis} ${ne("semitones", "सेमिटोन")} · ${NOTE_NAMES[rootPc]} → $example",
                            fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    Text(
                        ne(it.qualityEn, it.qualityNe),
                        fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp.trackedFor(ne(it.qualityEn, it.qualityNe)),
                        color = qc, textAlign = TextAlign.End,
                    )
                }
                if (i < MT_INTERVALS.lastIndex) ScDivider(alpha = 0.6f)
            }
        }
    }
}

/* ── Chord building ─────────────────────────────────────────────────── */

@Composable
private fun MtChordsSection(rootPc: Int, scope: CoroutineScope, engine: MetronomeEngine) {
    Text(
        ne(
            "Chords stack scale steps on the root — the formula shows each note's distance in semitones. Tap a row to strum it.",
            "कोर्डले रूटमा स्केलका सुर थुपार्छ — सूत्रले प्रत्येक सुरको सेमिटोन दूरी देखाउँछ। बजाउन पङ्क्तिमा ट्याप गर्नुहोस्।",
        ),
        fontFamily = ScBody, fontSize = 12.sp, lineHeight = 18.sp, color = scColors().mutedFg,
    )
    Spacer(Modifier.height(12.dp))

    val rootName = NOTE_NAMES[rootPc]
    val rootMidi = 48 + rootPc
    ScCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            MT_CHORDS.forEachIndexed { i, it ->
                val notes = it.semis.joinToString(" – ") { st -> NOTE_NAMES[(rootPc + st) % 12] }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { mtPlay(scope, engine, it.semis.map { st -> rootMidi + st }) }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            rootName + it.suffix,
                            fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().foreground,
                        )
                        Text(
                            ne(it.en, it.ne) + "  ·  " + it.formula,
                            fontFamily = ScBody, fontSize = 11.sp, color = scColors().accent,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    Text(
                        notes,
                        fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                        textAlign = TextAlign.End, maxLines = 1,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                    ScSpeakerIcon(Modifier.size(13.dp), scColors().mutedFg.copy(alpha = 0.7f))
                }
                if (i < MT_CHORDS.lastIndex) ScDivider(alpha = 0.6f)
            }
        }
    }
}

/* ── Circle of fifths ───────────────────────────────────────────────── */

@Composable
private fun MtCircleSection(scope: CoroutineScope, engine: MetronomeEngine) {
    var sel by remember { mutableIntStateOf(0) }

    Text(
        ne(
            "Clockwise by perfect 5ths — moving right adds a sharp, moving left adds a flat. The inner ring is each major key's relative minor.",
            "पर्फेक्ट फिफ्थमा घडीको दिशामा — दायाँ जाँदा एक ♯ थपिन्छ, बायाँ जाँदा एक ♭। भित्री घेरा: प्रत्येक मेजर कीको रिलेटिभ माइनर।",
        ),
        fontFamily = ScBody, fontSize = 12.sp, lineHeight = 18.sp, color = scColors().mutedFg,
    )
    Spacer(Modifier.height(10.dp))

    BoxWithConstraints(Modifier.fillMaxWidth().height(330.dp)) {
        val ring = scColors().border.copy(alpha = 0.55f)
        val selIdx = sel
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2
            val cy = size.height / 2
            val rOuter = size.minDimension / 2 - 34.dp.toPx()
            val rInner = rOuter - 48.dp.toPx()
            val hair = 1.dp.toPx()
            drawCircle(ring, rOuter, Offset(cx, cy), style = Stroke(hair))
            drawCircle(ring, rInner, Offset(cx, cy), style = Stroke(hair))
            // segment separators between the two rings
            for (i in 0 until 12) {
                val a = (-90.0 - 15.0 + 30.0 * i) * PI / 180.0
                val cosA = cos(a).toFloat()
                val sinA = sin(a).toFloat()
                drawLine(
                    ring,
                    Offset(cx + (rInner + 6.dp.toPx()) * cosA, cy + (rInner + 6.dp.toPx()) * sinA),
                    Offset(cx + (rOuter - 6.dp.toPx()) * cosA, cy + (rOuter - 6.dp.toPx()) * sinA),
                    strokeWidth = hair,
                )
            }
        }
        val cx = maxWidth / 2
        val cy = maxHeight / 2
        val rOuter = minOf(maxWidth, maxHeight) / 2 - 34.dp
        val rInner = rOuter - 48.dp
        MT_CIRCLE.forEachIndexed { i, k ->
            val a = (-90.0 + 30.0 * i) * PI / 180.0
            val cosA = cos(a).toFloat()
            val sinA = sin(a).toFloat()
            // outer ring — the major key
            Box(
                Modifier
                    .offset(x = cx + rOuter * cosA - 23.dp, y = cy + rOuter * sinA - 23.dp)
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (i == selIdx) scColors().primary else scColors().card.copy(alpha = 0.92f))
                    .border(1.dp, if (i == selIdx) scColors().primary else scColors().border, CircleShape)
                    .clickable { sel = i },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    k.major,
                    fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (i == selIdx) scColors().primaryFg else scColors().foreground,
                )
            }
            // inner ring — the relative minor
            Box(
                Modifier
                    .offset(x = cx + rInner * cosA - 19.dp, y = cy + rInner * sinA - 19.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (i == selIdx) scColors().accent.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { sel = i },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    k.minor,
                    fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    color = if (i == selIdx) scColors().accent else scColors().mutedFg,
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        ne("Outer ring: major keys · Inner ring: relative minors", "बाहिरी घेरा: मेजर की · भित्री घेरा: रिलेटिभ माइनर"),
        fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg,
        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(14.dp))

    val k = MT_CIRCLE[sel]
    ScCard {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        k.major + " " + ne("major", "मेजर"),
                        fontFamily = ScDisplay, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = scColors().foreground,
                    )
                    Text(
                        when {
                            k.acc == 0 -> ne("no sharps or flats", "कुनै ♯ वा ♭ छैन")
                            k.flats -> "${k.acc} ${ne("flats", "फ्लैट")} — ${k.signature}"
                            else -> "${k.acc} ${ne("sharps", "शार्प")} — ${k.signature}"
                        },
                        fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        ne("RELATIVE MINOR", "रिलेटिभ माइनर"),
                        fontFamily = ScBody, fontSize = 9.sp, fontWeight = FontWeight.Medium,
                        letterSpacing = 0.8.sp.trackedFor(ne("RELATIVE MINOR", "रिलेटिभ माइनर")),
                        color = scColors().mutedFg,
                    )
                    Text(
                        k.minor,
                        fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = scColors().accent,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            ScGoldLabel(ne("Chords in this key", "यो कीका कोर्डहरू"))
            Spacer(Modifier.height(8.dp))
            k.chords.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { name ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(scColors().muted.copy(alpha = 0.45f))
                                .clickable { mtChordMidis(name)?.let { triad -> mtPlay(scope, engine, triad) } }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    name,
                                    fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    color = scColors().foreground, maxLines = 1,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(
                ne("Tap a chord to hear it", "सुन्न कोर्डमा ट्याप गर्नुहोस्"),
                fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg,
            )
        }
    }
}
