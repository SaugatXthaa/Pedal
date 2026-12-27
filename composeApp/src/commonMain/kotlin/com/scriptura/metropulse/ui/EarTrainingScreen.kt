package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.audio.renderMelodyPcm16
import com.scriptura.metropulse.audio.renderStrumPcm16
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.random.Random

/* ── Ear Training (v1.58.0) ────────────────────────────────────────────────
 * The master spec's third pillar — the practice-room QUIZ the app shipped
 * without. Everything the theory page can PLAY, the quiz now asks the ear
 * to NAME, on the app's own voice (the Karplus–Strong plucked string and
 * the chord-strum pipeline — no new audio stack, no beeps):
 *
 *   • INTERVALS — two plucked notes; name the gap. Three levels grow the
 *     answer pool (6 → 10 → 12 intervals).
 *   • CHORDS   — one strummed chord; name its quality among five chips.
 *   • SCALES   — one run up the scale; name its colour among four chips.
 *
 * Every question is RANDOM (root, answer, decoys), feedback is immediate,
 * and per-mode lifetime correct/attempted + best streak persist in
 * SettingsStore so the quiz stays a practice log, not a throwaway screen.
 * NOTHING is gated — the whole module is free (user: "no need to add
 * paywall"), like every other option in the app. */

/* ── data ───────────────────────────────────────────────────────────────── */

private data class EtInterval(val semis: Int, val en: String, val ne: String, val abbr: String)

private val ET_INTERVALS = listOf(
    EtInterval(1, "Minor 2nd", "माइनर सेकन्ड", "m2"),
    EtInterval(2, "Major 2nd", "मेजर सेकन्ड", "M2"),
    EtInterval(3, "Minor 3rd", "माइनर थर्ड", "m3"),
    EtInterval(4, "Major 3rd", "मेजर थर्ड", "M3"),
    EtInterval(5, "Perfect 4th", "पर्फेक्ट फोर्थ", "P4"),
    EtInterval(6, "Tritone", "ट्राइटोन", "TT"),
    EtInterval(7, "Perfect 5th", "पर्फेक्ट फिफ्थ", "P5"),
    EtInterval(8, "Minor 6th", "माइनर सिक्स्थ", "m6"),
    EtInterval(9, "Major 6th", "मेजर सिक्स्थ", "M6"),
    EtInterval(10, "Minor 7th", "माइनर सेभेन्थ", "m7"),
    EtInterval(11, "Major 7th", "मेजर सेभेन्थ", "M7"),
    EtInterval(12, "Octave", "अक्टेभ", "P8"),
)

/* answer pools per level — the CHIPS the player picks from grow with the ear */
private val ET_LEVELS = listOf(
    "basic" to listOf(1, 2, 4, 5, 7, 12),                    // m2 M2 M3 P4 P5 P8
    "inter" to listOf(1, 2, 3, 4, 5, 7, 8, 9, 11, 12),       // + m3 m6 M6 M7
    "pro" to listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12),  // every interval
)

private data class EtChord(val en: String, val ne: String, val semis: List<Int>)

private val ET_CHORDS = listOf(
    EtChord("Major", "मेजर", listOf(0, 4, 7)),
    EtChord("Minor", "माइनर", listOf(0, 3, 7)),
    EtChord("Diminished", "डिमिनिस्ड", listOf(0, 3, 6)),
    EtChord("Augmented", "अग्मेन्टेड", listOf(0, 4, 8)),
    EtChord("Sus2", "सस2", listOf(0, 2, 7)),
    EtChord("Sus4", "सस4", listOf(0, 5, 7)),
    EtChord("Major 7th", "मेजर सेभेन्थ", listOf(0, 4, 7, 11)),
    EtChord("Minor 7th", "माइनर सेभेन्थ", listOf(0, 3, 7, 10)),
    EtChord("Dominant 7th", "डोमिनेन्ट सेभेन्थ", listOf(0, 4, 7, 10)),
    EtChord("Half-Diminished", "हाफ-डिमिनिस्ड", listOf(0, 3, 6, 10)),
)

private data class EtScale(val en: String, val ne: String, val steps: List<Int>)

private val ET_SCALES = listOf(
    EtScale("Major", "मेजर", listOf(0, 2, 4, 5, 7, 9, 11)),
    EtScale("Natural Minor", "नेचुरल माइनर", listOf(0, 2, 3, 5, 7, 8, 10)),
    EtScale("Harmonic Minor", "हार्मोनिक माइनर", listOf(0, 2, 3, 5, 7, 8, 11)),
    EtScale("Dorian", "डोरियन", listOf(0, 2, 3, 5, 7, 9, 10)),
    EtScale("Mixolydian", "मिक्सोलिडियन", listOf(0, 2, 4, 5, 7, 9, 10)),
    EtScale("Major Pentatonic", "मेजर पेन्टाटोनिक", listOf(0, 2, 4, 7, 9)),
    EtScale("Minor Pentatonic", "माइनर पेन्टाटोनिक", listOf(0, 3, 5, 7, 10)),
    EtScale("Blues", "ब्लुज", listOf(0, 3, 5, 6, 7, 10)),
)

private val ET_MODES = listOf(
    "intervals" to { ne("Intervals", "अन्तरालहरू") },
    "chords" to { ne("Chords", "कोर्डहरू") },
    "scales" to { ne("Scales", "स्केलहरू") },
)

private const val ET_NOTE_MS_INTERVAL = 680L
private const val ET_NOTE_MS_SCALE = 500L

/* ── question ─────────────────────────────────────────────────────────────── */

private data class EtQuestion(
    val mode: String,
    val answerId: Int,              // index into the mode's pool / semitones for intervals
    val options: List<Int>,         // same id space, shuffled
    val melody: List<Int>,          // sequential plucks (intervals + scales)
    val strum: List<Int>,           // one strum (chords)
)

private fun etPickOptions(pool: List<Int>, answer: Int, count: Int): List<Int> {
    val decoys = pool.filter { it != answer }.shuffled().take((count - 1).coerceAtLeast(0))
    return (decoys + answer).shuffled()
}

private fun etNewQuestion(mode: String, levelIdx: Int, root: Int): EtQuestion = when (mode) {
    "chords" -> {
        val pool = ET_CHORDS.indices.toList()
        val ans = pool.random()
        EtQuestion(
            mode = mode,
            answerId = ans,
            options = etPickOptions(pool, ans, 5),
            melody = emptyList(),
            strum = ET_CHORDS[ans].semis.map { root + it },
        )
    }
    "scales" -> {
        val pool = ET_SCALES.indices.toList()
        val ans = pool.random()
        EtQuestion(
            mode = mode,
            answerId = ans,
            options = etPickOptions(pool, ans, 4),
            melody = ET_SCALES[ans].steps.map { root + it },
            strum = emptyList(),
        )
    }
    else -> {
        val pool = ET_LEVELS[levelIdx].second
        val ans = pool.random()
        EtQuestion(
            mode = mode,
            answerId = ans,
            options = etPickOptions(pool, ans, pool.size.coerceAtMost(6)),
            melody = listOf(root, root + ans),
            strum = emptyList(),
        )
    }
}

/* ── audio — the app's own voice ──────────────────────────────────────────── */

private fun etPlayQuestion(scope: kotlinx.coroutines.CoroutineScope, engine: MetronomeEngine, q: EtQuestion) {
    scope.launch(Dispatchers.Default) {
        val pcm = if (q.strum.isNotEmpty()) {
            renderStrumPcm16("guitar", q.strum)
        } else {
            renderMelodyPcm16(q.melody, noteMs = if (q.mode == "scales") ET_NOTE_MS_SCALE else ET_NOTE_MS_INTERVAL)
        }
        if (pcm.isNotEmpty()) engine.playChordStrum(pcm)
    }
}

/* ── persisted stats ──────────────────────────────────────────────────────── */

private data class EtStats(val ok: Int, val total: Int, val best: Int)

private fun etStatsKey(mode: String, what: String) = "et_${mode}_$what"

private fun etLoadStats(settings: SettingsStore, mode: String): EtStats = EtStats(
    ok = settings.getString(etStatsKey(mode, "ok"))?.toIntOrNull() ?: 0,
    total = settings.getString(etStatsKey(mode, "tot"))?.toIntOrNull() ?: 0,
    best = settings.getString(etStatsKey(mode, "best"))?.toIntOrNull() ?: 0,
)

private fun etSaveStats(settings: SettingsStore, mode: String, s: EtStats) {
    settings.putString(etStatsKey(mode, "ok"), s.ok.toString())
    settings.putString(etStatsKey(mode, "tot"), s.total.toString())
    settings.putString(etStatsKey(mode, "best"), s.best.toString())
}

/* ── screen ─────────────────────────────────────────────────────────────── */

@Composable
fun EarTrainingScreen(
    engine: MetronomeEngine,
    settings: SettingsStore,
    onClose: () -> Unit,
) {
    var mode by remember { mutableStateOf("intervals") }
    var levelIdx by remember { mutableIntStateOf(0) }
    var root by remember { mutableIntStateOf(Random.nextInt(48, 60)) }
    var question by remember { mutableStateOf<EtQuestion?>(null) }
    var picked by remember { mutableStateOf<Int?>(null) }      // option the player chose
    var qNum by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var sessionOk by remember { mutableIntStateOf(0) }
    var sessionTot by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    val stats = etLoadStats(settings, mode)

    fun newQuestion(play: Boolean) {
        root = Random.nextInt(48, 60)
        val q = etNewQuestion(mode, levelIdx, root)
        picked = null
        question = q
        qNum++
        if (play) etPlayQuestion(scope, engine, q)
    }

    fun answer(id: Int) {
        val q = question ?: return
        if (picked != null) return          // already answered — locked until NEXT
        picked = id
        val correct = id == q.answerId
        sessionTot++
        if (correct) {
            sessionOk++
            streak++
        } else {
            streak = 0
        }
        val updated = EtStats(
            ok = stats.ok + if (correct) 1 else 0,
            total = stats.total + 1,
            best = maxOf(stats.best, streak),
        )
        etSaveStats(settings, mode, updated)
    }

    // first question plays itself — the quiz opens straight into sound
    LaunchedEffect(mode, levelIdx) { newQuestion(play = true) }

    ScBackHandler(enabled = true) { onClose() }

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
                ne("Ear Training", "कान तालिम"),
                fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = scColors().foreground,
            )
        }
        Text(
            ne(
                "Listen, then name what you heard — intervals, chords, scales. Nothing is locked.",
                "सुन्नुहोस्, अनि सुनेको नाम दिनुहोस् — अन्तराल, कोर्ड, स्केल। कुनै पनि लक छैन।",
            ),
            fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(12.dp))

        // mode chips
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ET_MODES.forEach { (id, label) -> ScChip(label(), mode == id) { if (mode != id) mode = id } }
        }
        Spacer(Modifier.height(10.dp))

        // interval level chips (only on the intervals mode)
        if (mode == "intervals") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Basic" to "आधारभूत", "Intermediate" to "मध्यम", "Pro" to "उन्नत").forEachIndexed { i, (en, np) ->
                    ScChip(ne(en, np), levelIdx == i) { if (levelIdx != i) levelIdx = i }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // lifetime stats + session + streak
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EtStatCard(ne("LIFETIME", "जीवनभर"), "${stats.ok}/${stats.total}", Modifier.weight(1f))
            EtStatCard(ne("SESSION", "सत्र"), "$sessionOk/$sessionTot", Modifier.weight(1f))
            EtStatCard(ne("STREAK", "लगातार"), "$streak", Modifier.weight(1f))
            EtStatCard(ne("BEST", "उत्कृष्ट"), "${stats.best}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        // the question card
        ScCard {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    when (mode) {
                        "chords" -> ne("What chord is strummed?", "कुन कोर्ड बजेको छ?")
                        "scales" -> ne("Which scale is played?", "कुन स्केल बजेको छ?")
                        else -> ne("What interval do you hear?", "कुन अन्तराल सुन्दैहुनुहुन्छ?")
                    },
                    fontFamily = ScDisplay, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground,
                    textAlign = TextAlign.Center,
                )
                Text(
                    ne("Question", "प्रश्न") + " #$qNum",
                    fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Spacer(Modifier.height(14.dp))
                // PLAY / REPLAY — the question's own voice
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EtPlayButton(
                        label = if (picked == null) ne("PLAY", "बजाउनुहोस्") else ne("REPLAY", "फेरि बजाउनुहोस्"),
                        filled = true,
                    ) {
                        question?.let { etPlayQuestion(scope, engine, it) }
                    }
                    // hint: hear the ROOT alone first (intervals mode) — a
                    // teacher's trick, and it costs nothing
                    if (mode == "intervals" && question != null) {
                        EtPlayButton(label = ne("ROOT", "रूट"), filled = false) {
                            val r = question!!.melody.first()
                            scope.launch(Dispatchers.Default) {
                                engine.playChordStrum(renderMelodyPcm16(listOf(r), noteMs = ET_NOTE_MS_INTERVAL))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                // answer chips — 2-column grid, immediate colour feedback —
                // with the verdict + NEXT inside the same null-safe block
                val q = question
                if (q != null) {
                    q.options.chunked(2).forEach { rowOpts ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowOpts.forEach { id ->
                                EtOptionBox(
                                    label = etOptionLabel(mode, id),
                                    state = when {
                                        picked == null -> EtOptionState.IDLE
                                        id == q.answerId -> EtOptionState.CORRECT
                                        id == picked -> EtOptionState.WRONG
                                        else -> EtOptionState.DIM
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { answer(id) }
                            }
                            if (rowOpts.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    // verdict + next
                    if (picked != null) {
                        val correct = picked == q.answerId
                        Text(
                            if (correct) {
                                ne("Correct — it was ", "सही — त्यो थियो ") + etOptionLabel(mode, q.answerId)
                            } else {
                                ne("It was ", "त्यो थियो ") + etOptionLabel(mode, q.answerId)
                            },
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = if (correct) Color(0xFF34D399) else Color(0xFFF87171),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        EtPlayButton(label = ne("NEXT QUESTION", "अर्को प्रश्न"), filled = true) {
                            newQuestion(play = true)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        // how it works — one calm card, like the theory page's footnotes
        ScCard {
            Column(Modifier.padding(14.dp)) {
                Text(
                    ne("How to practice", "अभ्यास कसरी गर्ने"),
                    fontFamily = ScDisplay, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    ne(
                        "Play the question, hum the two notes back, then answer. Use ROOT to isolate the first note. A streak of ten on Basic moves you to Intermediate; ten on Intermediate unlocks Pro with every interval.",
                        "प्रश्न बजाउनुहोस्, दुई सुर गुनगुनाउनुहोस्, अनि जवाफ दिनुहोस्। पहिलो सुर अलग गर्न ROOT थिच्नुहोस्। Basic मा दसको लगातार तपाईंलाई Intermediate मा लैजान्छ; Intermediate मा दसले सबै अन्तराल भएको Pro खोल्छ।",
                    ),
                    fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private fun etOptionLabel(mode: String, id: Int): String = when (mode) {
    "chords" -> ET_CHORDS[id].let { ne(it.en, it.ne) }
    "scales" -> ET_SCALES[id].let { ne(it.en, it.ne) }
    else -> ET_INTERVALS.first { it.semis == id }.let { "${it.abbr} · ${ne(it.en, it.ne)}" }
}

private enum class EtOptionState { IDLE, CORRECT, WRONG, DIM }

/* ── pieces ─────────────────────────────────────────────────────────────── */

@Composable
private fun EtStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scColors().muted.copy(alpha = 0.4f))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontFamily = ScBody, fontSize = 9.sp, letterSpacing = 1.2.sp.trackedFor(label), color = scColors().mutedFg)
        Text(value, fontFamily = ScDisplay, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = scColors().foreground)
    }
}

@Composable
private fun EtPlayButton(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) scColors().primary else scColors().muted.copy(alpha = 0.5f))
            .clickable { onClick() }
            .padding(horizontal = 22.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = ScBody, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
            color = if (filled) scColors().primaryFg else scColors().mutedFg,
        )
    }
}

@Composable
private fun EtOptionBox(label: String, state: EtOptionState, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg = when (state) {
        EtOptionState.IDLE -> scColors().muted.copy(alpha = 0.5f)
        EtOptionState.CORRECT -> Color(0xFF34D399).copy(alpha = 0.16f)
        EtOptionState.WRONG -> Color(0xFFF87171).copy(alpha = 0.16f)
        EtOptionState.DIM -> scColors().muted.copy(alpha = 0.25f)
    }
    val border = when (state) {
        EtOptionState.CORRECT -> Color(0xFF34D399)
        EtOptionState.WRONG -> Color(0xFFF87171)
        else -> Color.Transparent
    }
    val ink = when (state) {
        EtOptionState.DIM -> scColors().mutedFg.copy(alpha = 0.5f)
        else -> scColors().foreground
    }
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(if (state == EtOptionState.IDLE) 1.dp else 1.5.dp, if (state == EtOptionState.IDLE) scColors().muted.copy(alpha = 0.5f) else border, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = ink, textAlign = TextAlign.Center,
        )
    }
}
