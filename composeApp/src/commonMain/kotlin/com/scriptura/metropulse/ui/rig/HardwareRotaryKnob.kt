/* HardwareRotaryKnob.kt — precision rotary control with LED arc, drag-to-turn,
 * double-click reset and a MIDI CC badge. Canvas-drawn, no dependencies. */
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.MidiMappingEngine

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
            val stroke = 3.5.dp.toPx()
            val r = size.minDimension / 2 - stroke
            val c = center
            /* glass cap */
            drawCircle(Color(0xFF10141B), r * 0.62f, c)
            drawCircle(Color(0x1FFFFFFF), r * 0.62f, c, style = Stroke(1.dp.toPx()))
            /* track: 270° sweep, -135° start */
            val start = (-135f) * (Math.PI.toFloat() / 180f)
            val sweep = 270f * (Math.PI.toFloat() / 180f)
            drawArc(Color(0x14FFFFFF), start * 180f / Math.PI.toFloat(), 270f, false,
                topLeft = Offset(c.x - r, c.y - r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(accent, start * 180f / Math.PI.toFloat(), 270f * (dragFraction), false,
                topLeft = Offset(c.x - r, c.y - r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                style = Stroke(stroke, cap = StrokeCap.Round))
            /* pointer */
            val angle = (start + sweep * dragFraction)
            val tip = Offset(c.x + r * 0.62f * kotlin.math.cos(angle), c.y + r * 0.62f * kotlin.math.sin(angle))
            drawLine(accent, c + Offset(0f, -r * 0.10f), tip, 2.5.dp.toPx(), StrokeCap.Round)
        }
        Text(label, fontSize = 8.sp, fontWeight = FontWeight.Bold,
            color = RigColors.InkDim, letterSpacing = 0.8.sp)
        if (ccBound) Text("CC$midiCC", fontSize = 7.sp, fontWeight = FontWeight.Bold,
            color = Color(0xFFA855F7))
    }
}
