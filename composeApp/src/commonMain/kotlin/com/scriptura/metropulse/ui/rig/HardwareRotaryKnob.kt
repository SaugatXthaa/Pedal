/* HardwareRotaryKnob.kt — PHOTOREAL precision rotary control (v3).
   Knurled metal skirt, glossy black cap, white pointer, engraved tick
   dial + drop shadow — same visual language as the canvas hardKnob on
   the 3D stage. Drag-to-turn, double-click reset, tap = MIDI learn,
   MIDI CC badge. Canvas-drawn, zero dependencies. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.MidiMappingEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun HardwareRotaryKnob(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    midiCC: Int? = null,
    onValue: (Float) -> Unit,
    onReset: () -> Unit,
    onArmMidiLearn: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    var dragFraction by remember(value) { mutableStateOf(fraction) }
    val ccBound = midiCC != null

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(52.dp)
                .pointerInput(range) {
                    detectVerticalDragGestures(
                        onDragStart = { dragFraction = fraction },
                        onVerticalDrag = { change, _ ->
                            val span = range.endInclusive - range.start
                            val next = (dragFraction - change.positionChange().y / 160f)
                                .coerceIn(0f, 1f)
                            dragFraction = next
                            onValue(range.start + span * next)
                            change.consume()
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { dragFraction = fraction; onReset() },
                        onTap = { onArmMidiLearn?.invoke() }
                    )
                }
        ) {
            val c = center
            val r = size.minDimension / 2f - 10.dp.toPx()
            /* contact shadow */
            drawOval(Color.Black.copy(alpha = 0.38f),
                topLeft = Offset(c.x - r * 0.98f, c.y + r * 0.26f), size = androidx.compose.ui.geometry.Size(r * 1.96f, r * 0.6f))
            /* dial ticks */
            val a0 = (-225f) * (PI.toFloat() / 180f)
            val sweep = 270f * (PI.toFloat() / 180f)
            for (i in 0..10) {
                val a = a0 + sweep * i / 10f
                drawLine(Color.White.copy(alpha = 0.30f),
                    Offset(c.x + cos(a) * r * 1.06f, c.y + sin(a) * r * 1.06f),
                    Offset(c.x + cos(a) * r * 1.18f, c.y + sin(a) * r * 1.18f),
                    strokeWidth = max(1f, r * 0.06f), cap = StrokeCap.Round)
            }
            /* knurled skirt */
            drawCircle(Brush.radialGradient(
                listOf(Color(0xFF3A414D), Color(0xFF1B202A), Color(0xFF0C0F15)),
                center = Offset(c.x - r * 0.3f, c.y - r * 0.34f), radius = r * 1.25f), radius = r, center = c)
            for (i in 0 until 32) {
                val a = i / 32f * 2f * PI.toFloat()
                val col = if (i % 2 == 0) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.30f)
                drawLine(col,
                    Offset(c.x + cos(a) * r * 0.82f, c.y + sin(a) * r * 0.82f),
                    Offset(c.x + cos(a) * r * 0.99f, c.y + sin(a) * r * 0.99f),
                    strokeWidth = max(1f, r * 0.08f))
            }
            drawCircle(Color(0x59000000), radius = r, center = c, style = Stroke(max(1f, r * 0.09f)))
            /* glossy cap */
            val capR = r * 0.74f
            drawCircle(Brush.radialGradient(
                listOf(Color(0xFF39414D), Color(0xFF1B202A), Color(0xFF0C0F15)),
                center = Offset(c.x - capR * 0.4f, c.y - capR * 0.45f), radius = capR * 1.35f),
                radius = capR, center = c)
            drawCircle(Color(0x30FFFFFF), radius = capR, center = c, style = Stroke(max(0.8f, r * 0.05f)))
            drawOval(Color.White.copy(alpha = 0.10f),
                topLeft = Offset(c.x - capR * 0.72f, c.y - capR * 0.86f),
                size = androidx.compose.ui.geometry.Size(capR * 1.1f, capR * 0.55f))
            /* accent value arc (subtle, matches the stage knobs' accent dot) */
            drawArc(accent.copy(alpha = 0.85f), -225f, 270f * dragFraction, false,
                topLeft = Offset(c.x - r, c.y - r),
                size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                style = Stroke(max(1.6f, r * 0.11f), cap = StrokeCap.Round))
            /* white pointer */
            val angle = a0 + sweep * dragFraction
            drawLine(Color(0xFFF3F6FA),
                Offset(c.x + cos(angle) * r * 0.14f, c.y + sin(angle) * r * 0.14f),
                Offset(c.x + cos(angle) * capR * 0.9f, c.y + sin(angle) * capR * 0.9f),
                strokeWidth = max(1.4f, r * 0.10f), cap = StrokeCap.Round)
            drawCircle(accent, radius = max(1.4f, r * 0.08f), center = c)
        }
        Text(label, fontSize = 8.sp, fontWeight = FontWeight.Bold,
            color = RigColors.InkDim, letterSpacing = 0.8.sp)
        if (ccBound) Text("CC$midiCC", fontSize = 7.sp, fontWeight = FontWeight.Bold,
            color = Color(0xFFA855F7))
    }
}
