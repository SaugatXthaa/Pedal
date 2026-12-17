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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.SettingsStore
import com.scriptura.metropulse.core.PlatformBackHandler
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.tuner.TunerController

/* Guitar tab — the web app's YH: one guitar tool at a time, default Tuner,
 * with Chord library and MetroPulse metronome as the other views. The tuner
 * and metronome tools themselves are untouched ports (hard constraint:
 * guitar-head artwork and side string names must stay exactly as they are).
 * The tool switcher is now a Liquid Glass segmented control; the Tuner runs
 * edge-to-edge so its guitar headstock reaches the floating glass tab bar
 * with no gap (chords/metronome clear the bar instead). */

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

    /* belt-and-braces mic policy: the moment the Tuner view is not on
     * screen (tool switch to Chords/Metronome), stop the mic even if the
     * TunerScreen dispose event were missed — mic access may exist ONLY
     * while the tuner tab is actually open (user request). */
    LaunchedEffect(view) { if (view != "tuner") tunerController.stop() }

    /* BACK GESTURE (user request): the gesture walks the in-app stack —
     * full-screen mode first, then Chords/Metronome back to the Tuner. The
     * App root's handler then takes the Guitar tab back to Home. */
    PlatformBackHandler(enabled = full) { full = false }
    PlatformBackHandler(enabled = !full && view != "tuner") { view = "tuner" }

    Column(Modifier.fillMaxSize().background(scColors().background)) {
        // tool switcher — Liquid Glass segmented control with lifted lens
        // (hidden while a section is expanded full-screen)
        if (!full) {
            GlassSegmented(
                options = listOf(ne("Tuner", "ट्युनर"), ne("Chords", "कोर्ड"), ne("Metronome", "मेट्रोनोम")),
                selected = when (view) {
                    "chords" -> 1
                    "metronome" -> 2
                    else -> 0
                },
                onSelect = { idx -> view = when (idx) { 1 -> "chords"; 2 -> "metronome"; else -> "tuner" } },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                height = 38.dp,
                fontSize = 12.5.sp,
            )
        }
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
                else -> TunerScreen(tunerController, engine, settings)
            }
        }
    }
}
