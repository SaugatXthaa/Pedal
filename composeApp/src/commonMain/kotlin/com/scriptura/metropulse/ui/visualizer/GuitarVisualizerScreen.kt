package com.scriptura.metropulse.ui.visualizer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.SettingsStore

/* ═══════════════════════════════════════════════════════════════════════
 * Guitar Visualizer screen — the Home Quick Access entry point.
 *
 * v1.62.0: user requests on top of the reference — "Reset to defaults" in
 * the settings sheet, Scale Type / CHORD QUALITY headers that fit the
 * narrow drawer (weighted title + right-aligned value, one size step
 * down), and the "keep your phone close" mic hint shown on every mic
 * start press, auto-hidden after 3 s.
 *
 * v1.61.0: the user supplied an UPDATED GuitarVisualizer source and asked
 * for the existing integration replaced with it as it is. The reference's
 * own changes this round — the realistic tuned-waveguide steel-string
 * pluck with body resonance, the low-to-high strum(), REAL CAGED chord
 * fingerings (E/A/D forms transposed to any root, lowest playable picked
 * automatically), muted strings marked ✕, the "Show scale under chord"
 * toggle and an auto-strum on every chord change — are integrated
 * verbatim; the pinch-zoom fretboard gesture block is untouched.
 *
 * v1.60.0: the user supplied the actual GuitarVisualizer Kotlin/Compose
 * source and asked for it INTEGRATED AS IT IS ("same but more advanced and
 * real", every feature working, NO paywall) — so the earlier from-scratch
 * port is deleted completely and this screen now hosts the reference
 * implementation verbatim:
 *
 *   VisualizerApp.kt    ← reference ui/App.kt        (UI + PINCH zoom)
 *   VisualizerModel.kt  ← reference ui/Extras.kt     (quiz/tunings/streak)
 *   VisualizerAnalyzer.kt ← reference ui/Analyzer.kt (chord analyzer)
 *   VisualizerAudio.kt  ← reference audio/Audio.kt   (Karplus–Strong + YIN)
 *
 * The only glue here: the reference's AudioIO/Store contracts are realized
 * with the app's audited bridges (MetronomeEngine one-shot playback, the
 * tuner's AudioCapture mic path with permission + Bluetooth handling, and
 * SettingsStore persistence), and system back pops the screen.
 * ═══════════════════════════════════════════════════════════════════════ */

@Composable
internal fun GuitarVisualizerScreen(
    engine: MetronomeEngine,
    settings: SettingsStore,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val audio = remember { VizAudioIO(engine, scope) }
    val store = remember { VizStore(settings) }

    // leaving the screen (or the app) must never leave the mic open
    DisposableEffect(audio) { onDispose { audio.stop() } }

    // system back / iOS edge swipe pops the screen — the reference's own
    // layers (drawer, analyzer, sheets, quiz) each carry a visible Done /
    // Close / Quit affordance, exactly like the standalone app
    ScBackHandler(enabled = true) { onClose() }

    App(audio, store)
}
