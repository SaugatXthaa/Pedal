package com.scriptura.metropulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.ui.scColors
import com.scriptura.metropulse.core.tunerColors
import com.scriptura.metropulse.core.instrument
import com.scriptura.metropulse.core.pegLayout
import com.scriptura.metropulse.core.prettyNote
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/* The tuner gauge panel + the guitar-heads section (no box outline) — the
 * exact same design as TunerView.jsx / IMG_5907. The heads section doubles as
 * its own full page (nothing re-mounts, nothing can flicker when switching). */

/* Visible-headstock unification (user: "make our guitar head image and side
 * strings label same to same level and same size for our all guitars, bass,
 * ukulele without breaking anything"). The web artworks carry large
 * TRANSPARENT margins, so scaling them by canvas size made their visible
 * headstocks render much smaller than the 6-string Gibson one. Every
 * instrument now renders its VISIBLE headstock at the same calibrated
 * 435dp height (the 6-string reference size, IMG_6254) — the canvas is
 * simply scaled by 1/visible-height-fraction so the labels keep sitting
 * exactly on the artwork's own tuner pegs. Values = visible height as a
 * fraction of the decoded artwork's full height (alpha-channel measured);
 * the Gibson guitar/bass artworks fill their canvas → default 1.0.
 *
 * The ukulele / 7-string / 12-string / bass-5 use the traced reference
 * headstock pack: tightly-cropped SVG renders that fill their canvas
 * edge-to-edge (visible fraction 1.0, no dead margins), so they need no
 * visible-fraction scaling and no side insets — the default 1.0 / 0.0 pair
 * applies to EVERY instrument now. */
private val ART_VIS_H: Map<String, Double> = emptyMap()

/* The calibrated side string-label size (dp) of the 6-string guitar tuner —
 * 435dp artwork × the 11.5% peg formula. EVERY instrument renders its labels
 * at this same size (user: "use the same strings label sizes as well like the
 * guitar tuner 6 strings head"), except where the artwork's own tuner pegs
 * sit closer together than the label, in which case the long-standing gap
 * guard shrinks it so labels never overlap each other (12-string). */
private const val REFERENCE_PEG_DP = 435.0 * 0.115

/* The calibrated VISIBLE-headstock height (dp) the FULL-PAGE heads mode
 * renders at (the 6-string reference size, IMG_6254). The INLINE tuner no
 * longer caps the artwork: the headstock fills the stage between the gauge
 * and the screen end (user: "remove the gap"), so this cap now applies to
 * the full-page mode only. */
private const val REFERENCE_VIS_H = 435.0

/* The little bit of distance the user wants between the tuner animations
 * (gauge) box and the headstock of the instruments whose head would
 * otherwise fill the whole stage — the 7-string and the 12-string touch the
 * gauge panel today (user: "fix and keep the little bit distance for guitar
 * tuner animations box and tuner head for 7 strings guitar and 12 strings
 * guitar … Only decrease little bit size"). The INLINE artwork is capped at
 * stage height MINUS this gap, which shrinks those two heads a few percent;
 * the bottom alignment is untouched (the artwork stays pinned to the screen
 * end) and the width-capped instruments (6-string, basses, ukulele) are
 * unaffected because their cap already sits below stage height. */
private const val INLINE_TOP_GAP_DP = 20.0

/* CROP-TO-VISIBLE artworks — none anymore. The old approach clipped and
 * offset the FULL 12-string canvas inside a visible-sized box at render time,
 * which on some devices produced the broken zoomed/side-cropped headstock the
 * user reported ("ours is fully messed up and broken"). The ukulele /
 * 7-string / 12-string now ship the traced reference headstock pack as
 * tightly-cropped base images (head_ukulele_base / head_electric7_base /
 * head_black12_base) that render through the EXACT same path as the 6-string
 * Gibson artworks: one box, one Image, no offsets, no clipping — the geometry
 * cannot drift anymore. */
private val CROP_TO_VISIBLE: Set<String> = emptySet()

/* Transparent side margins of each headstock artwork, (left, right) as
 * fractions of the image WIDTH. Every bundled artwork (Gibson guitar/bass
 * AND the traced reference pack incl. the new bass-5) is cropped to its
 * content — the labels sit the same 9dp from the visible headstock edge
 * with no inset anywhere. */
private val ART_SIDE_INSET: Map<String, Pair<Double, Double>> = emptyMap()

private const val GCX = 180.0
private const val GCY = 405.6

private fun gPol(a: Double, r: Double): Pair<Double, Double> {
    val rad = a * PI / 180.0
    return GCX + r * sin(rad) to GCY - r * cos(rad)
}

private fun gArcPath(a0: Double, a1: Double, r: Double, u: Float): Path {
    val steps = 24
    val p = Path()
    for (i in 0..steps) {
        val a = a0 + (a1 - a0) * i / steps
        val (x, y) = gPol(a, r)
        if (i == 0) p.moveTo(x.toFloat() * u, y.toFloat() * u) else p.lineTo(x.toFloat() * u, y.toFloat() * u)
    }
    return p
}

/* Per-tick gauge values passed through a stable MutableState holder — the
 * cached draw geometry below must NOT rebuild on every tuner tick (~15 Hz),
 * so the draw phase reads the current values from state instead of capturing
 * them in the cache-building lambda. */
private data class GaugeDyn(
    val cents: Int?,
    val inTune: Boolean,
    val off: Boolean,
    val freqText: String,
    val statusText: String,
    val statusFill: Color,
    val stringLabel: String,
)

@Composable
fun TunerGauge(
    cents: Int?,
    inTune: Boolean,
    off: Boolean,
    freqText: String,
    statusText: String,
    statusFill: Color,
    stringLabel: String,
) {
    val textMeasurer = rememberTextMeasurer()
    // the gauge is a black instrument display in BOTH themes (reference) —
    // its internal palette never changes, so the light table is pinned here
    // (pal "cold" explicit: the gauge internals are identical in every palette)
    val gc = tunerColors(false, pal = "cold")
    val dyn = remember { mutableStateOf(GaugeDyn(cents, inTune, off, freqText, statusText, statusFill, stringLabel)) }
    // publish after every successful composition — the draw phase reads the
    // state, so a new tick invalidates ONLY the draw, never the geometry cache
    SideEffect {
        dyn.value = GaugeDyn(cents, inTune, off, freqText, statusText, statusFill, stringLabel)
    }

    // Every static piece of the gauge (panel gradients, border, arc paths,
    // axis-label text layouts, needle dome path) is built ONCE per size and
    // only the needle + the three dynamic readouts redraw on each tuner tick
    // (~15 Hz). The old version re-allocated every gradient, path and layout
    // on every tick, which compounded with the glass frost pipeline into the
    // tuner-tab jank/freezing the user reported. The modifier itself is
    // remembered (stable captures only) so the cache truly persists across
    // recompositions and rebuilds ONLY when the size changes.
    val gaugeModifier = remember(textMeasurer, gc, dyn) {
        Modifier
            .fillMaxWidth()
            // user: "create a box a little bit bigger, same size like in the
            // reference image" — 174 → 190dp; the cached unit-space geometry
            // (360×174 units scaled by width) is untouched, so the needle,
            // arc and readout proportions stay exactly as calibrated
            .height(190.dp)
            .drawWithCache {
            val u = size.width / 360f

            // panel background + off/perfect tints (the gauge is a black
            // instrument display in BOTH themes — reference palette)
            val panelBrush = Brush.radialGradient(
                colors = listOf(Color(0xFF2A2E2C), Color(0xFF171A18), Color(0xFF0B0D0C)),
                center = Offset(size.width / 2, size.height * 0.18f),
                radius = size.width,
            )
            val offBrush = Brush.radialGradient(
                colors = listOf(Color(0xFF5C2A1C), Color(0xFF34190F), Color(0xFF120806)),
                center = Offset(size.width / 2, size.height * 0.18f),
                radius = size.width,
            )
            val inTuneBrush = Brush.radialGradient(
                colors = listOf(Color(0xFF3A6B4F), Color(0xFF224A31), Color(0xFF0D1B12)),
                center = Offset(size.width / 2, size.height * 0.18f),
                radius = size.width,
            )

            // -50..+50 labels riding above the arc
            val axisLayouts = listOf(-50, -25, 0, 25, 50).map { c ->
                val (x, y) = gPol((c / 50.0) * 22.0, 379.0)
                val txt = if (c > 0) "+$c" else "$c"
                val style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (c == 0) gc.labelBright else gc.labelDim,
                )
                val layout = textMeasurer.measure(txt, style)
                Triple(layout, x.toFloat() * u, (y.toFloat() + 4f) * u)
            }

            // tapered white arc (no ticks, no needle — reference design)
            val arcOuter = gArcPath(-28.5, 28.5, 340.0, u)
            val arcMid = gArcPath(-22.0, 22.0, 340.0, u)
            val arcInner = gArcPath(-15.0, 15.0, 340.0, u)
            val arcCore = gArcPath(-9.0, 9.0, 340.0, u)
            val glowArc = gArcPath(-7.5, 7.5, 340.0, u)
            val glowArcStrokeOuter = Stroke(5f * u, cap = StrokeCap.Round)
            val glowArcStrokeInner = Stroke(3f * u, cap = StrokeCap.Round)

            // needle dome group — both in-tune and off variants pre-built
            val glowCenter = Offset(180f * u, 64f * u)
            val domePath = Path().apply {
                moveTo(170.5f * u, 66f * u)
                cubicTo(170.5f * u, 58f * u, 174f * u, 52.5f * u, 180f * u, 52.5f * u)
                cubicTo(186f * u, 52.5f * u, 189.5f * u, 58f * u, 189.5f * u, 66f * u)
                close()
            }
            val domeBrushes = listOf(false, true).associateWith { inTuneV ->
                Brush.verticalGradient(
                    listOf(
                        if (inTuneV) Color(0xFFC9F9E2) else Color(0xFFFFB49B),
                        if (inTuneV) Color(0xFF55D9A8) else Color(0xFFFF5A3C),
                    ),
                    startY = 52.5f * u, endY = 66f * u,
                )
            }
            val glowBrushes = listOf(false, true).associateWith { inTuneV ->
                val col = if (inTuneV) gc.glowGood else gc.glowOff
                Brush.radialGradient(listOf(col.copy(alpha = 0.6f), col.copy(alpha = 0f)), center = glowCenter, radius = 11f * u)
            }
            val glowCols = listOf(false, true).associateWith { inTuneV -> if (inTuneV) gc.glowGood else gc.glowOff }
            val needlePivot = Offset(GCX.toFloat() * u, GCY.toFloat() * u)

            val fbLayout = textMeasurer.measure("♭", TextStyle(fontSize = 21.sp, color = Color(0xCCD8ECF0)))
            val shLayout = textMeasurer.measure("♯", TextStyle(fontSize = 24.sp, color = Color(0xCCD8ECF0)))

            onDrawBehind {
                val d = dyn.value
                val u2 = size.width / 360f
                // the cached unit space is 360×174 units scaled by width — on a
                // 393dp phone 174u ≈ 190dp, so the bigger box's extra height
                // lands BELOW the readouts (the same bottom margin the reference
                // shows); narrower phones center the block through this offset
                val oy = ((size.height - 174f * u2) * 0.5f).coerceAtLeast(0f)
                val needleDeg = if (d.cents == null) 0f else (d.cents.coerceIn(-50, 50) / 50.0 * 28.5).toFloat()

                // panel: the reference's rounder corners (16dp curve)
                drawRoundRect(panelBrush, cornerRadius = CornerRadius(16f * u2))
                drawRoundRect(offBrush, cornerRadius = CornerRadius(16f * u2), alpha = if (d.off) 1f else 0f)
                drawRoundRect(inTuneBrush, cornerRadius = CornerRadius(16f * u2), alpha = if (d.inTune) 1f else 0f)
                drawRoundRect(
                    Color(0xFF0A0A0A),
                    topLeft = Offset(1.7f * u2, 1.7f * u2),
                    size = Size(size.width - 3.4f * u2, size.height - 3.4f * u2),
                    cornerRadius = CornerRadius(16f * u2),
                    style = Stroke(3.4f * u2),
                )

                translate(0f, oy) {
                axisLayouts.forEach { (layout, x, y) ->
                    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))
                }

                drawPath(arcOuter, gc.gaugeStroke1, style = Stroke(1.3f * u2, cap = StrokeCap.Round))
                drawPath(arcMid, gc.gaugeStroke1, style = Stroke(2.2f * u2, cap = StrokeCap.Round))
                drawPath(arcInner, gc.gaugeStroke2, style = Stroke(3.2f * u2, cap = StrokeCap.Round))
                drawPath(arcCore, gc.gaugeStroke3, style = Stroke(4.2f * u2, cap = StrokeCap.Round))

                // needle dome group, rotated around the far-below arc centre
                rotate(needleDeg, needlePivot) {
                    val vis = if (d.cents == null) 0f else 1f
                    drawPath(glowArc, glowCols[d.inTune]!!, style = glowArcStrokeOuter, alpha = 0.4f * vis)
                    drawPath(glowArc, glowCols[d.inTune]!!, style = glowArcStrokeInner, alpha = 0.9f * vis)
                    drawCircle(glowBrushes[d.inTune]!!, 11f * u2, glowCenter, alpha = vis)
                    drawPath(domePath, domeBrushes[d.inTune]!!, alpha = vis)
                }

                // readouts (TextMeasurer caches identical inputs internally)
                val fL = textMeasurer.measure(d.freqText, TextStyle(fontSize = 20.5.sp, fontWeight = FontWeight.Bold, color = Color.White))
                drawText(fL, topLeft = Offset(size.width / 2 - fL.size.width / 2f, 98f * u2 - fL.size.height / 2f))
                val sL = textMeasurer.measure(d.statusText, TextStyle(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp, color = d.statusFill))
                drawText(sL, topLeft = Offset(size.width / 2 - sL.size.width / 2f, 123f * u2 - sL.size.height / 2f))
                val stL = textMeasurer.measure(d.stringLabel, TextStyle(fontSize = 12.5.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold, color = gc.stringLabel))
                drawText(stL, topLeft = Offset(size.width / 2 - stL.size.width / 2f, 143f * u2 - stL.size.height / 2f))

                drawText(fbLayout, topLeft = Offset(28f * u2 - fbLayout.size.width / 2f, 141f * u2 - fbLayout.size.height / 2f))
                drawText(shLayout, topLeft = Offset(332f * u2 - shLayout.size.width / 2f, 142f * u2 - shLayout.size.height / 2f))
                }
            }
            }
        }
    Box(gaugeModifier)
}

private fun noteLetter(n: String): String =
    Regex("^[A-G][#b]?").find(n)?.value ?: n

fun headArtKey(instKey: String): String? = when (instKey) {
    "guitar6" -> "gibson_guitar_base"
    "bass4" -> "gibson_bass_base"
    else -> {
        val h = instrument(instKey).head
        // ukulele / 7-string / 12-string use the traced reference pack's
        // tightly-cropped base image; older single images (bass-5) keep their key
        val base = "head_${h}_base"
        if (HeadImages.has(base)) base else "head_$h"
    }
}

/** highlight overlay for one string (0-based target index): the selected
 *  string, its tuner button and its key turn white — the same overlay
 *  mechanism as the gibson guitar/bass packs. The gibson packs are 0-based
 *  ("_0" = first string); the traced reference pack uses the reference
 *  naming "_1.._n" (1-based string number, low→high across the nut). */
private fun headOverlayKey(instKey: String, i: Int): String? = when (instKey) {
    "guitar6" -> "gibson_guitar_$i".takeIf { HeadImages.has(it) }
    "bass4" -> "gibson_bass_$i".takeIf { HeadImages.has(it) }
    else -> {
        val h = instrument(instKey).head
        listOf("head_${h}_${i + 1}", "head_${h}_$i").firstOrNull { HeadImages.has(it) }
    }
}

/* ── guitar heads section: artwork + side string pegs, NO box outline ───── */

@Composable
fun HeadsSection(
    instKey: String,
    targets: List<String>,
    showIdx: Int?,
    onPegTap: (Int) -> Unit,
    fullPage: Boolean,
    onOpenFull: () -> Unit,
    onBackFromFull: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artBaseKey = headArtKey(instKey)
    val aspect = if (artBaseKey != null) HeadImages.aspect(artBaseKey) else 0.55

    // theme-aware: heads section background / pegs follow the App Theme
    val dark = scColors().isDark
    val tc = tunerColors(dark)

    BoxWithConstraints(
        modifier.then(
            // status bar is padded at the App root — no extra inset here
            if (fullPage) Modifier.fillMaxSize().background(tc.pageBg)
            else Modifier.fillMaxWidth()
        ),
        // INLINE mode pins the artwork to the BOTTOM of the stage (IMG_6278
        // reference): the neck runs all the way down to the end of the footer
        // with NO size change — the calibrated cap height is untouched — and
        // the space that frees up above the headstock becomes the gap between
        // the tuner gauge and the head. The expanded full page keeps it
        // centered in the whole stage.
        contentAlignment = if (fullPage) Alignment.Center else Alignment.BottomCenter,
    ) {
        if (fullPage) {
            // back affordance of the full heads page (the inline tuner no longer
            // shows any zoom/expand control — user removed it for ALL heads)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 8.dp, start = 10.dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (dark) tc.pegBg.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f))
                    .noRippleClickable { onBackFromFull() },
                contentAlignment = Alignment.Center,
            ) { BackArrowIcon(Modifier.size(20.dp), tc.titleInk) }
        }

        // fit artwork + pegs into the stage — every instrument is sized by its
        // VISIBLE headstock (alpha-measured height fraction) so all guitars,
        // basses and the ukulele render at the same 435dp reference size
        // (user: "same to same level and same size for all guitars, bass,
        // ukulele"). The two-pass fitting is unchanged; for the Gibson
        // artworks (visible fraction 1.0) the math reduces EXACTLY to the
        // previous formula, so the 6-string and the 4-string bass cannot move.
        val stageH = maxHeight.value.toDouble()
        val stageW = maxWidth.value.toDouble()
        val layout = pegLayout(instKey, targets.size)
        val visHf = ART_VIS_H[artBaseKey] ?: 1.0
        // pull the labels in by the artwork's own transparent side margins so
        // they sit the same 9dp from the VISIBLE headstock edge as the 6-string
        val (insetLFrac, insetRFrac) = ART_SIDE_INSET[artBaseKey] ?: (0.0 to 0.0)
        val visWFrac = 1.0 - insetLFrac - insetRFrac
        val visAspect = aspect * visWFrac / visHf   // visible width / visible height
        // 12-string: the render box IS the visible headstock (cropped) — the
        // peg tops re-anchor from canvas fractions to visible-box fractions so
        // every label stays EXACTLY on its artwork peg
        val crop = artBaseKey in CROP_TO_VISIBLE
        fun reanchor(topPct: Double): Double =
            if (crop) ((topPct / 100.0) - (1.0 - visHf)) / visHf else topPct / 100.0
        val topsLeftF = layout.topsLeft.map { reanchor(it) }
        val topsRightF = layout.topsRight.map { reanchor(it) }
        fun pegSzFor(hh: Double): Double {
            var ss = (hh * 0.115).coerceIn(30.0, 58.0)
            val all = topsLeftF + topsRightF
            for (j in 1 until all.size) {
                val gap = abs(all[j] - all[j - 1]) * hh
                if (gap > 10) ss = minOf(ss, (gap * 0.9).coerceAtLeast(22.0))
            }
            return ss
        }
        // the RENDER size: every instrument uses the 6-string's calibrated
        // label size; the gap guard only shrinks it when the artwork's own
        // tuner pegs sit tighter than the label (12-string) so labels never
        // overlap each other
        fun pegRenderSz(hh: Double): Double {
            var ss = REFERENCE_PEG_DP.coerceIn(30.0, 58.0)
            val all = topsLeftF + topsRightF
            for (j in 1 until all.size) {
                val gap = abs(all[j] - all[j - 1]) * hh
                if (gap > 10) ss = minOf(ss, (gap * 0.9).coerceAtLeast(22.0))
            }
            return ss
        }
        var s = pegSzFor(if (crop) stageH else stageH / visHf)
        var visH = stageH
        repeat(2) {
            // INLINE mode: the visible headstock FILLS the stage — the artwork
            // grows until the headstock top meets the gauge panel, so the gap
            // between the dial and the head is gone while the neck still runs
            // to the very bottom of the screen (bottom-aligned, unchanged).
            // The width guard still applies (narrow screens fit by width);
            // the full-page heads mode keeps the calibrated 435dp cap.
            val maxVisH = ((stageW - 2 * (s + 9) - 8) / visAspect).coerceAtLeast(120.0)
            visH = if (fullPage) minOf(stageH, REFERENCE_VIS_H, maxVisH)
                   else minOf(maxVisH, stageH - INLINE_TOP_GAP_DP)
            s = pegSzFor(if (crop) visH else visH / visHf)
        }
        // RENDER box height: cropped artworks place the VISIBLE rect directly
        // (the transparent bands never render, so the box can never overflow
        // the stage); every other instrument keeps its full-canvas box
        // (canvas = visible / fraction), unchanged behaviour
        var renderH = if (crop) visH else visH / visHf
        // final width-safety pass with the TRUE render label size: the estimate
        // above derives from box height, but labels render at the fixed
        // reference size — on wide artworks (ukulele) that difference would
        // clip the outer label, so shrink once if the real need exceeds the stage
        run {
            val boxW = if (crop) renderH * visAspect else renderH * aspect
            val needW = boxW + 2 * (pegRenderSz(renderH) + 9)
            if (needW > stageW) {
                renderH *= (stageW - 2 * (pegRenderSz(renderH) + 9)) / boxW
            }
        }

        // ARTWORK SIZE: for cropped artworks the render box IS the visible
        // sub-rect (≤ the stage — no overflow, the bottom lands exactly on the
        // screen end); every other instrument keeps its full-canvas box
        // (canvas = visible / fraction) with unchanged geometry
        val effArtH = renderH
        val artW = if (crop) effArtH * visAspect else effArtH * aspect
        // every instrument renders its labels at the 6-string guitar's size
        val effPegRender = pegRenderSz(effArtH)
        // cropped artworks start at their visible edge — no dead margin to pull in
        val insetLDp = if (crop) 0.0 else artW * insetLFrac
        val insetRDp = if (crop) 0.0 else artW * insetRFrac

        // requiredHeight/requiredWidth enforce the true box size regardless of
        // the incoming constraints. For the cropped 12-string the box is the
        // VISIBLE sub-rect (≤ the stage, so the artwork can never overflow
        // behind the floating pills again); every other instrument keeps its
        // exact previous canvas geometry, untouched.
        Box(
            Modifier.requiredHeight(effArtH.dp).requiredWidth(artW.dp),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = artBaseKey?.let { HeadImages.bitmap(it) }
            if (bmp != null && crop) {
                // 12-string: draw the artwork's VISIBLE sub-rect only — the
                // full canvas is placed inside a clipped box of the visible
                // size and shifted by the transparent bands, so the wood of
                // the headstock fills the box edge-to-edge (Gibson-style)
                val canvasW = artW / visWFrac
                val canvasH = effArtH / visHf
                Box(
                    Modifier
                        .requiredHeight(effArtH.dp).requiredWidth(artW.dp)
                        .clip(androidx.compose.ui.graphics.RectangleShape),
                ) {
                    Image(
                        bmp, null,
                        Modifier
                            .requiredHeight(canvasH.dp).requiredWidth(canvasW.dp)
                            .offset(x = -(insetLFrac * canvasW).dp, y = -((1.0 - visHf) * canvasH).dp),
                        contentScale = ContentScale.Fit,
                    )
                }
            } else if (bmp != null) {
                Box(Modifier.requiredHeight(effArtH.dp).requiredWidth(artW.dp)) {
                    Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    // per-string highlight overlays (string + tuner + key turn
                    // white) — gibson guitar/bass AND the traced reference pack
                    targets.indices.forEach { i ->
                        val ov = headOverlayKey(instKey, i)?.let { HeadImages.bitmap(it) }
                        if (ov != null) {
                            Image(
                                ov, null,
                                Modifier.fillMaxSize().alpha(if (showIdx == i) 1f else 0f),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
            } else {
                DrawnHeadFallback(Modifier.requiredHeight(effArtH.dp).requiredWidth(artW.dp))
            }

            // side string pegs — white rounded squares, orange when active
            @Composable fun pegButton(idx: Int, isLeft: Boolean) {
                val note = targets.getOrNull(idx) ?: return
                val col = if (isLeft) layout.left else layout.right
                val j = col.indexOf(idx)
                if (j < 0) return
                // label centre as a fraction of the render box — the ORIGINAL
                // canvas fractions for every non-cropped instrument (bit-for-
                // bit the previous positions), the re-anchored visible-box
                // fractions for the cropped 12-string
                val topFrac = (if (isLeft) topsLeftF else topsRightF).getOrNull(j) ?: 0.30
                val on = showIdx == idx
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset(
                            // labels hug the visible headstock edge: the 6-string
                            // sits 9dp off the artwork edge (the artwork fills its
                            // canvas), every other instrument adds its own
                            // transparent-margin inset so the visible distance
                            // matches the 6-string exactly
                            x = (if (isLeft) insetLDp - effPegRender - 9.0 else artW + 9.0 - insetRDp).dp,
                            y = (effArtH * topFrac - effPegRender / 2).dp,
                        )
                        .size(effPegRender.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) tc.pegOn else tc.pegBg)
                        .noRippleClickable { onPegTap(idx) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        prettyNote(noteLetter(note)),
                        style = TextStyle(
                            fontSize = (effPegRender * 0.35).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (on) Color.White else tc.pegInk,
                        ),
                    )
                }
            }
            layout.left.forEach { pegButton(it, true) }
            layout.right.forEach { pegButton(it, false) }
        }
    }
}

/* drawn fallback headstock when generated artwork is missing */
@Composable
fun DrawnHeadFallback(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bodyW = w * 0.62f
        drawRoundRect(
            Color(0xFF101013),
            topLeft = Offset(w / 2 - bodyW / 2, 0f),
            size = Size(bodyW, h * 0.82f),
            cornerRadius = CornerRadius(bodyW * 0.3f),
        )
        for (side in 0..1) {
            for (i in 0..2) {
                val cx = w / 2 + (if (side == 0) -bodyW * 0.55f else bodyW * 0.55f)
                val cy = h * (0.22f + 0.18f * i)
                drawCircle(Color(0xFF3F3F46), w * 0.055f, Offset(cx, cy), style = Stroke(w * 0.012f))
            }
        }
    }
}
