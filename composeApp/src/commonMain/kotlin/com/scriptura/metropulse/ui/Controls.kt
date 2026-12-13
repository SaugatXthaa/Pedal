package com.scriptura.metropulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.MetroPalette

val SheetEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/* clickable without the Material ripple — the web app has no press bounce,
 * so taps select instantly with no visual pumping */
fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier = composed {
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
}

/* ── bottom sheet host (CLICK SOUND / TIME SIGNATURE / VOLUME) ────────────── */

@Composable
fun SheetHost(open: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = slideInVertically(tween(300, easing = SheetEasing)) { it },
        exit = slideOutVertically(tween(300, easing = SheetEasing)) { it },
    ) { content() }
}

@Composable
fun SheetTitle(text: String, palette: MetroPalette) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
        textAlign = TextAlign.Center,
        style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.5.sp.trackedFor(text), color = palette.dim),
    )
}

@Composable
fun ConfirmButton(text: String, palette: MetroPalette, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .height(50.dp)
            .clip(RoundedCornerShape(50))
            .border(1.5.dp, palette.faint, RoundedCornerShape(50))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp.trackedFor(text), color = palette.ink))
    }
}

/* ── vertical EQ slider (Modify Sound) — accent fill from centre ─────────── */

@Composable
fun VerticalEqSlider(
    value: Double,
    min: Double,
    max: Double,
    palette: MetroPalette,
    modifier: Modifier = Modifier,
    onChange: (Double) -> Unit,
) {
    val p = ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    val c = ((0.0 - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    val lo = minOf(p, c)
    val hi = maxOf(p, c)
    Box(
        modifier
            .pointerInput(min, max) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val t = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                    onChange(min + t * (max - min))
                }
            }
            .pointerInput(min, max) {
                detectTapGestures { pos ->
                    val t = 1f - (pos.y / size.height).coerceIn(0f, 1f)
                    onChange(min + t * (max - min))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 30.dp, height = 220.dp)) {
            val cx = size.width / 2
            val h = size.height
            val strokeW = 1.5.dp.toPx()
            // full track
            drawLine(palette.faint, Offset(cx, 0f), Offset(cx, h), strokeW)
            // accent fill between centre and current position
            drawLine(palette.acc, Offset(cx, (1f - hi) * h), Offset(cx, (1f - lo) * h), strokeW)
            // neumorphic thumb capsule
            val thumbW = 24.dp.toPx()
            val thumbH = 38.dp.toPx()
            val y = p * (h - thumbH)
            drawRoundRect(
                Brush.verticalGradient(listOf(palette.knobHi, palette.knobLo)),
                topLeft = Offset(cx - thumbW / 2, y),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
            drawRoundRect(
                Color.Black.copy(alpha = 0.08f),
                topLeft = Offset(cx - thumbW / 2, y),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(1.dp.toPx()),
            )
        }
    }
}

/* ── toggle switch (OFF/ON, ACCENT FIRST BEAT) ─────────────────────── */

@Composable
fun ToggleSwitch(on: Boolean, accent: Color, faint: Color, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    Box(
        modifier
            .width(52.dp)
            .height(26.dp)
            .clip(CircleShape)
            .background(if (on) accent else faint)
            .clickable { onToggle() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .padding(start = if (on) 29.dp else 3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/* ── pill chip (COLD BLUES / METAL, DARK / LIGHT) ───────────────────────── */

@Composable
fun MPPillChip(
    text: String,
    selected: Boolean,
    palette: MetroPalette,
    dot: Color? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .height(if (dot != null) 44.dp else 40.dp)
            .clip(RoundedCornerShape(50))
            .border(1.5.dp, if (selected) palette.acc else palette.faint, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
            Box(Modifier.width(8.dp))
        }
        Text(
            text,
            style = TextStyle(
                fontSize = if (dot != null) 10.5.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (if (dot != null) 1.6.sp else 2.sp).trackedFor(text),
                color = if (selected) palette.acc else palette.ink,
            ),
        )
    }
}

/* ── simple numeric stepper used by BPM +/- ───────── */

@Composable
fun StepButton(symbol: String, palette: MetroPalette, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 44.dp, height = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Light, color = palette.dim))
    }
}
