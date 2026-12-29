package com.scriptura.metropulse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.audio.AudioCapture
import com.scriptura.metropulse.audio.AudioBible
import com.scriptura.metropulse.bible.translation
import com.scriptura.metropulse.core.BIBLE_ALL_BOOKS
import com.scriptura.metropulse.core.CrashBox
import com.scriptura.metropulse.core.epochMillis
import com.scriptura.metropulse.core.exitApp
import com.scriptura.metropulse.core.isIosDevice
import com.scriptura.metropulse.core.BackStack
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.PlatformBackHandler
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.setKeepScreenAwake
import com.scriptura.metropulse.core.setLandscapeLock
import com.scriptura.metropulse.tetrad.TetradModel
import com.scriptura.metropulse.tetrad.TScreen
import com.scriptura.metropulse.tetrad.TetradRigStack
import com.scriptura.metropulse.tetrad.TetradStage
import com.scriptura.metropulse.tetrad.AdaptiveOrientation
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.MidiControllerDriver
import com.scriptura.metropulse.rig.MidiMappingEngine
import com.scriptura.metropulse.rig.PresetRepository
import com.scriptura.metropulse.rig.RigEngineBridge
import com.scriptura.metropulse.rig.UsbAudioDriver
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.ScL10n
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.LocalScriptura
import com.scriptura.metropulse.core.LocalMetroPal
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.tuner.TunerController
import com.scriptura.metropulse.ui.AppHeader
import com.scriptura.metropulse.ui.AudioBibleMiniBar
import com.scriptura.metropulse.ui.BibleSidebar
import com.scriptura.metropulse.ui.BibleScreen
import com.scriptura.metropulse.ui.GlassSurface
import com.scriptura.metropulse.ui.GlassTab
import com.scriptura.metropulse.ui.GlassTabBar
import com.scriptura.metropulse.ui.LocalGlassBackdrop
import com.scriptura.metropulse.ui.rememberGlassBackdrop
import com.scriptura.metropulse.ui.SearchOverlay
import com.scriptura.metropulse.ui.SettingsScreen
import com.scriptura.metropulse.ui.FavoritesScreen
import com.scriptura.metropulse.ui.ChordsScreen
import com.scriptura.metropulse.ui.EarTrainingScreen
import com.scriptura.metropulse.ui.theory.TheoryStudioScreen
import com.scriptura.metropulse.ui.visualizer.GuitarVisualizerScreen
import com.scriptura.metropulse.ui.GuitarScreen
import com.scriptura.metropulse.ui.HomeScreen
import com.scriptura.metropulse.ui.NotesScreen
import com.scriptura.metropulse.ui.ScBibleIcon
import com.scriptura.metropulse.ui.ScGuitarIcon
import com.scriptura.metropulse.ui.ScHomeIcon
import com.scriptura.metropulse.ui.ScSongsIcon
import com.scriptura.metropulse.ui.SongsScreen
import com.scriptura.metropulse.update.BuildInfo
import com.scriptura.metropulse.update.UpdateCenter
import com.scriptura.metropulse.update.UpdateStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* Scriptura — the full app, ported from the web version
 * (https://scriptura-app.onrender.com). Four bottom tabs:
 * Home · Bible · Songs · Guitar. The calling and messaging features
 * (Friends / Chats / Call) were removed at the user's request, along with
 * their options in the floating pill bar. The Guitar tab
 * hosts the tuner (with the untouched guitar heads), the chord library and
 * the MetroPulse metronome. Dark Scriptura theme (deep navy + gold) by
 * default, matching the reference screenshots. */

private enum class AppTab(val id: String, val label: String, val nepaliLabel: String, val icon: @Composable (Modifier, Color) -> Unit) {
    DAILY("daily", "Home", "गृह", { m2, c2 -> ScHomeIcon(m2, c2) }),
    READ("read", "Bible", "बाइबल", { m2, c2 -> ScBibleIcon(m2, c2) }),
    SONGS("songs", "Songs", "भजन", { m2, c2 -> ScSongsIcon(m2, c2) }),
    GUITAR("guitar", "Guitar", "गिटार", { m2, c2 -> ScGuitarIcon(m2, c2) }),
}

private enum class Overlay { NONE, FAVORITES, NOTES }

/* full-screen overlays the header opens (web: settings q6, full search) */
private enum class AppScreen { MAIN, SETTINGS, SEARCH, CHORDS, THEORY, VISUALIZER, EAR_TRAINING }

@Composable
fun App() {
    /* Audio hardware must NEVER be touched at app startup — on iOS an eager
     * AVAudioEngine/AVAudioSession at first frame killed sideloaded builds.
     * The lazy delegates construct the engine/mic on first access, which only
     * happens when the Guitar (tuner / metronome) tab actually opens. */
    val engine by remember { lazy { MetronomeEngine() } }
    val tunerCapture by remember { lazy { AudioCapture() } }
    val tunerController = remember { TunerController(tunerCapture) }
    /* Tetrad stage (Quad Cortex stock look) — the rig engine stack is wired
     * here once, but LAZILY (v1.38.3 launch-lag fix): TetradModel's init
     * reads preset files and starts the USB/MIDI drivers, and the old code
     * paid that price in EVERY app launch during the first composition —
     * even when the user only opened the Bible or Songs tab. The lazy
     * delegates now construct the stack on the FIRST Guitar-tab open.
     * Audio hardware itself stays lazy until the stage opens. */
    val tetradStackLazy = remember {
        lazy {
            val engineBridge = RigEngineBridge()
            val rig = LiveRigManager(engineBridge)
            TetradRigStack(
                engineBridge = engineBridge,
                rig = rig,
                repository = PresetRepository(rig),
                midiEngine = MidiMappingEngine(rig),
                usb = UsbAudioDriver(),
                midiDriver = MidiControllerDriver(),
            )
        }
    }
    val tetradModelLazy = remember {
        lazy { TetradModel(tetradStackLazy.value.rig, tetradStackLazy.value.engineBridge,
            tetradStackLazy.value.repository, tetradStackLazy.value.midiEngine,
            tetradStackLazy.value.usb, tetradStackLazy.value.midiDriver) { engine } }
    }
    val settings = remember { SettingsStore() }
    val store = remember { ScripturaStore(settings) }
    val scope = rememberCoroutineScope()

    var dark by remember { mutableStateOf(settings.getString("sc_theme")?.toBooleanStrictOrNull() ?: true) }
    // the App Theme PALETTE (Settings' COLD BLUES / METAL chips) — provided
    // app-wide through LocalMetroPal so EVERY tab, the settings screen and all
    // option surfaces follow the palette, exactly like the LIGHT/DARK mode
    // already does (the palette used to reach only the metronome dial)
    var pal by remember { mutableStateOf(settings.getString("pal") ?: "cold") }

    /* Crash black box report from the previous run — shown once, cleared on
     * dismiss. Null on every normal launch, so the UI is untouched unless the
     * app actually died. iOS-only forensics for the device-only launch crash. */
    var crashReport by remember { mutableStateOf(CrashBox.collect()) }

    var tab by remember { mutableStateOf(AppTab.DAILY) }
    /* v1.39.3: screen the pedals should open on (Home's Metronome tile
       deep-links into the Tetrad Tempo screen — the old `guitarView` state
       was written in three places and read in none, so the tiles silently
       did nothing useful) */
    var pendingTetradScreen by remember { mutableStateOf<TScreen?>(null) }
    var chordsFull by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    // pending "open chapter" target for the Bible tab (Home → Read Chapter)
    var bibleBookId by remember { mutableStateOf<String?>(null) }
    var bibleChapter by remember { mutableStateOf(1) }
    // Selected Bible translation for the whole session (web: Home.jsx holds the
    // same session-scoped state). It drives the BOOK-NAME language everywhere:
    // Nepali bible selected → sidebar/book-list names render in Nepali,
    // English bible → English names (web BookSelector `language === "ne"`).
    // Persisted too: reopening the app restores the last translation used.
    var bibleTransId by remember {
        mutableStateOf(settings.getString("bible_trans")?.takeIf { it.isNotBlank() } ?: "NPNCB")
    }
    /* App language (user: "when user uses Nepali language translation make
     * all the app's language to Nepali"): Settings → App Language may force
     * English or Nepali; with no explicit choice ("auto") the WHOLE app
     * follows the active bible translation's language — a Nepali bible (NCB /
     * NNRV / NPB) turns every screen Nepali, an English bible turns it
     * English. The old setting only wrote the key; nothing read it. */
    var appLangOverride by remember {
        mutableStateOf(settings.getString("app_lang")?.takeIf { it == "en" || it == "ne" })
    }
    ScL10n.nepali = when (appLangOverride) {
        "ne" -> true
        "en" -> false
        else -> translation(bibleTransId).nepali
    }
    fun setAppLang(id: String?) {
        appLangOverride = id
        settings.putString("app_lang", id ?: "auto")
    }

    // header-driven overlays (web Z6): logo → sidebar, pill → search, gear → settings
    var sidebarOpen by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(AppScreen.MAIN) }

    /* ── BACK GESTURE NAVIGATION (user request) ────────────────────────
     * The system back gesture (Android) / left-edge swipe (iOS) walks ONE
     * shared stack, deepest layer first:
     *   1. every screen's own layers, via the ScBackHandler registry
     *      (BackStack) — songs lyrics → songs list at the EXACT scroll,
     *      metronome/tuner sheets, bible pickers, settings sheets, notes
     *      editor, tuner pickers… — identical on BOTH platforms;
     *   2. the App-level states: open sidebar → header screens
     *      (settings/search) → overlays (favorites/notes) → non-home tabs
     *      → Home. At Home, Android shows the "press back again to close"
     *      confirmation below the footer — a second gesture within 2.5 s
     *      closes the app; the hint auto-disappears. iOS never exits
     *      programmatically (Apple policy), so it only navigates. */
    var exitArmedAt by remember { mutableStateOf(0L) }
    fun appBack(): Boolean = when {
        sidebarOpen -> { sidebarOpen = false; true }
        screen != AppScreen.MAIN -> { screen = AppScreen.MAIN; true }
        overlay != Overlay.NONE -> { overlay = Overlay.NONE; true }
        tab != AppTab.DAILY -> { tab = AppTab.DAILY; true }
        else -> false
    }
    // the ONE platform back entry point (Android: system gesture/button; iOS:
    // the edge-swipe observer below feeds the same lambda). It pops the
    // shared screen-level stack FIRST — the same resolution order Android's
    // per-screen BackHandlers used to give — then falls back to the
    // App-level walk. */
    fun onSystemBack() {
        if (BackStack.pop() || appBack()) {
            exitArmedAt = 0
        } else if (!isIosDevice) {
            val now = epochMillis()
            if (exitArmedAt > 0 && now - exitArmedAt < 2500) exitApp()
            else exitArmedAt = now
        }
    }
    PlatformBackHandler(enabled = true) { onSystemBack() }
    /* the Tetrad stage handles its own back stack first (modals → chain
     * selection → screen stack); when it is at the Grid the system back
     * leaves the stage for Home */
    ScBackHandler(enabled = tab == AppTab.GUITAR) {
        if (!(tetradStackLazy.isInitialized() && tetradModelLazy.value.back())) tab = AppTab.DAILY
    }

    /* ORIENTATION (v1.39, user: "Fix the landscape to portrait for all
     * section. Only keep landscape for pedals"): every section opens
     * PORTRAIT; the pedal stage (Guitar tab) alone flips to sensor-landscape.
     * Android executes a real rotation via requestedOrientation; iOS writes
     * the mp_landscape_lock flag that both app delegates answer through
     * supportedInterfaceOrientationsFor (+ a Swift-side geometry request on
     * the standard IPA; the kt IPA additionally renders the stage rotated,
     * see FullscreenLandscape, so the pedals are landscape there regardless). */
    LaunchedEffect(tab) {
        setLandscapeLock(tab == AppTab.GUITAR)
    }

    val theme = scripturaTheme(dark, pal)

    /* In-app OTA updates — auto-check now defaults OFF (v1.26.2): the launch
     * check was the app's ONLY network request in the launch window, and the
     * "crashes when there is internet connection" reports line up with it —
     * iOS validates a sideloaded profile against Apple's servers when the
     * device is online, and app traffic inside that window drags the app
     * into the validation (v1.9.x on-device evidence). A fresh session now
     * makes ZERO network requests at launch; the check runs only when the
     * user enables "Automatic" in Settings (then still deferred 12 s past
     * the first frame) or taps CHECK NOW there.
     *   1. attach() reads the local preference only — no network;
     *   2. wait for the FIRST RENDERED FRAME, mark "ui-ready";
     *   3. auto-check (when enabled): idle 12 s, then "ota-start" →
     *      "ota-net" → "ota-done", capped at 20 s. */
    LaunchedEffect(Unit) {
        try {
            /* v1.39.3: re-apply the persisted Always-On Display choice — the
             * flag dies with the process (Android FLAG_KEEP_SCREEN_ON is
             * per-window), and the old code only set it from the toggle, so
             * the chip showed ON while the screen timed out as usual. */
            runCatching {
                setKeepScreenAwake(settings.getString("always_on")?.toBooleanStrictOrNull() ?: false)
            }
            UpdateCenter.attach(settings)
            withFrameNanos { } // resume when the first frame is produced
            CrashBox.markStage("ui-ready")
            delay(12_000)
            if (UpdateCenter.autoCheck) {
                CrashBox.markStage("ota-start")
                withTimeoutOrNull(20_000) {
                    UpdateCenter.check()
                    UpdateCenter.maybeShowPrompt()
                }
            }
        } catch (_: Throwable) {
            // a failed update check must never take the app down
        } finally {
            CrashBox.markStage("ota-done")
        }
    }

    fun openChapter(bookId: String, chapter: Int) {
        bibleBookId = bookId
        bibleChapter = chapter
        overlay = Overlay.NONE
        sidebarOpen = false
        screen = AppScreen.MAIN
        tab = AppTab.READ
    }

    fun setDark(v: Boolean) {
        settings.putString("sc_theme", v.toString())
        dark = v
    }

    fun setPal(v: String) {
        settings.putString("pal", v)
        pal = v
    }

    // Real Liquid Glass frost (iOS 26): mirror the app content into an
    // offscreen GraphicsLayer every frame; floating glass chrome (the tab
    // bar) draws a blurred copy of that layer behind its translucent fill —
    // genuine backdrop blur on Android and iOS.
    val (glassBackdrop, frostRecorder) = rememberGlassBackdrop()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalScriptura provides theme,
        LocalMetroPal provides pal,
        LocalGlassBackdrop provides glassBackdrop,
    ) {
        // statusBarsPadding keeps ALL tab content (top bars, option pills,
        // settings icons) below the phone's status bar — edge-to-edge is
        // enforced on Android 15, so without this the header draws behind
        // the clock/battery. Per-screen insets were removed accordingly.
        // Root is a Box so the floating Liquid Glass tab bar can OVERLAY the
        // content (iOS 26 style): scrollable screens run underneath the glass
        // capsule, and the tuner's guitar headstock extends flush into it —
        // the neck touches the footer with no gap.
        Box(
            Modifier
                .fillMaxSize()
                .background(theme.background)
                // status-bar inset for every section EXCEPT the pedal stage:
                // the pedals run TRUE fullscreen (user: "make it open full
                // mode without any gaps") — a landscape stage must reach the
                // very edges, the inset would leave dark bands at the notch
                .then(if (tab == AppTab.GUITAR) Modifier else Modifier.statusBarsPadding())
                // iOS edge-swipe back: pops the SAME shared stack the Android
                // system gesture pops (screen layers first — lyrics → songs
                // list at the exact scroll — then the app-level walk)
                .then(if (isIosDevice) Modifier.iosEdgeSwipeBack { onSystemBack() } else Modifier),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .then(frostRecorder)
                    // track the recording node's origin so glass surfaces can
                    // align the frosted backdrop with what sits behind them
                    .onGloballyPositioned { glassBackdrop.contentOrigin = it.positionInRoot() },
            ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize()) {
                    // web: the header (logo + search + gear) shows on the Home
                    // and Bible tabs only (Z = daily || read)
                    val headerShown = screen == AppScreen.MAIN &&
                        overlay == Overlay.NONE && (tab == AppTab.DAILY || tab == AppTab.READ)
                    if (headerShown) {
                        AppHeader(
                            dark = dark,
                            sidebarOpen = sidebarOpen,
                            onLogoClick = { sidebarOpen = !sidebarOpen },
                            onOpenSearch = { screen = AppScreen.SEARCH },
                            onOpenSettings = { screen = AppScreen.SETTINGS },
                        )
                    }
                    // Screens clear the floating glass bar (bar = 58dp + 4dp
                    // bottom margin, riding on the system nav bar ≈ nav+62dp
                    // zone) EXCEPT the Guitar tab: its tuner headstock must
                    // reach the very bottom of the screen so the neck meets
                    // the glass footer with NO gap (reference IMG_6255).
                    val guitarEdgeToEdge = screen == AppScreen.MAIN &&
                        overlay == Overlay.NONE && tab == AppTab.GUITAR
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .then(
                                if (guitarEdgeToEdge) Modifier
                                else Modifier.navigationBarsPadding().padding(bottom = 68.dp)
                            )
                    ) {
                        when (overlay) {
                            Overlay.FAVORITES -> FavoritesScreen(store, dark, { overlay = Overlay.NONE }, ::openChapter)
                            Overlay.NOTES -> NotesScreen(store, dark, { overlay = Overlay.NONE }, ::openChapter)
                            Overlay.NONE -> when (screen) {
                                AppScreen.SETTINGS -> SettingsScreen(
                                    store, dark,
                                    onClose = { screen = AppScreen.MAIN },
                                    onSetDark = ::setDark,
                                    onSetPal = ::setPal,
                                    onSetAppLang = ::setAppLang,
                                    onOpenChapter = ::openChapter,
                                )
                                AppScreen.SEARCH -> SearchOverlay(
                                    store, dark,
                                    onClose = { screen = AppScreen.MAIN },
                                    onOpenChapter = ::openChapter,
                                )
                                AppScreen.CHORDS -> {
                                    // v1.39.3: the chord library became
                                    // UNREACHABLE when the pedals took over the
                                    // Guitar tab — Home's Chords tile routed to
                                    // the pedal stage. It now has its own route
                                    // (with the full-screen back layer handled).
                                    ScBackHandler(enabled = chordsFull) { chordsFull = false }
                                    ChordsScreen(engine, full = chordsFull, onToggleFull = { chordsFull = !chordsFull })
                                }
                                AppScreen.THEORY -> {
                                    // v1.65.0 — Home Quick Access → Music Theory
                                    // REBUILT from scratch as the "Harmonic
                                    // Spatial Studio" (the user's master spec):
                                    // root-key strip, holographic Circle-of-Fifths
                                    // orb, 11 scale modes with energy nodes, the
                                    // 4-instrument 3D glass scale deck, chord
                                    // synthesis + progression looper + interval
                                    // telemetry — one unified screen, own dark/
                                    // light studio themes, no ear-training tab.
                                    TheoryStudioScreen(
                                        engine,
                                        settings,
                                        onNav = { id ->
                                            screen = AppScreen.MAIN
                                            tab = when (id) {
                                                "read" -> AppTab.READ
                                                "songs" -> AppTab.SONGS
                                                "guitar" -> AppTab.GUITAR
                                                else -> AppTab.DAILY
                                            }
                                        },
                                    )
                                }
                                AppScreen.EAR_TRAINING -> {
                                    // v1.58.0 — Home Quick Access / Music Theory →
                                    // Ear Training: the master spec's practice-room
                                    // quiz (intervals · chords · scales), free like
                                    // every other feature — no paywall anywhere.
                                    EarTrainingScreen(engine, settings, onClose = { screen = AppScreen.MAIN })
                                }
                                AppScreen.VISUALIZER -> {
                                    // Home Quick Access → Guitar Visualizer —
                                    // v1.60.0: the user's own GuitarVisualizer
                                    // source, integrated verbatim (pinch-zoom
                                    // fretboard, layers, analyzer, live mic,
                                    // quizzes, presets — no paywall).
                                    GuitarVisualizerScreen(
                                        engine,
                                        settings,
                                        onClose = { screen = AppScreen.MAIN },
                                    )
                                }
                                AppScreen.MAIN -> when (tab) {
                                    AppTab.DAILY -> HomeScreen(
                                        store,
                                        dark,
                                        nepaliNames = translation(bibleTransId).nepali,
                                        onReadChapter = ::openChapter,
                                        onOpenTab = { route ->
                                            when (route) {
                                                "favorites" -> overlay = Overlay.FAVORITES
                                                "notes" -> overlay = Overlay.NOTES
                                            }
                                        },
                                        onOpenGuitarTool = { tool ->
                                            // the tuner's MICROPHONE owns the Guitar
                                            // tab — audio bible playback stops there
                                            // (user request: playable everywhere BUT
                                            // the guitar tuner)
                                            AudioBible.pause()
                                            when (tool) {
                                                "chords" -> screen = AppScreen.CHORDS
                                                "theory" -> screen = AppScreen.THEORY
                                                "visualizer" -> screen = AppScreen.VISUALIZER
                                                "ear_training" -> screen = AppScreen.EAR_TRAINING
                                                "metronome" -> {
                                                    pendingTetradScreen = TScreen.TEMPO
                                                    tab = AppTab.GUITAR
                                                }
                                                else -> tab = AppTab.GUITAR
                                            }
                                        },
                                    )
                                    AppTab.READ -> {
                                        val book = BIBLE_ALL_BOOKS.firstOrNull { it.id == bibleBookId }
                                        BibleScreen(
                                            store, dark, book, bibleChapter,
                                            initialTransId = bibleTransId,
                                            onTransIdChanged = {
                                                bibleTransId = it
                                                settings.putString("bible_trans", it)
                                            },
                                            // the reader's book pill opens the same slide-in
                                            // sidebar the header logo toggles (user request:
                                            // "make the books selection for slide menu")
                                            onOpenSidebar = { sidebarOpen = true },
                                        )
                                    }
                                    AppTab.SONGS -> SongsScreen(store, dark)
                                    AppTab.GUITAR -> {
                                        /* v1.39.3: first-touch init runs OFF the
                                         * composition — TetradModel's init reads
                                         * every preset file and starts the USB/
                                         * MIDI drivers; the old in-composition
                                         * first access paid that price inside
                                         * the entry frame (visible stall on
                                         * every pedal open). The black frame
                                         * only shows for the few ms of bring-up. */
                                        var stageReady by remember { mutableStateOf(tetradModelLazy.isInitialized()) }
                                        LaunchedEffect(Unit) {
                                            withContext(Dispatchers.Default) {
                                                tetradStackLazy.value
                                                tetradModelLazy.value
                                            }
                                            pendingTetradScreen?.let { target ->
                                                tetradModelLazy.value.navigate(target)
                                                pendingTetradScreen = null
                                            }
                                            stageReady = true
                                        }
                                        if (stageReady) {
                                            AdaptiveOrientation(landscape = true) {
                                                TetradStage(tetradModelLazy.value, tetradStackLazy.value)
                                            }
                                        } else {
                                            Box(Modifier.fillMaxSize().background(Color.Black))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bible book sidebar (web S8) — toggled by the logo; picking a
                // chapter opens the reader from either the Home or Bible tab
                if (screen == AppScreen.MAIN) {
                    val sb = BIBLE_ALL_BOOKS.firstOrNull { it.id == bibleBookId }
                    BibleSidebar(
                        dark = dark,
                        open = sidebarOpen,
                        nepaliNames = translation(bibleTransId).nepali,
                        selectedBook = sb,
                        selectedChapter = bibleChapter,
                        onClose = { sidebarOpen = false },
                        onSelectChapter = { b, c -> openChapter(b.id, c) },
                    )
                }
            }

        }

            // ── GLOBAL Audio Bible mini player (reference IMG_6355) ──
            // floats above the glass tab bar while a chapter is loaded, on
            // EVERY tab except the Guitar one (its mic does the tuning —
            // entering that tab pauses playback). Slideable/seekable; tapping
            // the title opens the chapter that is playing. Playback itself
            // lives in AudioBible (audio/AudioBible.kt) and NEVER stops on a
            // tab change — Home, Songs, Notes, Settings all keep it audible.
            if (AudioBible.active && tab != AppTab.GUITAR) {
                AudioBibleMiniBar(
                    onOpenChapter = ::openChapter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 68.dp),
                )
            }

        // ── floating Liquid Glass tab bar (iOS 26 App-Store style) ──
        // Four tabs (Friends / Chats / Call removed), same click logic as
        // before — a translucent glass capsule with a lifted lens on the
        // selected tab, overlaying the content instead of being a flat
        // footer strip.
        if (tab != AppTab.GUITAR) GlassTabBar(
            // tab labels follow the app language (Nepali bible → गृह/बाइबल/भजन/गिटार)
            tabs = AppTab.entries.map { t -> GlassTab(ne(t.label, t.nepaliLabel), t.icon) },
            selected = if (overlay == Overlay.NONE && screen == AppScreen.MAIN) tab.ordinal else -1,
            onSelect = { idx ->
                val t = AppTab.entries[idx]
                if (t == AppTab.GUITAR) {
                    // the tuner's microphone must own this tab — the audio
                    // bible pauses the moment the user enters the Guitar tab
                    AudioBible.pause()
                }
                overlay = Overlay.NONE
                screen = AppScreen.MAIN
                sidebarOpen = false
                tab = t
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // "press back again to close" — Android only, below the footer, auto-
        // disappears after 2.5 s (a second back gesture inside the window
        // closes the app — user request)
        LaunchedEffect(exitArmedAt) {
            if (exitArmedAt > 0) {
                delay(2500)
                exitArmedAt = 0
            }
        }
        if (exitArmedAt > 0 && !isIosDevice) {
            Text(
                ne("Press back again to close", "बन्द गर्न फेरि पछाडि थिच्नुहोस्"),
                style = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = theme.mutedFg),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 2.dp),
            )
        }
    }

    // crash black box report (shown only when the previous run died)
    if (crashReport != null) {
        Dialog(onDismissRequest = { CrashBox.clear(); crashReport = null }) {
            GlassSurface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                fillAlpha = 1f,
            ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(theme.card.copy(alpha = 0.55f))
                    .padding(22.dp),
            ) {
                Text(
                    "DIAGNOSTIC REPORT",
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, color = theme.accent),
                )
                Text(
                    crashReport ?: "",
                    style = TextStyle(fontSize = 13.sp, color = theme.foreground),
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .height(300.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.primary)
                        .clickable { CrashBox.clear(); crashReport = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("OK", style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = theme.primaryFg))
                }
            }
            }
        }
    }

    // OTA update prompt (Scriptura-styled Liquid Glass dialog)
    if (UpdateCenter.showPrompt) {
        val rel = UpdateCenter.release
        Dialog(onDismissRequest = { UpdateCenter.dismissPrompt() }) {
            GlassSurface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                fillAlpha = 1f,
            ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(theme.card.copy(alpha = 0.55f))
                    .padding(22.dp),
            ) {
                Text(
                    "UPDATE AVAILABLE",
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, color = theme.accent),
                )
                Text(
                    "Version ${rel?.version ?: ""} is ready to install (you have ${BuildInfo.VERSION_NAME}).",
                    style = TextStyle(fontSize = 14.sp, color = theme.foreground),
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    ne(
                        "Google Play Protect may note this app is self-signed — choose More details → Install anyway. Every update carries the same verified release signature (Settings → App Updates → Signature).",
                        "Google Play Protect ले यो एप self-signed भनेर देखाउन सक्छ — More details → Install anyway रोज्नुहोस्। हरेक अपडेट उही पुष्टि गरिएको रिलिज हस्ताक्षरसँग आउँछ (सेटिङहरू → एप अपडेटहरू → हस्ताक्षर)।",
                    ),
                    style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, color = theme.mutedFg),
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, theme.border, RoundedCornerShape(12.dp))
                            .clickable { UpdateCenter.dismissPrompt() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("LATER", style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = theme.mutedFg))
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(theme.primary)
                            .clickable {
                                UpdateCenter.dismissPrompt()
                                scope.launch { UpdateCenter.install() }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("INSTALL", style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = theme.primaryFg))
                    }
                }
            }
            }
        }
    }
}
}

/* iOS edge-swipe back — the touch-level counterpart of Android's system back
 * gesture (iOS delivers the swipe to the app; Android intercepts it). The
 * observer NEVER consumes events: child scrollables keep full control, and a
 * swipe only navigates when it starts within 24dp of the LEFT edge, in the
 * vertical middle band (avoids the top chip rows), and travels mostly
 * rightward past ~56dp — then [onBack] fires once for that gesture. */
private suspend fun AwaitPointerEventScope.waitForAllPointersUp() {
    while (true) {
        if (awaitPointerEvent().changes.none { it.pressed }) return
    }
}

private fun Modifier.iosEdgeSwipeBack(onBack: () -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val edgePx = 24.dp.toPx()
            val travelPx = 56.dp.toPx()
            val inBand = down.position.y > size.height * 0.22f &&
                down.position.y < size.height * 0.92f
            if (down.position.x > edgePx || !inBand) {
                waitForAllPointersUp()
                return@awaitEachGesture
            }
            var dxTotal = 0f
            var dyTotal = 0f
            var fired = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: break
                if (!change.pressed) break
                dxTotal += change.positionChange().x
                dyTotal += change.positionChange().y
                if (!fired && dxTotal > travelPx &&
                    dxTotal > kotlin.math.abs(dyTotal) * 1.2f
                ) {
                    fired = true
                    onBack()
                    break
                }
            }
            waitForAllPointersUp()
        }
    }
