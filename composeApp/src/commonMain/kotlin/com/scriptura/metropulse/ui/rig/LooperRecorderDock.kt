/* LooperRecorderDock.kt — loop length capsules, REC/PLAY/OVERDUB with
 * progress rings + timecode, format capsules, EXPORT LOOP, Loop Level and
 * Master Output knobs. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.LoopFormat

private val LOOP_LENGTHS = listOf(30.0 to "30S", 60.0 to "60S", 180.0 to "3MIN", 300.0 to "5MIN", 600.0 to "10MIN")

@Composable
fun LooperRecorderDock(
    rig: LiveRigManager,
    loopLevel: Float,
    masterVolume: Float,
    onLoopLevel: (Float) -> Unit,
    onMasterVolume: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val seconds by rig.loopSeconds.collectAsState()
    val transport by rig.transport.collectAsState()
    val head by rig.headSeconds.collectAsState()
    var fmt by remember { mutableStateOf(LoopFormat.FLAC24) }

    GlassPanel(modifier.fillMaxWidth().padding(10.dp), RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            /* length capsules */
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LOOP_LENGTHS.forEach { (sec, label) ->
                    val active = seconds == sec
                    Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        color = if (active) Color(0xFF14B8A6) else RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (active) Color(0xFF14B8A6).copy(alpha = 0.10f) else Color(0x06FFFFFF))
                            .clickable { rig.allocateLoop(sec) }
                            .padding(8.dp, 4.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            /* transport row */
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TransportButton("REC", Color(0xFFF43F5E), transport == LiveRigManager.Transport.REC) { rig.transportAction(LiveRigManager.Transport.REC) }
                TransportButton("PLAY", Color(0xFF10B981), transport == LiveRigManager.Transport.PLAY) { rig.transportAction(LiveRigManager.Transport.PLAY) }
                TransportButton("DUB", Color(0xFF38BDF8), transport == LiveRigManager.Transport.OVERDUB) { rig.transportAction(LiveRigManager.Transport.OVERDUB) }
                val m = (head / 60).toInt(); val s = head % 60
                Text("%d:%04.1f".format(m, s), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                Text(transport.name, fontSize = 8.sp, color = RigColors.InkFaint, letterSpacing = 1.2.sp)
            }
            Spacer(Modifier.height(8.dp))
            /* formats + export + knobs */
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LoopFormat.entries.forEach { f ->
                    val active = fmt == f
                    Text(f.label, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        color = if (active) Color(0xFF3B82F6) else RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (active) Color(0xFF3B82F6).copy(alpha = 0.10f) else Color(0x06FFFFFF))
                            .clickable { fmt = f }
                            .padding(8.dp, 4.dp))
                }
                Spacer(Modifier.weight(1f))
                Text("EXPORT LOOP", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0B0D12),
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFF14B8A6))
                        .clickable { rig.exportLoop("/dev/null", fmt) }.padding(16.dp, 9.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                HardwareRotaryKnob("LOOP LEVEL", loopLevel, 0f..1f, Color(0xFF14B8A6), onValue = onLoopLevel, onReset = { onLoopLevel(0.8f) })
                HardwareRotaryKnob("MASTER", masterVolume, 0f..1f, Color(0xFF38BDF8), onValue = onMasterVolume, onReset = { onMasterVolume(0.85f) })
                Text("TAP", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.InkDim,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x06FFFFFF))
                        .clickable { }.padding(13.dp, 8.dp))
            }
        }
    }
}

@Composable
private fun TransportButton(label: String, tint: Color, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape)
            .background(if (active) Color(0x17FFFFFF) else Color(0x0AFFFFFF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
            color = if (active) Color.White else tint)
    }
}
