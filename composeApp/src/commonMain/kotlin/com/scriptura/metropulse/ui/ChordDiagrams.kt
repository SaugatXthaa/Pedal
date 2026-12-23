package com.scriptura.metropulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.chords.FretVoicing
import com.scriptura.metropulse.chords.PianoVoicingData
import kotlin.math.abs
import kotlin.math.ceil

/* Exact chord-diagram artwork — a 1:1 port of the chord-diagrams.zip
 * library's Fretboard.tsx and PianoDiagram.tsx (user: "fully remove the
 * existing chords diagram for all instruments and use this chords diagram").
 * All geometry below is in the library's SVG units; the renderers scale them
 * to the canvas pixel size, so the proportions match the reference exactly:
 *
 *   fretboard — grey rounded board with a vertical gradient, 4 fret rows,
 *   white nut at position 1, EVERY visible fret row numbered at the left,
 *   strings thick→thin, muted strings replaced by a translucent red band
 *   with an "x" above, open strings marked "o", finger-coloured dots
 *   (1 amber #F2AC4C · 2 magenta #CC57D9 · 3 blue #4EA9E3 · 4 coral #EE8052),
 *   amber barre covering the dots under it;
 *
 *   piano — window starts on a C and widens for big chords (min 12 white
 *   keys), blue pressed keys with the ♯ note names on them, navy degree
 *   badges ("1", "♭3", "5", …) on pressed keys, light badge inside pressed
 *   black keys. */

/* ── fretboard (Fretboard.tsx constants) ─────────────────────────────────── */
private const val FB_ROW = 87f
private const val FB_ROWS = 4
private const val FB_DOT_R = 12.5f
private const val FB_TOP = 46f
private const val FB_PAD = 16f
private const val FB_NUT_H = 16f
private const val FB_BX = 52f    // left margin (fret-number gutter)
private const val FB_RIGHT = 12f // right margin

private val FB_BG = Color(0xFF1C1D1F)
private val FB_WIRE = Color(0xFF5B5A4C)
private val FB_WIRE_DARK = Color(0xFF3B3B34)
private val FB_STRING = Color(0xFFB3B3B3)
private val FB_LABEL = Color(0xFFB3B3B3)
private val FB_BOARD_TOP = Color(0xFF4D4D4D)
private val FB_BOARD_MID = Color(0xFF434343)
private val FB_BOARD_BOT = Color(0xFF3A3A3A)
private val FB_STRIP = Color(0xFF333333)
private val FB_MUTE = Color(0x66CC3333) // #cc3333 @ 0.4
private val FB_MARK = Color(0xFFFFFFFF)

/** Finger colours (index = finger 1–4; 0 = fallback). Exact library values. */
private val FINGER_COLORS = listOf(
    Color(0xFFD9D9D9), // 0 — unused fallback
    Color(0xFFF2AC4C), // 1 amber
    Color(0xFFCC57D9), // 2 magenta
    Color(0xFF4EA9E3), // 3 blue
    Color(0xFFEE8052), // 4 coral
)

/** left→right string thickness (svg units): thick → thin, like the reference. */
private fun stringWidths(instId: String): List<Float> = when (instId) {
    "guitar" -> listOf(8f, 8f, 7f, 6.5f, 5f, 4f)
    "bass" -> listOf(10f, 9f, 8f, 7f)
    else -> listOf(5f, 4.5f, 4f, 4f) // ukulele
}

@Composable
internal fun ScFretboardDiagram(
    voicing: FretVoicing,
    instId: String,
    modifier: Modifier = Modifier,
    scale: Float = 0.85f, // dp per svg unit (the reference display size is 0.85)
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val n = voicing.frets.size
    val S = if (n >= 6) 44f else 56f
    val bw = (n - 1) * S + 2 * FB_PAD
    val W = FB_BX + bw + FB_RIGHT
    val H = FB_TOP + FB_ROWS * FB_ROW + 12f
    val K = scale

    Canvas(
        modifier
            .size((W * K).dp, (H * K).dp)
    ) {
        val u = size.width / W // px per svg unit

        fun ts(pxUnits: Float, color: Color, bold: Boolean = false): TextStyle {
            val px = pxUnits * u
            return TextStyle(
                fontSize = (px / density.fontScale / density.density).sp,
                fontWeight = if (bold) FontWeight.Bold else null,
                color = color,
            )
        }
        fun textCentered(s: String, style: TextStyle, cx: Float, cy: Float) {
            val l = measurer.measure(s, style)
            drawText(l, topLeft = Offset(cx * u - l.size.width / 2f, cy * u - l.size.height / 2f))
        }
        fun textRight(s: String, style: TextStyle, right: Float, cy: Float) {
            val l = measurer.measure(s, style)
            drawText(l, topLeft = Offset(right * u - l.size.width, cy * u - l.size.height / 2f))
        }

        val frets = voicing.frets
        val fingers = voicing.fingers
        val pos = voicing.position.coerceAtLeast(1)
        val sx = { i: Int -> FB_BX + FB_PAD + i * S }
        val rowCy = { fret: Int -> FB_TOP + (fret - pos) * FB_ROW + FB_ROW / 2 }

        // backdrop (the svg's background)
        drawRect(FB_BG, size = size)

        // board: gradient fill + bottom strip, clipped to the rounded board
        val boardPath = Path().apply {
            addRoundRect(
                RoundRect(
                    FB_BX * u, FB_TOP * u, (FB_BX + bw) * u, (FB_TOP + FB_ROWS * FB_ROW) * u,
                    cornerRadius = CornerRadius(10f * u, 10f * u),
                )
            )
        }
        drawContext.canvas.save()
        drawContext.canvas.clipPath(boardPath)
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to FB_BOARD_TOP, 0.95f to FB_BOARD_MID, 1f to FB_BOARD_BOT,
                startY = FB_TOP * u, endY = (FB_TOP + FB_ROWS * FB_ROW) * u,
            ),
            topLeft = Offset(FB_BX * u, FB_TOP * u),
            size = Size(bw * u, FB_ROWS * FB_ROW * u),
            cornerRadius = CornerRadius(10f * u, 10f * u),
        )
        drawRect(
            FB_STRIP,
            topLeft = Offset(FB_BX * u, (FB_TOP + FB_ROWS * FB_ROW - 9) * u),
            size = Size(bw * u, 9 * u),
        )
        drawContext.canvas.restore()

        // fret wires (3 inner rows): light wire + dark shadow line under it
        for (k in 1..3) {
            val y = (FB_TOP + k * FB_ROW) * u
            drawLine(FB_WIRE, Offset(FB_BX * u, y), Offset((FB_BX + bw) * u, y), 2.5f * u, StrokeCap.Butt)
            drawLine(FB_WIRE_DARK, Offset(FB_BX * u, y + 2 * u), Offset((FB_BX + bw) * u, y + 2 * u), 1f * u, StrokeCap.Butt)
        }

        // strings — muted strings are REPLACED by the red band below
        val widths = stringWidths(instId)
        for (i in 0 until n) {
            if (frets[i] < 0) continue
            val x = sx(i) * u
            drawLine(FB_STRING, Offset(x, FB_TOP * u), Offset(x, (FB_TOP + FB_ROWS * FB_ROW) * u), (widths[i] ?: 5f) * u, StrokeCap.Butt)
        }

        // fret numbers: every visible row, plain grey
        for (r in 0 until FB_ROWS) {
            textRight(
                (pos + r).toString(),
                ts(24f, FB_LABEL),
                right = FB_BX - 14f,
                cy = FB_TOP + r * FB_ROW + FB_ROW / 2 + 8f - 24f * 0.3f, // svg baseline y → centre
            )
        }

        // nut (only when the first fret is visible)
        if (pos == 1) {
            drawRoundRect(
                Color(0xFFFFFFFF),
                topLeft = Offset((FB_BX + 6) * u, FB_TOP * u),
                size = Size((bw - 12) * u, FB_NUT_H * u),
                cornerRadius = CornerRadius(8f * u, 8f * u),
            )
        }

        // muted strings: translucent red band over the board + x above
        for (i in 0 until n) {
            if (frets[i] >= 0) continue
            drawRect(
                FB_MUTE,
                topLeft = Offset((sx(i) - 9) * u, FB_TOP * u),
                size = Size(18 * u, FB_ROWS * FB_ROW * u),
            )
            textCentered("x", ts(24f, FB_MARK), sx(i), FB_TOP - 33f)
        }

        // open strings: o above
        for (i in 0 until n) {
            if (frets[i] != 0) continue
            textCentered("o", ts(24f, FB_MARK), sx(i), FB_TOP - 33f)
        }

        // finger dots, coloured by finger (a barre covers any dots under it)
        for (i in 0 until n) {
            val f = frets[i]
            if (f <= 0) continue
            val fing = fingers.getOrNull(i) ?: 0
            val color = FINGER_COLORS[fing.coerceIn(0, 4)]
            drawCircle(color, FB_DOT_R * u, Offset(sx(i) * u, rowCy(f) * u))
        }

        // barre (painted after the dots, exactly like the svg)
        voicing.barre?.let { barre ->
            val xa = sx(barre.fromString.coerceIn(0, n - 1))
            val xb = sx(barre.toString.coerceIn(0, n - 1))
            val y = rowCy(barre.fret)
            drawRoundRect(
                FINGER_COLORS[1],
                topLeft = Offset((minOf(xa, xb) - FB_DOT_R) * u, (y - FB_DOT_R) * u),
                size = Size((abs(xb - xa) + 2 * FB_DOT_R) * u, (2 * FB_DOT_R) * u),
                cornerRadius = CornerRadius(FB_DOT_R * u, FB_DOT_R * u),
            )
        }
    }
}

/* ── piano (PianoDiagram.tsx constants) ──────────────────────────────────── */
private const val PK_KW = 90f   // white key width
private const val PK_WH = 440f  // white key height
private const val PK_BW = 52f   // black key width
private const val PK_BH = 268f  // black key height
private const val PK_TOP = 14f
private const val PK_M = 14f

private val PK_BLUE = Color(0xFF4A90D2)
private val PK_BLUE_EDGE = Color(0xFF3A76AD)
private val PK_NAVY = Color(0xFF0B1825)
private val PK_NAMES = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
private val PK_WHITE_INDEX = listOf(0, -1, 1, -1, 2, 3, -1, 4, -1, 5, -1, 6)
private val PK_INK = Color(0xFF333333)
private val PK_EDGE = Color(0xFFCFCFCF)
private val PK_BADGE = Color(0xFFF5F5F5)
private val PK_DARK_INK = Color(0xFF111111)

/** Index of the white key at or below [midi], counted from the C at startC. */
private fun whiteIdx(midi: Int, startC: Int): Int {
    val pc = midi % 12
    val wi = PK_WHITE_INDEX[pc]
    val below = if (wi >= 0) wi else PK_WHITE_INDEX[pc - 1]
    return (midi / 12 - startC / 12) * 7 + below
}

/** White key with rounded bottom corners (the svg whitePath). */
private fun roundedBottomPath(x: Float, y: Float, w: Float, h: Float, r: Float, u: Float): Path = Path().apply {
    moveTo(x * u, y * u)
    lineTo((x + w) * u, y * u)
    lineTo((x + w) * u, (y + h - r) * u)
    arcTo(Rect((x + w - 2 * r) * u, (y + h - 2 * r) * u, (x + w) * u, (y + h) * u), 0f, 90f, false)
    lineTo((x + r) * u, (y + h) * u)
    arcTo(Rect(x * u, (y + h - 2 * r) * u, (x + 2 * r) * u, (y + h) * u), 90f, 90f, false)
    close()
}

@Composable
internal fun ScPianoDiagram(voicing: PianoVoicingData, modifier: Modifier = Modifier, displayW: Float = 332f) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val lo = voicing.notes.minOrNull() ?: return
    val hi = voicing.notes.maxOrNull() ?: return
    val startC = lo / 12 * 12 // window starts on a C, like the reference
    val nWhite = maxOf(12, whiteIdx(hi, startC) + 2)
    val W = nWhite * PK_KW + 2 * PK_M
    val H = PK_TOP + PK_WH + PK_M
    // fixed display width — wide chords shrink the scale, height follows
    val K = displayW / W

    Canvas(modifier.size(displayW.dp, (H * K).dp)) {
        val u = size.width / W

        fun ts(pxUnits: Float, color: Color, bold: Boolean = false): TextStyle {
            val px = pxUnits * u
            return TextStyle(
                fontSize = (px / density.fontScale / density.density).sp,
                fontWeight = if (bold) FontWeight.Bold else null,
                color = color,
            )
        }
        fun drawCentered(l: TextLayoutResult, cx: Float, baseline: Float) {
            val cy = baseline - l.size.height * 0.30f // svg baseline → box top
            drawText(l, topLeft = Offset(cx * u - l.size.width / 2f, cy * u))
        }

        val degreeOf = HashMap<Int, String>()
        voicing.notes.forEachIndexed { i, m -> degreeOf[m] = voicing.degrees.getOrNull(i).orEmpty() }
        val midiMax = startC + ceil(nWhite / 7.0).toInt() * 12

        // white keys
        for (m in startC until midiMax) {
            val pc = m % 12
            val wi = whiteIdx(m, startC)
            if (PK_WHITE_INDEX[pc] < 0) continue
            if (wi >= nWhite) continue
            val on = degreeOf.containsKey(m)
            val x = PK_M + wi * PK_KW
            val cx = x + PK_KW / 2
            val path = roundedBottomPath(x, PK_TOP, PK_KW, PK_WH, 10f, u)
            if (on) {
                drawPath(path, PK_BLUE)
                drawPath(
                    path, PK_BLUE_EDGE,
                    style = Stroke(2.5f * u),
                )
            } else {
                drawPath(
                    path,
                    Brush.verticalGradient(
                        0f to Color(0xFFFFFFFF), 0.7f to Color(0xFFFBFBFB), 1f to Color(0xFFEFEFEF),
                        startY = PK_TOP * u, endY = (PK_TOP + PK_WH) * u,
                    ),
                )
                drawPath(path, PK_EDGE, style = Stroke(2.5f * u))
            }
            val label = measurer.measure(PK_NAMES[pc], ts(28f, if (on) Color(0xFFFFFFFF) else PK_INK, bold = true))
            drawCentered(label, cx, PK_TOP + PK_WH - 24f)
            if (on) {
                // navy chord-degree badge ("1", "♭3", "5", "6" …)
                drawRoundRect(
                    PK_NAVY,
                    topLeft = Offset((cx - 27) * u, (PK_TOP + PK_WH - 122) * u),
                    size = Size(54 * u, 44 * u),
                    cornerRadius = CornerRadius(10 * u, 10 * u),
                )
                val deg = degreeOf[m].orEmpty()
                if (deg.isNotEmpty()) {
                    val dl = measurer.measure(deg, ts(27f, Color(0xFFFFFFFF), bold = true))
                    drawCentered(dl, cx, PK_TOP + PK_WH - 91f)
                }
            }
        }

        // black keys
        for (m in startC until midiMax) {
            val pc = m % 12
            if (PK_WHITE_INDEX[pc] >= 0) continue
            val wi = whiteIdx(m, startC)
            if (wi + 1 >= nWhite) continue
            val on = degreeOf.containsKey(m)
            val boundary = PK_M + (wi + 1) * PK_KW
            val x = boundary - PK_BW / 2
            val cx = x + PK_BW / 2
            val path = roundedBottomPath(x, PK_TOP, PK_BW, PK_BH, 9f, u)
            drawPath(
                path,
                Brush.horizontalGradient(
                    0f to Color(0xFF262626), 0.3f to Color(0xFF1A1A1A), 1f to Color(0xFF0A0A0A),
                    startX = x * u, endX = (x + PK_BW) * u,
                ),
            )
            drawPath(path, Color(0xFF000000), style = Stroke(3f * u))
            if (on) drawPath(roundedBottomPath(x + 9, PK_TOP, PK_BW - 18, PK_BH - 10, 5f, u), PK_BLUE)
            val label = measurer.measure(PK_NAMES[pc], ts(26f, Color(0xFFFFFFFF), bold = true))
            drawCentered(label, cx, PK_TOP + PK_BH - 38f)
            if (on) {
                drawRoundRect(
                    PK_BADGE,
                    topLeft = Offset((cx - 26) * u, (PK_TOP + PK_BH - 108) * u),
                    size = Size(52 * u, 38 * u),
                    cornerRadius = CornerRadius(9 * u, 9 * u),
                )
                drawRoundRect(
                    PK_EDGE,
                    topLeft = Offset((cx - 26) * u, (PK_TOP + PK_BH - 108) * u),
                    size = Size(52 * u, 38 * u),
                    cornerRadius = CornerRadius(9 * u, 9 * u),
                    style = Stroke(2f * u),
                )
                val deg = degreeOf[m].orEmpty()
                if (deg.isNotEmpty()) {
                    val dl = measurer.measure(deg, ts(26f, PK_DARK_INK, bold = true))
                    drawCentered(dl, cx, PK_TOP + PK_BH - 80f)
                }
            }
        }
    }
}
