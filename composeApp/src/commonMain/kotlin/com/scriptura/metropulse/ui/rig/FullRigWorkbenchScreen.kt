/* FullRigWorkbenchScreen.kt — assembles the Full Rig screen:
   top console → 4×8 matrix → context drawer → looper dock → catalog sheet.
   The context drawer is HIDDEN whenever selectedSlotId == null (a hint
   capsule shows instead); selecting a block slides it up. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.MidiMappingEngine
import com.scriptura.metropulse.rig.PresetRepository
import com.scriptura.metropulse.rig.RigCatalog

@Composable
fun FullRigWorkbenchScreen(
    rig: LiveRigManager,
    midi: MidiMappingEngine,
    repository: PresetRepository,
    engineBridge: com.scriptura.metropulse.rig.RigEngineBridge
) {
    var showCatalog by remember { mutableStateOf(false) }
    var showSoundstage by remember { mutableStateOf(false) }
    var dragPending by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var loopLevel by remember { mutableStateOf(0.8f) }

    /* meters + timecode poll */
    LaunchedEffect(Unit) {
        while (true) {
            rig.pollMeters()
            kotlinx.coroutines.delay(50)
        }
    }

    RigStageBackdrop {
        Column(Modifier.fillMaxSize()) {
            StudioTopConsole(
                rig,
                onMidiLearnToggle = { midi.toggleLearn() },
                onSoundstage = { showSoundstage = true },
                onImportRigpack = { /* PlatformFileStorage picker — see README */ },
                onExportRigpack = {
                    repository.exportRigpack("${com.scriptura.metropulse.rig.rigAssetsDir()}/stage.rigpack", rig.preset.value)
                },
                midiLearnArmed = midi.learnArmed.collectAsState().value
            )
            Spacer(Modifier.height(4.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                FourLaneMatrixBoard(rig, Modifier.fillMaxSize()) { lane, slot ->
                    dragPending = lane to slot   /* drag hand-off (see README) */
                }

                /* hint capsule vs context drawer */
                val selected = rig.selectedSlot.collectAsState().value
                if (selected == null) {
                    HintCapsule(Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
                } else {
                    val slot = rig.preset.value.lanes[selected.first][selected.second]
                    /* fully-qualified: inside the BoxScope the outer Column's
                       ColumnScope.AnimatedVisibility would otherwise shadow
                       the top-level composable (implicit-receiver guard) */
                    androidx.compose.animation.AnimatedVisibility(
                        visible = slot != null,
                        enter = slideInVertically(tween(220)) { it } + fadeIn(),
                        exit = slideOutVertically(tween(180)) { it } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        RigContextDrawer(rig, midi, selected.first, selected.second)
                    }
                }
            }
            LooperRecorderDock(
                rig, loopLevel, rig.preset.value.masterVolume,
                onLoopLevel = { loopLevel = it; rig.setLoopLevel(it) },
                onMasterVolume = { rig.setMasterVolume(it) }
            )
        }
    }

    if (showCatalog) {
        val target = dragPending
        ModuleCatalogSheet(
            targetLabel = if (target != null) "L${target.first + 1} • SLOT ${target.second + 1}" else "—",
            onPick = { moduleId ->
                target?.let { (l, s) -> rig.assignModule(l, s, moduleId) }
                showCatalog = false
            },
            onDismiss = { showCatalog = false }
        )
    }
    if (showSoundstage) SoundstageSheet(
        rig.preset.value.stereoWidth, rig.preset.value.roomAir,
        onWidth = { rig.setStereoWidth(it) }, onAir = { rig.setRoomAir(it) },
        onDismiss = { showSoundstage = false }
    )
}

@Composable
private fun HintCapsule(modifier: Modifier = Modifier) {
    Text(
        "TAP ANY BLOCK TO CONFIGURE • LONG-PRESS TO DRAG",
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x04FFFFFF))
            .padding(12.dp, 5.dp),
        fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp,
        color = RigColors.InkFaint
    )
}

@Composable
private fun RigContextDrawer(rig: LiveRigManager, midi: MidiMappingEngine, lane: Int, slot: Int) {
    val slotState = rig.preset.value.lanes[lane][slot] ?: return
    val def = RigCatalog.byId(slotState.moduleId) ?: return
    val catColor = RigColors.category(def.category)
    GlassPanel(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp),
        RoundedCornerShape(14.dp), stroke = catColor.copy(alpha = 0.55f)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(def.badge, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = catColor,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp))
                        .background(catColor.copy(alpha = 0.15f)).padding(8.dp, 3.dp))
                Text(def.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                Text("LANE L${lane + 1} • SLOT ${slot + 1} • ${def.category.name}",
                    fontSize = 9.sp, color = RigColors.InkFaint, letterSpacing = 0.8.sp)
                Spacer(Modifier.weight(1f))
                Text(if (slotState.bypassed) "BYPASS" else "ON", fontSize = 9.sp, fontWeight = FontWeight.Bold,
                    color = if (slotState.bypassed) RigColors.InkDim else Color(0xFF10B981),
                    modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Color(0x08FFFFFF))
                        .clickable { rig.setBypassed(lane, slot, !slotState.bypassed) }.padding(10.dp, 5.dp))
                Text("CHANGE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = RigColors.InkDim,
                    modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Color(0x08FFFFFF))
                        .clickable { rig.clearSlot(lane, slot) }.padding(10.dp, 5.dp))
                Text("CLEAR", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444),
                    modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Color(0x08FFFFFF))
                        .clickable { rig.clearSlot(lane, slot) }.padding(10.dp, 5.dp))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                def.paramKeys.forEachIndexed { idx, key ->
                    val row = def.params.getOrNull(idx) ?: return@forEachIndexed
                    val min = row[0]; val max = row[1]; val dflt = row[2]
                    val value = slotState.params[key] ?: dflt
                    HardwareRotaryKnob(
                        label = key.uppercase(), value = value, range = min..max, accent = catColor,
                        onValue = { rig.setParam(lane, slot, key, it) },
                        onReset = { rig.setParam(lane, slot, key, dflt) },
                        onArmMidiLearn = { midi.armTarget(MidiMappingEngine.Target.Knob(lane, slot, key)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundstageSheet(width: Float, air: Float, onWidth: (Float) -> Unit, onAir: (Float) -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x99040508)).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.fillMaxWidth(0.6f).align(Alignment.Center), RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("SOUNDSTAGE", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Ink)
                Spacer(Modifier.height(12.dp))
                Text("STEREO WIDTH  ${width.toInt()}%", fontSize = 10.sp, color = RigColors.InkDim,
                    modifier = Modifier.clickable { onWidth(width + 5f) })
                Text("0% – 180%  M/S MATRIX", fontSize = 8.sp, color = RigColors.InkFaint)
                Spacer(Modifier.height(10.dp))
                Text("ROOM AIR  ${air.toInt()}%", fontSize = 10.sp, color = RigColors.InkDim,
                    modifier = Modifier.clickable { onAir(air + 5f) })
                Text("0.45 ms HAAS • BRICKWALL LIMITER", fontSize = 8.sp, color = RigColors.InkFaint)
            }
        }
    }
}
