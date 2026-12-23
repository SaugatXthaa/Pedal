/* StageRigHost.kt — the STAGE tab entry point. Lazily owns the native
   engine lifecycle (created + started only when the tab opens, disposed on
   exit — audio hardware is NEVER touched at app startup, same rule as the
   tuner), wires the USB/BT MIDI driver into both the mapping engine and
   the native engine, and renders the Full Rig workbench: the 4-lane
   routing matrix strip + the center Interactive 3D Hardware Stage
   (procedural Canvas — Amp3DChassisView / Cab3DInteractiveView with
   draggable mics / Pedal3DStompboxView — zero image assets). */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import com.scriptura.metropulse.rig.DefaultModuleCatalog
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.MidiControllerDriver
import com.scriptura.metropulse.rig.MidiMessageFilter
import com.scriptura.metropulse.rig.MidiMappingEngine
import com.scriptura.metropulse.rig.PresetRepository
import com.scriptura.metropulse.rig.RigEngineBridge
import com.scriptura.metropulse.rig.RigModules
import com.scriptura.metropulse.rig.RigRoutingMode

private val DEFAULT_NAM_ASSET = "models/custom_amp.nam"
private fun isNamModule(id: Int) = id == RigModules.NAM || id == RigModules.NAM_PEDAL

@Composable
fun StageRigHost() {
    val bridge = remember { RigEngineBridge() }
    val rig = remember { LiveRigManager(bridge) }
    val midi = remember { MidiMappingEngine(rig) }
    val driver = remember { MidiControllerDriver() }
    val repository = remember { PresetRepository(rig) }

    DisposableEffect(Unit) {
        /* native engine: 48 kHz, 512-frame max block; Oboe/CoreAudio run
           128-frame bursts through rig_process — < 3 ms round trip. */
        bridge.create(48000.0, 512)
        bridge.startAudio(48000, 256)
        /* push the current preset into the engine (slots, params, bypass) */
        rig.loadPreset(rig.preset.value)
        /* QC MIDI LINK: external 24 PPQN clock → BPM sync */
        MidiMessageFilter.onClockBpm = { bpm -> rig.setBpm(bpm) }
        /* hardware MIDI: the shared MidiStreamParser (commonMain) applies the
           MidiLinkSettings filter (channel gate / clock / thru) BEFORE the
           mapping engine sees the bytes; raw bytes still feed the RT fifo */
        driver.start { status, d1, d2 ->
            midi.onMidi(status, d1, d2)
            bridge.pushMidi(byteArrayOf(status.toByte(), d1.toByte(), d2.toByte()))
        }
        onDispose {
            driver.stop()
            MidiMessageFilter.onClockBpm = null
            bridge.stopAudio()
            bridge.destroy()
        }
    }

    /* meters + timecode poll */
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            rig.pollMeters()
            kotlinx.coroutines.delay(50)
        }
    }

    val preset by rig.preset.collectAsState()
    val peaks by rig.peaks.collectAsState()
    val midiLearnArmed by midi.learnArmed.collectAsState()
    var loopLevel by remember { mutableStateOf(0.8f) }
    var showSoundstage by remember { mutableStateOf(false) }

    /* engine output peaks → audio-reactive hero stage (−60..0 dB → 0..1) */
    val levelProvider = {
        ((maxOf(peaks.first, peaks.second) + 60f) / 60f).coerceIn(0f, 1f)
    }

    /* 4 lanes × 8 slots bridged into MatrixSlotUiState for the workbench */
    val grid: List<List<MatrixSlotUiState>> = preset.lanes.mapIndexed { lane, row ->
        row.mapIndexed { slot, cell ->
            val mod = cell?.let { DefaultModuleCatalog.byId(it.moduleId) }
            MatrixSlotUiState(
                lane = lane,
                slot = slot,
                module = mod,
                bypassed = cell?.bypassed ?: false,
                phase = (cell?.params?.get("phase") ?: 0f) != 0f,
                paramValues = if (mod != null && cell != null)
                    cell.params.mapNotNull { (key, v) ->
                        mod.params.firstOrNull { it.key == key }?.let { it.index to v }
                    }.toMap()
                else emptyMap(),
                midiCcMap = emptyMap()
            )
        }
    }

    /* ── QC APP SHELL — same-to-same rail: HOME / STAGE / SETTINGS ── */
    var qcTab by remember { mutableStateOf("home") }
    Row(Modifier.fillMaxSize().background(Color(0xFF101116))) {
        QcRail(qcTab, onSelect = { qcTab = it })
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (qcTab) {
                "home" -> RigHomeView(rig, onOpenStage = { qcTab = "stage" })
                "settings" -> RigSettingsView(rig)
                else -> FullRigWorkbenchScreen(
                grid = grid,
                allCatalogModels = DefaultModuleCatalog.ALL_MODULES,
                isParallelSplit = preset.mode == RigRoutingMode.PARALLEL,
                midiLearnActive = midiLearnArmed,
                onAssignSlot = { lane, slot, mod ->
                    rig.assignModule(lane, slot, mod.moduleId, if (isNamModule(mod.moduleId)) DEFAULT_NAM_ASSET else null)
                },
                onMoveBlock = { fromLane, fromSlot, toLane, toSlot ->
                    rig.moveSlot(fromLane, fromSlot, toLane, toSlot)
                },
                onParamChanged = { lane, slot, paramIdx, value ->
                    preset.lanes.getOrNull(lane)?.getOrNull(slot)?.let { cell ->
                        DefaultModuleCatalog.byId(cell.moduleId)
                            ?.params?.firstOrNull { it.index == paramIdx }
                            ?.let { spec -> rig.setParam(lane, slot, spec.key, value) }
                    }
                },
                onToggleBypass = { lane, slot ->
                    preset.lanes.getOrNull(lane)?.getOrNull(slot)?.let { rig.setBypassed(lane, slot, !it.bypassed) }
                },
                onRemoveBlock = { lane, slot -> rig.clearSlot(lane, slot) },
                onTogglePhase = { lane, slot ->
                    val cur = preset.lanes.getOrNull(lane)?.getOrNull(slot)?.params?.get("phase") ?: 0f
                    rig.setPhase(lane, slot, cur == 0f)
                },
                onAssignMidiLearn = { lane, slot, paramIdx ->
                    preset.lanes.getOrNull(lane)?.getOrNull(slot)?.let { cell ->
                        DefaultModuleCatalog.byId(cell.moduleId)
                            ?.params?.firstOrNull { it.index == paramIdx }
                            ?.let { spec -> midi.armTarget(MidiMappingEngine.Target.Knob(lane, slot, spec.key)) }
                    }
                },
                onImportNamOrIr = { /* PlatformFileStorage picker — see README (host units: .NAM / .WAV IR) */ },
                topConsoleContent = {
                    StudioTopConsole(
                        rig,
                        onMidiLearnToggle = { midi.toggleLearn() },
                        onSoundstage = { showSoundstage = true },
                        onImportRigpack = { /* PlatformFileStorage picker — see README */ },
                        onExportRigpack = {
                            repository.exportRigpack("${com.scriptura.metropulse.rig.rigAssetsDir()}/stage.rigpack", rig.preset.value)
                        },
                        midiLearnArmed = midiLearnArmed
                    )
                },
                bottomLooperFlacDockContent = {
                    LooperRecorderDock(
                        rig, loopLevel, preset.masterVolume,
                        onLoopLevel = { loopLevel = it; rig.setLoopLevel(it) },
                        onMasterVolume = { rig.setMasterVolume(it) }
                    )
                },
                levelProvider = levelProvider
            )
        } /* when(qcTab) */
    } /* Box */
    } /* Row — QC shell */

    /* full-size overlays live outside the shell Row */
    if (showSoundstage) SoundstageSheet(
        preset.stereoWidth, preset.roomAir,
        onWidth = { rig.setStereoWidth(it) }, onAir = { rig.setRoomAir(it) },
        onDismiss = { showSoundstage = false }
    )
}

@Composable
private fun SoundstageSheet(
        width: Float, air: Float,
        onWidth: (Float) -> Unit, onAir: (Float) -> Unit,
        onDismiss: () -> Unit
) {
        Box(
            Modifier.fillMaxSize().background(Color(0x99040508)).clickable(onClick = onDismiss)
        ) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.6f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF161B24), Color(0xFF0F1319))))
                    .padding(18.dp)
            ) {
                Text("SOUNDSTAGE", fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, color = Color(0xFFF1F5F9))
                Spacer(Modifier.height(12.dp))
                Text("STEREO WIDTH  ${width.toInt()}%", fontSize = 10.sp, color = Color(0xFFB7C1D2),
                    modifier = Modifier.clickable { onWidth(width + 5f) })
                Text("0% – 180%  M/S MATRIX", fontSize = 8.sp, color = Color(0xFF5E6879))
                Spacer(Modifier.height(10.dp))
                Text("ROOM AIR  ${air.toInt()}%", fontSize = 10.sp, color = Color(0xFFB7C1D2),
                    modifier = Modifier.clickable { onAir(air + 5f) })
                Text("0.45 ms HAAS • BRICKWALL LIMITER", fontSize = 8.sp, color = Color(0xFF5E6879))
            }
        }
}

/* QcRail — the Neural logo rail: HOME / STAGE / SETTINGS, orange active
   indicator. Same-to-same with the QC Control 4.2.0 navigation. */
@Composable
private fun QcRail(selected: String, onSelect: (String) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(58.dp)
            .fillMaxHeight()
            .background(Color(0xFF17181D))
            .border(1.dp, Color(0x14FFFFFF), RectangleShape)
            .padding(vertical = 14.dp)
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF0B0C10)),
            contentAlignment = Alignment.Center
        ) { Text("\u2248", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFF6A00)) }
        Spacer(Modifier.height(6.dp))
        listOf("home" to "HOME", "stage" to "STAGE", "settings" to "SETUP").forEach { (key, label) ->
            val active = selected == key
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) Color(0x21FF6A00) else Color.Transparent)
                    .clickable { onSelect(key) }
                    .padding(vertical = 7.dp)
            ) {
                Text(
                    when (key) { "home" -> "\u2302"; "stage" -> "\u25A6"; else -> "\u2699" },
                    fontSize = 15.sp, color = if (active) Color(0xFFFFB27A) else Color(0xFF8B92A0)
                )
                Text(label, fontSize = 6.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                    color = if (active) Color(0xFFFFB27A) else Color(0xFF8B92A0))
            }
        }
        Spacer(Modifier.weight(1f))
        Text("RIG 230", fontSize = 6.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF565D6C))
    }
}
