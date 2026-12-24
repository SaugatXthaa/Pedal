package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.setLandscapeLock
import com.scriptura.metropulse.rig.RigKit
import com.scriptura.metropulse.tuner.TunerController
import com.scriptura.metropulse.ui.rig.FullRigWorkbenchScreen

/* Guitar tab — the Tuner ONLY (user: "from tuner tabs remove the chords and
 * metronome only keep guitar tuner, remove the top label and the gap").
 * The Chord library and MetroPulse metronome remain available through the
 * Home tab's Quick Access tiles (and keep working perfectly): this screen
 * still accepts initialView "chords"/"metronome" for those entry points and
 * the back gesture walks them back to the Tuner. The tuner runs
 * edge-to-edge so its guitar headstock reaches the floating glass tab bar
 * with no gap.
 *
 * PEDALS (user: "our pedals are missing" / "only use landscape for pedals")
 * initialView "pedals" opens the Full Rig pedalboard (stompboxes, amps,
 * cabs, looper) — the rig stack boots lazily inside that branch, and the
 * PEDALBOARD is the ONLY view that locks the orientation to landscape;
 * every other view hands the rotation back to the system. */

@Composable
fun GuitarScreen(
    initialView: String,
    tunerController: TunerController,
    engine: MetronomeEngine,
    settings: SettingsStore,
) {
    // NO scripturaTheme(true) here anymore — the Guitar tab (tuner, chords,
    // metronome) follows the App Theme selected in Settings like every other
    // section; the root App already provides LocalScriptura
    var view by remember(initialView) { mutableStateOf(initialView) } // tuner | chords | metronome
    // full-screen mode (like the tuner's full-page heads): the tool switcher
    // pill steps aside and the section owns the whole tab — content runs
    // edge-to-edge behind the floating glass tab bar
    var full by remember { mutableStateOf(false) }

    /* belt-and-braces mic + sound policy: the moment the Tuner view is not
     * on screen (quick-access Chords/Metronome/Pedals opened over it), stop
     * the mic AND the reference string even if the TunerScreen dispose event
     * were missed — mic access may exist ONLY while the tuner tab is actually
     * open (user request). */
    LaunchedEffect(view) {
        if (view != "tuner") {
            tunerController.stop()
            engine.stopReferenceTone()
        }
    }

    /* LANDSCAPE ONLY FOR PEDALS (user request): the pedalboard is the one
     * screen that forces landscape while it is open; leaving it — via the
     * back gesture, a tab switch or leaving the tab entirely — hands the
     * orientation straight back to the system's auto-rotate policy. The
     * dispose hook covers the case where the whole Guitar tab unloads. */
    LaunchedEffect(view) { setLandscapeLock(view == "pedals") }
    DisposableEffect(Unit) { onDispose { setLandscapeLock(false) } }

    /* BACK GESTURE (user request): the gesture walks the in-app stack —
     * full-screen mode first, then Chords/Metronome/Pedals back to the
     * Tuner. The App root's handler then takes the Guitar tab back to Home. */
    ScBackHandler(enabled = full) { full = false }
    ScBackHandler(enabled = !full && view != "tuner") { view = "tuner" }

    Column(Modifier.fillMaxSize().background(scColors().background)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (view) {
                // chords clears the floating glass tab bar in the normal
                // layout; in full-screen the content scrolls under the pill
                // (iOS-style) and its scroll tail carries its own clearance
                "chords" -> Box(
                    Modifier.fillMaxSize().navigationBarsPadding()
                        .then(if (full) Modifier else Modifier.padding(bottom = 68.dp)),
                ) { ChordsScreen(engine = engine, full = full, onToggleFull = { full = !full }) }
                "metronome" -> MetronomeScreen(engine, settings, full = full, onToggleFull = { full = !full })
                // the Full Rig pedalboard — built lazily HERE: this remember
                // only executes when the pedals branch is actually composed,
                // so no audio object exists before the user opens the pedals
                "pedals" -> {
                    val kit = remember { RigKit() }
                    LaunchedEffect(kit) { kit.ensureStarted() }
                    DisposableEffect(kit) { onDispose { kit.stop() } }
                    FullRigWorkbenchScreen(kit.rig, kit.midi, kit.repository, kit.engine)
                }
                else -> TunerScreen(tunerController, engine, settings)
            }
        }
    }
}
