package com.scriptura.metropulse.ui.visualizer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.AudioCapture
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.audio.renderStrumPcm16
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.epochMillis
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.ui.ScSettingsIcon
import com.scriptura.metropulse.tuner.NoteMath
import com.scriptura.metropulse.tuner.RingBuffer
import com.scriptura.metropulse.tuner.TunerEngine
import com.scriptura.metropulse.tuner.TuningPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/* Guitar Visualizer — the fretboard that lights up (Home Quick Access
 * "Visualizer" tile → AppScreen.VISUALIZER). Same-to-same with the
 * reference recording:
 *
 *   • vertical dark-rosewood fretboard, pinch-zoom + scroll, pearl inlays
 *   • Layer A (cyan) scales / Layer B (magenta) chords — split markers
 *     where the layers overlap, gold TARGET NOTES on top
 *   • BOX (pentatonic 1–5) / POSITION (CAGED) chip windows
 *   • left Visualizer drawer (layers, tuning, view, display, root note,
 *     scale type, chord type, target notes, saved presets)
 *   • right Analyzer drawer — tap frets, get the chord's name
 *   • live microphone: YIN pitch rings light the played notes (the tuner's
 *     capture → RingBuffer → TunerEngine chain is reused verbatim)
 *   • first-run onboarding tour with the reference's cards + tooltips
 *   • 🔥 streak pill, left-handed mirror, sharp/flat spelling
 *
 * No WebView anywhere — every pixel is Compose Canvas/Text. */

/* ─────────────────────────── tour definition ──────────────────────── */

private data class TourPhase(
    val tooltip: String,
    val holdMs: Long,
    val action: (VizModel) -> Unit,
)

private data class TourCard(
    val eyebrow: String,
    val head1: String,
    val head2: String,
    val body: String,
    val cta: String?,                       // null → auto-advance card
    val phases: List<TourPhase>,
)

private val TOUR: List<TourCard> = listOf(
    TourCard(
        "YOUR STARTING POINT", "This is Box 1.", "Where everyone starts.",
        ne("The shape every guitarist learns first. Watch what's around it.",
            "पहिलो सिक्ने शेप यही हो। यसको वरपर के छ हेर्नुहोस्।"),
        ne("Show me the whole neck", "पूरा गर्दन देखाउनुहोस्"),
        listOf(
            TourPhase(ne("Open the Visualizer", "भिजुअलाइजर खोल्नुहोस्"), 900) { m -> m.drawer = 'V' },
            TourPhase(ne("Learn each shape", "हरेक शेप सिक्नुहोस्"), 1100) { m -> m.boxIdxA = 1 },
            TourPhase(ne("Learn each shape", "हरेक शेप सिक्नुहोस्"), 900) { m -> m.boxIdxA = 2 },
            TourPhase(ne("Learn each shape", "हरेक शेप सिक्नुहोस्"), 900) { m -> m.boxIdxA = 3 },
            TourPhase(ne("Learn each shape", "हरेक शेप सिक्नुहोस्"), 900) { m -> m.boxIdxA = 4 },
            TourPhase(ne("Now connect them", "अब जोड्नुहोस्"), 1400) { m -> m.boxIdxA = 1 },
            TourPhase(ne("Or tap All for the whole neck", "वा पूरा गर्दनका लागि All थिच्नुहोस्"), 1200) { m -> m.boxIdxA = 0 },
            TourPhase(ne("Pinch to zoom in", "जुम गर्न पिन्च गर्नुहोस्"), 1200) { m -> m.drawer = 'N' },
        ),
    ),
    TourCard(
        "YOUR STARTING POINT", "Five boxes.", "One neck.",
        ne("Every note you can solo with — connected, in any key.",
            "सोलोमा चल्ने हरेक नोट — कुनै पनि कीमा, जोडिएर।"),
        null,
        listOf(TourPhase("", 2300) { }),
    ),
    TourCard(
        "TARGET NOTES", "Highlight what matters:", "",
        ne("A minor pentatonic, the whole neck. Now light up the notes you want to aim for.",
            "A माइनर पेन्टाटोनिक, पूरा गर्दन। अब लक्ष्य बनाउने नोटहरू उज्यालो पार्नुहोस्।"),
        ne("Highlight the roots", "रुट हाइलाइट गर्नुहोस्"),
        listOf(
            TourPhase(ne("Open the Visualizer", "भिजुअलाइजर खोल्नुहोस्"), 800) { m -> m.drawer = 'V' },
            TourPhase(ne("Target the root", "रुट लक्ष्य बनाउनुहोस्"), 1300) { m -> m.targetsA = setOf(0) },
            TourPhase(ne("Then the ♭3", "अनि ♭3"), 1300) { m -> m.targetsA = setOf(0, 1) },
            TourPhase(ne("Then the ♭3", "अनि ♭3"), 1100) { m -> m.targetsA = setOf(0, 1, 4) },
            TourPhase("", 700) { m -> m.drawer = 'N' },
        ),
    ),
    TourCard(
        "TARGET NOTES", "Aim for gold.", "Every time.",
        ne("Highlight any note in any scale or chord: roots, 3rds, whatever you want to land on.",
            "कुनै पनि स्केल वा कोर्डको कुनै पनि नोट हाइलाइट गर्नुहोस्: रुट, 3rd, जे चाहनुहुन्छ।"),
        null,
        listOf(TourPhase("", 2300) { }),
    ),
    TourCard(
        "AND THERE'S MORE", "Layer a chord", "over the scale.",
        ne("This is G major. Drop its chords on top and see exactly where each one lives inside the key.",
            "यो G मेजर हो। यसका कोर्डहरू माथि राख्नुहोस् र हरेक कोर्ड कीभित्र बस्छ हेर्नुहोस्।"),
        ne("Add the chords", "कोर्डहरू थप्नुहोस्"),
        listOf(
            TourPhase(ne("Open the Visualizer", "भिजुअलाइजर खोल्नुहोस्"), 700) { m ->
                m.rootA = 7; m.scaleIdxA = 0; m.targetsA = emptySet(); m.boxIdxA = 0; m.drawer = 'V'
            },
            TourPhase(ne("Switch to Layer B", "Layer B मा जानुहोस्"), 1200) { m -> m.layerBOn = true },
            TourPhase(ne("Drop in the G chord", "G कोर्ड राख्नुहोस्"), 1400) { m -> m.rootB = 7 },
            TourPhase(ne("Then C", "अनि C"), 1200) { m -> m.rootB = 0 },
            TourPhase(ne("Then D", "अनि D"), 1200) { m -> m.rootB = 2 },
            TourPhase("", 800) { m -> m.drawer = 'N' },
        ),
    ),
    TourCard(
        "AND THERE'S MORE", "One key.", "Every chord inside it.",
        ne("Layer any scale with any chord: 12 scales, 132 chords, 22 tunings.",
            "कुनै पनि स्केलसँग कुनै पनि कोर्ड: १२ स्केल, १३२ कोर्ड, २२ ट्यूनिङ।"),
        null,
        listOf(TourPhase("", 2400) { }),
    ),
    TourCard(
        "TRY IT WITH YOUR GUITAR", "Play it.", "It lights up.",
        ne("This is Box 1 of A minor pentatonic, at the 5th fret. Turn on the mic and play any note in the box.",
            "यो A माइनर पेन्टाटोनिकको Box 1 हो, ५औं फ्रेटमा। माइक खोल्नुहोस् र बक्सको कुनै पनि नोट बजाउनुहोस्।"),
        ne("Turn on the microphone", "माइक्रोफोन खोल्नुहोस्"),
        listOf(
            TourPhase(ne("Tap the mic", "माइक थिच्नुहोस्"), 1200) { m ->
                m.rootA = 9; m.scaleIdxA = 3; m.boxIdxA = 1; m.targetsA = emptySet(); m.layerBOn = false
            },
            TourPhase(ne("Tap the mic", "माइक थिच्नुहोस्"), 1200) { },
            TourPhase(ne("Pinch to zoom in", "जुम गर्न पिन्च गर्नुहोस्"), 900) { },
        ),
    ),
)

/* ───────────────────────────── screen ─────────────────────────────── */

@Composable
fun FretboardVisualizerScreen(
    engine: MetronomeEngine,
    settings: SettingsStore,
    onClose: () -> Unit,
) {
    val model = remember { VizModel(settings) }
    val streak = remember { model.bumpStreak() }
    val scope = rememberCoroutineScope()

    var micOn by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf<VizLive?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var micError by remember { mutableStateOf<String?>(null) }
    var gearOpen by remember { mutableStateOf(false) }
    var tourStep by remember {
        mutableIntStateOf(if (settings.getString("viz_tour_done") == "1") -1 else 0)
    }

    fun endTour(done: Boolean) {
        tourStep = -1
        if (done) settings.putString("viz_tour_done", "1")
    }

    /* system back: close a drawer first, then let the App root pop the screen */
    com.scriptura.metropulse.core.ScBackHandler(enabled = model.drawer != 'N') {
        model.drawer = 'N'
    }

    /* ── audio helpers ── */
    fun playNote(s: Int, f: Int) {
        val midi = model.midiAt(s, f) ?: return
        scope.launch(Dispatchers.Default) {
            engine.playChordStrum(renderStrumPcm16("guitar", listOf(midi)))
        }
    }

    fun playChord(rootIdx: Int, chordIdx: Int) {
        val q = VIZ_CHORD_QUALITIES[chordIdx.coerceIn(0, VIZ_CHORD_QUALITIES.size - 1)]
        // voice it around the fretboard's mid register
        val rootMidi = 48 + rootIdx                     // C3..B3
        val notes = q.steps.map { rootMidi + it }
        scope.launch(Dispatchers.Default) {
            engine.playChordStrum(renderStrumPcm16("guitar", notes))
        }
    }

    /* ── live mic loop: AudioCapture → RingBuffer → TunerEngine (YIN) ── */
    val capture = remember { AudioCapture() }
    val ring = remember { RingBuffer() }
    val liveEngine = remember { TunerEngine(TuningPresets.DEFAULT) }

    LaunchedEffect(micOn) {
        if (!micOn) {
            capture.stop()
            live = null
            return@LaunchedEffect
        }
        val started = capture.start { err ->
            micError = err
            micOn = false
        }
        if (!started) return@LaunchedEffect
        toast = ne("Keep your phone close to the guitar or amp",
            "फोन गिटार वा एम्पको नजिक राख्नुहोस्")
        delay(3500)
        toast = null
        val buf = ShortArray(4096)
        var lastDetect = 0L
        while (isActive && micOn) {
            val n = capture.read(buf)
            if (n > 0) {
                val windows = ring.write(buf, 0, n)
                repeat(windows) {
                    val window = ring.readWindow() ?: return@repeat
                    val res = liveEngine.process(window, capture.sampleRate)
                    if (res.midi in 21..108 && res.confidence >= 0.75 && res.rms > 0.004) {
                        live = VizLive(
                            midi = res.midi,
                            cents = NoteMath.centsBetween(
                                res.freq, NoteMath.midiToFreq(res.midi),
                            ),
                        )
                        lastDetect = epochMillis()
                    } else if (epochMillis() - lastDetect > 300) {
                        live = null
                    }
                }
            } else if (n < 0) {
                micOn = false
                break
            }
            delay(12)
        }
        capture.stop()
    }

    /* ── tour runner ── */
    var tourTooltip by remember { mutableStateOf("") }
    LaunchedEffect(tourStep) {
        if (tourStep < 0 || tourStep >= TOUR.size) return@LaunchedEffect
        val card = TOUR[tourStep]
        for (phase in card.phases) {
            tourTooltip = phase.tooltip
            phase.action(model)
            var waited = 0L
            while (waited < phase.holdMs) {
                if (tourStep < 0) return@LaunchedEffect    // skipped mid-run
                delay(80)
                waited += 80
            }
        }
        // auto-advance for CTA-less cards; CTA cards wait for the tap
        if (card.cta == null) {
            delay(120)
            tourStep += 1
            if (tourStep >= TOUR.size) endTour(true)
        }
    }

    /* ── scaffold ── */
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(VizColors.BG))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // the neck fills the screen; drawers slide over it
        VerticalFretboardCanvas(
            model = model,
            live = if (micOn) live else null,
            modifier = Modifier.fillMaxSize(),
            onNoteTap = { s, f -> playNote(s, f) },
            onPositionTap = { s, f -> model.toggleAnalyzerNote(s, f) },
        )

        // ── HUD top-left: instrument + tuning chips ──
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HudChip("INSTRUMENT", "GUITAR 6")
            HudChip("TUNING", model.tuning.name.uppercase())
        }

        // ── HUD top-right: streak pill, gear, presets, mic ──
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 12.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StreakPill(streak)
                RoundButton(dark = true, onClick = { gearOpen = !gearOpen }) {
                    ScSettingsIcon(Modifier.size(18.dp), Color(VizColors.ACCENT))
                }
            }
            RoundButton(dark = true, onClick = {
                // presets: open the drawer scrolled to saved presets
                model.drawer = 'V'
            }) {
                GridIcon(Color(VizColors.ACCENT), model.presetCount())
            }
            RoundButton(dark = !micOn, accent = micOn, onClick = { micOn = !micOn }) {
                MicIcon(Color(VizColors.ACCENT))
            }
        }

        // ── gear dropdown ──
        if (gearOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickSilent { gearOpen = false },
            )
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 12.dp, top = 118.dp)
                    .width(230.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(VizColors.CARD_2))
                    .padding(6.dp),
            ) {
                SwitchRow(ne("Left-handed mirror", "बायाँ हात मिरर"), model.leftHanded) {
                    model.leftHanded = it
                }
                SwitchRow(ne("Prefer flats (D♭)", "फ्लैट प्राथमिकता (D♭)"), model.preferFlats) {
                    model.preferFlats = it
                }
                Text(
                    ne("Replay the tour", "टुर फेरि हेर्नुहोस्"),
                    fontFamily = ScBody, fontSize = 13.sp,
                    color = Color(VizColors.ACCENT),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            gearOpen = false
                            tourStep = 0
                        }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }

        // ── edge tabs ──
        EdgeTab(
            label = ne("Visualizer", "भिजुअलाइजर"),
            barOnLeft = true,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .clickable { model.drawer = if (model.drawer == 'V') 'N' else 'V' },
        )
        EdgeTab(
            label = ne("Analyzer", "एनालाइजर"),
            barOnLeft = false,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .clickable { model.drawer = if (model.drawer == 'A') 'N' else 'A' },
        )

        // ── drawers ──
        AnimatedVisibility(
            visible = model.drawer == 'V',
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            VisualizerDrawer(
                model = model,
                onDone = { model.drawer = 'N' },
                onPreviewChord = { r, c -> playChord(r, c) },
            )
        }
        AnimatedVisibility(
            visible = model.drawer == 'A',
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            AnalyzerDrawer(
                model = model,
                onDone = { model.drawer = 'N' },
                onPlayShape = { notes ->
                    val midis = notes.mapNotNull { (s, f) -> model.midiAt(s, f) }
                    if (midis.isNotEmpty()) scope.launch(Dispatchers.Default) {
                        engine.playChordStrum(renderStrumPcm16("guitar", midis))
                    }
                },
                onPlayMatch = { root, chord -> playChord(root, chord) },
            )
        }

        // ── mic toast ──
        toast?.let { t ->
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 54.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(VizColors.CARD_2).copy(alpha = 0.95f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MicIcon(Color(VizColors.ACCENT))
                Spacer(Modifier.width(8.dp))
                Text(t, fontFamily = ScBody, fontSize = 12.sp, color = Color(VizColors.DRAWER_TEXT))
            }
        }
        micError?.let { e ->
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 54.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF3A1A1A).copy(alpha = 0.95f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    e, fontFamily = ScBody, fontSize = 12.sp,
                    color = Color(VizColors.OFF),
                )
            }
        }

        // ── onboarding tour (cards + tooltip banner) ──
        val tourCard = if (tourStep in TOUR.indices) TOUR[tourStep] else null
        AnimatedVisibility(
            visible = tourCard != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tourTooltip.isNotBlank()) {
                    Text(
                        "• " + tourTooltip,
                        fontFamily = ScBody, fontSize = 12.sp,
                        color = Color(VizColors.DRAWER_TEXT),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(VizColors.CARD_2).copy(alpha = 0.95f))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (tourStep == TOUR.size - 1 && micOn) {
                    ListeningCard(
                        onSkip = { endTour(true); micOn = false },
                    )
                } else if (tourCard != null) {
                    TourCardUi(
                        card = tourCard,
                        progress = (tourStep + 1f) / TOUR.size,
                        ghostPulse = tourTooltip.isNotBlank(),
                        onCta = {
                            if (tourStep == TOUR.size - 1) {
                                // last card's CTA turns the mic on — the
                                // LISTENING card replaces this one while live
                                tourTooltip = ""
                                micOn = true
                            } else {
                                tourStep += 1
                                if (tourStep >= TOUR.size) endTour(true)
                            }
                        },
                        onSkip = { endTour(true) },
                    )
                }
            }
        }
    }
}

/* ─────────────────────────── HUD widgets ──────────────────────────── */

@Composable
private fun HudChip(label: String, value: String) {
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(VizColors.CARD_2).copy(alpha = 0.82f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            label, fontFamily = ScBody, fontSize = 8.sp,
            fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp,
            color = Color(VizColors.DRAWER_MUTED),
        )
        Text(
            value, fontFamily = ScBody, fontSize = 11.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
            color = Color(VizColors.ACCENT),
        )
    }
}

@Composable
private fun StreakPill(count: Int) {
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(VizColors.CARD_2).copy(alpha = 0.82f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlameIcon(Color(VizColors.GOLD))
        Spacer(Modifier.width(6.dp))
        Text(
            "$count", fontFamily = ScBody, fontSize = 14.sp,
            fontWeight = FontWeight.Bold, color = Color(0xFFFFFFFF),
        )
    }
}

@Composable
private fun RoundButton(
    dark: Boolean,
    accent: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    accent -> Color(VizColors.ACCENT)
                    dark -> Color(VizColors.CARD_2).copy(alpha = 0.82f)
                    else -> Color(VizColors.CARD_2)
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/* hand-drawn tiny vectors — no new assets, no emoji */
@Composable
private fun FlameIcon(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
        val w = size.width; val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, 0f)
            cubicTo(w * 0.78f, h * 0.30f, w * 0.92f, h * 0.52f, w * 0.70f, h * 0.82f)
            quadraticBezierTo(w * 0.5f, h * 1.06f, w * 0.30f, h * 0.82f)
            cubicTo(w * 0.08f, h * 0.52f, w * 0.22f, h * 0.30f, w * 0.5f, 0f)
            close()
        }
        drawPath(path, color)
        drawCircle(Color(VizColors.WOOD_TOP).copy(alpha = 0.55f), w * 0.14f, Offset(w * 0.5f, h * 0.66f))
    }
}

@Composable
private fun MicIcon(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val w = size.width; val h = size.height
        drawRoundRect(
            color,
            topLeft = Offset(w * 0.32f, 0f),
            size = Size(w * 0.36f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
        )
        drawArc(
            color, 0f, 180f, false,
            topLeft = Offset(w * 0.2f, h * 0.34f),
            size = Size(w * 0.6f, h * 0.6f),
            style = Stroke(width = w * 0.08f),
        )
        drawLine(color, Offset(w * 0.5f, h * 0.64f), Offset(w * 0.5f, h * 0.86f), strokeWidth = w * 0.08f)
        drawLine(color, Offset(w * 0.32f, h * 0.86f), Offset(w * 0.68f, h * 0.86f), strokeWidth = w * 0.08f)
    }
}

@Composable
private fun GridIcon(color: Color, count: Int) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val w = size.width; val s = w * 0.36f; val gap = w * 0.14f
        fun cell(cx: Float, cy: Float, filled: Boolean) {
            if (filled) drawRoundRect(color, Offset(cx, cy), Size(s, s), cornerRadius = CornerRadius(s * 0.3f, s * 0.3f))
            else drawRoundRect(color.copy(alpha = 0.45f), Offset(cx, cy), Size(s, s), cornerRadius = CornerRadius(s * 0.3f, s * 0.3f))
        }
        cell(0f, 0f, true)
        cell(s + gap, 0f, true)
        cell(0f, s + gap, true)
        cell(s + gap, s + gap, true)
    }
    if (count > 0) {
        Text(
            "$count", fontFamily = ScBody, fontSize = 8.sp,
            fontWeight = FontWeight.Bold, color = Color(VizColors.GOLD),
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

@Composable
private fun EdgeTab(label: String, barOnLeft: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(
                if (barOnLeft) RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
                else RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
            )
            .background(Color(VizColors.CARD_2).copy(alpha = 0.92f))
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (barOnLeft) Box(Modifier.width(2.5.dp).height(46.dp).background(Color(VizColors.ACCENT)))
        // fixed-size box: the rotated text paints vertically inside it
        Box(Modifier.width(24.dp).height(80.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                color = Color(VizColors.DRAWER_TEXT),
                modifier = Modifier.rotate(if (barOnLeft) -90f else 90f),
            )
        }
        if (!barOnLeft) Box(Modifier.width(2.5.dp).height(46.dp).background(Color(VizColors.ACCENT)))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontFamily = ScBody, fontSize = 13.sp, color = Color(VizColors.DRAWER_TEXT))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Color(VizColors.ACCENT),
            ),
            modifier = Modifier.height(26.dp),
        )
    }
}

/* ────────────────────── tour card + listening ─────────────────────── */

@Composable
private fun TourCardUi(
    card: TourCard,
    progress: Float,
    ghostPulse: Boolean,
    onCta: () -> Unit,
    onSkip: () -> Unit,
) {
    val ghost = rememberInfiniteTransition(label = "ghost").animateFloat(
        initialValue = 0.9f, targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(850, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart),
        label = "ghostF",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(VizColors.CARD).copy(alpha = 0.97f))
            .padding(18.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                card.eyebrow,
                fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 2.4.sp, color = Color(VizColors.ACCENT),
                modifier = Modifier.weight(1f),
            )
            Text(
                ne("Skip", "स्किप"),
                fontFamily = ScBody, fontSize = 12.sp,
                color = Color(VizColors.DRAWER_MUTED),
                modifier = Modifier.clickable(onClick = onSkip),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            card.head1,
            fontFamily = ScDisplay, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
            color = Color(0xFFFFFFFF),
        )
        if (card.head2.isNotBlank()) {
            Text(
                card.head2,
                fontFamily = ScDisplay, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                fontStyle = FontStyle.Italic, color = Color(VizColors.ACCENT),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            card.body,
            fontFamily = ScBody, fontSize = 13.sp, lineHeight = 19.sp,
            color = Color(VizColors.DRAWER_MUTED),
        )
        Spacer(Modifier.height(6.dp))
        // progress line
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(Color(VizColors.CHIP)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .background(Color(VizColors.ACCENT)),
            )
        }
        card.cta?.let { cta ->
            Spacer(Modifier.height(14.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color(VizColors.ACCENT))
                        .clickable(onClick = onCta)
                        .padding(horizontal = 30.dp, vertical = 13.dp),
                ) {
                    Text(
                        cta,
                        fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = Color(VizColors.LABEL),
                    )
                }
                // ghost-tap pulse over the CTA while the scripted tour runs
                if (ghostPulse) {
                    Box(
                        Modifier
                            .size(74.dp)
                            .alpha((1f - ghost.value) * 0.55f)
                            .border(3.dp, Color(0xFFFFFFFF).copy(alpha = 0.8f), CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun ListeningCard(onSkip: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(VizColors.CARD).copy(alpha = 0.97f))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(VizColors.OFF)))
            Spacer(Modifier.width(8.dp))
            Text(
                "LISTENING",
                fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 2.4.sp, color = Color(VizColors.OFF),
                modifier = Modifier.weight(1f),
            )
            Text(
                ne("Skip", "स्किप"),
                fontFamily = ScBody, fontSize = 12.sp,
                color = Color(VizColors.DRAWER_MUTED),
                modifier = Modifier.clickable(onClick = onSkip),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            ne("Go ahead.", "जानुहोस्।"),
            fontFamily = ScDisplay, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
            color = Color(0xFFFFFFFF),
        )
        Text(
            ne("Play any note inside the scale.", "स्केलभित्रको कुनै पनि नोट बजाउनुहोस्।"),
            fontFamily = ScDisplay, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
            fontStyle = FontStyle.Italic, color = Color(VizColors.ACCENT),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            ne("Hold your phone near your guitar or amp.", "फोन गिटार वा एम्पको नजिक राख्नुहोस्।"),
            fontFamily = ScBody, fontSize = 13.sp,
            color = Color(VizColors.DRAWER_MUTED),
        )
    }
}

/* silent (no ripple) click — for scrim layers */
private fun Modifier.clickSilent(onClick: () -> Unit): Modifier = this.then(
    Modifier.clickable(
        interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
        indication = null,
        onClick = onClick,
    ),
)
