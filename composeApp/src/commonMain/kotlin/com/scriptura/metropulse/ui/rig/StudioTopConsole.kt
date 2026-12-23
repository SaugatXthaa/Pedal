/* StudioTopConsole.kt — reference top console: green preset number + title,
   instrument capsules (active = light pill + mint dot), strobe tuner center
   (note + cents + tick ruler), STOMP pill, dBFS dual meters with scale,
   amber MIDI LEARN pill, SOUNDSTAGE and IMPORT / EXPORT entries. */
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.RigInstrument
import kotlin.math.log2
import kotlin.math.roundToInt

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
    val pitchHz by rig.pitchHz.collectAsState()

    GlassPanel(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            /* row 1 — title + STOMP + meters */
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                val num = preset.title.substringBefore(" ").trim()
                val rest = preset.title.substringAfter(" ").trim()
                Text(num, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Mint)
                Spacer(Modifier.width(6.dp))
                Text(rest, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Ink, maxLines = 1)
                Spacer(Modifier.weight(1f))
                StompPill()
                Spacer(Modifier.width(8.dp))
                DualDbfsMeter(peaks.first, peaks.second)
            }
            Spacer(Modifier.height(10.dp))
            /* row 2 — instrument capsules + console pills */
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                RigInstrument.entries.forEach { inst ->
                    val active = preset.instrument == inst
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            inst.label,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF101318) else RigColors.InkDim,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) Color(0xFFD7DCE4) else Color(0x08FFFFFF))
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                        Box(Modifier.padding(top = 2.dp).size(5.dp).clip(CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (active) Box(Modifier.fillMaxSize().background(RigColors.Mint).clip(CircleShape))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                AmberPill("MIDI LEARN", midiLearnArmed, onMidiLearnToggle)
                ConsoleButton("SOUNDSTAGE", RigColors.InkDim, onSoundstage)
                ConsoleButton("IMPORT / EXPORT", RigColors.InkDim, onImportRigpack)
            }
            Spacer(Modifier.height(10.dp))
            /* row 3 — tuner center */
            val det = detect(pitchHz)
            Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(det.first, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.Ink)
                        Spacer(Modifier.width(6.dp))
                        Text(det.second, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = RigColors.InkDim,
                            modifier = Modifier.padding(bottom = 3.dp))
                    }
                    TickRuler(inTune = det.second == "+0c")
                }
            }
        }
    }
}

private fun detect(pitchHz: Float): Pair<String, String> {
    if (pitchHz <= 0f) return "E2" to "+0c"
    val NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val midi = 69f + 12f * log2(pitchHz / 440f).toFloat()
    val note = midi.roundToInt()
    val cents = ((midi - note) * 100f).roundToInt()
    val name = NAMES[((note % 12) + 12) % 12] + (note / 12 - 1)
    return name to (if (cents == 0) "+0c" else (if (cents > 0) "+" else "") + cents + "c")
}

@Composable
private fun TickRuler(inTune: Boolean) {
    Canvas(Modifier.width(200.dp).height(15.dp).padding(top = 4.dp)) {
        val n = 27
        val gap = size.width / n
        repeat(n) { i ->
            val mid = i == n / 2
            val h = if (mid) size.height else size.height * 0.55f
            drawLine(
                if (mid && inTune) RigColors.Mint else if (mid) Color(0xFF3E4450) else Color(0xFF2B2F38),
                Offset(i * gap + gap / 2, size.height - h),
                Offset(i * gap + gap / 2, size.height),
                2f
            )
        }
    }
}

@Composable private fun StompPill() {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(999.dp))
            .background(Color(0x08FFFFFF)).padding(horizontal = 11.dp, vertical = 6.dp)) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFB923C)))
        Spacer(Modifier.width(5.dp))
        Text("STOMP", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
            color = Color(0xFFFB923C))
    }
}

@Composable private fun AmberPill(label: String, off: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (off) RigColors.Amber else Color(0x08FFFFFF))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (off) Color(0xFF3A2A05) else RigColors.InkFaint))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp,
            color = if (off) Color(0xFF3A2A05) else RigColors.InkDim)
    }
}

@Composable fun ConsoleButton(label: String, tint: Color, onClick: () -> Unit) {
    Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
        color = tint, modifier = Modifier.clip(RoundedCornerShape(999.dp))
            .background(Color(0x08FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp))
}

@Composable
fun DualDbfsMeter(dbL: Float, dbR: Float, modifier: Modifier = Modifier) {
    fun norm(db: Float) = ((db + 60f) / 60f).coerceIn(0f, 1f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(dbL, dbR).forEach { db ->
            Box(Modifier.width(110.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x0DFFFFFF))) {
                Box(Modifier.width((norm(db) * 110).dp).fillMaxHeight()
                    .background(if (norm(db) > 0.92f) Color(0xFFF43F5E) else Color(0xFF10B981)))
            }
        }
        Row(Modifier.width(110.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("dBFS", "-40", "-30", "-20", "-8", "0").forEach {
                Text(it, fontSize = 6.5.sp, color = RigColors.InkFaint, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
