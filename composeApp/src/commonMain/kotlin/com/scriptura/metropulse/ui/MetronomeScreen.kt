package com.scriptura.metropulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeConfig
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.ClickType
import com.scriptura.metropulse.core.EQ_DEFS
import com.scriptura.metropulse.core.EqValues
import com.scriptura.metropulse.core.MetroPalette
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.TS_BEATS
import com.scriptura.metropulse.core.TS_LIST
import com.scriptura.metropulse.core.metroPalette
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.ui.scColors
import com.scriptura.metropulse.update.UpdateCenter
import com.scriptura.metropulse.update.UpdateStatus

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.pow
import kotlin.time.TimeSource

/* MetroPulse — the metronome home screen + its sheets, ported from the
 * reference design (MetronomeView.jsx). Same layout, same palette, same
 * knob/tick geometry (260-unit design space). */

private fun pol(a: Double, r: Double): Pair<Double, Double> {
    val rad = a * PI / 180.0
    return 130.0 + r * sin(rad) to 130.0 - r * cos(rad)
}

private fun angleOf(bpm: Int): Double =
    -125.0 + ((min(240.0, maxOf(30.0, bpm.toDouble())) - 30.0) / 210.0) * 250.0

private fun bpmFromAngle(a: Double): Int =
    (30.0 + ((min(125.0, maxOf(-125.0, a)) + 125.0) / 250.0) * 210.0).roundToInt()

/* formats an EQ value like the web app: 0.3 → "+0.3", -20 → "-20" */
private fun fmtEq(x: Double, dec: Int): String {
    val sign = if (x > 0) "+" else ""
    val scaled = (x * 10.0.pow(dec.toDouble())).roundToInt()
    val absScaled = kotlin.math.abs(scaled)
    val whole = absScaled / 10.0.pow(dec.toDouble()).toInt()
    val frac = absScaled % 10.0.pow(dec.toDouble()).toInt()
    return if (dec == 0) "$sign$whole" else "$sign$whole.$frac"
}

private data class MetroState(
    val bpm: Int = 100,
    val tsIdx: Int = 3,
    val soundId: String = "stick",
    val volume: Double = 0.85,
    val eqOn: Boolean = true,
    val eq: EqValues = EqValues(),
    val stickF: Double = 2300.0,
    val theme: String = "dark",
    val pal: String = "cold",
    val accent: Boolean = true,
    val subdiv: Int = 1,          // v1.58.0: 1 = quarters · 2 = ⅛ · 3 = triplet · 4 = 1/16
)

private fun buildConfig(s: MetroState) = MetronomeConfig(
    bpm = s.bpm, beats = TS_BEATS[TS_LIST[s.tsIdx]] ?: 4,
    type = ClickType.byId(s.soundId), volume = s.volume,
    eqOn = s.eqOn, eq = s.eq, stickF = s.stickF, accentFirst = s.accent,
    subdivision = s.subdiv,
)

private val tapTimes = mutableListOf<kotlin.time.TimeMark>()

@Composable
fun MetronomeScreen(
    engine: MetronomeEngine,
    settings: SettingsStore,
    full: Boolean = false,
    onToggleFull: () -> Unit = {},
) {
    var st by remember { mutableStateOf(loadMetroState(settings)) }
    val playing by engine.playing.collectAsState()
    val beat by engine.beat.collectAsState()

    val config = buildConfig(st)
    LaunchedEffect(st) { engine.update(config) }
    /* leaving the metronome screen stops the click — a metronome left
     * running in the background after a tab switch is confusing and holds
     * the audio route open. */
    DisposableEffect(Unit) { onDispose { if (playing) engine.stop() } }

    // the metronome palette MODE follows the App Theme (Settings) so every
    // section — including this one — switches together; COLD BLUES / METAL
    // still pick the palette family as before
    val palette = metroPalette(st.pal, if (scColors().isDark) "dark" else "light")
    val beats = TS_BEATS[TS_LIST[st.tsIdx]] ?: 4
    val shownBeat = if (playing && beat >= 0) ((beat % beats) + beats) % beats else -1
    var sheet by remember { mutableStateOf<String?>(null) }
    var modOpen by remember { mutableStateOf(false) }
    var soundSaved by remember { mutableStateOf(false) }

    fun persist() = saveMetroState(settings, st)

    // apply an option change everywhere at once: state + storage + the live
    // audio engine (update() also applies while stopped — it just swaps the
    // config the next start() inherits). Belt and braces so every tap is
    // audible immediately, exactly like the web app.
    fun apply(s: MetroState) {
        st = s
        persist()
        // LIVE ADOPTION (user: changes must apply "without needing to turn
        // off the metronome and turn again") — every option path routes
        // through here, so BPM / time signature / click sound / volume / EQ
        // reach the audio engine synchronously; both platform engines read
        // the config fresh at every beat
        engine.update(buildConfig(s))
    }

    // BPM changes push to the engine EXPLICITLY (dial drags, +/- steps, tap
    // tempo) — not only through the LaunchedEffect(st) fallback below
    fun setBpm(nb: Int) = apply(st.copy(bpm = nb.coerceIn(30, 240)))

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        // system back closes the metronome's option sheets / the
        // modify-sound screen first
        ScBackHandler(enabled = sheet != null || modOpen) {
            sheet = null
            modOpen = false
        }
        // status bar is padded at the App root; the tab bar below handles the
        // navigation bar inset — no systemBarsPadding here
        Column(Modifier.fillMaxSize()) {
            MetroTopBar(palette, full, onToggleFull, onModify = { modOpen = true }, onOptions = { sheet = "sig" })
            // time signature
            Text(
                TS_LIST[st.tsIdx],
                modifier = Modifier.fillMaxWidth().clickable { sheet = "sig" }.padding(top = 3.dp),
                textAlign = TextAlign.Center,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.5.sp, color = palette.ink),
            )
            // beat dots
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(beats) { i ->
                    val on = shownBeat == i
                    Box(
                        Modifier
                            .padding(horizontal = 13.5.dp)
                            .size(if (on) 10.5.dp else 7.dp)
                            .clip(CircleShape)
                            .background(if (on) palette.acc else palette.faint)
                    )
                }
            }
            // notch divider + gear
            NotchDivider(palette) { modOpen = true }
            // BPM readout
            Column(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepButton("−", palette) { setBpm(st.bpm - 1) }
                    Text(
                        "${st.bpm}",
                        modifier = Modifier.width(146.dp),
                        textAlign = TextAlign.Center,
                        style = TextStyle(fontSize = 74.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = 2.sp, color = palette.ink),
                    )
                    StepButton("+", palette) { setBpm(st.bpm + 1) }
                }
                Text(
                    ne("BPM", "बिपिएम"), style = TextStyle(fontSize = 10.sp, letterSpacing = 5.sp.trackedFor(ne("BPM", "बिपिएम")), color = palette.dim))
            }
            // dial
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val dialPx = min(maxWidth.value, maxHeight.value) * 0.92f
                TapDial(
                    bpm = st.bpm,
                    accentPlaying = shownBeat >= 0,
                    palette = palette,
                    diameterDp = androidx.compose.ui.unit.Dp(dialPx),
                    onBpm = { nb -> setBpm(nb) },
                    onTap = {
                        // tap tempo
                        val now = TimeSource.Monotonic.markNow()
                        val taps = tapTimes.filter { it.elapsedNow().inWholeMilliseconds < 2000 }.toMutableList()
                        taps.add(now)
                        tapTimes.clear(); tapTimes.addAll(taps)
                        if (taps.size >= 2) {
                            val gaps = taps.zipWithNext { a, b -> a.elapsedNow().inWholeMilliseconds - b.elapsedNow().inWholeMilliseconds }
                            val avg = gaps.average()
                            setBpm((60000.0 / avg).roundToInt())
                        }
                    },
                )
            }
            // bottom row — volume / play / click-sound sit just ABOVE the
            // floating glass tab bar (user request, IMG_6376): pill zone is
            // nav inset + 58dp bar + 4dp margin; 68dp clears it
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 30.dp, end = 30.dp, top = 6.dp, bottom = 68.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(42.dp).clickable { sheet = "vol" }, contentAlignment = Alignment.Center) {
                    SpeakerIcon(Modifier.size(21.dp), palette.dim)
                }
                Box(
                    Modifier.size(62.dp).clickable {
                        if (playing) engine.stop() else engine.start(config)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (playing) PauseBarsIcon(Modifier.size(30.dp), palette.ink)
                    else PlayTriangleIcon(Modifier.size(30.dp), palette.ink)
                }
                Box(Modifier.size(42.dp).clickable { sheet = "click" }, contentAlignment = Alignment.Center) {
                    NoteIcon(Modifier.size(21.dp), palette.dim)
                }
            }
        }

        // sheets — each sheet keeps a transparent-to-sheet tail BELOW the
        // CONFIRM button (nav inset + 66dp) so CONFIRM / the last option
        // lands ABOVE the floating pill bar (user request, IMG_6368: the
        // CONFIRM used to be hidden behind/below the glass tab bar)
        Box(Modifier.align(Alignment.BottomCenter)) {
            SheetHost(sheet == "click") { ClickSoundSheet(palette, st, onUpdate = ::apply, onClose = { sheet = null }, engine = engine) }
            SheetHost(sheet == "sig") { SigSheet(palette, st, onUpdate = ::apply, onClose = { sheet = null }) }
            SheetHost(sheet == "vol") { VolumeSheet(palette, st.volume, onVolume = { apply(st.copy(volume = it)) }, onClose = { sheet = null }) }
        }

        // modify-sound overlay (slides from the right)
        AnimatedVisibility(
            visible = modOpen,
            enter = slideInHorizontally(tween(300, easing = SheetEasing)) { it },
            exit = slideOutHorizontally(tween(300, easing = SheetEasing)) { it },
        ) {
            ModifySoundScreen(palette, st, onUpdate = ::apply, onClose = { modOpen = false }, engine = engine, soundSaved = soundSaved, onSaved = {
                persist()
                soundSaved = true
            })
        }
    }
}

private fun loadMetroState(settings: SettingsStore): MetroState {
    fun s(key: String) = settings.getString(key)
    return MetroState(
        bpm = s("bpm")?.toIntOrNull()?.coerceIn(30, 240) ?: 100,
        tsIdx = TS_LIST.indexOfFirst { it == s("ts") }.takeIf { it >= 0 } ?: 3,
        soundId = s("sound")?.takeIf { id -> ClickType.entries.any { it.id == id } } ?: "stick",
        volume = s("volume")?.toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: 0.85,
        eqOn = s("eqOn")?.toBooleanStrictOrNull() ?: true,
        eq = EqValues(
            pitch = s("eqPitch")?.toDoubleOrNull() ?: 0.0,
            low = s("eqLow")?.toDoubleOrNull() ?: 0.0,
            mid = s("eqMid")?.toDoubleOrNull() ?: 0.0,
            high = s("eqHigh")?.toDoubleOrNull() ?: 0.0,
        ),
        stickF = s("stickF")?.toDoubleOrNull()?.coerceIn(1200.0, 3600.0) ?: 2300.0,
        theme = if (s("theme") == "light") "light" else "dark",
        pal = if (s("pal") == "metal") "metal" else "cold",
        accent = s("accent")?.toBooleanStrictOrNull() ?: true,
        subdiv = s("subdiv")?.toIntOrNull()?.coerceIn(1, 4) ?: 1,
    )
}

private fun saveMetroState(settings: SettingsStore, st: MetroState) {
    settings.putString("bpm", st.bpm.toString())
    settings.putString("ts", TS_LIST[st.tsIdx])
    settings.putString("sound", st.soundId)
    settings.putString("volume", st.volume.toString())
    settings.putString("eqOn", st.eqOn.toString())
    settings.putString("eqPitch", st.eq.pitch.toString())
    settings.putString("eqLow", st.eq.low.toString())
    settings.putString("eqMid", st.eq.mid.toString())
    settings.putString("eqHigh", st.eq.high.toString())
    settings.putString("stickF", st.stickF.toString())
    // "theme" is now owned by Settings → App Theme; the metronome only
    // persists its palette family + its own knobs
    settings.putString("pal", st.pal)
    settings.putString("accent", st.accent.toString())
    settings.putString("subdiv", st.subdiv.toString())
}

/* ── top bar ─────────────────────────────────────────────────────── */

@Composable
private fun MetroTopBar(
    palette: MetroPalette,
    full: Boolean,
    onToggleFull: () -> Unit,
    onModify: () -> Unit,
    onOptions: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // full-screen: the back arrow replaces the faders (modify sound is a
        // normal-mode control); otherwise the web's "Modify sound" opens
        Box(Modifier.size(36.dp).clickable { if (full) onToggleFull() else onModify() }, contentAlignment = Alignment.Center) {
            if (full) BackArrowIcon(Modifier.size(19.dp), palette.dim)
            else FadersIcon(Modifier.size(19.dp), palette.dim)
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulseWaveIcon(Modifier.size(width = 17.dp, height = 12.dp), palette.dim)
            Spacer(Modifier.width(7.dp))
            Text("METROPULSE", style = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.5.sp, color = palette.dim))
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // the full-screen EXPAND toggle was removed on user request
            // (IMG_6376 — the circled diagonal-arrows icon); full mode can
            // still be entered from Chords and exits via the back arrow
            Box(Modifier.size(36.dp).clickable { onOptions() }, contentAlignment = Alignment.Center) {
                HamburgerIcon(Modifier.size(19.dp), palette.dim)
            }
        }
    }
}

/* ── notch divider with the gear in its dip ──────────────────────── */

@Composable
private fun NotchDivider(palette: MetroPalette, onGear: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(46.dp).padding(top = 2.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 390f
            /* v1.39.3: scale the DIP by the same unit as the horizontal
               geometry — the raw-pixel 34 made the notch only ~12 dp deep on
               480-dpi screens (one third of the design). */
            val y = 0.5f * 1.dp.toPx()
            val dipDepth = 34.dp.toPx()
            val p = Path()
            p.moveTo(0f, y)
            p.lineTo(130f * u, y)
            p.cubicTo(165f * u, y, 160f * u, dipDepth, 195f * u, dipDepth)
            p.cubicTo(230f * u, dipDepth, 225f * u, y, 260f * u, y)
            p.lineTo(size.width, y)
            drawPath(p, palette.faint, style = Stroke(1.dp.toPx()))
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = 1.dp)
                .size(44.dp)
                .clickable { onGear() },
            contentAlignment = Alignment.Center,
        ) {
            GearIcon(Modifier.size(19.dp), palette.dim)
        }
    }
}

/* ── the TAP dial ────────────────────────────────────────────── */

@Composable
private fun TapDial(
    bpm: Int,
    accentPlaying: Boolean,
    palette: MetroPalette,
    diameterDp: androidx.compose.ui.unit.Dp,
    onBpm: (Int) -> Unit,
    onTap: () -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    var downAt by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var moved by remember { mutableStateOf(false) }
    val knobAngle = angleOf(bpm)

    Canvas(
        Modifier
            .size(diameterDp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { moved = false; downAt = TimeSource.Monotonic.markNow() },
                    onDragEnd = {
                        downAt?.let { t0 ->
                            if (!moved && t0.elapsedNow().inWholeMilliseconds < 300) onTap()
                        }
                    },
                ) { change, _ ->
                    change.consume()
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val dx = change.position.x - c.x
                    val dy = change.position.y - c.y
                    if (hypot(dx, dy) > 7.dp.toPx()) moved = true
                    if (moved) {
                        val a = (atan2(dx.toDouble(), -dy.toDouble()) * 180.0 / PI).coerceIn(-125.0, 125.0)
                        onBpm(bpmFromAngle(a))
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() })
            },
    ) {
        val u = size.width / 260f
        fun pt(a: Double, r: Double): Offset {
            val (x, y) = pol(a, r)
            return Offset(x.toFloat() * u, y.toFloat() * u)
        }

        // tick ring 30→240 BPM on -125°..+125°, longer ticks at the ends
        for (k in 0..72) {
            val a = -125.0 + (250.0 * k) / 72.0
            val end = k <= 2 || k >= 70
            val p0 = pt(a, if (end) 108.0 else 112.0)
            val p1 = pt(a, if (end) 126.0 else 124.0)
            val tinted = a <= knobAngle
            drawLine(
                if (tinted) palette.acc.copy(alpha = 0.5f) else palette.tick.copy(alpha = 0.55f),
                p0, p1, strokeWidth = 1f * u, cap = StrokeCap.Round,
            )
        }

        // indicator glow + arc riding the ring
        fun arcPath(a0: Double, a1: Double, r: Double): Path {
            val steps = 24
            val path = Path()
            for (i in 0..steps) {
                val a = a0 + (a1 - a0) * i / steps
                val p = pt(a, r)
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            return path
        }
        val glow = arcPath(knobAngle - 6.6, knobAngle + 6.6, 118.0)
        drawPath(glow, palette.acc, style = Stroke(11f * u, cap = StrokeCap.Round), alpha = if (accentPlaying) 0.3f else 0f)
        val ind = arcPath(knobAngle - 5.2, knobAngle + 5.2, 118.0)
        drawPath(ind, palette.acc, style = Stroke(5f * u, cap = StrokeCap.Round))

        // knob body
        drawCircle(palette.knobLo, 97f * u, Offset(130f * u, 130f * u))
        drawCircle(palette.knobHi, 93f * u, Offset(130f * u, 128f * u))
        // coin-edge texture ring
        drawCircle(
            palette.dim.copy(alpha = 0.16f), 88f * u, Offset(130f * u, 130f * u),
            style = Stroke(7f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.6f * u, 3.6f * u))),
        )
        drawCircle(Color.Black.copy(alpha = 0.08f), 93f * u, Offset(130f * u, 130f * u), style = Stroke(1.5f * u))

        // TAP label
        val tapStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 4.sp, color = palette.dim)
        val tapLayout = textMeasurer.measure("TAP", tapStyle)
        drawText(tapLayout, topLeft = Offset(130f * u - tapLayout.size.width / 2f, 130f * u - tapLayout.size.height / 2f + 5f * u))

        // MIN / MAX rotated tangentially at the ring ends
        val minP = pt(-125.0, 136.0)
        val maxP = pt(125.0, 136.0)
        val labelStyle = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp, color = palette.dim)
        val minL = textMeasurer.measure("MIN", labelStyle)
        val maxL = textMeasurer.measure("MAX", labelStyle)
        rotate(-35f, minP) {
            drawText(minL, topLeft = Offset(minP.x - minL.size.width / 2f, minP.y - minL.size.height / 2f))
        }
        rotate(35f, maxP) {
            drawText(maxL, topLeft = Offset(maxP.x - maxL.size.width / 2f, maxP.y - maxL.size.height / 2f))
        }
    }
}

/* ── CLICK SOUND sheet ───────────────────────────────────────────────────── */

@Composable
private fun ClickSoundSheet(
    palette: MetroPalette,
    st: MetroState,
    onUpdate: (MetroState) -> Unit,
    onClose: () -> Unit,
    engine: MetronomeEngine,
) {
    var previewing by remember { mutableStateOf<ClickType?>(null) }
    Column(
        Modifier
            .fillMaxWidth()
            .height(480.dp)
            .background(palette.sheet),
    ) {
        SheetTitle(ne("CLICK SOUND", "क्लिक आवाज"), palette)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 0.dp, bottom = 10.dp)) {
            ClickType.entries.forEach { s ->
                val sel = st.soundId == s.id
                Row(
                    Modifier.fillMaxWidth().clickable {
                        onUpdate(st.copy(soundId = s.id))
                        engine.preview(s, MetronomeConfig(volume = st.volume, eqOn = st.eqOn, eq = st.eq, stickF = st.stickF))
                    }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(20.dp)) {
                        if (sel) CheckIcon(Modifier.size(16.dp), palette.acc)
                    }
                    Text(
                        s.label,
                        style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp, color = if (sel) palette.acc else palette.dim),
                    )
                    Spacer(Modifier.width(10.dp))
                    if (s == ClickType.STICK) {
                        // little stick-pitch slider
                        Box(
                            Modifier
                                .width(58.dp)
                                .height(22.dp)
                                .pointerInput(Unit) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        val t = (change.position.x / size.width).coerceIn(0f, 1f)
                                        onUpdate(st.copy(stickF = 1200.0 + t.toDouble() * 2400.0))
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures { pos ->
                                        val t = (pos.x / size.width).coerceIn(0f, 1f)
                                        onUpdate(st.copy(stickF = 1200.0 + t.toDouble() * 2400.0))
                                    }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(Modifier.fillMaxWidth().height(1.5.dp).background(palette.faint))
                            Box(
                                Modifier
                                    .offset(x = (46.0 * ((st.stickF - 1200) / 2400).coerceIn(0.0, 1.0)).dp)
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(palette.dim)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, if (previewing == s) palette.acc else palette.faint, CircleShape)
                            .clickable {
                                previewing = s
                                engine.preview(s, MetronomeConfig(volume = st.volume, eqOn = st.eqOn, eq = st.eq, stickF = st.stickF))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        PreviewPlayIcon(Modifier.size(15.dp), if (previewing == s) palette.acc else palette.dim, previewing == s)
                    }
                }
            }
        }
        ConfirmButton(ne("CONFIRM", "पुष्टि गर्नुहोस्"), palette) { onClose() }
        // tail clearance: the floating glass tab bar (58dp + 4dp) floats
        // OVER this empty sheet tail so CONFIRM stays visible above it
        Spacer(Modifier.navigationBarsPadding().height(66.dp))
    }
}

/* ── TIME SIGNATURE + THEME sheet ────────────────────────────────────── */

@Composable
private fun SigSheet(
    palette: MetroPalette,
    st: MetroState,
    onUpdate: (MetroState) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(510.dp)
            .background(palette.sheet),
    ) {
        SheetTitle(ne("TIME SIGNATURE", "टाइम सिग्नेचर"), palette)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 0.dp, bottom = 10.dp)) {
            TS_LIST.forEachIndexed { i, ts ->
                val sel = i == st.tsIdx
                Row(
                    Modifier.fillMaxWidth().clickable { onUpdate(st.copy(tsIdx = i)) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(20.dp)) { if (sel) CheckIcon(Modifier.size(16.dp), palette.acc) }
                    Text(
                        ts,
                        style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp, color = if (sel) palette.acc else palette.dim),
                    )
                }
            }
            // v1.58.0 — click subdivisions (1/4 · 1/8 · 8T · 1/16): the
            // sub-clicks ride INSIDE every beat at ~55% level, live-updated
            // through the same apply() path as every other knob
            SheetTitle(ne("SUBDIVISION", "सबडिभिजन"), palette)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(1 to "1/4", 2 to "1/8", 3 to "8T", 4 to "1/16").forEach { (v, label) ->
                    MPPillChip(label, st.subdiv == v, palette, modifier = Modifier.weight(1f)) {
                        onUpdate(st.copy(subdiv = v))
                    }
                }
            }
            SheetTitle(ne("THEME", "थिम"), palette)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MPPillChip("COLD BLUES", st.pal == "cold", palette, dot = Color(0xFF7B6FEA), modifier = Modifier.weight(1f)) { onUpdate(st.copy(pal = "cold")) }
                MPPillChip("METAL", st.pal == "metal", palette, dot = Color(0xFF8FE7F7), modifier = Modifier.weight(1f)) { onUpdate(st.copy(pal = "metal")) }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ne("ACCENT FIRST BEAT", "पहिलो बिट जोड"), modifier = Modifier.weight(1f), style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp.trackedFor(ne("ACCENT FIRST BEAT", "पहिलो बिट जोड")), color = palette.dim))
                ToggleSwitch(st.accent, palette.acc, palette.faint) { onUpdate(st.copy(accent = !st.accent)) }
            }
        }
        ConfirmButton(ne("CONFIRM", "पुष्टि गर्नुहोस्"), palette) { onClose() }
        // tail clearance so CONFIRM stays above the floating pill bar
        Spacer(Modifier.navigationBarsPadding().height(66.dp))
    }
}

/* ── VOLUME sheet ────────────────────────────────────────────────────────── */

@Composable
private fun VolumeSheet(palette: MetroPalette, volume: Double, onVolume: (Double) -> Unit, onClose: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(262.dp)
            .background(palette.sheet)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SheetTitle(ne("VOLUME", "भोल्युम"), palette)
        // web uses a full-width native <input type="range"> — big track, big
        // thumb, easy to grab. Material3's default slider renders far smaller,
        // so draw the range input look explicitly.
        BigRangeSlider(
            value = volume.toFloat(),
            onValueChange = { onVolume(it.toDouble()) },
            accent = palette.acc,
            track = palette.faint,
            modifier = Modifier.fillMaxWidth(),
        )
        ConfirmButton(ne("CONFIRM", "पुष्टि गर्नुहोस्"), palette) { onClose() }
        // tail clearance so CONFIRM stays above the floating pill bar
        Spacer(Modifier.navigationBarsPadding().height(66.dp))
    }
}

/** A native-browser-sized range slider: 34dp hit area, 10dp rounded track,
 *  26dp thumb — same visual weight as the web app's input[type=range]. */
@Composable
private fun BigRangeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    accent: androidx.compose.ui.graphics.Color,
    track: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier
            .height(44.dp)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    onValueChange((pos.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, _ ->
                    change.consume()
                    onValueChange((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        val w = maxWidth
        val frac = value.coerceIn(0f, 1f)
        // track
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(track),
        )
        // filled portion
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .width(w * frac)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(accent),
        )
        // thumb
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (w * frac) - 13.dp)
                .size(if (dragging) 30.dp else 26.dp)
                .clip(CircleShape)
                .background(accent)
                .border(2.dp, paletteBgStroke(accent), CircleShape),
        )
    }
}

private fun paletteBgStroke(accent: androidx.compose.ui.graphics.Color) =
    androidx.compose.ui.graphics.Color.White.copy(alpha = if (accent.luminance() > 0.5f) 0.9f else 0.25f)

/* ── MODIFY SOUND overlay ────────────────────────────────────────────────── */

@Composable
private fun ModifySoundScreen(
    palette: MetroPalette,
    st: MetroState,
    onUpdate: (MetroState) -> Unit,
    onClose: () -> Unit,
    engine: MetronomeEngine,
    soundSaved: Boolean,
    onSaved: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).clickable { onClose() }, contentAlignment = Alignment.Center) {
                BackArrowIcon(Modifier.size(20.dp), palette.dim)
            }
            Spacer(Modifier.weight(1f))
            Text(ne("MODIFY SOUND", "आवाज समायोजन"), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.5.sp.trackedFor(ne("MODIFY SOUND", "आवाज समायोजन")), color = palette.dim))
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                HamburgerIcon(Modifier.size(19.dp), palette.dim)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("OFF", style = TextStyle(fontSize = 9.sp, letterSpacing = 2.5.sp, color = palette.dim))
            Spacer(Modifier.width(14.dp))
            ToggleSwitch(st.eqOn, palette.acc, palette.faint) { onUpdate(st.copy(eqOn = !st.eqOn)) }
            Spacer(Modifier.width(14.dp))
            Text("ON", style = TextStyle(fontSize = 9.sp, letterSpacing = 2.5.sp, color = palette.dim))
        }

        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            EQ_DEFS.forEach { d ->
                val v = when (d.k) {
                    "pitch" -> st.eq.pitch; "low" -> st.eq.low; "mid" -> st.eq.mid; else -> st.eq.high
                }
                Column(
                    Modifier.width(58.dp).fillMaxHeight().padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("${fmtEq(d.min, d.dec)} · ${fmtEq(d.max, d.dec)}", style = TextStyle(fontSize = 8.5.sp, letterSpacing = 1.sp, color = palette.faint))
                    VerticalEqSlider(
                        v, d.min, d.max, palette,
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                    ) { nv ->
                        val q = (nv / d.step).roundToInt() * d.step
                        val fixed = q.coerceIn(d.min, d.max)
                        onUpdate(st.copy(eq = when (d.k) {
                            "pitch" -> st.eq.copy(pitch = fixed)
                            "low" -> st.eq.copy(low = fixed)
                            "mid" -> st.eq.copy(mid = fixed)
                            else -> st.eq.copy(high = fixed)
                        }))
                    }
                    Text(d.label, style = TextStyle(fontSize = 9.sp, letterSpacing = 2.sp, color = palette.dim))
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 68.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // web SAVE: persist + "Sound saved" toast
            Box(
                Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, palette.faint, RoundedCornerShape(14.dp)).clickable { onSaved() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (soundSaved) ne("SOUND SAVED", "आवाज सेभ भयो") else ne("SAVE", "सेभ"),
                    style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp.trackedFor(if (soundSaved) ne("SOUND SAVED", "आवाज सेभ भयो") else ne("SAVE", "सेभ")), color = if (soundSaved) palette.acc else palette.ink),
                )
            }
            Box(
                Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, palette.faint, RoundedCornerShape(14.dp)).clickable {
                    engine.preview(ClickType.byId(st.soundId), MetronomeConfig(volume = st.volume, eqOn = st.eqOn, eq = st.eq, stickF = st.stickF))
                },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayTriangleIcon(Modifier.size(12.dp), palette.ink)
                    Spacer(Modifier.width(8.dp))
                    Text("PREVIEW", style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp, color = palette.ink))
                }
            }
        }
    }
}
