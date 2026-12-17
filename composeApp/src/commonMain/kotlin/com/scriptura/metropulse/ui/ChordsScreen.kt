package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.audio.renderStrumPcm16
import com.scriptura.metropulse.chords.CHORD_INSTRUMENTS
import com.scriptura.metropulse.chords.ChordData
import com.scriptura.metropulse.chords.ChordLibrary
import com.scriptura.metropulse.chords.FrettedChordData
import com.scriptura.metropulse.chords.NOTE_NAMES
import com.scriptura.metropulse.chords.PianoChordData
import com.scriptura.metropulse.chords.PROGRESSION_PATTERNS
import com.scriptura.metropulse.chords.ProgChord
import com.scriptura.metropulse.chords.ScaleMode
import com.scriptura.metropulse.chords.buildProgression
import com.scriptura.metropulse.chords.chordInstrument
import com.scriptura.metropulse.chords.progressionLabel
import com.scriptura.metropulse.chords.qualityDisplay
import com.scriptura.metropulse.chords.qualitySuffix
import com.scriptura.metropulse.chords.qualitiesFor
import com.scriptura.metropulse.chords.voicingLabel
import com.scriptura.metropulse.chords.voicingMidiNotes
import com.scriptura.metropulse.core.ScDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/* Chords — the EXACT chord-diagrams library (user: "fully remove the
 * existing chords diagram for all instruments and use this chords diagram
 * for all instruments and their chords sound"): 12 roots × the library's
 * quality lists (guitar/piano 38 · bass 22 · ukulele 30) = 1,536 bundled
 * chords, every one rendered by the library's own diagram artwork
 * (ChordDiagrams.kt) and STRUMMED with the library's sound model
 * (ChordSound.kt — low→high strum through the real plucked-string / piano
 * stack). Tap the diagram or Play to hear the exact chord.
 *
 * Progressions (user: "add chords progressions in their right places. If
 * C major has chord progression add in major and if in minor then add in
 * minor same way for all instruments and all scales"): the library's six
 * degree patterns shown for the MAJOR or the natural MINOR scale of every
 * key, all instruments — tap a card to hear it, tap again to expand the
 * exact diagram. */

@Composable
fun ChordsScreen(engine: MetronomeEngine, full: Boolean = false, onToggleFull: () -> Unit = {}) {
    var instId by remember { mutableStateOf("guitar") }
    var mode by remember { mutableStateOf("chords") }   // chords | progressions
    val scope = rememberCoroutineScope()

    Column(
        // status bar is padded at the App root — no extra inset here
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            // in full-screen the content scrolls UNDER the floating glass tab
            // bar (iOS-style), so the scroll tail carries its own clearance
            .then(if (full) Modifier.padding(bottom = 100.dp) else Modifier),
    ) {
        Spacer(Modifier.height(14.dp))
        // header — back (full-screen only) · title · expand
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (full) {
                    ScIconButton({ m2, c2 -> BackArrowIcon(m2, c2) }, onToggleFull, size = 30.dp, tint = scColors().mutedFg)
                    Spacer(Modifier.width(4.dp))
                }
                Text("Chord library", fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = scColors().foreground)
            }
            // full-screen toggle — the same affordance as the tuner's
            // full-page heads (expand out, back arrow to return)
            ScIconButton(
                icon = { m2, c2 -> ExpandIcon(m2, c2) },
                onClick = onToggleFull,
                tint = scColors().mutedFg,
            )
        }
        Spacer(Modifier.height(12.dp))

        // instrument chips
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CHORD_INSTRUMENTS.forEach { i ->
                Chip(i.label, instId == i.id) {
                    instId = i.id
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // mode chips — chord finder | progressions
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Chip("Chords", mode == "chords", fill = true) { mode = "chords" } }
            Box(Modifier.weight(1f)) { Chip("Progressions", mode == "progressions", fill = true) { mode = "progressions" } }
        }

        Spacer(Modifier.height(14.dp))

        if (mode == "progressions") {
            ProgressionsMode(instId, scope, engine)
            Spacer(Modifier.height(24.dp))
            return@Column
        }

        ChordsMode(instId, scope, engine)
        Spacer(Modifier.height(24.dp))
    }
}

/** one strum of the exact voicing — shared by the finder and the progressions */
private fun strumVoicing(scope: kotlinx.coroutines.CoroutineScope, engine: MetronomeEngine, instId: String, data: ChordData, voicingIdx: Int) {
    val midi = when (data) {
        is FrettedChordData -> voicingMidiNotes(instId, data.voicings[voicingIdx.coerceIn(0, data.voicings.size - 1)])
        is PianoChordData -> data.voicings.getOrNull(voicingIdx)?.notes?.sorted().orEmpty()
        else -> emptyList()
    }
    if (midi.isNotEmpty()) {
        scope.launch(Dispatchers.Default) {
            val pcm = renderStrumPcm16(instId, midi)
            engine.playChordStrum(pcm)
        }
    }
}

@Composable
private fun ChordsMode(instId: String, scope: kotlinx.coroutines.CoroutineScope, engine: MetronomeEngine) {
    var root by remember { mutableStateOf("C") }
    var quality by remember { mutableStateOf("maj") }
    var voicingIdx by remember(instId, root, quality) { mutableIntStateOf(0) }

    val inst = chordInstrument(instId)
    val chord = remember(instId, root, quality) { ChordLibrary.load(instId, root, quality) }
    val fretted = chord as? FrettedChordData
    val piano = chord as? PianoChordData
    val voicingCount = fretted?.voicings?.size ?: piano?.voicings?.size ?: 0
    val idx = if (voicingCount == 0) 0 else voicingIdx.coerceIn(0, voicingCount - 1)

    // strum the current voicing: notes low→high through the library's sound model
    val strum: () -> Unit = {
        if (chord != null) strumVoicing(scope, engine, instId, chord, idx)
    }

    Column {
        // diagram + voicing pager (tap the diagram to strum)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (fretted == null && piano == null) {
                Text(
                    "Diagram unavailable for ${root + qualitySuffix(quality)} on ${inst.label}.",
                    style = TextStyle(fontSize = 13.sp, color = scColors().mutedFg),
                    modifier = Modifier.padding(vertical = 40.dp),
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // chord name — big root, smaller suffix (the library's h2)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            root,
                            style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = scColors().foreground),
                        )
                        Text(
                            qualitySuffix(quality),
                            style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, color = scColors().foreground),
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { strum() }) {
                        if (fretted != null) {
                            ScFretboardDiagram(fretted.voicings[idx], instId)
                        } else {
                            ScPianoDiagram(piano!!.voicings[idx])
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (voicingCount > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(scColors().muted).clickable { voicingIdx = (idx - 1 + voicingCount) % voicingCount }, contentAlignment = Alignment.Center) {
                                Text("‹", style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = scColors().foreground))
                            }
                            Text("Position ${idx + 1} / ${voicingCount}", style = TextStyle(fontSize = 11.5.sp, color = scColors().mutedFg))
                            Box(Modifier.size(34.dp).clip(CircleShape).background(scColors().muted).clickable { voicingIdx = (idx + 1) % voicingCount }, contentAlignment = Alignment.Center) {
                                Text("›", style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = scColors().foreground))
                            }
                        }
                    }
                    // voicing caption — "Open position" / "Fret N" / piano labels
                    val caption = when {
                        fretted != null -> voicingLabel(fretted.voicings[idx])
                        piano != null -> piano.voicings[idx].label
                        else -> ""
                    }
                    if (caption.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(caption, style = TextStyle(fontSize = 11.5.sp, color = scColors().mutedFg))
                    }
                    Spacer(Modifier.height(8.dp))
                    // Play — the same affordance as the library's picker
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(scColors().primary)
                            .clickable { strum() }
                            .padding(horizontal = 26.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Play", style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scColors().primaryFg))
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // root notes
        Text("ROOT", style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp, color = scColors().mutedFg))
        Spacer(Modifier.height(8.dp))
        NOTE_NAMES.chunked(6).forEach { rowNotes ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowNotes.forEach { n ->
                    Box(Modifier.weight(1f)) { Chip(n, root == n, fill = true) { root = n; voicingIdx = 0 } }
                }
                repeat(6 - rowNotes.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }

        // chord qualities — the library's exact lists per instrument
        Spacer(Modifier.height(6.dp))
        Text("TYPE", style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.5.sp, color = scColors().mutedFg))
        Spacer(Modifier.height(8.dp))
        qualitiesFor(instId).chunked(4).forEach { rowTypes ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowTypes.forEach { q ->
                    Box(Modifier.weight(1f)) {
                        Chip(qualityDisplay(q), quality == q, fill = true) {
                            quality = q
                            voicingIdx = 0
                        }
                    }
                }
                repeat(4 - rowTypes.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/* ── progressions (the library's six patterns, MAJOR and MINOR scales) ──── */

@Composable
private fun ProgressionsMode(instId: String, scope: kotlinx.coroutines.CoroutineScope, engine: MetronomeEngine) {
    var scaleMode by remember { mutableStateOf(ScaleMode.MAJOR) }
    var keyRoot by remember { mutableStateOf("C") }
    var patternIdx by remember { mutableIntStateOf(0) }
    var openIdx by remember { mutableIntStateOf(-1) }

    val prog = remember(instId, keyRoot, scaleMode, patternIdx) {
        buildProgression(instId, keyRoot, scaleMode, patternIdx)
    }

    fun strum(ch: ProgChord) {
        val data = ChordLibrary.load(instId, ch.root, ch.quality) ?: return
        strumVoicing(scope, engine, instId, data, 0)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            "$keyRoot ${scaleMode.label.lowercase()} — ${progressionLabel(scaleMode, patternIdx)}",
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = scColors().foreground),
        )
        Spacer(Modifier.height(10.dp))

        // scale chips: Major | Minor
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScaleMode.entries.forEach { m ->
                Box(Modifier.weight(1f)) { Chip(m.label, scaleMode == m, fill = true) { scaleMode = m; openIdx = -1 } }
            }
        }
        Spacer(Modifier.height(8.dp))

        // key chips
        NOTE_NAMES.chunked(6).forEach { rowNotes ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowNotes.forEach { n ->
                    Box(Modifier.weight(1f)) { Chip(n, keyRoot == n, fill = true) { keyRoot = n; openIdx = -1 } }
                }
                repeat(6 - rowNotes.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }

        // pattern chips — the library's six patterns, labelled per scale
        PROGRESSION_PATTERNS.indices.chunked(3).forEach { rowPatterns ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowPatterns.forEach { i ->
                    Box(Modifier.weight(1f)) {
                        Chip(progressionLabel(scaleMode, i), patternIdx == i, fill = true) { patternIdx = i; openIdx = -1 }
                    }
                }
                repeat(3 - rowPatterns.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (prog == null) {
            Text(
                "Diagram data missing for this progression on ${chordInstrument(instId).label}.",
                style = TextStyle(fontSize = 12.sp, color = scColors().mutedFg),
                modifier = Modifier.padding(vertical = 24.dp),
            )
        } else {
            // progression chord cards — tap to hear, tap again to expand
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                prog.forEachIndexed { i, ch ->
                    ProgCard(instId, ch, expanded = openIdx == i, onTap = {
                        if (openIdx == i) openIdx = -1 else {
                            openIdx = i
                            strum(ch)
                        }
                    })
                }
            }

            // expanded chord — the exact diagram, tap to strum again
            openIdx.takeIf { it in prog.indices }?.let { oi ->
                val ch = prog[oi]
                val data = remember(instId, ch.root, ch.quality) { ChordLibrary.load(instId, ch.root, ch.quality) }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        ch.root,
                        style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = scColors().foreground),
                    )
                    Text(
                        qualitySuffix(ch.quality),
                        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = scColors().foreground),
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        ch.numeral,
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg),
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { strum(ch) }) {
                    when (data) {
                        is FrettedChordData -> ScFretboardDiagram(data.voicings[0], instId)
                        is PianoChordData -> ScPianoDiagram(data.voicings[0])
                        else -> {}
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgCard(instId: String, ch: ProgChord, expanded: Boolean, onTap: () -> Unit) {
    val data = remember(instId, ch.root, ch.quality) { ChordLibrary.load(instId, ch.root, ch.quality) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (expanded) Modifier.background(scColors().primary.copy(alpha = 0.14f)) else Modifier)
            .clickable { onTap() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Box(Modifier.size(width = 104.dp, height = 112.dp), contentAlignment = Alignment.Center) {
            when (data) {
                is FrettedChordData -> ScFretboardDiagram(data.voicings[0], instId, scale = if (instId == "guitar") 0.36f else 0.42f)
                is PianoChordData -> ScPianoDiagram(data.voicings[0], displayW = 96f)
                else -> {}
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                ch.root,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = scColors().foreground),
            )
            Text(
                qualitySuffix(ch.quality),
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = scColors().foreground),
                modifier = Modifier.padding(bottom = 1.dp),
            )
        }
        Text(ch.numeral, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg))
    }
}

@Composable
private fun Chip(text: String, active: Boolean, fill: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .let { if (fill) it.fillMaxWidth() else it }
            .clip(RoundedCornerShape(50))
            .background(if (active) scColors().primary else scColors().muted.copy(alpha = 0.5f))
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) scColors().primaryFg else scColors().mutedFg),
        )
    }
}
