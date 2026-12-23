/* LooperRecorderDock.kt — compact reference looper bar: length capsules,
   one big transport circle (ring+dot / filled / triangle per state),
   timecode "current / total", CLEAR, 24-BIT/48KHZ WAV REC indicator with
   live seconds, LOOP LEVEL mini knob and output mini-meter. Secondary row:
   REC/PLAY/DUB/STOP chips, formats, EXPORT LOOP, TAP, MASTER knob. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.LoopFormat

private val LOOP_LENGTHS = listOf(30.0 to "30s", 60.0 to "60s", 180.0 to "3 min", 300.0 to "5 min", 600.0 to "10 min")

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
    var fmt by remember { mutableStateOf(LoopFormat.WAV24) }

    GlassPanel(modifier.fillMaxWidth().padding(10.dp), RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            /* ── main bar ── */
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                /* length capsules */
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    LOOP_LENGTHS.forEach { (sec, label) ->
                        val active = seconds == sec
                        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF101318) else RigColors.InkDim,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFFC9CFDA) else Color(0x08FFFFFF))
                                .clickable { rig.allocateLoop(sec) }
                                .padding(10.dp, 7.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                /* transport circle — cycles STOPPED > REC > PLAY > OVERDUB */
                val tint = when (transport) {
                    LiveRigManager.Transport.REC -> Color(0xFFF43F5E)
                    LiveRigManager.Transport.PLAY -> Color(0xFF10B981)
                    LiveRigManager.Transport.OVERDUB -> RigColors.Amber
                    else -> Color(0xFFF43F5E)
                }
                Box(Modifier.size(48.dp).clip(CircleShape)
                    .background(if (transport == LiveRigManager.Transport.REC) tint else tint.copy(alpha = 0.08f))
                    .clickable {
                        rig.transportAction(
                            when (transport) {
                                LiveRigManager.Transport.STOPPED -> LiveRigManager.Transport.REC
                                LiveRigManager.Transport.REC -> LiveRigManager.Transport.PLAY
                                LiveRigManager.Transport.PLAY -> LiveRigManager.Transport.OVERDUB
                                LiveRigManager.Transport.OVERDUB -> LiveRigManager.Transport.STOPPED
                            }
                        )
                    }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(20.dp)) {
                        val c = center; val r = size.minDimension / 2
                        val fill = transport != LiveRigManager.Transport.STOPPED
                        val strokeStyle = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
                        when (transport) {
                            LiveRigManager.Transport.STOPPED -> {
                                drawCircle(tint, r * 0.58f, c, style = strokeStyle)
                                drawCircle(tint, r * 0.22f, c)
                            }
                            LiveRigManager.Transport.REC -> drawCircle(Color.White, r * 0.58f, c)
                            LiveRigManager.Transport.PLAY -> drawPath(
                                Path().apply { moveTo(c.x - r * 0.4f, c.y - r * 0.5f); lineTo(c.x + r * 0.55f, c.y); lineTo(c.x - r * 0.4f, c.y + r * 0.5f); close() },
                                Color.White
                            )
                            LiveRigManager.Transport.OVERDUB -> {
                                drawPath(
                                    Path().apply { moveTo(c.x - r * 0.6f, c.y - r * 0.5f); lineTo(c.x - r * 0.05f, c.y); lineTo(c.x - r * 0.6f, c.y + r * 0.5f); close() },
                                    Color.White
                                )
                                drawCircle(Color.White, r * 0.28f, Offset(c.x + r * 0.32f, c.y))
                            }
                        }
                    }
                }
                /* timecode */
                Text(
                    fmtLoopTime(head) + "  /  " + fmtLoopTime(seconds),
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Ink
                )
                Text("CLEAR", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.InkDim,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x08FFFFFF))
                        .clickable { rig.clearLoop() }.padding(12.dp, 8.dp))
                Spacer(Modifier.weight(1f))
                /* WAV REC indicator */
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(
                        if (transport == LiveRigManager.Transport.REC || transport == LiveRigManager.Transport.OVERDUB)
                            Color(0xFFF43F5E) else RigColors.InkFaint))
                    Column {
                        Text("24-BIT / 48KHZ WAV REC", fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.7.sp, color = RigColors.InkDim)
                        Text(fmtLoopTime(head),
                            fontSize = 9.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
                    }
                    /* mini output meter */
                    val peaks by rig.peaks.collectAsState()
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(peaks.first, peaks.second).forEach { db ->
                            val n = ((db + 60f) / 60f).coerceIn(0f, 1f)
                            Box(Modifier.width(80.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x0DFFFFFF))) {
                                Box(Modifier.width((n * 80).dp).fillMaxHeight()
                                    .background(if (n > 0.92f) Color(0xFFF43F5E) else Color(0xFF10B981)))
                            }
                        }
                    }
                }
                /* loop level mini knob */
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    HardwareRotaryKnob("LOOP", loopLevel, 0f..1f, Color(0xFF14B8A6),
                        onValue = onLoopLevel, onReset = { onLoopLevel(0.8f) })
                    Text("LOOP\nLEVEL", fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold,
                        lineHeight = 10.sp, color = RigColors.InkDim)
                }
            }
            /* ── secondary transport row ── */
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TransportChip("REC", Color(0xFFF43F5E), transport == LiveRigManager.Transport.REC) { rig.transportAction(LiveRigManager.Transport.REC) }
                TransportChip("PLAY", Color(0xFF10B981), transport == LiveRigManager.Transport.PLAY) { rig.transportAction(LiveRigManager.Transport.PLAY) }
                TransportChip("DUB", RigColors.Amber, transport == LiveRigManager.Transport.OVERDUB) { rig.transportAction(LiveRigManager.Transport.OVERDUB) }
                TransportChip("STOP", RigColors.InkDim, transport == LiveRigManager.Transport.STOPPED) { rig.transportAction(LiveRigManager.Transport.STOPPED) }
                Spacer(Modifier.width(4.dp))
                LoopFormat.entries.forEach { f ->
                    Text(f.label, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        color = if (fmt == f) Color(0xFF101318) else RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (fmt == f) Color(0xFFC9CFDA) else Color(0x08FFFFFF))
                            .clickable { fmt = f }.padding(9.dp, 6.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text("EXPORT LOOP", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0B0D12),
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFF14B8A6))
                        .clickable { rig.exportLoop("${com.scriptura.metropulse.rig.rigAssetsDir()}/loop_${seconds.toInt()}s.${if (fmt == LoopFormat.WAV24) "wav" else "flac"}", fmt) }
                        .padding(13.dp, 8.dp))
                Text("TAP", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.InkDim,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x08FFFFFF))
                        .clickable { }.padding(13.dp, 8.dp))
                HardwareRotaryKnob("MASTER", masterVolume, 0f..1f, Color(0xFF38BDF8),
                    onValue = onMasterVolume, onReset = { onMasterVolume(0.85f) })
            }
        }
    }
}

@Composable
private fun TransportChip(label: String, tint: Color, active: Boolean, onClick: () -> Unit) {
    Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold,
        color = if (active) Color(0xFF101318) else tint,
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (active) tint.copy(alpha = 0.75f) else Color(0x08FFFFFF))
            .clickable(onClick = onClick).padding(11.dp, 7.dp))
}

/* MM:SS.t timecode — pure Kotlin (common stdlib has no String.format) */
private fun fmtLoopTime(totalSec: Double): String {
    val t = totalSec.coerceAtLeast(0.0)
    val m = (t / 60).toInt().coerceIn(0, 99)
    val s = t.toInt() % 60
    val tenth = ((t - kotlin.math.floor(t)) * 10).toInt().coerceIn(0, 9)
    val mm = if (m < 10) "0$m" else "$m"
    val ss = if (s < 10) "0$s" else "$s"
    return "$mm:$ss.$tenth"
}
