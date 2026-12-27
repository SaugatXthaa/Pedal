package com.scriptura.metropulse.ui.visualizer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.audio.SAMPLE_RATE
import com.scriptura.metropulse.audio.renderStrumPcm16
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.epochMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.random.Random

/* The Guitar Visualizer's data layer — a 1:1 port of the reference
 * GuitarVisualizer app the user supplied (App.kt's header + Extras.kt),
 * sitting on the app's existing infrastructure instead of the reference's
 * own audio/persistence stubs:
 *
 *   • Layer A/B — each an independent scale-or-chord overlay: root pitch
 *     class, shape (11 scales / 10 chords), pentatonic BOX selection and
 *     TARGET notes; `has()` answers "is this fret in the layer" (boxes are
 *     exact two-note-per-string shapes for pentatonics, a 5-fret window
 *     otherwise — reference logic verbatim).
 *   • NAMES/OPEN are GLOBAL mutable state exactly like the reference — the
 *     fretboard, drawer, HUD and quiz all read the same sharps/flats
 *     spelling and the same (possibly custom) open-string midi array.
 *   • Store — the reference's tiny key/value interface over the app's
 *     SettingsStore (SharedPreferences/NSUserDefaults), "gv_" namespaced
 *     so it never collides with the metronome/tuner keys.
 *   • VizAudio — the reference's Karplus-Strong FloatArray calls mapped onto
 *     the app's REAL plucked-string pipeline (renderStrumPcm16 →
 *     MetronomeEngine.playChordStrum, one sample-accurate one-shot that
 *     replaces the previous — same semantics as the reference's Android
 *     AudioTrack per-play replacement). The ear quiz's two-note interval
 *     keeps the reference's exact timing: half-second E3, then the target.
 *
 * No paywall, no locked anything — every feature below is free. */

internal val Cyan = Color(0xFF00C8E8)
internal val Gold = Color(0xFFFFD84A)
internal val Pink = Color(0xFFFF5E98)
internal val Pill = Color(0xFF1C1C21)
internal val Active = Color(0xFF082E36)
internal val Dim = Color(0xFF8C8C92)

internal val SHARPS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
internal val FLATS = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
internal var NAMES by mutableStateOf(SHARPS)
internal val DEGREES = listOf("1", "b2", "2", "b3", "3", "4", "b5", "5", "b6", "6", "b7", "7")
internal var OPEN by mutableStateOf(listOf(40, 45, 50, 55, 59, 64)) // standard, low E first
internal const val FRETS = 22

internal class Shape(val name: String, val steps: List<Int>)
private fun s(name: String, vararg i: Int) = Shape(name, i.toList())

internal val SCALES = linkedMapOf(
    "Major / Minor" to listOf(s("Major", 0,2,4,5,7,9,11), s("Natural Minor", 0,2,3,5,7,8,10)),
    "Pentatonic" to listOf(s("Pentatonic Major", 0,2,4,7,9), s("Pentatonic Minor", 0,3,5,7,10)),
    "Modes" to listOf(s("Dorian", 0,2,3,5,7,9,10), s("Phrygian", 0,1,3,5,7,8,10),
        s("Lydian", 0,2,4,6,7,9,11), s("Mixolydian", 0,2,4,5,7,9,10), s("Locrian", 0,1,3,5,6,8,10)),
    "Minor Variants" to listOf(s("Harmonic Minor", 0,2,3,5,7,8,11), s("Melodic Minor", 0,2,3,5,7,9,11)),
    "Blues" to listOf(s("Blues", 0,3,5,6,7,10)),
)
internal val CHORDS = linkedMapOf("Chords" to listOf(
    s("Major", 0,4,7), s("Minor", 0,3,7), s("Dim", 0,3,6), s("Aug", 0,4,8), s("Sus2", 0,2,7),
    s("Sus4", 0,5,7), s("5", 0,7), s("7", 0,4,7,10), s("maj7", 0,4,7,11), s("m7", 0,3,7,10)))

internal data class Layer(
    val on: Boolean, val root: Int = 9, val chord: Boolean = false,
    val shape: Shape = SCALES.getValue("Pentatonic")[1],
    val boxes: Set<Int> = emptySet(), val targets: Set<Int> = emptySet(),
) {
    fun interval(midi: Int) = (midi - root).mod(12)

    fun has(string: Int, fret: Int): Boolean {
        val midi = OPEN[string] + fret
        if (!on || interval(midi) !in shape.steps) return false
        return chord || boxes.isEmpty() || boxes.any { inBox(it, string, fret) }
    }

    // Pentatonic boxes are exact (two notes per string); other scales use a 5-fret window.
    private fun inBox(box: Int, string: Int, fret: Int): Boolean {
        val rootFret = (root - OPEN[0]).mod(12)
        val start = rootFret + shape.steps[box % shape.steps.size]
        if (shape.steps.size != 5) return (fret - start + 1).mod(12) <= 4
        val notes = (OPEN[0] + start..OPEN[0] + start + 36).filter { interval(it) in shape.steps }
        return (0..1).any {
            val f = notes[string * 2 + it] - OPEN[string]
            (fret - f).mod(12) == 0
        }
    }
}

/* ── persistence: the reference's Store over the app's SettingsStore ───── */

internal interface Store {
    fun get(key: String): String? = null
    fun put(key: String, value: String) {}
    fun today(): Long = 0
}

internal class VizStore(private val settings: SettingsStore) : Store {
    override fun get(key: String): String? = settings.getString("gv_$key")
    override fun put(key: String, value: String) { settings.putString("gv_$key", value) }
    override fun today(): Long = epochMillis() / 86_400_000L
}

internal val TUNINGS = listOf(
    "Standard" to listOf(40, 45, 50, 55, 59, 64), "Drop D" to listOf(38, 45, 50, 55, 59, 64),
    "DADGAD" to listOf(38, 45, 50, 55, 57, 62), "7 String" to listOf(35, 40, 45, 50, 55, 59, 64),
    "Bass" to listOf(28, 33, 38, 43),
)

internal fun tuningName(open: List<Int>): String = TUNINGS.find { it.second == open }?.first ?: "Custom"

internal fun streak(store: Store) = store.get("streak")?.toIntOrNull()
    ?.takeIf { store.today() - (store.get("day")?.toLongOrNull() ?: 0) <= 1 } ?: 0

/* ── audio: real plucked-string one-shots through the app's engine ─────── */

internal class VizAudio(private val engine: MetronomeEngine, private val scope: CoroutineScope) {
    private fun play(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        // render + write off the UI thread; playChordStrum REPLACES the
        // previous one-shot (same as the reference's per-play AudioTrack)
        scope.launch(Dispatchers.Default) { engine.playChordStrum(pcm) }
    }

    /** one plucked note (fret tap, auto-play steps) */
    fun pluck(midi: Int) = play(renderStrumPcm16("guitar", listOf(midi)))

    /** low→high strum ("Strum chord" in the reference's settings) */
    fun strum(midis: List<Int>) = play(renderStrumPcm16("guitar", midis))

    /** the reference's ear-quiz interval: half-second E3, then the target note */
    fun interval(first: Int, second: Int) {
        val a = renderStrumPcm16("guitar", listOf(first))
        val b = renderStrumPcm16("guitar", listOf(second))
        val half = SAMPLE_RATE / 2
        val out = ShortArray(half + b.size)
        a.copyInto(out, 0, 0, minOf(half, a.size))
        b.copyInto(out, half)
        // 90 ms fade so the trimmed first note never clicks
        val fade = (0.09 * SAMPLE_RATE).toInt()
        for (i in (half - fade) until half) out[i] = (out[i].toInt() * (half - i) / fade).toShort()
        play(out)
    }
}

/* ── the reference's Quiz, verbatim logic ──────────────────────────────── */

internal class Quiz(private val audio: VizAudio, private val store: Store) {
    var round by mutableStateOf(0) // 0 = not running
    var ear by mutableStateOf(false)
    var target by mutableStateOf(0)
    var score by mutableStateOf(0)

    fun start(isEar: Boolean) { ear = isEar; round = 1; score = 0; ask() }
    private fun ask() {
        target = if (ear) listOf(3, 4, 5, 7).random() else Random.nextInt(12)
        if (ear) replay()
    }
    fun replay() { audio.interval(52, 52 + target) }
    fun answer(value: Int) {
        if (round == 0 || (!ear && value % 12 != target)) { return }
        if (!ear || value == target) score++
        if (round < 5) { round++; ask() } else {
            round = 0
            if (store.get("day")?.toLongOrNull() != store.today()) {
                store.put("streak", "${streak(store) + 1}")
                store.put("day", "${store.today()}")
            }
        }
    }
}
