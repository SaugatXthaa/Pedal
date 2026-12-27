package com.scriptura.metropulse.ui.visualizer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.epochMillis
import kotlin.random.Random

/* ═══════════════════════════════════════════════════════════════════════
 * The Guitar Visualizer's data layer — ported VERBATIM from the user's
 * GuitarVisualizer source (ui/Extras.kt), one adapter added:
 *
 *   • Store — the reference's tiny key/value interface (get/put/today).
 *   • VizStore — Store over the app's SettingsStore (SharedPreferences /
 *     NSUserDefaults), "gv_" namespaced so it never collides with the
 *     metronome/tuner keys; today() is the local calendar day.
 *   • TUNINGS / streak / Quiz / QuizCard — the reference code, byte for
 *     byte: the five tunings plus custom, the daily-quiz 🔥 streak, the
 *     5-round "find notes" and interval ear-training quizzes with the
 *     result card and mic-aware answering.
 *
 * No paywall, no locked anything — every feature is free, as requested.
 * ═══════════════════════════════════════════════════════════════════════ */

interface Store {
    fun get(key: String): String? = null
    fun put(key: String, value: String) {}
    fun today(): Long = 0
}
object NoStore : Store

class VizStore(private val settings: SettingsStore) : Store {
    override fun get(key: String): String? = settings.getString("gv_$key")
    override fun put(key: String, value: String) { settings.putString("gv_$key", value) }
    override fun today(): Long = epochMillis() / 86_400_000L
}

internal val TUNINGS = listOf(
    "Standard" to listOf(40, 45, 50, 55, 59, 64), "Drop D" to listOf(38, 45, 50, 55, 59, 64),
    "DADGAD" to listOf(38, 45, 50, 55, 57, 62), "7 String" to listOf(35, 40, 45, 50, 55, 59, 64),
    "Bass" to listOf(28, 33, 38, 43),
)

internal fun streak(store: Store) = store.get("streak")?.toInt()
    ?.takeIf { store.today() - (store.get("day")?.toLong() ?: 0) <= 1 } ?: 0

internal class Quiz(private val audio: AudioIO, private val store: Store) {
    var round by mutableStateOf(0) // 0 = not running
    var ear by mutableStateOf(false)
    var target by mutableStateOf(0)
    var score by mutableStateOf(0)
    var result by mutableStateOf<Int?>(null)
    private var missed = false
    private var previous = -1
    private var wrong = 0

    fun start(isEar: Boolean) { ear = isEar; round = 1; score = 0; result = null; previous = -1; ask() }
    private fun ask() {
        missed = false; wrong = 0
        target = if (ear) listOf(3, 4, 5, 7).random() else Random.nextInt(12)
        if (ear) replay()
    }
    fun replay() {
        val first = pluck(52)
        val second = pluck(52 + target)
        audio.play(first.copyOf(first.size / 2) + second)
    }
    fun answer(value: Int, mic: Boolean = false) {
        if (round == 0) return
        if (!ear && value % 12 != target) {
            // A mic note must persist, and the last answer still ringing is ignored.
            if (!mic || (value % 12 != previous && ++wrong >= 4)) missed = true
            return
        }
        if (if (ear) value == target else !missed) score++
        previous = target
        if (round < 5) { round++; ask() } else {
            round = 0
            result = score
            if (store.get("day")?.toLong() != store.today()) {
                store.put("streak", "${streak(store) + 1}")
                store.put("day", "${store.today()}")
            }
        }
    }
}

@Composable
internal fun QuizCard(quiz: Quiz, modifier: Modifier) {
    quiz.result?.let {
        Column(modifier.fillMaxWidth().background(Color(0xF2141418)).padding(12.dp), Arrangement.spacedBy(6.dp)) {
            Label("You scored $it out of 5", Color.White, 20)
            Chip("Done", false) { quiz.result = null }
        }
    }
    if (quiz.round == 0) return
    Column(modifier.fillMaxWidth().background(Color(0xF2141418)).padding(12.dp), Arrangement.spacedBy(6.dp)) {
        Label("Question ${quiz.round}/5   Score ${quiz.score}", Dim, 12)
        if (quiz.ear) {
            Chip("Replay interval", false) { quiz.replay() }
            val names = listOf("Minor 3rd", "Major 3rd", "Perfect 4th", "Perfect 5th")
            val steps = listOf(3, 4, 5, 7)
            Grid(names, 2, { false }) { quiz.answer(steps[it]) }
        } else Label("Find ${NAMES[quiz.target]} (tap or play)", Color.White, 20)
        Chip("Quit", false) { quiz.round = 0 }
    }
}
