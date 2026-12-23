/* WorkstationPanels.kt — the Quad Cortex / GP-200 workstation surfaces:
   DrumMachineDock (9 styles × BPM × level), GlobalEqSheet (10-band master
   output EQ), ExpMatrixSheet (EXP1/2 CC→param bindings) and
   FactoryPresetsSheet (30 factory rigs). All frosted-glass, all driven
   straight off LiveRigManager. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.scriptura.metropulse.rig.ExpBinding
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.RigCatalog

private val DRUM_STYLES = listOf("ROCK", "METAL", "FUNK", "JAZZ", "BLUES", "LATIN", "HIP-HOP", "DANCE", "REGGAE")
private val EQ_BANDS = listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

/* ═══ Drum machine dock — 9 style chips + BPM ± + level slider ══════ */
@Composable
fun DrumMachineDock(rig: LiveRigManager, modifier: Modifier = Modifier) {
    val preset by rig.preset.collectAsState()
    GlassPanel(modifier.fillMaxWidth().padding(horizontal = 10.dp), RoundedCornerShape(14.dp),
        stroke = Color(0xFF38BDF8).copy(alpha = 0.35f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("DRUM MACHINE", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF38BDF8))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("−", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Color(0x08FFFFFF))
                            .clickable { rig.setBpm(preset.bpm - 2) }.padding(9.dp, 4.dp))
                    Text("${preset.bpm} BPM", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                    Text("+", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Color(0x08FFFFFF))
                            .clickable { rig.setBpm(preset.bpm + 2) }.padding(9.dp, 4.dp))
                    Text(if (preset.drumStyle >= 0) "ON" else "OFF",
                        fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
                        color = if (preset.drumStyle >= 0) Color(0xFF10B981) else RigColors.InkFaint,
                        modifier = Modifier.padding(start = 4.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Text("OFF", fontSize = 9.sp, fontWeight = FontWeight.Bold,
                    color = if (preset.drumStyle < 0) Color(0xFF0B0D12) else RigColors.InkDim,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp))
                        .background(if (preset.drumStyle < 0) Color(0xFFEF4444) else Color(0x08FFFFFF))
                        .clickable { rig.setDrum(-1) }
                        .padding(horizontal = 12.dp, vertical = 6.dp))
                DRUM_STYLES.forEachIndexed { idx, style ->
                    val active = preset.drumStyle == idx
                    Text(style, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        color = if (active) Color(0xFF0B0D12) else RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(999.dp))
                            .background(if (active) Color(0xFF38BDF8) else Color(0x08FFFFFF))
                            .clickable { rig.setDrum(idx) }
                            .padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("LEVEL", fontSize = RigType.MICRO.sp, fontWeight = FontWeight.ExtraBold,
                    color = RigColors.InkFaint, letterSpacing = 1.2.sp, modifier = Modifier.width(44.dp))
                listOf(0.25f, 0.5f, 0.75f, 1.0f).forEach { lvl ->
                    val active = preset.drumLevel == lvl
                    Text("${(lvl * 100).toInt()}%", fontSize = RigType.MICRO.sp, fontWeight = FontWeight.Bold,
                        color = if (active) Color(0xFF0B0D12) else RigColors.InkDim,
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color(0xFF38BDF8) else Color(0x0AFFFFFF))
                            .clickable { rig.setDrum(preset.drumStyle, lvl) }
                            .padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/* ═══ Global output EQ sheet — 10 bands, tap band to cycle boost/cut ═ */
@Composable
fun GlobalEqSheet(rig: LiveRigManager, onDismiss: () -> Unit) {
    val preset by rig.preset.collectAsState()
    Box(Modifier.fillMaxSize().background(Color(0x99040508)).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.fillMaxWidth(0.86f).align(Alignment.Center), RoundedCornerShape(16.dp), elevation = 8.dp) {
            Column(Modifier.padding(16.dp)) {
                Text("OUTPUT EQ  ·  MASTER", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Ink)
                Text("31 Hz – 16 kHz · ±15 dB · pre-limiter", fontSize = 8.5.sp, color = RigColors.InkFaint)
                Spacer(Modifier.height(12.dp))
                preset.outputEq.chunked(5).forEach { rowBands ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowBands.forEach { gain ->
                            val idx = preset.outputEq.indexOf(gain)
                            val label = EQ_BANDS[idx]
                            val tint = when {
                                gain > 0.4f -> Color(0xFF10B981)
                                gain < -0.4f -> Color(0xFFEF4444)
                                else -> RigColors.InkDim
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                                    .background(Color(0x06FFFFFF))
                                    .clickable {
                                        /* cycle: 0 → +6 → +12 → -6 → -12 → 0 */
                                        val next = when {
                                            gain == 0f -> 6f
                                            gain == 6f -> 12f
                                            gain == 12f -> -6f
                                            gain == -6f -> -12f
                                            else -> 0f
                                        }
                                        rig.setOutputEqBand(idx, next)
                                    }
                                    .padding(vertical = 8.dp)) {
                                Text(label, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = RigColors.InkDim)
                                Text(if (gain == 0f) "0" else (if (gain > 0) "+" else "") + "${gain.toInt()}",
                                    fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = tint)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text("FLAT", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF38BDF8),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF38BDF8).copy(alpha = 0.10f))
                        .clickable { for (b in 0..9) rig.setOutputEqBand(b, 0f) }
                        .padding(14.dp, 7.dp))
            }
        }
    }
}

/* ═══ EXP1/2 matrix sheet — bind a CC to a slot parameter range ══════ */
@Composable
fun ExpMatrixSheet(rig: LiveRigManager, onDismiss: () -> Unit) {
    val preset by rig.preset.collectAsState()
    var selectedPedal by remember { mutableStateOf(0) }
    val binding = if (selectedPedal == 0) preset.exp1 else preset.exp2
    val slotKeys: List<Pair<Int, Int>> = preset.lanes.flatMapIndexed { l, row ->
        row.mapIndexedNotNull { s, slot -> if (slot != null) l to s else null }
    }
    Box(Modifier.fillMaxSize().background(Color(0x99040508)).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.72f).align(Alignment.Center), RoundedCornerShape(16.dp), elevation = 8.dp) {
            Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
                Text("EXP PEDAL MATRIX", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFA855F7))
                Text("Bind a MIDI CC to any block parameter — realtime sweep", fontSize = 8.5.sp, color = RigColors.InkFaint)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("EXP 1" to 0, "EXP 2" to 1).forEach { (label, idx) ->
                        val active = selectedPedal == idx
                        Text(label, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                            color = if (active) Color(0xFF0B0D12) else RigColors.InkDim,
                            modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                .background(if (active) Color(0xFFA855F7) else Color(0x08FFFFFF))
                                .clickable { selectedPedal = idx }
                                .padding(horizontal = 16.dp, vertical = 7.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("MIDI CC  ${binding.cc}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(80, 81, 73, 74, 75).forEach { cc ->
                        Text("CC$cc", fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            color = if (binding.cc == cc) Color(0xFF0B0D12) else RigColors.InkDim,
                            modifier = Modifier.clip(RoundedCornerShape(7.dp))
                                .background(if (binding.cc == cc) Color(0xFFA855F7) else Color(0x06FFFFFF))
                                .clickable {
                                    rig.updateExpBinding(selectedPedal, binding.copy(cc = cc))
                                }
                                .padding(10.dp, 5.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("TARGET BLOCK", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.InkFaint)
                Spacer(Modifier.height(6.dp))
                slotKeys.chunked(3).forEach { rowKeys ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowKeys.forEach { (l, s) ->
                            val slot = preset.lanes[l][s] ?: return@forEach
                            val def = RigCatalog.byId(slot.moduleId)
                            val active = binding.lane == l && binding.slot == s
                            Text("L${l + 1}·${def?.badge ?: "?"}", fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                color = if (active) Color(0xFF0B0D12) else RigColors.InkDim,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                    .background(if (active) Color(0xFFA855F7) else Color(0x06FFFFFF))
                                    .clickable {
                                        val d2 = RigCatalog.byId(slot.moduleId)
                                        val firstParam = d2?.paramKeys?.firstOrNull() ?: ""
                                        rig.updateExpBinding(selectedPedal,
                                            binding.copy(lane = l, slot = s, param = firstParam,
                                                paramIndex = d2?.params?.firstOrNull()?.index ?: -1,
                                                lo = 0f, hi = d2?.params?.firstOrNull()?.def ?: 100f))
                                    }
                                    .padding(8.dp, 6.dp))
                        }
                        repeat(3 - rowKeys.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(5.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text("TARGET PARAM  ${binding.param.uppercase()}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                val def = if (binding.lane >= 0 && binding.slot >= 0)
                    RigCatalog.byId(preset.lanes[binding.lane][binding.slot]?.moduleId ?: 0) else null
                def?.params?.forEach { row ->
                    val key = row.key
                    val active = binding.param == key
                    Text(key.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        color = if (active) Color(0xFF0B0D12) else RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (active) Color(0xFFA855F7) else Color(0x06FFFFFF))
                            .clickable {
                                rig.updateExpBinding(selectedPedal,
                                    binding.copy(param = key, paramIndex = row.index, lo = row.min, hi = row.max))
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp))
                    Spacer(Modifier.height(4.dp))
                }
                Text("RANGE  ${binding.lo} → ${binding.hi}", fontSize = 8.5.sp, color = RigColors.InkFaint)
            }
        }
    }
}

/* ═══ Factory presets sheet — 30 rigs, one tap loads ═════════════════ */
@Composable
fun FactoryPresetsSheet(rig: LiveRigManager, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x99040508)).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.8f).align(Alignment.Center), RoundedCornerShape(16.dp), elevation = 8.dp) {
            Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
                Text("FACTORY PRESETS  ·  30 RIGS", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Ink)
                Text("Stage-ready dual rigs, ambient walls, bass anchors, keys platforms",
                    fontSize = 8.5.sp, color = RigColors.InkFaint)
                Spacer(Modifier.height(10.dp))
                com.scriptura.metropulse.rig.FactoryPresets.all.forEachIndexed { idx, p ->
                    val catBadge = RigCatalog.byId(p.lanes.firstOrNull()?.firstOrNull()?.moduleId ?: 0)?.badge ?: ""
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Color(0x06FFFFFF))
                            .clickable { rig.loadFactoryPreset(idx); onDismiss() }
                            .padding(12.dp, 9.dp)
                    ) {
                        Text(p.title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                        Text("${p.instrument.label} · ${p.mode.label} · opens with $catBadge",
                            fontSize = 8.5.sp, color = RigColors.InkFaint)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}
