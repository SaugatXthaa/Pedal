package com.scriptura.metropulse.ui.visualizer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.ScBody
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/* VerticalFretboardCanvas — the rosewood neck, drawn 100% natively in
 * Compose (zero WebView, zero bitmaps):
 *
 *   ┌─44dp─┬────────── neck ──────────┐
 *   │      │  ●  ●  ●  ●  ●  ●   ← open-note chips (fret 0)
 *   │      │  ▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬   ← bone nut
 *   │  1   │  ||    ||    ||    ||   ← fret wires + strings
 *   │  2   │  (A)   (C)    (E)       ← glowing markers
 *
 *  • the neck scrolls vertically and pinches to zoom (frets 0..24)
 *  • markers: Layer A cyan / Layer B magenta / split half-half on overlap,
 *    target notes gold, roots bigger with a double halo
 *  • live mic: pulsing white ring around every position that matches the
 *    detected pitch (cyan tint inside ±6 cents)
 *  • the left gutter holds fret numbers — sparse (3 5 7 9 12 15 …) when
 *    zoomed out, every fret when zoomed in
 *  • left-handed mode mirrors BOTH the drawing and the tap hit-math
 */

/** one live-mic detection frame (screen clears it after a short hold) */
data class VizLive(
    val midi: Int,
    val cents: Double,
)

private class Geom(
    val model: VizModel,
    val w: Float,
    val h: Float,
    val chipH: Float,
    val fretBase: Float,
    val zoom: Float,
) {
    val strings: Int = model.openMidis.size
    val gutter: Float = chipH
    val neckW: Float = (w - gutter).coerceAtLeast(0f)
    val stringPitch: Float = if (strings > 0) neckW / strings else 0f
    val fretH: Float = fretBase * zoom

    fun stringX(s: Int): Float {
        val slot = if (model.leftHanded) strings - 1 - s else s
        return gutter + (slot + 0.5f) * stringPitch
    }

    fun wireY(fret: Int): Float = chipH + fret * fretH

    fun contentH(): Float = chipH + (25) * fretH

    fun clampScroll(v: Float): Float = v.coerceIn(0f, max(0f, contentH() - h))

    fun markerR(isRoot: Boolean): Float =
        ((if (isRoot) fretH * 0.42f else fretH * 0.335f))
            .coerceIn(chipH * 0.14f, stringPitch * 0.44f)

    fun chipR(): Float = (chipH * 0.28f).coerceAtMost(stringPitch * 0.40f)
}

@Composable
fun VerticalFretboardCanvas(
    model: VizModel,
    live: VizLive?,
    modifier: Modifier = Modifier,
    onNoteTap: (Int, Int) -> Unit = { _, _ -> },
    onPositionTap: (Int, Int) -> Unit = { _, _ -> },
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()

    val strings = model.openMidis.size
    val frets = 24

    var scroll by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var sizeW by remember { mutableIntStateOf(0) }
    var sizeH by remember { mutableIntStateOf(0) }

    val chipHp = with(density) { 44.dp.toPx() }
    val fretBaseHp = with(density) { 34.dp.toPx() }

    fun geom(w: Float, h: Float) = Geom(model, w, h, chipHp, fretBaseHp, zoom)

    /* follow the selected box: bring its window into view */
    LaunchedEffect(model.boxIdxA, model.rootA, model.scaleIdxA, model.tuning.id, sizeH) {
        val window = model.boxWindowA
        if (window != null && sizeH > 0 && sizeW > 0) {
            val g = geom(sizeW.toFloat(), sizeH.toFloat())
            val target = g.wireY(window.first) - (g.h - g.chipH) / 3f
            scroll = g.clampScroll(target)
        }
    }

    val pulse = rememberInfiniteTransition(label = "vizPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
        label = "vizPulseF",
    )

    Canvas(
        modifier = modifier
            .onSizeChanged { sizeW = it.width; sizeH = it.height }
            .pointerInput(strings, model.drawer, model.analyzerNotes) {
                detectTapGestures { pos ->
                    val g = geom(size.width.toFloat(), size.height.toFloat())
                    if (model.drawer == 'A') {
                        // analyzer mode: tap any neck slot to finger it — the
                        // string is the NEAREST string line (mirrors with the
                        // left-handed flip since stringX does the mirroring)
                        val s = (0 until g.strings).minByOrNull {
                            kotlin.math.abs(g.stringX(it) - pos.x)
                        } ?: 0
                        val yy = pos.y + scroll
                        val fret = ((yy - g.chipH) / g.fretH).toInt() + 1
                        val f = if (pos.y < g.chipH) 0 else fret
                        if (f in 0..frets) onPositionTap(s, f)
                    } else {
                        val hit = nearestMarker(g, pos.x, pos.y, scroll, frets)
                        if (hit != null) onNoteTap(hit.first, hit.second)
                    }
                }
            }
            .pointerInput(strings) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    val g = geom(size.width.toFloat(), size.height.toFloat())
                    val oldFretH = g.fretH
                    zoom = (zoom * gestureZoom).coerceIn(0.7f, 2.6f)
                    val newFretH = g.fretH
                    // keep the fret under the pinch centroid anchored
                    val fretUnder = (centroid.y + scroll - g.chipH) / oldFretH
                    scroll = g.clampScroll(g.chipH + fretUnder * newFretH - centroid.y)
                    if (abs(gestureZoom - 1f) < 0.001f) {
                        scroll = g.clampScroll(scroll + pan.y)
                    }
                }
            },
    ) {
        val g = geom(size.width.toFloat(), size.height.toFloat())
        drawNeck(g, model, frets, scroll, measurer)
        drawChips(g, model, live, pulse.value, scroll, measurer)
        drawNeckMarkers(g, model, frets, live, pulse.value, scroll, measurer)
    }
}

/** nearest fret-0 chip or neck marker within tap radius (screen coords) */
private fun nearestMarker(
    g: Geom,
    x: Float,
    y: Float,
    scroll: Float,
    frets: Int,
): Pair<Int, Int>? {
    var best: Pair<Int, Int>? = null
    var bestD = Float.MAX_VALUE
    for (s in 0 until g.strings) {
        for (f in 0..frets) {
            val cy = if (f == 0) g.chipH / 2f else g.chipH + (f - 0.5f) * g.fretH - scroll
            if (cy < -g.fretH || cy > g.h + g.fretH) continue
            val dx = g.stringX(s) - x
            val dy = cy - y
            val d = dx * dx + dy * dy
            val r = (if (f == 0) g.chipR() else g.markerR(false)) * 1.8f
            if (d <= r * r && d < bestD) { bestD = d; best = s to f }
        }
    }
    return best
}

/* ─────────────────────────── neck drawing ─────────────────────────── */

private fun DrawScope.drawNeck(
    g: Geom,
    model: VizModel,
    frets: Int,
    scroll: Float,
    measurer: TextMeasurer,
) {
    drawRect(Color(VizColors.BG), size = size)

    // rosewood neck (virtual, translated by scroll)
    val neckTop = g.chipH - scroll
    val neckH = (frets + 1) * g.fretH
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(VizColors.WOOD_TOP), Color(VizColors.WOOD_BOT)),
            startY = max(neckTop, 0f),
            endY = max(neckTop + neckH, neckTop + 1f),
        ),
        topLeft = Offset(g.gutter, neckTop),
        size = Size(g.neckW, neckH),
    )

    // pearl inlays — single 3 5 7 9 15 17 19 21 · double 12 24
    val inlayR = (g.fretH * 0.09f).coerceAtLeast(2f)
    val midX = g.gutter + g.neckW / 2f
    val qA = g.gutter + g.neckW * 0.32f
    val qB = g.gutter + g.neckW * 0.68f
    for (f in 1..frets) {
        val y = g.wireY(f) - g.fretH / 2f - scroll
        if (y < -inlayR || y > size.height + inlayR) continue
        when {
            f == 12 || f == 24 -> {
                drawCircle(Color(VizColors.INLAY), inlayR, Offset(qA, y))
                drawCircle(Color(VizColors.INLAY), inlayR, Offset(qB, y))
            }
            f == 3 || f == 5 || f == 7 || f == 9 ||
                f == 15 || f == 17 || f == 19 || f == 21 ->
                drawCircle(Color(VizColors.INLAY), inlayR, Offset(midX, y))
        }
    }

    // fret wires + bone nut
    for (f in 0..frets) {
        val y = g.wireY(f) - scroll
        if (y < -6 || y > size.height + 6) continue
        if (f == 0) {
            drawRect(
                Color(VizColors.NUT),
                topLeft = Offset(g.gutter, y),
                size = Size(g.neckW, g.fretH * 0.16f),
            )
        } else {
            drawLine(
                Color(VizColors.FRETS),
                Offset(g.gutter, y),
                Offset(g.gutter + g.neckW, y),
                strokeWidth = (g.fretH * 0.055f).coerceAtLeast(2f),
            )
        }
    }

    // strings — 2.6dp low → 1.1dp high
    for (s in 0 until g.strings) {
        val x = g.stringX(s)
        val width = (2.6f - 1.5f * s / max(1, g.strings - 1)) *
            (g.neckW / 700f).coerceIn(1.0f, 2.4f)
        drawLine(
            Color(VizColors.STRINGS),
            Offset(x, max(g.chipH - scroll, 0f)),
            Offset(x, min(g.chipH + neckH - scroll, size.height.toFloat())),
            strokeWidth = width,
        )
    }

    // fret numbers — sparse when zoomed out, every fret when zoomed in
    val showAll = g.fretH >= g.chipH * 0.92f
    val numStyle = TextStyle(
        fontFamily = ScBody,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        color = Color(VizColors.FRET_NUM),
    )
    for (f in 1..frets) {
        val y = g.wireY(f) - g.fretH / 2f - scroll
        if (y < -24 || y > size.height + 24) continue
        if (!showAll && f != 3 && f != 5 && f != 7 && f != 9 && f != 12 &&
            f != 15 && f != 17 && f != 19 && f != 21 && f != 24
        ) continue
        val layout = measurer.measure("$f", numStyle, maxLines = 1)
        drawText(
            layout,
            topLeft = Offset(
                (g.gutter - layout.size.width) / 2f,
                y - layout.size.height / 2f,
            ),
        )
    }
}

/* ─────────────────────── open-note chips (fret 0) ─────────────────── */

private fun DrawScope.drawChips(
    g: Geom,
    model: VizModel,
    live: VizLive?,
    pulse: Float,
    scroll: Float,
    measurer: TextMeasurer,
) {
    val classesA = model.layerAClasses()
    val classesB = model.layerBClasses()
    val targets = model.targetClassesA
    val r = g.chipR()
    val style = TextStyle(
        fontFamily = ScBody,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        color = Color(VizColors.LABEL),
    )
    for (s in 0 until g.strings) {
        val midi = model.midiAt(s, 0) ?: continue
        val pc = midi % 12
        val x = g.stringX(s)
        val y = g.chipH / 2f
        val inA = model.layerAOn && pc in classesA
        val inB = model.layerBOn && pc in classesB
        val isTarget = model.layerAOn && model.viewA == VizViewMode.SCALE && pc in targets
        val isRoot = model.layerAOn && pc == model.rootA

        val body = when {
            isTarget -> Color(VizColors.TARGET)
            inA && inB -> null                       // split
            inA -> Color(VizColors.LAYER_A)
            inB -> Color(VizColors.LAYER_B)
            else -> Color(VizColors.STRINGS)         // neutral open-note chip
        }
        // halo
        if (isRoot) {
            drawCircle(Color(VizColors.LAYER_A).copy(alpha = 0.26f), r * 1.35f, Offset(x, y))
            drawCircle(Color(VizColors.LAYER_A).copy(alpha = 0.14f), r * 1.75f, Offset(x, y))
        } else if (inA || inB) {
            drawCircle(
                (if (inB && !inA) Color(VizColors.LAYER_B) else Color(VizColors.LAYER_A)).copy(alpha = 0.22f),
                r * 1.4f, Offset(x, y),
            )
        }
        when {
            inA && inB -> {
                drawArc(Color(VizColors.LAYER_A), 90f, 180f, true, Offset(x - r, y - r), Size(r * 2, r * 2))
                drawArc(Color(VizColors.LAYER_B), -90f, 180f, true, Offset(x - r, y - r), Size(r * 2, r * 2))
            }
            body != null -> drawCircle(body, r, Offset(x, y))
        }

        val layout = measurer.measure(model.spellMidi(midi), style, maxLines = 1)
        drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))

        drawLiveRing(g, s, 0, midi, live, pulse, r, scroll)
    }
}

/* ────────────────────────── neck markers ──────────────────────────── */

private fun DrawScope.drawNeckMarkers(
    g: Geom,
    model: VizModel,
    frets: Int,
    live: VizLive?,
    pulse: Float,
    scroll: Float,
    measurer: TextMeasurer,
) {
    val gridA = if (model.layerAOn) model.gridA(g.strings, frets) else null
    val gridB = if (model.layerBOn) model.gridB(g.strings, frets) else null
    if (gridA == null && gridB == null && model.analyzerNotes.isEmpty()) return
    val targets = model.targetClassesA
    val classesA = model.layerAClasses()
    val classesB = model.layerBClasses()

    val labelNotes = TextStyle(
        fontFamily = ScBody,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        color = Color(VizColors.LABEL),
    )
    val labelRoot = TextStyle(
        fontFamily = ScBody,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        color = Color(VizColors.LABEL),
    )

    /* pass 1 — halos (bigger first so small halos layer on top) */
    for (s in 0 until g.strings) {
        for (f in 1..frets) {
            val midi = model.midiAt(s, f) ?: continue
            val pc = midi % 12
            val inA = gridA?.get(s)?.get(f) == true
            val inB = gridB?.get(s)?.get(f) == true
            if (!inA && !inB) continue
            val y = g.chipH + (f - 0.5f) * g.fretH - scroll
            if (y < -60 || y > size.height + 60) continue
            val x = g.stringX(s)
            val isRoot = pc == model.rootA || pc == model.rootB
            val r = g.markerR(isRoot)
            when {
                isRoot -> {
                    val c = if (pc == model.rootA) Color(VizColors.LAYER_A) else Color(VizColors.LAYER_B)
                    drawCircle(c.copy(alpha = 0.26f), r * 1.35f, Offset(x, y))
                    drawCircle(c.copy(alpha = 0.14f), r * 1.75f, Offset(x, y))
                }
                else -> {
                    val c = if (inB && !inA) Color(VizColors.LAYER_B) else Color(VizColors.LAYER_A)
                    drawCircle(c.copy(alpha = 0.22f), r * 1.4f, Offset(x, y))
                }
            }
        }
    }

    /* pass 2 — bodies + labels */
    for (s in 0 until g.strings) {
        for (f in 1..frets) {
            val midi = model.midiAt(s, f) ?: continue
            val pc = midi % 12
            val inA = gridA?.get(s)?.get(f) == true
            val inB = gridB?.get(s)?.get(f) == true
            if (!inA && !inB) continue
            val y = g.chipH + (f - 0.5f) * g.fretH - scroll
            if (y < -60 || y > size.height + 60) continue
            val x = g.stringX(s)
            val isRoot = pc == model.rootA || pc == model.rootB
            val r = g.markerR(isRoot)
            val isTarget = model.viewA == VizViewMode.SCALE && pc in targets

            when {
                inA && inB -> {
                    drawArc(Color(VizColors.LAYER_A), 90f, 180f, true, Offset(x - r, y - r), Size(r * 2, r * 2))
                    drawArc(Color(VizColors.LAYER_B), -90f, 180f, true, Offset(x - r, y - r), Size(r * 2, r * 2))
                }
                isTarget && inA -> drawCircle(Color(VizColors.TARGET), r, Offset(x, y))
                inA -> drawCircle(Color(VizColors.LAYER_A), r, Offset(x, y))
                else -> drawCircle(Color(VizColors.LAYER_B), r, Offset(x, y))
            }

            if (model.display != VizDisplay.CLEAN) {
                val label = when {
                    model.display == VizDisplay.NOTES || inB -> model.spellMidi(midi)
                    else -> com.scriptura.metropulse.ui.visualizer.degreeLabel(
                        (midi - model.rootA).mod(12),
                    )
                }
                val style = if (isRoot) labelRoot else labelNotes
                val layout = measurer.measure(label, style, maxLines = 1)
                drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))
            }

            drawLiveRing(g, s, f, midi, live, pulse, r, scroll)
        }
    }

    /* analyzer fingering — hollow gold circles */
    for ((s, f) in model.analyzerNotes) {
        if (s < 0 || s >= g.strings || f < 0 || f > frets) continue
        val x = g.stringX(s)
        val y = if (f == 0) g.chipH / 2f else g.chipH + (f - 0.5f) * g.fretH - scroll
        if (y < -60 || y > size.height + 60) continue
        val r = if (f == 0) g.chipR() else g.markerR(false)
        drawCircle(Color(VizColors.TARGET), r, Offset(x, y), style = Stroke(width = 3f))
        drawCircle(Color(VizColors.TARGET).copy(alpha = 0.18f), r * 1.5f, Offset(x, y))
    }
}

/* ─────────────────────── live-mic detection rings ─────────────────── */

private fun DrawScope.drawLiveRing(
    g: Geom,
    s: Int,
    f: Int,
    midi: Int,
    live: VizLive?,
    pulse: Float,
    bodyR: Float,
    scroll: Float,
) {
    val l = live ?: return
    if (l.midi != midi) return
    val x = g.stringX(s)
    val y = if (f == 0) g.chipH / 2f else g.chipH + (f - 0.5f) * g.fretH - scroll
    val color = if (abs(l.cents) <= 6.0) Color(VizColors.LIVE_TINT) else Color(VizColors.LIVE)
    val r = bodyR * (1.35f + 0.55f * pulse)
    drawCircle(
        color.copy(alpha = (1f - pulse) * 0.9f), r, Offset(x, y),
        style = Stroke(width = 2.4f + 1.2f * (1f - pulse)),
    )
}
