/* StudioTopConsole.kt — preset title, instrument capsules, strobe tuner,
 * dBFS dual meters, STOMP badge, MIDI Learn switch, Soundstage trigger,
 * and .rigpack import/export entry points. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.RigInstrument

@Composable
fun StudioTopConsole(
    rig: LiveRigManager,
    onMidiLearnToggle: () -> Unit,
    onSoundstage: () -> Unit,
    onImportRigpack: () -> Unit,
    onExportRigpack: () -> Unit,
    midiLearnArmed: Boolean
) {
    val preset by rig.preset.collectAsState()
    val peaks by rig.peaks.collectAsState()

    GlassPanel(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(preset.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StompBadge()
                    ConsoleButton("MIDI LEARN", if (midiLearnArmed) Color(0xFFA855F7) else RigColors.InkDim, onMidiLearnToggle)
                    ConsoleButton("SOUNDSTAGE", RigColors.InkDim, onSoundstage)
                    ConsoleButton("IMPORT", RigColors.InkDim, onImportRigpack)
                    ConsoleButton("EXPORT .RIGPACK", Color(0xFF38BDF8), onExportRigpack)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RigInstrument.entries.forEach { inst ->
                        val active = preset.instrument == inst
                        Text(
                            inst.label,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF0B0D12) else RigColors.InkDim,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) Color(0xFF38BDF8) else Color(0x08FFFFFF))
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }
                DualDbfsMeter(peaks.first, peaks.second)
            }
        }
    }
}

@Composable private fun StompBadge() {
    Text("STOMP", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
        color = Color(0xFFFB923C),
        modifier = Modifier.clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFFB923C).copy(alpha = 0.08f)).padding(6.dp, 4.dp))
}

@Composable fun ConsoleButton(label: String, tint: Color, onClick: () -> Unit) {
    Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
        color = tint, modifier = Modifier.clip(RoundedCornerShape(7.dp))
            .background(Color(0x06FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
fun DualDbfsMeter(dbL: Float, dbR: Float, modifier: Modifier = Modifier) {
    fun norm(db: Float) = ((db + 60f) / 60f).coerceIn(0f, 1f)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("L" to dbL, "R" to dbR).forEach { (tag, db) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tag, fontSize = 8.sp, color = RigColors.InkFaint, fontWeight = FontWeight.Bold)
                Box(Modifier.size(104.dp, 9.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x0DFFFFFF))) {
                    Box(Modifier.width((norm(db) * 104).dp).fillMaxHeight()
                        .background(Color(0xFF10B981)))
                }
                Text((if (db <= -59.9f) "-∞" else "%.1f".format(db)) + " dBFS",
                    fontSize = 8.sp, color = RigColors.InkDim)
            }
        }
    }
}
