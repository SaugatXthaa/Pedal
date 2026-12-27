package com.scriptura.metropulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.TUNING_FAMILIES
import com.scriptura.metropulse.core.headDef
import com.scriptura.metropulse.core.instrument
import com.scriptura.metropulse.core.noteToFrequency
import com.scriptura.metropulse.core.openAppSettings
import com.scriptura.metropulse.core.prettyNote
import com.scriptura.metropulse.core.requestMicPermission
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.ui.scColors
import com.scriptura.metropulse.core.splitNote
import com.scriptura.metropulse.core.tunerColors
import com.scriptura.metropulse.core.watchAppLifecycle
import com.scriptura.metropulse.tuner.TunerController

/* Tuner page — the same design as TunerView.jsx / IMG_5907: title + instrument
 * pill, gauge panel, guitar heads straight on the page (no box), Manual/Auto
 * pill, full-page heads mode and the full-page instrument picker. */

@Composable
fun TunerScreen(controller: TunerController, engine: MetronomeEngine, settings: SettingsStore) {
    var instKey by remember { mutableStateOf("guitar6") }
    var tuningId by remember { mutableStateOf<String?>(null) }
    var manualIdx by remember { mutableStateOf<Int?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    var headsOpen by remember { mutableStateOf(false) }
    /* v1.58.0 — concert-pitch calibration (A4 = 415–466 Hz). TunerEngine and
     * noteToFrequency have ALWAYS taken a calibration parameter, but the UI
     * never exposed one — every target was hardcoded 440. Orchestral/brass
     * players tune to 442/443/444, period ensembles to 415/435, and the
     * engine scaled every target correctly; now the option finally exists,
     * persisted and applied to the targets AND the reference tones. */
    var a4 by remember {
        mutableStateOf(settings.getString("a4_calib")?.toDoubleOrNull()?.coerceIn(415.0, 466.0) ?: 440.0)
    }
    var calibOpen by remember { mutableStateOf(false) }

    val tunerState by controller.state.collectAsState()
    val head = headDef(instKey)
    val tuning = head?.tunings?.firstOrNull { it.id == tuningId } ?: head?.tunings?.firstOrNull()
    val targets = tuning?.notes?.map { splitNote(it) } ?: emptyList()
    val targetNotes = targets.map { it.note }
    val targetFreqs = targets.map { noteToFrequency(it.note, it.octave, a4) }

    // push targets + manual lock into the controller
    controller.targetFreqs = targetFreqs
    controller.manualIdx = manualIdx
    LaunchedEffect(tuningId, instKey) { controller.resetForNewTargets() }
    LaunchedEffect(Unit) { controller.start() }
    /* leaving the tuner screen MUST release the mic + the play-and-record
     * session: a live recorder after the tuner closes is what blocked
     * Bluetooth A2DP (songs silent in BT earbuds, BT disconnecting) and
     * held the route hostage when the user switched to Songs. */
    DisposableEffect(Unit) { onDispose {
        controller.stop()
        engine.stopReferenceTone()
    } }

    /* CONTEXTUAL mic permission (user: tuner "not tuning anything"): the old
     * flow asked for RECORD_AUDIO exactly once at app launch — a user who
     * denied that pre-emptive prompt (before ever seeing the tuner) was
     * stranded forever: every start() failed with "allow it in system
     * settings" and no dialog ever came again. Now, when the tuner opens
     * without mic access, the system permission dialog is requested right
     * here; a grant immediately starts the tuner. A denial keeps the hint
     * visible — tapping it then opens the app's settings page. */
    var micAskedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tunerState.error) {
        val err = tunerState.error ?: return@LaunchedEffect
        if (micAskedFor == err) return@LaunchedEffect
        micAskedFor = err
        if (!err.contains("settings")) {
            requestMicPermission { granted -> if (granted) controller.start() }
        }
    }

    /* MIC ACCESS POLICY (user request): the microphone may run ONLY while the
     * app is in the foreground AND the tuner screen is open. Minimizing the
     * app (or answering a call, opening another app) STOPS the mic — the
     * Dynamic Island / privacy dot must go dark — and coming back restarts
     * it automatically. Tab changes are covered by onDispose above. */
    var micWasRunning by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val dispose = watchAppLifecycle(
            onBackground = {
                micWasRunning = controller.state.value.listening
                controller.stop()
                // a ringing reference string must NOT keep playing while the
                // app is in the background (user: the string sound kept going
                // until the app was reopened and closed again)
                engine.stopReferenceTone()
            },
            onForeground = {
                if (micWasRunning && !controller.state.value.listening) {
                    micWasRunning = false
                    controller.start()
                }
            },
        )
        onDispose { dispose() }
    }

    val detIdx = tunerState.targetIdx
    val showIdx = if (detIdx != null) detIdx else manualIdx
    val stringLabel = showIdx?.let { idx -> targets.getOrNull(idx)?.let { n -> "STRING: " + prettyNote(n.note) } } ?: ""
    val devIdx = detIdx ?: manualIdx
    val detected = tunerState.detectedFreq
    val centsNow = tunerState.cents
    val freqText = when {
        !tunerState.listening -> ""
        detected != null -> fmtHz(detected - (devIdx?.let { targetFreqs.getOrNull(it) } ?: 0.0))
        else -> "-- Hz"
    }
    val statusText = when {
        !tunerState.listening -> ""
        centsNow == null ->
            manualIdx?.let { idx -> targets.getOrNull(idx)?.let { "Play string " + prettyNote(it.note) } } ?: ne("Listening…", "सुन्दै…")
        tunerState.inTune -> ne("PERFECT", "ठीक छ")
        // reference wording: too low (flat) → tighten = PULL UP, too high
        // (sharp) → loosen = PULL DOWN (user replaced "TUNE DOWN")
        centsNow < 0 -> ne("PULL UP", "माथि तान्नुहोस्")
        else -> ne("PULL DOWN", "तल तान्नुहोस्")
    }
    val dark = scColors().isDark
    val tc = tunerColors(dark)

    // system back gesture closes the full-page heads / instrument picker /
    // calibration sheet first (user: back should behave like the app's own
    // back option)
    ScBackHandler(enabled = pickerOpen || headsOpen || calibOpen) {
        pickerOpen = false
        headsOpen = false
        calibOpen = false
    }

    val statusFill = when {
        tunerState.inTune -> tc.statusGood
        tunerState.listening && tunerState.cents != null && !tunerState.inTune -> tc.statusOff
        else -> tc.statusIdle
    }

    Box(Modifier.fillMaxSize().background(tc.pageBg)) {
        // status bar is padded at the App root — do NOT pad again here
        Column(Modifier.fillMaxSize()) {
            // top bar — instrument pill only (the "Tuner" label is removed per
            // user request; the pill still opens the instrument picker)
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp).height(42.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .height(42.dp)
                        .widthIn(max = 240.dp)
                        .clip(RoundedCornerShape(50))
                        .background(glassFillBrush(dark))
                        .border(1.dp, glassRimBrush(dark), RoundedCornerShape(50))
                        .noRippleClickable { pickerOpen = true }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            instrument(instKey).name.replace("-string", " strings"),
                            maxLines = 1,
                            style = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = tc.titleInk),
                        )
                        Spacer(Modifier.width(6.dp))
                        ChevronDownIcon(Modifier.size(13.dp), tc.titleInk)
                    }
                }
                Spacer(Modifier.weight(1f))

                // v1.58.0 — concert-pitch pill (A4 415–466 Hz); opens the
                // calibration sheet
                Box(
                    Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .background(glassFillBrush(dark))
                        .border(1.dp, glassRimBrush(dark), RoundedCornerShape(50))
                        .noRippleClickable { calibOpen = true }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "A4 ${a4Num(a4)}",
                        maxLines = 1,
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tc.titleInk),
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            // gauge panel
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                TunerGauge(
                    cents = tunerState.cents,
                    inTune = tunerState.inTune,
                    off = tunerState.listening && tunerState.cents != null && !tunerState.inTune,
                    freqText = freqText,
                    statusText = statusText,
                    statusFill = statusFill,
                    stringLabel = stringLabel,
                )
            }

            // heads — no box outline, fill the remaining space EXACTLY and
            // bottom-aligned: the guitar neck runs to the very bottom of the
            // screen so it meets the floating glass tab bar with NO gap
            // (reference IMG_6255). The Manual/Auto pill floats over the
            // neck, just above the tab bar, instead of stealing a row below
            // it (which used to leave the art short of the footer).
            Box(Modifier.weight(1f).fillMaxWidth()) {
                HeadsSection(
                    instKey = instKey,
                    targets = targetNotes,
                    showIdx = showIdx,
                    onPegTap = { idx ->
                        if (manualIdx == idx) manualIdx = null
                        else {
                            manualIdx = idx
                            controller.resetForNewTargets()
                            targetFreqs.getOrNull(idx)?.let { engine.playReferenceTone(it, refTimbre(instKey)) }
                        }
                    },
                    fullPage = false,
                    onOpenFull = { headsOpen = true },
                    onBackFromFull = {},
                    modifier = Modifier.fillMaxSize(),
                )

                // Manual | Auto pill (floats over the artwork bottom, just
                // above the floating glass tab bar)
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 68.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ManualAutoPill(manualIdx != null, onManual = {
                        if (manualIdx == null) {
                            // Manual mode opens on the LAST string — the low
                            // "bass E" of the standard 6-string (targets are
                            // ordered low→high, so index 0) — and likewise the
                            // lowest string of every instrument (user request)
                            val idx = 0
                            manualIdx = idx
                            controller.resetForNewTargets()
                            targetFreqs.getOrNull(idx)?.let { engine.playReferenceTone(it, refTimbre(instKey)) }
                        }
                    }, onAuto = { manualIdx = null }, dark = dark)
                }
            }
        }

        // floating mic hint (never shifts the layout) — tapping it asks the
        // OS for the microphone again (the request now fires from the tuner,
        // not only once at launch); when the permission was permanently
        // denied it opens the system settings page for this app
        tunerState.error?.let { err ->
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFEF3C7))
                    .clickable {
                        if (err.contains("settings")) {
                            openAppSettings()
                        } else {
                            requestMicPermission { granted ->
                                if (granted) controller.start()
                                else openAppSettings()
                            }
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(err, style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF92400E)), textAlign = TextAlign.Center)
            }
        }

        // full-page heads mode — the very same HeadsSection rendered fullscreen
        // (bitmaps are cached, so nothing re-decodes and nothing flickers)
        AnimatedVisibility(visible = headsOpen, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(tc.pageBg)) {
                HeadsSection(
                    instKey = instKey,
                    targets = targetNotes,
                    showIdx = showIdx,
                    onPegTap = { idx ->
                        if (manualIdx == idx) manualIdx = null
                        else {
                            manualIdx = idx
                            controller.resetForNewTargets()
                            targetFreqs.getOrNull(idx)?.let { engine.playReferenceTone(it, refTimbre(instKey)) }
                        }
                    },
                    fullPage = true,
                    onOpenFull = {},
                    onBackFromFull = { headsOpen = false },
                )
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 68.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ManualAutoPill(manualIdx != null, onManual = {
                        if (manualIdx == null) {
                            // Manual mode opens on the LAST string — the low
                            // "bass E" of the standard 6-string (targets are
                            // ordered low→high, so index 0) — and likewise the
                            // lowest string of every instrument (user request)
                            val idx = 0
                            manualIdx = idx
                            controller.resetForNewTargets()
                            targetFreqs.getOrNull(idx)?.let { engine.playReferenceTone(it, refTimbre(instKey)) }
                        }
                    }, onAuto = { manualIdx = null }, dark = dark)
                }
            }
        }

        // instrument picker — FULL PAGE
        AnimatedVisibility(visible = pickerOpen, enter = fadeIn(), exit = fadeOut()) {
            InstrumentPicker(
                instKey = instKey,
                tuningId = tuningId,
                onSelect = { hd, tn ->
                    instKey = hd.inst
                    tuningId = tn.id
                    manualIdx = null
                    pickerOpen = false
                    controller.stop(); controller.start()
                },
                onClose = { pickerOpen = false },
            )
        }

        // v1.58.0 — concert-pitch calibration sheet (A4 415–466 Hz + the
        // standard presets), styled like the app's option sheets. Targets and
        // reference tones re-derive instantly: targetFreqs recomputes from
        // `a4`, and the controller's setter rebuilds the engine itself.
        AnimatedVisibility(
            visible = calibOpen,
            enter = slideInVertically(tween(280)) { it },
            exit = slideOutVertically(tween(280)) { it },
        ) {
            Box(Modifier.fillMaxSize()) {
                // scrim — tap outside to close
                Box(
                    Modifier.fillMaxSize().background(Color(0x52000000)).noRippleClickable { calibOpen = false },
                )
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(tc.sheetBg)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 78.dp),   // clears the floating glass bar
                ) {
                    Text(
                        ne("CONCERT PITCH", "कन्सर्ट पिच"),
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.5.sp.trackedFor(ne("CONCERT PITCH", "कन्सर्ट पिच")), color = tc.sheetHead),
                        modifier = Modifier.padding(top = 18.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "A4 = ${a4Num(a4)} Hz",
                            style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = tc.sheetText),
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            ne("all targets rescale", "सबै लक्ष्य पुनः मिलाइन्छ"),
                            style = TextStyle(fontSize = 11.sp, color = tc.sheetSub),
                        )
                    }
                    Slider(
                        value = a4.toFloat(),
                        onValueChange = {
                            val v = it.toDouble().coerceIn(415.0, 466.0)
                            a4 = v
                            settings.putString("a4_calib", v.toString())
                            controller.resetForNewTargets()
                        },
                        valueRange = 415f..466f,
                        colors = SliderDefaults.colors(
                            thumbColor = tc.mint,
                            activeTrackColor = tc.mint,
                            inactiveTrackColor = tc.sheetHead.copy(alpha = 0.18f),
                        ),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(432.0, 435.0, 440.0, 442.0, 443.0, 444.0).forEach { p ->
                            val sel = kotlin.math.abs(a4 - p) < 0.05
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) tc.mint else tc.sheetCard.copy(alpha = 0.6f))
                                    .clickable {
                                        a4 = p
                                        settings.putString("a4_calib", p.toString())
                                        controller.resetForNewTargets()
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (p == 440.0) "440" else "${p.toInt()}",
                                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color(0xFF0B0D0C) else tc.sheetSub),
                                )
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tc.mint)
                            .clickable { calibOpen = false }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            ne("CONFIRM", "पुष्टि गर्नुहोस्"),
                            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp.trackedFor(ne("CONFIRM", "पुष्टि गर्नुहोस्")), color = Color(0xFF0B0D0C)),
                        )
                    }
                }
            }
        }
    }
}

/** "440" at the default, otherwise one decimal ("442.5") — without
 *  String.format, which is not in the common stdlib. */
private fun a4Num(a4: Double): String {
    if (a4 == 440.0) return "440"
    val tenth = (a4 * 10).toInt() / 10.0
    val whole = tenth.toInt()
    val frac = ((tenth - whole) * 10).toInt()
    return "$whole.$frac"
}

@Composable
private fun ManualAutoPill(manualActive: Boolean, onManual: () -> Unit, onAuto: () -> Unit, dark: Boolean) {
    // reference IMG_6295: a SMALL centered pill (~174×34pt), not a full-width
    // bar — GlassSegmented's weighted row otherwise stretches to the screen
    GlassSegmented(
        options = listOf(ne("Manual", "म्यानुअल"), ne("Auto", "अटो")),
        selected = if (manualActive) 0 else 1,
        onSelect = { if (it == 0) onManual() else onAuto() },
        modifier = Modifier.width(176.dp),
        height = 34.dp,
        fontSize = 13.sp,
        dark = dark,
    )
}

/* ── full-page instrument picker (heads browser) ─────────────────────── */

@Composable
fun InstrumentPicker(
    instKey: String,
    tuningId: String?,
    onSelect: (com.scriptura.metropulse.core.HeadDef, com.scriptura.metropulse.core.Tuning) -> Unit,
    onClose: () -> Unit,
) {
    // the picker follows the app theme as well (dark sheet in dark, light in light)
    val tc = tunerColors(scColors().isDark)
    Column(Modifier.fillMaxSize().background(tc.sheetBg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).clickable { onClose() }, contentAlignment = Alignment.Center) {
                BackArrowIcon(Modifier.size(20.dp), tc.sheetSub)
            }
            Spacer(Modifier.width(10.dp))
            Text(ne("Select instrument", "बाज छान्नुहोस्"), modifier = Modifier.weight(1f), style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = tc.sheetText))
            val count = TUNING_FAMILIES.sumOf { it.heads.size }
            Text("$count heads", style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = tc.sheetHead))
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 84.dp),
        ) {
            TUNING_FAMILIES.forEach { f ->
                Text(
                    f.label.uppercase(),
                    modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 8.dp),
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.5.sp, color = tc.sheetHead),
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    f.heads.forEach { hd ->
                        val cur = hd.inst == instKey
                        val artKey = headArtKey(hd.inst)
                        val bmp = artKey?.let { HeadImages.bitmap(it) }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (cur) tc.mint.copy(alpha = 0.10f) else tc.sheetCard.copy(alpha = 0.6f))
                                .let { m ->
                                    if (cur) m.border(1.5.dp, tc.mint, RoundedCornerShape(16.dp))
                                    else m.border(1.dp, tc.sheetHead.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                                }
                                .clickable { onSelect(hd, hd.tunings.first()) }
                                .padding(10.dp),
                        ) {
                            Column {
                                Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                                    if (bmp != null) {
                                        val h = 64.dp
                                        val w = 64.0 * bmp.width / bmp.height
                                        Image(bmp, hd.fam, Modifier.height(h).width(w.dp))
                                    } else {
                                        DrawnHeadFallback(Modifier.height(60.dp).width(46.dp))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        instrument(hd.inst).name.replace("-string", " strings"),
                                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (cur) tc.mint else tc.sheetText),
                                    )
                                    if (cur) {
                                        Spacer(Modifier.width(6.dp))
                                        CheckIcon(Modifier.size(13.dp), tc.mint)
                                    }
                                }
                                Text(
                                    hd.tunings.first().notes.joinToString(" ") { prettyNote(it) },
                                    modifier = Modifier.padding(top = 3.dp),
                                    style = TextStyle(fontSize = 11.sp, color = tc.sheetSub),
                                )
                                if (hd.tunings.size > 1) {
                                    Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        hd.tunings.forEach { tn ->
                                            val selT = hd.inst == instKey && tn.id == tuningId
                                            Box(
                                                Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(if (selT) tc.mint else tc.sheetHead.copy(alpha = 0.15f))
                                                    .clickable { onSelect(hd, tn) }
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                            ) {
                                                Text(
                                                    tn.name,
                                                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = if (selT) Color(0xFF0B0D0C) else tc.sheetSub),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* frequency deviation formatting for the gauge readout ("-31.2 Hz") —
 * Math.round keeps the sign, the old truncating version turned -0.3 Hz
 * into "0.3 Hz" */
internal fun fmtHz(v: Double): String {
    val rounded = kotlin.math.round(v * 10.0) / 10.0
    var s = "$rounded"
    if (s.endsWith(".0")) s = s.dropLast(2)
    return "$s Hz"
}

/* Reference-tone timbre per instrument — every family sounds like its own
 * kind of string (steel guitar / bass / nylon ukulele / lighter-gauge
 * 12-string), not one shared beep (user: "make the tuner sound real proper
 * for each notes … different for guitar, bass, ukulele instruments"). */
fun refTimbre(instKey: String): String = when (instKey) {
    "bass4", "bass5" -> "bass"
    "uke" -> "uke"
    "guitar7" -> "guitar7"
    "guitar12" -> "guitar12"
    else -> "guitar"
}

