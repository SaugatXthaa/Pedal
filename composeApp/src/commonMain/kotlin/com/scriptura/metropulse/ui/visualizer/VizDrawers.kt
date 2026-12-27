package com.scriptura.metropulse.ui.visualizer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.tuner.Instrument
import com.scriptura.metropulse.tuner.TuningPresets

/* The two reference drawers:
 *
 *  VisualizerDrawer (left, 54%): header + Done, "● A Pentatonic Minor",
 *    Layer A/B cards with Clear, TUNING, VIEW (Scale|Chord), BOX
 *    (All + 1..5 / CAGED), DISPLAY (Clean|Notes|1 2 3), Root Note grid,
 *    SCALE TYPE groups, TARGET NOTES, CHORD TYPE, SAVED PRESETS.
 *  AnalyzerDrawer (right, 54%): tap frets to finger a shape → the chord's
 *    name, quality, note roles and alternates; tap a row to hear it.
 */

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.Medium,
        letterSpacing = 2.2.sp, color = Color(VizColors.DRAWER_MUTED),
    )
}

@Composable
private fun VizChip(
    label: String,
    selected: Boolean,
    accent: Color = Color(VizColors.ACCENT),
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clipChip()
            .background(if (selected) accent else Color(VizColors.CHIP))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Color(VizColors.LABEL) else Color(VizColors.DRAWER_TEXT),
            maxLines = 1,
        )
    }
}

private fun Modifier.clipChip(): Modifier = this.clip(RoundedCornerShape(12.dp))

private fun Modifier.clipCircle(): Modifier = this.clip(CircleShape)

private fun groupOfScale(idx: Int): String =
    VIZ_SCALES[idx.coerceIn(0, VIZ_SCALES.size - 1)].group

private fun groupOfChord(idx: Int): String =
    VIZ_CHORD_QUALITIES[idx.coerceIn(0, VIZ_CHORD_QUALITIES.size - 1)].group

@Composable
fun VisualizerDrawer(
    model: VizModel,
    onDone: () -> Unit,
    onPreviewChord: (Int, Int) -> Unit,
) {
    var tuningOpen by remember { mutableStateOf(false) }
    var rootOpen by remember { mutableStateOf(true) }
    var openGroups by remember {
        mutableStateOf(setOf(groupOfScale(model.scaleIdxA)))
    }
    var chordGroupsOpen by remember {
        mutableStateOf(setOf(groupOfChord(model.chordIdxB)))
    }

    Column(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.54f)
            .background(Color(VizColors.CARD))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        /* header */
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ne("Guitar Visualizer", "गिटार भिजुअलाइजर"),
                fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                color = Color(0xFFFFFFFF),
                modifier = Modifier.weight(1f),
            )
            Text(
                ne("Done", "सकियो"),
                fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = Color(VizColors.ACCENT),
                modifier = Modifier.clickable(onClick = onDone),
            )
        }
        Spacer(Modifier.height(10.dp))

        /* ● A Pentatonic Minor */
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clipCircle().background(Color(VizColors.ACCENT)))
            Spacer(Modifier.width(8.dp))
            Text(
                if (model.layerAOn || !model.layerBOn) model.scaleTitle() else model.chordTitle(),
                fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = Color(0xFFFFFFFF),
            )
        }
        Spacer(Modifier.height(12.dp))

        /* layer cards */
        LayerCard(
            label = ne("Layer A", "लेयर A"),
            dotColor = Color(VizColors.LAYER_A),
            selected = model.selectedLayer == VizLayer.A,
            active = model.layerAOn,
            showClear = model.layerAOn,
            onClick = {
                model.selectedLayer = VizLayer.A
                model.layerAOn = true
            },
            onClear = {
                model.layerAOn = false
                model.targetsA = emptySet()
            },
        )
        Spacer(Modifier.height(8.dp))
        LayerCard(
            label = ne("Layer B", "लेयर B"),
            dotColor = Color(VizColors.LAYER_B),
            selected = model.selectedLayer == VizLayer.B,
            active = model.layerBOn,
            showClear = model.layerBOn,
            onClick = {
                model.selectedLayer = VizLayer.B
                model.layerBOn = true
            },
            onClear = { model.layerBOn = false },
        )
        Spacer(Modifier.height(14.dp))

        /* TUNING */
        SectionLabel("TUNING")
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier
                .clipChip()
                .background(Color(VizColors.CARD_2))
                .clickable { tuningOpen = !tuningOpen }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        model.tuning.name,
                        fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFFFFFF),
                    )
                    Text(
                        model.tuning.strings.joinToString("  ") {
                            com.scriptura.metropulse.chords.NOTE_NAMES[
                                com.scriptura.metropulse.tuner.NoteMath.parseMidi(it) % 12,
                            ]
                        },
                        fontFamily = ScBody, fontSize = 11.sp, letterSpacing = 2.sp,
                        color = Color(VizColors.DRAWER_MUTED),
                    )
                }
                Text("›", fontFamily = ScBody, fontSize = 16.sp, color = Color(VizColors.DRAWER_MUTED))
            }
            if (tuningOpen) {
                Spacer(Modifier.height(8.dp))
                TuningPresets.forInstrument(Instrument.GUITAR_6).forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clipChip()
                            .background(
                                if (p.id == model.tuning.id) Color(VizColors.CARD_SEL)
                                else Color.Transparent,
                            )
                            .clickable {
                                model.tuning = p
                                tuningOpen = false
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            p.name,
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFFFFFF),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            p.strings.joinToString(" ") {
                                com.scriptura.metropulse.chords.NOTE_NAMES[
                                    com.scriptura.metropulse.tuner.NoteMath.parseMidi(it) % 12,
                                ]
                            },
                            fontFamily = ScBody, fontSize = 10.sp,
                            color = Color(VizColors.DRAWER_MUTED),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        /* VIEW — for the selected layer */
        SectionLabel("VIEW")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val isScale = if (model.selectedLayer == VizLayer.A)
                model.viewA == VizViewMode.SCALE else model.viewB == VizViewMode.SCALE
            VizChip(ne("Scale", "स्केल"), isScale, modifier = Modifier.weight(1f)) {
                if (model.selectedLayer == VizLayer.A) model.viewA = VizViewMode.SCALE
                else model.viewB = VizViewMode.SCALE
            }
            VizChip(ne("Chord", "कोर्ड"), !isScale, modifier = Modifier.weight(1f)) {
                if (model.selectedLayer == VizLayer.A) model.viewA = VizViewMode.CHORD
                else model.viewB = VizViewMode.CHORD
            }
        }
        Spacer(Modifier.height(14.dp))

        /* BOX — Layer A scale view only (pentatonic 1–5 / CAGED) */
        if (model.layerAOn && model.viewA == VizViewMode.SCALE) {
            SectionLabel(if (model.activeScale.steps.size <= 5) "BOX" else "POSITION")
            Spacer(Modifier.height(8.dp))
            if (model.boxIdxA == 0) {
                VizChip(ne("All", "सबै"), true, modifier = Modifier.fillMaxWidth()) { model.boxIdxA = 0 }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    model.boxLabels.drop(1).forEachIndexed { i, label ->
                        VizChip(label, model.boxIdxA == i + 1, modifier = Modifier.weight(1f)) {
                            model.boxIdxA = i + 1
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VizChip(ne("All", "सबै"), false, modifier = Modifier.weight(1f)) { model.boxIdxA = 0 }
                    model.boxLabels.drop(1).forEachIndexed { i, label ->
                        VizChip(label, model.boxIdxA == i + 1, modifier = Modifier.weight(1f)) {
                            model.boxIdxA = i + 1
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        /* DISPLAY */
        SectionLabel("DISPLAY")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VizChip(ne("Clean", "सफा"), model.display == VizDisplay.CLEAN, modifier = Modifier.weight(1f)) {
                model.display = VizDisplay.CLEAN
            }
            VizChip(ne("Notes", "नोट"), model.display == VizDisplay.NOTES, modifier = Modifier.weight(1f)) {
                model.display = VizDisplay.NOTES
            }
            VizChip("1 2 3", model.display == VizDisplay.DEGREES, modifier = Modifier.weight(1f)) {
                model.display = VizDisplay.DEGREES
            }
        }
        Spacer(Modifier.height(14.dp))

        /* ROOT NOTE */
        val selRoot = if (model.selectedLayer == VizLayer.A) model.rootA else model.rootB
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ne("Root Note", "रुट नोट"),
                fontFamily = ScDisplay, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = Color(0xFFFFFFFF),
                modifier = Modifier.weight(1f),
            )
            Text(
                model.spell(selRoot),
                fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = Color(VizColors.ACCENT),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (rootOpen) "˄" else "›",
                fontFamily = ScBody, fontSize = 13.sp,
                color = Color(VizColors.DRAWER_MUTED),
                modifier = Modifier.clickable { rootOpen = !rootOpen },
            )
        }
        if (rootOpen) {
            Spacer(Modifier.height(8.dp))
            for (row in 0..3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0..2) {
                        val pc = row * 3 + col
                        VizChip(model.spell(pc), pc == selRoot, modifier = Modifier.weight(1f)) {
                            if (model.selectedLayer == VizLayer.A) model.rootA = pc
                            else model.rootB = pc
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(10.dp))

        /* per-selected-layer type sections */
        val selView = if (model.selectedLayer == VizLayer.A) model.viewA else model.viewB
        if (selView == VizViewMode.SCALE) {
            SectionLabel("SCALE TYPE")
            Spacer(Modifier.height(8.dp))
            SCALE_GROUPS.forEach { group ->
                val open = group in openGroups
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            openGroups = if (open) openGroups - group else openGroups + group
                        }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        group + if (open) "  ˄" else "  ›",
                        fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = Color(VizColors.DRAWER_TEXT),
                    )
                }
                if (open) {
                    val idxs = VIZ_SCALES.withIndex().filter { it.value.group == group }
                    idxs.chunked(2).forEach { pair ->
                        if (pair.size == 2) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VizChip(
                                    pair[0].value.name,
                                    model.scaleIdxA == pair[0].index,
                                    modifier = Modifier.weight(1f),
                                ) { model.scaleIdxA = pair[0].index }
                                VizChip(
                                    pair[1].value.name,
                                    model.scaleIdxA == pair[1].index,
                                    modifier = Modifier.weight(1f),
                                ) { model.scaleIdxA = pair[1].index }
                            }
                        } else {
                            VizChip(
                                pair[0].value.name,
                                model.scaleIdxA == pair[0].index,
                                modifier = Modifier.fillMaxWidth(0.5f),
                            ) { model.scaleIdxA = pair[0].index }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            /* TARGET NOTES — Layer A scale degrees, gold when armed */
            if (model.layerAOn) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("TARGET NOTES")
                    Spacer(Modifier.weight(1f))
                    if (model.targetsA.isNotEmpty()) {
                        Text(
                            ne("Clear", "मेटाउने"),
                            fontFamily = ScBody, fontSize = 12.sp,
                            color = Color(VizColors.DRAWER_MUTED),
                            modifier = Modifier.clickable { model.targetsA = emptySet() },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val steps = model.activeScale.steps
                steps.chunked(3).forEach { chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        chunk.forEach { step ->
                            val idx = steps.indexOf(step)
                            val pc = (model.rootA + step) % 12
                            VizChip(
                                "${model.spell(pc)} (${degreeLabel(step)})",
                                idx in model.targetsA,
                                accent = Color(VizColors.TARGET),
                                modifier = Modifier.weight(1f),
                            ) {
                                model.targetsA = if (idx in model.targetsA)
                                    model.targetsA - idx else model.targetsA + idx
                            }
                        }
                        repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        } else {
            SectionLabel("CHORD TYPE")
            Spacer(Modifier.height(8.dp))
            CHORD_GROUPS.forEach { group ->
                val open = group in chordGroupsOpen
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            chordGroupsOpen = if (open) chordGroupsOpen - group else chordGroupsOpen + group
                        }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        group + if (open) "  ˄" else "  ›",
                        fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = Color(VizColors.DRAWER_TEXT),
                    )
                }
                if (open) {
                    val idxs = VIZ_CHORD_QUALITIES.withIndex().filter { it.value.group == group }
                    idxs.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (idx, q) ->
                                val sel = if (model.selectedLayer == VizLayer.A)
                                    model.chordIdxA == idx else model.chordIdxB == idx
                                VizChip(q.name, sel, modifier = Modifier.weight(1f)) {
                                    if (model.selectedLayer == VizLayer.A) model.chordIdxA = idx
                                    else model.chordIdxB = idx
                                    onPreviewChord(if (model.selectedLayer == VizLayer.A) model.rootA else model.rootB, idx)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        /* SAVED PRESETS */
        SectionLabel(ne("SAVED PRESETS", "सेभ गरिएका प्रिसेट"))
        Spacer(Modifier.height(8.dp))
        val presets = model.presets()
        VizChip(ne("Save current stack", "हालको स्ट्याक सेभ गर्ने"), false, modifier = Modifier.fillMaxWidth()) {
            model.savePreset("${model.scaleTitle()} · ${model.chordTitle()}")
        }
        if (presets.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            presets.takeLast(6).forEach { p ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clipChip()
                        .background(Color(VizColors.CARD_2))
                        .clickable {
                            model.applyPreset(p)
                            onDone()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        p.name,
                        fontFamily = ScBody, fontSize = 12.sp,
                        color = Color(VizColors.DRAWER_TEXT),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun LayerCard(
    label: String,
    dotColor: Color,
    selected: Boolean,
    active: Boolean,
    showClear: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clipChip()
            .background(
                when {
                    !active -> Color(VizColors.CHIP).copy(alpha = 0.6f)
                    selected && dotColor == Color(VizColors.LAYER_A) -> Color(VizColors.CARD_SEL)
                    selected -> Color(0xFF2A1520)
                    else -> Color(VizColors.CARD_2)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clipCircle().background(dotColor))
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (active) Color(0xFFFFFFFF) else Color(VizColors.DRAWER_MUTED),
            modifier = Modifier.weight(1f),
        )
        if (showClear) {
            Text(
                ne("Clear", "मेटाउने"),
                fontFamily = ScBody, fontSize = 12.sp,
                color = Color(VizColors.DRAWER_MUTED),
                modifier = Modifier.clickable(onClick = onClear),
            )
        }
    }
}

/* ───────────────────────── analyzer drawer ────────────────────────── */

@Composable
fun AnalyzerDrawer(
    model: VizModel,
    onDone: () -> Unit,
    onPlayShape: (List<Pair<Int, Int>>) -> Unit,
    onPlayMatch: (Int, Int) -> Unit,
) {
    Column(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.54f)
            .background(Color(VizColors.CARD))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ne("Chord Analyzer", "कोर्ड एनालाइजर"),
                fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                color = Color(0xFFFFFFFF),
                modifier = Modifier.weight(1f),
            )
            Text(
                ne("Done", "सकियो"),
                fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = Color(VizColors.ACCENT),
                modifier = Modifier.clickable(onClick = onDone),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            ne("Tap fret positions on the neck to finger a shape — the analyzer names it.",
                "गर्दनको फ्रेट थिचेर शेप बनाउनुहोस् — एनालाइजरले कोर्डको नाम भन्छ।"),
            fontFamily = ScBody, fontSize = 12.sp, lineHeight = 17.sp,
            color = Color(VizColors.DRAWER_MUTED),
        )
        Spacer(Modifier.height(12.dp))

        val notes = model.analyzerNotes
        if (notes.isEmpty()) {
            Text(
                ne("No notes fingered yet.", "अझै कुनै नोट थिचिएको छैन।"),
                fontFamily = ScBody, fontSize = 13.sp,
                color = Color(VizColors.DRAWER_MUTED),
            )
            return@Column
        }

        /* fingered notes chips */
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            notes.take(6).forEach { (s, f) ->
                val midi = model.midiAt(s, f)
                VizChip(
                    if (midi != null) model.spellMidi(midi) else "—",
                    true,
                    accent = Color(VizColors.TARGET),
                ) { model.toggleAnalyzerNote(s, f) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VizChip(ne("Clear", "मेटाउने"), false, modifier = Modifier.weight(1f)) {
                model.analyzerNotes = emptyList()
            }
            VizChip(ne("Strum shape", "शेप स्ट्रम"), false, modifier = Modifier.weight(1f)) {
                onPlayShape(notes)
            }
        }
        Spacer(Modifier.height(14.dp))

        val matches = model.analyzerMatches
        if (matches.isEmpty()) {
            Text(
                ne("No standard chord yet — add or remove a note.",
                    "अझै कुनै स्टान्डर्ड कोर्ड बनेन — नोट थप्नुहोस् वा हटाउनुहोस्।"),
                fontFamily = ScBody, fontSize = 13.sp,
                color = Color(VizColors.DRAWER_MUTED),
            )
            return@Column
        }

        val best = matches.first()
        Text(
            best.name,
            fontFamily = ScDisplay, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            color = Color(0xFFFFFFFF),
        )
        Text(
            best.quality + ne(" chord", " कोर्ड"),
            fontFamily = ScBody, fontSize = 13.sp,
            color = Color(VizColors.ACCENT),
        )
        Spacer(Modifier.height(10.dp))

        /* interval roles of the fingered notes, relative to the chord root */
        val qIdx = VIZ_CHORD_QUALITIES.indexOfFirst { it.name == best.quality }
        if (qIdx >= 0) {
            val q = VIZ_CHORD_QUALITIES[qIdx]
            notes.sortedBy { (s, f) -> model.midiAt(s, f) ?: 0 }.forEach { (s, f) ->
                val midi = model.midiAt(s, f) ?: return@forEach
                val pc = midi % 12
                val step = q.steps.firstOrNull { (best.rootIndex + it) % 12 == pc }
                val role = if (step != null) degreeLabel(step) else ne("extra", "अतिरिक्त")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        model.spellMidi(midi),
                        fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFFFFF),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        ne("string ", "स्ट्रिङ ") + (s + 1) + ne(" · fret ", " · फ्रेट ") + f,
                        fontFamily = ScBody, fontSize = 12.sp,
                        color = Color(VizColors.DRAWER_MUTED),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        role,
                        fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        color = Color(VizColors.ACCENT),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VizChip(ne("Strum " + best.name, best.name + " स्ट्रम"), true, modifier = Modifier.weight(1f)) {
                    onPlayMatch(best.rootIndex, qIdx)
                }
            }
        }

        val others = matches.drop(1).take(5)
        if (others.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            SectionLabel(ne("ALSO FITS", "अरू मिल्ने"))
            Spacer(Modifier.height(6.dp))
            others.forEach { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clipChip()
                        .background(Color(VizColors.CARD_2))
                        .clickable {
                            val qi = VIZ_CHORD_QUALITIES.indexOfFirst { it.name == m.quality }
                            if (qi >= 0) onPlayMatch(m.rootIndex, qi)
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(
                        m.name + if (m.extras > 0) "  +${m.extras}" else "",
                        fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = Color(VizColors.DRAWER_TEXT),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}
