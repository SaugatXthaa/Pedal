package com.scriptura.metropulse.ui.visualizer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.AudioCapture
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.epochMillis
import com.scriptura.metropulse.tuner.NoteMath
import com.scriptura.metropulse.tuner.RingBuffer
import com.scriptura.metropulse.tuner.TunerEngine
import com.scriptura.metropulse.tuner.TuningPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/* ═══════════════════════════════════════════════════════════════════════
 * GUITAR VISUALIZER — a 1:1 port of the reference GuitarVisualizer app
 * the user shipped as the target ("implement this one, same to same, no
 * missing features, no paywall"). Every screen, control, colour and
 * behaviour below mirrors the reference source (its App.kt / Extras.kt /
 * Analyzer.kt), riding the app's real audio/persistence/tuner stacks:
 *
 *   • The fretboard: vertical 22-fret neck, wood gradient, bone nut,
 *     inlay dots at 3 5 7 9 12 15 17 19 21, string gauges tapering to the
 *     treble side; Layer A cyan / Layer B pink with half-and-half arcs
 *     where they share a note, gold TARGET notes, pink roots on B, double
 *     halos on big notes; Clean | Notes | 1 2 3 display; double-tap
 *     zooms to a 2× scrolling neck with every fret numbered.
 *   • Left drawer: layer cards, tuning cycler (Standard · Drop D · DADGAD
 *     · 7 String · Bass), Scale|Chord view, BOX All + 1–5, display modes,
 *     root grid, the full scale/chord shape tree, TARGET NOTES chips.
 *   • Right drawer: the chord ANALYZER — finger a shape, get its name
 *     (omitted 5ths + slash chords included), roles and alternates.
 *   • HUD: tuning / instrument chips, streak flame, settings gear, mic —
 *     live YIN pitch rings pulse on every matching fret with a cents
 *     readout; recent notes leave a fading trail.
 *   • Settings sheet: left-handed, flats, A4 432–445, auto-play Up · Down
 *     · Up & Down at 40–240 BPM + stop, strum chord, both quizzes, custom
 *     per-string tuning, add/remove strings, saved presets.
 *   • Quiz card: "find notes" (5 rounds by tapping/playing) and interval
 *     ear training (replay + Minor 3rd/Major 3rd/Perfect 4th/Perfect 5th),
 *     daily streak persisted.
 *
 * Exit affordance: system back / iOS edge swipe pops the screen (the App
 * root walks drawer → analyzer → sheet → quiz first via ScBackHandler).
 * NO paywall anywhere — everything above is free, as requested.
 * ═══════════════════════════════════════════════════════════════════════ */

@Composable
internal fun GuitarVisualizerScreen(
    engine: MetronomeEngine,
    settings: SettingsStore,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val audio = remember { VizAudio(engine, scope) }
    val store = remember { VizStore(settings) }
    val quiz = remember { Quiz(audio, store) }

    var a4 by remember { mutableStateOf(440) }
    var cents by remember { mutableStateOf(0) }
    var bpm by remember { mutableStateOf(100) }
    var playing by remember { mutableStateOf("") }
    var presets by remember {
        mutableStateOf(store.get("presets")?.split("\n")?.filter { it.isNotEmpty() } ?: emptyList())
    }
    var trail by remember { mutableStateOf(listOf<Int>()) }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf<Int?>(null) }
    var lefty by remember { mutableStateOf(false) }
    var settingsSheet by remember { mutableStateOf(false) }
    var a by remember { mutableStateOf(Layer(on = true)) }
    var b by remember { mutableStateOf(Layer(on = false, root = 7, chord = true, shape = CHORDS.getValue("Chords")[0])) }
    var editB by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var display by remember { mutableStateOf("Notes") }
    var expanded by remember { mutableStateOf(setOf("Root", "Pentatonic")) }
    var zoom by remember { mutableStateOf(false) }
    var analyzing by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(mapOf<Int, Int>()) } // string to fret

    /* ── live microphone: the tuner's proven AudioCapture → RingBuffer →
     *    TunerEngine(YIN) chain, calibration-aware via A4 ── */
    val capture = remember { AudioCapture() }
    val ring = remember { RingBuffer() }
    val liveEngine = remember(a4) { TunerEngine(preset = TuningPresets.DEFAULT, calibration = a4.toDouble()) }

    DisposableEffect(capture) { onDispose { capture.stop() } }

    /* system back peels the screen's own layers first, then the root pops it */
    ScBackHandler(enabled = open || analyzing || settingsSheet || quiz.round != 0) {
        when {
            settingsSheet -> settingsSheet = false
            quiz.round != 0 -> quiz.round = 0
            analyzing -> analyzing = false
            else -> open = false
        }
    }

    LaunchedEffect(heard) {
        heard?.let { trail = (trail - it % 12 + it % 12).takeLast(4) }
    }
    LaunchedEffect(playing) {
        if (playing.isEmpty()) return@LaunchedEffect
        val up = OPEN.indices.flatMap { s -> (0..FRETS).filter { a.has(s, it) }.map { OPEN[s] + it } }.distinct().sorted()
        val notes = when (playing) { "Down" -> up.reversed(); "Up & Down" -> up + up.reversed(); else -> up }
        for (midi in notes) {
            heard = midi
            audio.pluck(midi)
            delay(60000L / bpm)
        }
        heard = null
        playing = ""
    }
    LaunchedEffect(listening) {
        if (!listening) { capture.stop(); heard = null; return@LaunchedEffect }
        if (!capture.start { listening = false }) { listening = false; return@LaunchedEffect }
        val buf = ShortArray(4096)
        var lastDetect = 0L
        withContext(Dispatchers.Default) {
            while (isActive && listening) {
                val n = capture.read(buf)
                if (n > 0) {
                    val windows = ring.write(buf, 0, n)
                    repeat(windows) {
                        val window = ring.readWindow() ?: return@repeat
                        val res = liveEngine.process(window, capture.sampleRate)
                        if (res.midi in 21..108 && res.confidence >= 0.75 && res.rms > 0.004) {
                            val frac = NoteMath.freqToMidi(res.freq, a4.toDouble())
                            val midi = frac.roundToInt()
                            heard = midi
                            cents = ((frac - midi) * 100).roundToInt()
                            lastDetect = epochMillis()
                            if (!quiz.ear) quiz.answer(midi)
                        } else if (epochMillis() - lastDetect > 300) heard = null
                    }
                } else if (n < 0) { listening = false; break }
                delay(12)
            }
        }
        capture.stop()
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val drawer = maxWidth * 0.5f
        Row {
            AnimatedVisibility(open, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                val layer = if (editB) b else a
                fun set(l: Layer) { if (editB) b = l else a = l }
                Column(
                    Modifier.width(drawer).fillMaxHeight().background(Color(0xFF0C0C0F))
                        .verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Label("Guitar Visualizer", Cyan, 17)
                        Label("Done", Cyan, 14, Modifier.clickable { open = false })
                    }
                    Line()
                    Label("● ${NAMES[layer.root]} ${layer.shape.name}", if (editB) Pink else Cyan, 15)
                    LayerCard("Layer A", Cyan, !editB, { editB = false }) { a = a.copy(on = false) }
                    LayerCard("Layer B", Pink, editB, { editB = true; b = b.copy(on = true) }) { b = b.copy(on = false) }
                    Line()
                    Label("TUNING", Dim, 11)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Pill).clickable {
                        picked = emptyMap()
                        OPEN = TUNINGS[(TUNINGS.indexOfFirst { it.second == OPEN } + 1) % TUNINGS.size].second
                    }.padding(12.dp)) {
                        Label(tuningName(OPEN), Color.White, 14)
                        Label(OPEN.joinToString("  ") { NAMES[it % 12] } + "   ›", Dim, 11)
                    }
                    Line()
                    Label("VIEW", Dim, 11)
                    Segmented(listOf("Scale", "Chord"), if (layer.chord) 1 else 0, if (editB) Pink else Cyan, Active) {
                        val c = it == 1
                        set(layer.copy(on = true, chord = c, targets = emptySet(), boxes = emptySet(),
                            shape = if (c) CHORDS.getValue("Chords")[0] else SCALES.getValue("Pentatonic")[1]))
                    }
                    if (!layer.chord) {
                        Label("BOX", Dim, 11)
                        Chip("All", layer.boxes.isEmpty()) { set(layer.copy(boxes = emptySet())) }
                        Grid(listOf("1", "2", "3", "4", "5"), 5, { it in layer.boxes }) {
                            set(layer.copy(boxes = if (it in layer.boxes) layer.boxes - it else layer.boxes + it))
                        }
                    }
                    Line()
                    Label("DISPLAY", Dim, 11)
                    val modes = listOf("Clean", "Notes", "1 2 3")
                    Segmented(modes, modes.indexOf(display), Color.White, Color(0xFF34343A)) { display = modes[it] }
                    Line()
                    fun toggle(key: String) { expanded = if (key in expanded) expanded - key else expanded + key }
                    Header("Root Note", NAMES[layer.root], "Root" in expanded, 17) { toggle("Root") }
                    if ("Root" in expanded) Grid(NAMES, 3, { it == layer.root }) { set(layer.copy(on = true, root = it)) }
                    Line()
                    Label(if (layer.chord) "CHORD QUALITY" else "SCALE TYPE", Dim, 11)
                    (if (layer.chord) CHORDS else SCALES).forEach { (group, shapes) ->
                        val current = if (layer.shape in shapes) layer.shape.name else ""
                        Header(group, current, group in expanded, 14) { toggle(group) }
                        if (group in expanded) shapes.forEach { sh ->
                            Chip(sh.name, sh.name == layer.shape.name) {
                                set(layer.copy(on = true, shape = sh, targets = emptySet(), boxes = emptySet()))
                            }
                        }
                    }
                    Line()
                    Label("TARGET NOTES", Dim, 11)
                    val steps = layer.shape.steps
                    Grid(steps.map { "${NAMES[(layer.root + it) % 12]}\n${DEGREES[it]}" }, 4, { steps[it] in layer.targets }) {
                        val t = steps[it]
                        set(layer.copy(targets = if (t in layer.targets) layer.targets - t else layer.targets + t))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val boardHeight = if (zoom) maxHeight * 2f else maxHeight
                    Box(Modifier.verticalScroll(rememberScrollState())) {
                        Fretboard(a, b, display, picked, zoom, { zoom = !zoom }, lefty, heard, trail,
                            Modifier.fillMaxWidth().height(boardHeight).padding(vertical = 8.dp)) { column, fret ->
                        val string = if (lefty) OPEN.size - 1 - column else column
                        if (!listening) audio.pluck(OPEN[string] + fret)
                        if (!quiz.ear) quiz.answer(OPEN[string] + fret)
                        if (analyzing) picked = if (picked[string] == fret) picked - string else picked + (string to fret)
                        }
                    }
                }
                if (!open && !analyzing) {
                    Column(Modifier.align(Alignment.TopStart).padding(8.dp), Arrangement.spacedBy(6.dp)) {
                        if (zoom) Hud("INSTRUMENT", if (tuningName(OPEN) == "Bass") "BASS : ${OPEN.size}" else "GUITAR : ${OPEN.size}")
                        Hud("TUNING", tuningName(OPEN).uppercase())
                    }
                    Row(Modifier.align(Alignment.TopEnd).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.Top) {
                        Square("🔥 ${streak(store)}", Color(0xFF3A2D1A))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Square("⚙", Pill) { settingsSheet = !settingsSheet }
                            Square("🎙", if (listening) Active else Pill) {
                                if (listening) { capture.stop(); listening = false; heard = null }
                                else listening = true
                            }
                            if (listening) heard?.let { Label("${NAMES[it % 12]} $cents¢", Color.White, 14) }
                        }
                    }
                }
                if (!analyzing && !open) Box(
                    Modifier.align(Alignment.CenterEnd).size(28.dp, 120.dp)
                        .background(Pill, RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                        .clickable { analyzing = true },
                    Alignment.Center,
                ) { Label("Analyzer", Dim, 11, Modifier.requiredWidth(70.dp).rotate(90f))
                    Box(Modifier.align(Alignment.CenterStart).size(2.5.dp, 80.dp).background(Cyan)) }
                if (!open) Box(
                    Modifier.align(Alignment.CenterStart).size(28.dp, 120.dp)
                        .background(Pill, RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                        .clickable { open = true; analyzing = false },
                    Alignment.Center,
                ) { Label("Visualizer", Dim, 11, Modifier.requiredWidth(70.dp).rotate(-90f))
                    Box(Modifier.align(Alignment.CenterEnd).size(2.5.dp, 80.dp).background(Cyan)) }
                QuizCard(quiz, Modifier.align(Alignment.BottomCenter))
                if (settingsSheet) Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 420.dp)
                        .background(Color(0xFF141418)).verticalScroll(rememberScrollState()).padding(12.dp),
                    Arrangement.spacedBy(6.dp),
                ) {
                    Chip("Close", false) { settingsSheet = false }
                    Chip("Left-handed", lefty) { lefty = !lefty }
                    Chip("Use flats", NAMES == FLATS) { NAMES = if (NAMES == FLATS) SHARPS else FLATS }
                    Label("A4 = $a4 Hz", Color.White, 13)
                    Grid(listOf("A4 −", "A4 +"), 2, { false }) { a4 = (a4 + it * 2 - 1).coerceIn(432, 445) }
                    Label("Auto-play: $bpm BPM", Color.White, 13)
                    Grid(listOf("Slower", "Faster"), 2, { false }) { bpm = (bpm + it * 20 - 10).coerceIn(40, 240) }
                    val modes = listOf("Up", "Down", "Up & Down")
                    Grid(modes, 3, { modes[it] == playing }) { playing = modes[it]; settingsSheet = false }
                    Chip("Stop", false) { playing = ""; heard = null }
                    Chip("Strum chord", false) {
                        val tones = (if (a.chord) a else b).let { l -> l.shape.steps.map { 48 + l.root + it } }
                        audio.strum(tones)
                    }
                    Chip("Quiz: find notes", false) { settingsSheet = false; quiz.start(false) }
                    Chip("Quiz: intervals", false) { settingsSheet = false; quiz.start(true) }
                    Label("Custom tuning (tap − or +)", Color.White, 13)
                    OPEN.forEachIndexed { s, midi ->
                        Grid(listOf("−", NAMES[midi % 12], "+"), 3, { false }) {
                            if (it != 1) OPEN = OPEN.mapIndexed { n, m -> if (n == s) m + it - 1 else m }
                        }
                    }
                    Grid(listOf("Remove string", "Add string"), 2, { false }) {
                        picked = emptyMap()
                        if (it == 0 && OPEN.size > 4) OPEN = OPEN.drop(1)
                        if (it == 1 && OPEN.size < 8) OPEN = listOf(OPEN[0] - 5) + OPEN
                    }
                    Chip("Save preset", false) {
                        val data = listOf(a, b).joinToString(";") { l ->
                            "${l.on}|${l.root}|${l.chord}|${l.shape.name}|${l.boxes.joinToString(",")}"
                        }
                        presets = presets + data
                        store.put("presets", presets.joinToString("\n"))
                    }
                    presets.forEachIndexed { index, data ->
                        val first = data.substringBefore(";").split("|")
                        Grid(listOf("${NAMES[first[1].toInt()]} ${first[3]}", "Delete"), 2, { false }) { column ->
                            if (column == 1) {
                                presets = presets.filterIndexed { n, _ -> n != index }
                                store.put("presets", presets.joinToString("\n"))
                            } else {
                                val layers = data.split(";").map { text ->
                                    val p = text.split("|")
                                    val chord = p[2].toBoolean()
                                    val shape = (if (chord) CHORDS else SCALES).values.flatten().first { it.name == p[3] }
                                    Layer(p[0].toBoolean(), p[1].toInt(), chord, shape,
                                        p[4].split(",").mapNotNull { it.toIntOrNull() }.toSet())
                                }
                                a = layers[0]; b = layers[1]
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(analyzing, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                AnalyzerPanel(picked, Modifier.width(drawer), { picked = emptyMap() }, { analyzing = false })
            }
        }
    }
}

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF222228)))

@Composable
internal fun QuizCard(quiz: Quiz, modifier: Modifier) {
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

@Composable
private fun Header(title: String, value: String, open: Boolean, size: Int, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), Arrangement.SpaceBetween) {
        Label(title, if (size > 14) Color.White else Dim, size)
        Label("$value ${if (open) "⌃" else "⌄"}", Cyan, 12)
    }

@Composable
private fun LayerCard(name: String, dot: Color, selected: Boolean, onSelect: () -> Unit, onClear: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected) Active else Pill)
            .clickable(onClick = onSelect).padding(14.dp),
        Arrangement.SpaceBetween,
    ) {
        Label("●  $name", if (selected) dot else Dim, 14)
        if (selected) Label("Clear", Dim, 12, Modifier.clickable(onClick = onClear))
    }

@Composable
private fun Segmented(items: List<String>, selected: Int, color: Color, fill: Color, onClick: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Pill).padding(3.dp)) {
        items.forEachIndexed { i, item ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (i == selected) fill else Color.Transparent)
                    .clickable { onClick(i) }.padding(vertical = 10.dp),
                Alignment.Center,
            ) { Label(item, if (i == selected) color else Dim, 13) }
        }
    }

@Composable
private fun Hud(title: String, value: String) = Column(
    Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xCC17171B)).padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) { Label(title, Dim, 9); Label(value, Cyan, 11) }

@Composable
private fun Square(text: String, fill: Color, onClick: () -> Unit = {}) = Box(
    Modifier.height(40.dp).widthIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(fill).clickable(onClick = onClick).padding(horizontal = 8.dp),
    Alignment.Center,
) { Label(text, if (text == "⚙" || text == "🎙") Cyan else if (text == "🔥 0") Dim else Color(0xFFF5B841), 14) }

@Composable
internal fun Label(text: String, color: Color, size: Int, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, fontSize = size.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center)

@Composable
internal fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) =
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (!selected) Pill else if ('\n' in text) Color(0xFF3A3216) else Active)
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        Alignment.Center,
    ) { Label(text, if (!selected) Dim else if ('\n' in text) Gold else Cyan, 13) }

@Composable
internal fun Grid(items: List<String>, columns: Int, selected: (Int) -> Boolean, onClick: (Int) -> Unit) =
    items.indices.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            row.forEach { Chip(items[it], selected(it), Modifier.weight(1f)) { onClick(it) } }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }

@Composable
private fun Fretboard(a: Layer, b: Layer, display: String, picked: Map<Int, Int>, zoom: Boolean, onZoom: () -> Unit, lefty: Boolean, heard: Int?, trail: List<Int>, modifier: Modifier, onTap: (Int, Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val pulse by rememberInfiniteTransition().animateFloat(
        0.85f, 1.15f, infiniteRepeatable(tween(500), RepeatMode.Reverse),
    )
    val tap by rememberUpdatedState(onTap)
    val doubleTap by rememberUpdatedState(onZoom)
    val zoomed by rememberUpdatedState(zoom)
    Canvas(modifier.pointerInput(Unit) {
        detectTapGestures(onDoubleTap = { doubleTap() }) { p ->
            val width = minOf(size.width - 56.dp.toPx(), (if (zoomed) 340 else 170).dp.toPx())
            val x = p.x - (size.width - width) / 2
            val top = 30.dp.toPx()
            if (x >= 0 && x < width) {
                val fret = if (p.y < top) 0 else ((p.y - top) / ((size.height - top) / FRETS)).toInt() + 1
                tap((x / (width / OPEN.size)).toInt().coerceIn(0, OPEN.size - 1), fret.coerceAtMost(FRETS))
            }
        }
    }) {
        fun text(t: String, at: Offset, color: Color, size: Float) {
            val r = measurer.measure(t, TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight.Bold))
            drawText(r, topLeft = at - Offset(r.size.width / 2f, r.size.height / 2f))
        }
        val gutter = 28.dp.toPx()
        val width = minOf(size.width - gutter * 2, (if (zoom) 340 else 170).dp.toPx())
        val left = (size.width - width) / 2
        val top = 30.dp.toPx()
        val fretH = (size.height - top) / FRETS
        val gap = width / OPEN.size
        fun x(string: Int) = left + gap * ((if (lefty) OPEN.size - 1 - string else string) + 0.5f)

        drawRect(
            Brush.horizontalGradient(listOf(Color(0xFF2B1D13), Color(0xFF483221), Color(0xFF2B1D13)), left, left + width),
            Offset(left, top), Size(width, size.height - top),
        )
        for (f in 1..FRETS) {
            val y = top + f * fretH
            drawLine(Color(0xFF8A847D), Offset(left, y), Offset(left + width, y), 1.5.dp.toPx())
            val cy = y - fretH / 2
            val marked = f in listOf(3, 5, 7, 9, 12, 15, 17, 19, 21)
            // the reference screenshots number EVERY fret — dim + small unzoomed, big zoomed
            text("$f", Offset(left - gutter / 2, cy), Dim, if (zoom) 16f else 11f)
            if (marked) {
                val xs = if (f == 12) listOf(left + gap * 2, left + gap * 4) else listOf(left + width / 2)
                xs.forEach { drawCircle(Color(0x30FFFFFF), 4.dp.toPx(), Offset(it, cy)) }
            }
        }
        drawRect(Color(0xFFE4DCCB), Offset(left, top - 4.dp.toPx()), Size(width, 5.dp.toPx()))
        for (s in OPEN.indices) {
            drawLine(Color(0xFFB5B0AA), Offset(x(s), top), Offset(x(s), size.height), (2.6f - 0.3f * s).dp.toPx())
        }
        for (s in OPEN.indices) for (f in 0..FRETS) {
            val inA = a.has(s, f)
            val inB = b.has(s, f)
            val c = Offset(x(s), if (f == 0) top / 2 else top + (f - 0.5f) * fretH)
            if (!inA && !inB) {
                if (f == 0) {
                    // reference screenshots: open strings outside the layers are dim chips, not bare text
                    drawCircle(Color(0xFF232329), minOf(6.75f.dp.toPx(), gap * 0.46f, top * 0.42f), c)
                    text(NAMES[OPEN[s] % 12], c, Color.White, 9f)
                }
                continue
            }
            val layer = if (inA) a else b
            val i = layer.interval(OPEN[s] + f)
            val target = (inA && a.interval(OPEN[s] + f) in a.targets) || (inB && b.interval(OPEN[s] + f) in b.targets)
            val rootB = inB && b.interval(OPEN[s] + f) == 0
            val big = target || rootB || i == 0
            val color = when { target -> Gold; rootB -> Pink; inA -> Cyan; else -> Pink }
            val r = minOf((if (big) (if (zoom) 16f else 8.5f) else (if (zoom) 11f else 6.75f)).dp.toPx(), fretH * 0.48f, gap * 0.46f)
            marker(c, r, color, big)
            if (inA && inB && !target && !rootB) {
                drawArc(Pink, -90f, 180f, true, c - Offset(r, r), Size(r * 2, r * 2))
            }
            if (rootB && inA) drawCircle(Cyan, r * 0.55f, c)
            if (display != "Clean") {
                text(if (display == "Notes") NAMES[(OPEN[s] + f) % 12] else DEGREES[i], c, Color(0xFF081216), if (big) 10f else 8f)
            }
        }
        if (heard != null) for (s in OPEN.indices) {
            val fret = heard - OPEN[s]
            if (fret !in 0..FRETS) continue
            val color = when {
                !a.on -> Color.White
                a.interval(heard) == 0 -> Gold
                a.interval(heard) in a.shape.steps -> Color.White
                else -> Color(0xFFFF5C5C)
            }
            val c = Offset(x(s), if (fret == 0) top / 2 else top + (fret - 0.5f) * fretH)
            drawCircle(color, minOf(15.dp.toPx(), fretH * 0.6f) * pulse, c, style = Stroke(3.dp.toPx()))
        }
        val previous = trail.filter { it != heard?.rem(12) }
        for (s in OPEN.indices) for (f in 0..FRETS) {
            val age = previous.indexOf((OPEN[s] + f) % 12)
            if (age >= 0 && a.has(s, f)) {
                val c = Offset(x(s), if (f == 0) top / 2 else top + (f - 0.5f) * fretH)
                drawCircle(Color.White.copy(alpha = 0.15f * (age + 1)), minOf(13.dp.toPx(), fretH * 0.55f), c, style = Stroke(1.5.dp.toPx()))
            }
        }
        picked.forEach { (string, fret) ->
            val c = Offset(x(string), if (fret == 0) top / 2 else top + (fret - 0.5f) * fretH)
            drawCircle(Color.White, minOf(12.dp.toPx(), fretH * 0.5f), c, style = Stroke(2.dp.toPx()))
        }
    }
}

private fun DrawScope.marker(center: Offset, radius: Float, color: Color, big: Boolean) {
    if (big) drawCircle(color.copy(alpha = 0.12f), radius * 1.7f, center)
    drawCircle(color.copy(alpha = 0.24f), radius * 1.35f, center)
    drawCircle(color, radius, center)
}
