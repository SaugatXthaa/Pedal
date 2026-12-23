/* Interactive3DHardwareStage.kt — HERO photoreal hardware stage v3.
   "Product-shot" realism upgrade (ML Sound Lab Amped-Omni reference look):
   NOT cartoon, NOT idle-animated — a static studio render that only moves
   with the actual audio (cones excursion, jewel lamps, tube glow).

   100% native Compose Multiplatform (Canvas + gradients + TextMeasurer
   engraved legends, zero external PNGs), mirrored by the web preview:
     • Amp3DChassisView      — tolex head w/ top face + strap handle, woven
                               grille w/ script logo, brushed control panel
                               with REAL photoreal knobs (knurled skirt,
                               0..10 dial numerals, white pointer), engraved
                               labels, POWER/STANDBY rockers, jewel lamp,
                               1/4" jack + cable. Knobs are canvas hit-tested:
                               drag = turn, tap = MIDI learn, 2-tap = reset.
     • Cab3DInteractiveView  — photoreal 4×12 product shot: spotlight,
                               contact shadow + floor reflection, depth faces,
                               warm tolex, metal corners, gold beading,
                               basket-weave cloth, audio-reactive drivers,
                               DRAGGABLE SM57 sweeping hiCut/highCut+micBlend.
                               Slim brushed control strip under the cab for
                               the remaining params (same photoreal knobs).
     • Pedal3DStompboxView   — die-cast stompbox: color body, corner screws,
                               I/O hex-nut jacks, engraved nameplate, CHECK
                               LED, knurled knobs, 3PDT footswitch / treadle.
     • Rack3DFrontView       — 19" brushed rail front (EQ / filter bodies).
   Data-driven for ALL 230 catalog models through Hardware3DSkin /
   resolveHardware3DSkin (id-range palettes, muted & realistic). */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.CatalogModuleItem
import com.scriptura.metropulse.rig.RigCategoryGroup
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/* ── slot view-state (bridged from LiveRigManager by the workbench) ── */
data class MatrixSlotUiState(
    val lane: Int,
    val slot: Int,
    val module: CatalogModuleItem?,
    val bypassed: Boolean,
    val phase: Boolean = false,                      /* PHASE Ø native polarity slot */
    val paramValues: Map<Int, Float> = emptyMap(),   /* engine slot index → value */
    val midiCcMap: Map<Int, Int> = emptyMap()        /* engine slot index → bound CC */
)

/* Data-driven photoreal material skin for all 230 moduleId entries.
   Palette rule: muted, desaturated, dark studio realism — no neon. */
data class Hardware3DSkin(
    val bodyTop: Color,
    val bodyBottom: Color,
    val panelA: Color,            /* control panel metal, light stop */
    val panelB: Color,            /* control panel metal, dark stop */
    val panelInk: Color,          /* engraved legends on the panel */
    val ledColor: Color,
    val warmGrille: Boolean = true,       /* warm basket weave vs charcoal */
    val goldBeading: Boolean = false,     /* Marshall-style grille piping */
    val isDiamondPlate: Boolean = false,
    val isTreadlePedal: Boolean = false,
    val isRackFront: Boolean = false,
    val speakerGrid: Pair<Int, Int> = 2 to 2 /* cols x rows for cabinets */
)

fun resolveHardware3DSkin(mod: CatalogModuleItem): Hardware3DSkin {
    val id = mod.moduleId
    val inkDark = Color(0xFF14120B)
    val inkLight = Color(0xFFE8ECF2)
    return when {
        /* ── AMPLIFIERS (101..161 & 20) ── */
        id == 20 ->                                   /* .NAM neural head */
            Hardware3DSkin(Color(0xFF12151B), Color(0xFF08090C), Color(0xFF1A212B), Color(0xFF0E141C), inkLight, Color(0xFF22D3EE))
        id in 101..104 || id == 108 || id == 150 ->   /* Fender blackface / silver */
            Hardware3DSkin(Color(0xFF1B1D22), Color(0xFF0D0E11), Color(0xD6DBE2), Color(0xFF8B95A3), inkDark, Color(0xFF38BDF8))
        id in 105..106 || id == 122 ->                /* golden tweed */
            Hardware3DSkin(Color(0xFFB98A3F), Color(0xFF6E4E1E), Color(0xFF20242E), Color(0xFF11141B), inkLight, Color(0xFFEF4444))
        id in 107..109 ->                             /* Valco / Supro */
            Hardware3DSkin(Color(0xFF262A32), Color(0xFF131519), Color(0xC9CFD8), Color(0xFF7A8494), inkDark, Color(0xFFF59E0B))
        id in 110..120 ->                             /* boutique Dumble / Two-Rock */
            Hardware3DSkin(Color(0xFF20262F), Color(0xFF0F131A), Color(0xB9C2CD), Color(0xFF6E7887), inkDark, Color(0xFF3B82F6))
        id in 121..123 || id == 160 ->                /* Vox / Matchless class-A */
            Hardware3DSkin(Color(0xFF1E1C1B), Color(0xFF0F0E0D), Color(0xFFB34A22), Color(0xFF6E2B12), inkLight, Color(0xFFF59E0B))
        id in 124..129 || id == 144 || id == 157 ->   /* Marshall plexi / Friedman */
            Hardware3DSkin(Color(0xFF171719), Color(0xFF0A0A0B), Color(0xC9A235), Color(0xFF7D611C), inkDark, Color(0xFFE03030), goldBeading = true)
        id in 130..131 ->                             /* Orange */
            Hardware3DSkin(Color(0xFFC05A1A), Color(0xFF6E310D), Color(0xFFEDE9E0), Color(0xFF9C968A), inkDark, Color(0xFF22C55E))
        id == 132 ->                                  /* Hiwatt */
            Hardware3DSkin(Color(0xFF1B1E24), Color(0xFF0D0F14), Color(0xC6CBD3), Color(0xFF7A8494), inkDark, Color(0xFFF59E0B))
        id in 133..134 ->                             /* Mesa Dual Rectifier, diamond plate */
            Hardware3DSkin(Color(0xFF131316), Color(0xFF08080A), Color(0xFF454B57), Color(0xFF22262F), inkLight, Color(0xFFE03030), isDiamondPlate = true)
        id in 135..137 ->                             /* Mesa Mark IIC+/IV/V */
            Hardware3DSkin(Color(0xFF2A1D12), Color(0xFF15100A), Color(0xFF17191E), Color(0xFF0B0D11), inkLight, Color(0xFFE03030))
        id in 138..139 ->                             /* EVH 5150 brushed steel */
            Hardware3DSkin(Color(0xFF14161A), Color(0xFF090A0D), Color(0xFF6E7681), Color(0xFF3A414C), inkDark, Color(0xFFE03030))
        id in 141..147 || id in 156..159 ->           /* Soldano / Diezel / Engl / Revv */
            Hardware3DSkin(Color(0xFF131519), Color(0xFF080A0D), Color(0xFF2A303B), Color(0xFF151920), inkLight, Color(0xFFE03030))
        id in 148..153 || id == 161 ->                /* bass heads (SVT / Darkglass) */
            Hardware3DSkin(Color(0xFF171A20), Color(0xFF0B0D11), Color(0xFF1F2937), Color(0xFF101722), inkLight, Color(0xFF22D3EE))
        id in 154..155 || id == 152 ->                /* acoustic walnut / console */
            Hardware3DSkin(Color(0xFF4E341E), Color(0xFF281A0E), Color(0xC9C4BC), Color(0xFF8A857C), inkDark, Color(0xFFF59E0B))

        /* ── CABINETS & BODY IRs (201..237 & 30) ── */
        id in 205..212 ->                             /* EQ / filter fronts = 19" rack */
            Hardware3DSkin(Color(0xFF2A2E36), Color(0xFF171A20), Color(0xB7BDC6), Color(0xFF6E7887), inkDark, Color(0xFF38BDF8), isRackFront = true)
        id in 201..204 || id in 213..221 || id in 234..235 ->   /* 4x12 / 2x12 quads */
            Hardware3DSkin(Color(0xFF1F1C18), Color(0xFF0B0908), Color(0xFF2A2D36), Color(0xFF14161B), inkLight, Color(0xFF3B82F6),
                goldBeading = id in 201..204, speakerGrid = 2 to 2)
        id == 236 ->                                  /* 2x10 */
            Hardware3DSkin(Color(0xFF241F1B), Color(0xFF100D0B), Color(0xFF3F3A36), Color(0xFF1F1C1A), inkLight, Color(0xFFF59E0B), speakerGrid = 2 to 1)
        id in 225..227 ->                             /* 8x10 / 6x10 bass fridge */
            Hardware3DSkin(Color(0xFF191714), Color(0xFF0A0806), Color(0xFF23272F), Color(0xFF111318), inkLight, Color(0xFF38BDF8), speakerGrid = 2 to 4)
        id in 230..231 ->                             /* acoustic / ukulele wood body */
            Hardware3DSkin(Color(0xFF6E4526), Color(0xFF3A240F), Color(0xFFB45309), Color(0xFF6E3210), inkLight, Color(0xFFF59E0B), speakerGrid = 1 to 1)
        id in 228..229 || id == 237 || id == 30 ->    /* 1x12 / 1x15 / IR loader */
            Hardware3DSkin(Color(0xFF201C18), Color(0xFF0C0A08), Color(0xFF2F3540), Color(0xFF171B22), inkLight, Color(0xFF22D3EE), speakerGrid = 1 to 1)

        /* ── STOMPBOX PEDALS, TREADLES & RACKS (301..906 & 21) ── */
        id in listOf(801, 810, 811, 814, 901) ->      /* Wah / Whammy / Volume rocker treadle */
            Hardware3DSkin(
                bodyTop = if (id == 801 || id == 814) Color(0xFF9E2822) else Color(0xFF2B3240),
                bodyBottom = if (id == 801 || id == 814) Color(0xFF5A130F) else Color(0xFF12161F),
                panelA = Color(0xFF22262E), panelB = Color(0xFF101319),
                panelInk = inkLight, ledColor = Color(0xFFEF4444), isTreadlePedal = true
            )
        id in listOf(313, 314, 320, 330) ->           /* green TS / ODR / Soul */
            Hardware3DSkin(Color(0xFF0E7C4F), Color(0xFF08543A), Color(0xFF0C6C44), Color(0xFF06402B), inkLight, Color(0xFFEF4444))
        id in listOf(315, 316, 422) ->                /* yellow SD-1 / OD-1 */
            Hardware3DSkin(Color(0xFFC29A18), Color(0xFF7D620D), Color(0xFFB18B14), Color(0xFF6E550B), inkDark, Color(0xFFEF4444))
        id in listOf(305, 306, 310, 312, 339) ->      /* gold Klon / Zen / KoT / Archer */
            Hardware3DSkin(Color(0xFFA98A2C), Color(0xFF6E5A1B), Color(0xFF977C24), Color(0xFF5E4E15), inkDark, Color(0xFFEF4444))
        id in listOf(318, 401, 402, 407, 423, 424, 507, 610, 803, 808) ->  /* blue chorus / BD-2 */
            Hardware3DSkin(Color(0xFF2456A0), Color(0xFF16345F), Color(0xFF1E488A), Color(0xFF12294D), inkLight, Color(0xFF7DD3FC))
        id in listOf(323, 324, 408, 409) ->           /* orange DS-1 / phase */
            Hardware3DSkin(Color(0xFFC05A1A), Color(0xFF7A370F), Color(0xFFA84A14), Color(0xFF66300C), inkDark, Color(0xFFEF4444))
        id in listOf(307, 308, 327, 404, 411, 413, 513, 612, 813) ->  /* purple Dimension / flanger */
            Hardware3DSkin(Color(0xFF6A3E9E), Color(0xFF43256A), Color(0xFF5A3389), Color(0xFF351E55), inkLight, Color(0xFFD8B4FE))
        id in listOf(321, 322, 325, 326, 328, 701, 710) ->  /* matte black Rat / HM-2 / gates */
            Hardware3DSkin(Color(0xFF1B1C1F), Color(0xFF0B0C0E), Color(0xFF15161A), Color(0xFF0A0B0D), inkLight, Color(0xFFEF4444))
        id in listOf(329, 331, 501, 705, 802, 806) -> /* red fuzz face / DM-2 / comps */
            Hardware3DSkin(Color(0xFFA3201F), Color(0xFF5E100F), Color(0xFF8A1A19), Color(0xFF4E0C0B), inkLight, Color(0xFFFBBF24))
        id == 21 ->                                   /* dark anodized .nam pedal */
            Hardware3DSkin(Color(0xFF12151B), Color(0xFF08090C), Color(0xFF1A212B), Color(0xFF0E141C), inkLight, Color(0xFFE03030))
        else ->                                       /* brushed silver boutique enclosure */
            Hardware3DSkin(Color(0xFF8F97A1), Color(0xFF4E5661), Color(0xFF8A919B), Color(0xFF545B66), inkDark, Color(0xFF22D3EE))
    }
}

/* ── shared deterministic helpers (photoreal textures, no flicker) ── */
private fun lighten(c: Color, t: Float): Color =
    Color(c.red + (1f - c.red) * t, c.green + (1f - c.green) * t, c.blue + (1f - c.blue) * t, 1f)
private fun darken(c: Color, t: Float): Color =
    Color(c.red * (1f - t), c.green * (1f - t), c.blue * (1f - t), 1f)
private fun mix(a: Color, b: Color, t: Float): Color =
    Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

private fun seeded(i: Int): Float {
    var x = (i * 2654435761L) and 0x7FFFFFFFL
    x = (x * 2654435761L) and 0x7FFFFFFFL
    return (x ushr 16 and 0xFFFF).toFloat() / 65535f
}

private fun Deg(a: Float): Float = a * (PI.toFloat() / 180f)
private const val KNOB_A0 = -225f           /* dial sweep start (deg) */
private const val KNOB_SWEEP = 270f

/* engraved text: dark shadow pass + ink pass (TextMeasurer based) */
private fun DrawScope.engrave(
    tm: TextMeasurer,
    text: String,
    center: Offset,
    fontSize: TextUnit,
    ink: Color,
    alpha: Float = 0.95f,
    bold: Boolean = true,
    spacing: TextUnit = 0.6.sp,
    serifItalic: Boolean = false
) {
    if (text.isEmpty()) return
    val base = TextStyle(
        fontSize = fontSize,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        fontStyle = if (serifItalic) FontStyle.Italic else FontStyle.Normal,
        fontFamily = if (serifItalic) FontFamily.Serif else FontFamily.Default,
        letterSpacing = spacing,
        textAlign = TextAlign.Center
    )
    val inkLayout = tm.measure(text, base.copy(color = ink.copy(alpha = alpha)))
    val shLayout = tm.measure(text, base.copy(color = Color.Black.copy(alpha = 0.55f * alpha)))
    val off = 0.8.dp.toPx()
    drawText(shLayout, topLeft = Offset(center.x - shLayout.size.width / 2f, center.y - shLayout.size.height / 2f + off))
    drawText(inkLayout, topLeft = Offset(center.x - inkLayout.size.width / 2f, center.y - inkLayout.size.height / 2f))
}

/* ── THE photoreal knob: contact shadow, knurled skirt, glossy cap,
       white pointer, 0..10 dial scale w/ engraved numerals ── */
private fun DrawScope.hardKnob(
    tm: TextMeasurer,
    cx: Float, cy: Float, r: Float,
    frac: Float, accent: Color, ink: Color,
    numerals: Boolean, bypassed: Boolean
) {
    /* contact shadow on the panel */
    drawOval(Color.Black.copy(alpha = 0.38f),
        topLeft = Offset(cx - r * 0.98f, cy + r * 0.24f), size = Size(r * 1.96f, r * 0.62f))
    /* dial scale: 11 ticks over 270° */
    for (i in 0..10) {
        val a = Deg(KNOB_A0 + KNOB_SWEEP * i / 10f)
        val t = if (bypassed) Color(0xFF5A6270) else ink
        drawLine(t.copy(alpha = 0.55f),
            Offset(cx + cos(a) * r * 1.06f, cy + sin(a) * r * 1.06f),
            Offset(cx + cos(a) * r * 1.17f, cy + sin(a) * r * 1.17f),
            strokeWidth = max(1f, r * 0.055f), cap = StrokeCap.Round)
    }
    if (numerals && r > 10.dp.toPx()) {
        for (i in 0..10 step 5) {   /* 0 / 5 / 10 engraved on the upper arc */
            val a = Deg(KNOB_A0 + KNOB_SWEEP * i / 10f)
            engrave(tm, i.toString(),
                Offset(cx + cos(a) * r * 1.38f, cy + sin(a) * r * 1.38f),
                4.6.sp, ink.copy(alpha = 0.72f), alpha = 0.8f, spacing = 0.sp)
        }
    }
    /* knurled skirt */
    drawCircle(Brush.radialGradient(
        listOf(darken(ink, 0.82f), Color(0xFF101319), Color(0xFF07090D)),
        center = Offset(cx - r * 0.3f, cy - r * 0.34f), radius = r * 1.25f),
        radius = r, center = Offset(cx, cy))
    for (i in 0 until 32) {
        val a = i / 32f * 2f * PI.toFloat()
        val c1 = if (i % 2 == 0) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.30f)
        drawLine(c1,
            Offset(cx + cos(a) * r * 0.82f, cy + sin(a) * r * 0.82f),
            Offset(cx + cos(a) * r * 0.99f, cy + sin(a) * r * 0.99f),
            strokeWidth = max(1f, r * 0.075f))
    }
    drawCircle(Color(0x59000000), radius = r, center = Offset(cx, cy), style = Stroke(max(1f, r * 0.09f)))
    /* inner cap */
    val capR = r * 0.74f
    drawCircle(Brush.radialGradient(
        listOf(Color(0xFF343B47), Color(0xFF1B202A), Color(0xFF0C0F15)),
        center = Offset(cx - capR * 0.4f, cy - capR * 0.45f), radius = capR * 1.35f),
        radius = capR, center = Offset(cx, cy))
    drawCircle(Color(0x30FFFFFF), radius = capR, center = Offset(cx, cy), style = Stroke(max(0.8f, r * 0.05f)))
    /* gloss + pointer */
    drawOval(Color.White.copy(alpha = 0.10f),
        topLeft = Offset(cx - capR * 0.72f, cy - capR * 0.86f), size = Size(capR * 1.1f, capR * 0.55f))
    val pa = Deg(KNOB_A0 + KNOB_SWEEP * frac.coerceIn(0f, 1f))
    val inkCol = if (bypassed) Color(0xFF6E7684) else Color(0xFFF3F6FA)
    drawLine(inkCol,
        Offset(cx + cos(pa) * r * 0.16f, cy + sin(pa) * r * 0.16f),
        Offset(cx + cos(pa) * capR * 0.92f, cy + sin(pa) * capR * 0.92f),
        strokeWidth = max(1.4f, r * 0.10f), cap = StrokeCap.Round)
    drawCircle(accent.copy(alpha = if (bypassed) 0.25f else 0.85f), radius = max(1.2f, r * 0.075f), center = Offset(cx, cy))
}

/* engraved label under a knob */
private fun DrawScope.knobLabel(
    tm: TextMeasurer,
    text: String, cx: Float, cy: Float, ink: Color, small: Boolean = false
) {
    engrave(tm, text.take(if (small) 9 else 10).uppercase(), Offset(cx, cy),
        if (small) 6.sp else 6.8.sp, ink, alpha = 0.85f, spacing = 0.7.sp)
}

/* photoreal hex-head screw */
private fun DrawScope.screwAt(cx: Float, cy: Float, r: Float) {
    drawCircle(Color.Black.copy(alpha = 0.35f), radius = r * 1.15f, center = Offset(cx + r * 0.1f, cy + r * 0.14f))
    drawCircle(Brush.radialGradient(
        listOf(Color(0xFFC8CFD9), Color(0xFF8A929F), Color(0xFF4E5663)),
        center = Offset(cx - r * 0.3f, cy - r * 0.3f), radius = r * 1.3f), radius = r, center = Offset(cx, cy))
    drawCircle(Color(0x66000000), radius = r, center = Offset(cx, cy), style = Stroke(max(0.8f, r * 0.16f)))
    drawLine(Color(0x99000000), Offset(cx - r * 0.58f, cy - r * 0.16f), Offset(cx + r * 0.58f, cy + r * 0.16f),
        strokeWidth = max(1f, r * 0.26f), cap = StrokeCap.Round)
}

/* metal corner protectors (amp heads & cabs) */
private fun DrawScope.cornerPlates(x0: Float, y0: Float, x1: Float, y1: Float, s: Float) {
    listOf(Offset(x0, y0), Offset(x1 - s, y0), Offset(x0, y1 - s), Offset(x1 - s, y1 - s)).forEach { p ->
        drawRoundRect(
            Brush.linearGradient(listOf(Color(0xFFAEb6C2), Color(0xFF6E7684), Color(0xFF333A46)),
                start = p, end = Offset(p.x + s, p.y + s)),
            topLeft = p, size = Size(s, s), cornerRadius = CornerRadius(s * 0.32f)
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color.Transparent)),
            topLeft = p, size = Size(s, s * 0.4f), cornerRadius = CornerRadius(s * 0.32f)
        )
        drawRoundRect(Color(0x88000000), topLeft = p, size = Size(s, s), cornerRadius = CornerRadius(s * 0.32f),
            style = Stroke(1.dp.toPx()))
        screwAt(p.x + s * 0.5f, p.y + s * 0.5f, s * 0.2f)
    }
}

/* fine pebble-grain tolex: deterministic speckle + diagonal micro hatch */
private fun DrawScope.tolexBox(topLeft: Offset, sz: Size, top: Color, bottom: Color, corner: Float = 12.dp.toPx()) {
    drawRoundRect(Brush.verticalGradient(listOf(top, bottom)), topLeft, sz, CornerRadius(corner))
    clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(topLeft.x, topLeft.y, topLeft.x + sz.width, topLeft.y + sz.height, CornerRadius(corner))) }) {
        /* micro hatch */
        var p = topLeft.x - sz.height
        while (p < topLeft.x + sz.width) {
            drawLine(Color.White.copy(alpha = 0.018f), Offset(p, topLeft.y + sz.height), Offset(p + sz.height, topLeft.y), 1f)
            drawLine(Color.Black.copy(alpha = 0.05f), Offset(p + 2.4f.dp.toPx(), topLeft.y), Offset(p + sz.height + 2.4f.dp.toPx(), topLeft.y + sz.height), 1f)
            p += 5.4f.dp.toPx()
        }
        /* pebble speckle */
        val n = 300
        for (i in 0 until n) {
            val px = topLeft.x + seeded(i) * sz.width
            val py = topLeft.y + seeded(i + 9001) * sz.height
            val a = 0.02f + 0.028f * seeded(i + 333)
            drawCircle(if (seeded(i + 77) > 0.5f) Color.White.copy(alpha = a) else Color.Black.copy(alpha = a * 1.5f),
                radius = max(0.7f, 0.85f.dp.toPx()), center = Offset(px, py))
        }
        /* studio light: top sheen + bottom falloff */
        drawRect(Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.075f), Color.Transparent, Color.Black.copy(alpha = 0.22f))),
            topLeft = topLeft, size = sz)
        /* edge bevels */
        drawRoundRect(Color(0x8A000000), topLeft, sz, CornerRadius(corner), style = Stroke(1.6f.dp.toPx()))
        drawRoundRect(Color(0x16FFFFFF), topLeft.copy(x = topLeft.x + 1.dp.toPx(), y = topLeft.y + 1.dp.toPx()),
            Size(sz.width - 2.dp.toPx(), sz.height - 2.dp.toPx()), CornerRadius(corner - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
    }
}

/* woven grille cloth — warm basket weave (Marshall) or charcoal (Fender/Hiwatt).
   baseAlpha < 1 → semi-transparent so drivers drawn underneath show through. */
private fun DrawScope.weaveCloth(x: Float, y: Float, w: Float, h: Float, warm: Boolean, level: Float, bypassed: Boolean, baseAlpha: Float = 1f) {
    clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, y, x + w, y + h, CornerRadius(5.dp.toPx()))) }) {
        drawRect(if (warm) Color(0xFF191410) else Color(0xFF15181D), topLeft = Offset(x, y), size = Size(w, h), alpha = baseAlpha)
        val thread = if (warm) Color(222, 196, 156) else Color(150, 160, 175)
        val step = 4.6f.dp.toPx()
        var k = -h
        while (k < w) {
            drawLine(thread.copy(alpha = 0.16f * baseAlpha), Offset(x + k, y + h), Offset(x + k + h, y), 1.9f.dp.toPx())
            drawLine(Color.Black.copy(alpha = 0.5f * baseAlpha), Offset(x + k + 2.2f.dp.toPx(), y), Offset(x + k + h + 2.2f.dp.toPx(), y + h), 1.9f.dp.toPx())
            k += step
        }
        /* warm audio-reactive backlight — only when actually playing */
        if (!bypassed && level > 0.02f) {
            val glowA = 0.05f + level * 0.15f
            drawRect(Brush.radialGradient(
                listOf(if (warm) Color(255, 190, 96, (glowA * 255).toInt()) else Color(150, 200, 255, (glowA * 255).toInt()), Color.Transparent),
                center = Offset(x + w / 2f, y + h / 2f), radius = max(w, h) * 0.55f),
                topLeft = Offset(x, y), size = Size(w, h))
        }
        /* studio light + vignette */
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.09f), Color.Transparent, Color.Black.copy(alpha = 0.34f))),
            topLeft = Offset(x, y), size = Size(w, h))
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.46f)),
            center = Offset(x + w / 2f, y + h / 2f), radius = max(w, h) * 0.72f),
            topLeft = Offset(x, y), size = Size(w, h))
    }
}

/* gold beading frame (Marshall 4×12) */
private fun DrawScope.goldPiping(x: Float, y: Float, w: Float, h: Float) {
    drawRoundRect(
        Brush.linearGradient(
            listOf(Color(0xFF6E5316), Color(0xFFB08A2E), Color(0xFFD9B45B), Color(0xFF8A6A1F)),
            start = Offset(x, y), end = Offset(x + w, y + h)
        ),
        topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(7.dp.toPx()),
        style = Stroke(3.4f.dp.toPx())
    )
    drawRoundRect(Color(0x99000000),
        topLeft = Offset(x + 1.dp.toPx(), y + 1.dp.toPx()),
        size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()), cornerRadius = CornerRadius(6.dp.toPx()),
        style = Stroke(1.dp.toPx()))
}

/* brushed metal panel: vertical gradient + horizontal micro-brush + specular */
private fun DrawScope.brushedPanel(x: Float, y: Float, w: Float, h: Float, a: Color, b: Color, diamond: Boolean, corner: Float = 8.dp.toPx()) {
    drawRoundRect(Brush.verticalGradient(listOf(lighten(a, 0.16f), a, b)), topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(corner))
    clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, y, x + w, y + h, CornerRadius(corner))) }) {
        /* horizontal brush grain */
        var py = y
        var i = 0
        while (py < y + h) {
            val alpha = if (i % 2 == 0) 0.05f else 0.028f
            drawLine(Color.White.copy(alpha = alpha), Offset(x, py), Offset(x + w, py), 1f)
            drawLine(Color.Black.copy(alpha = alpha * 0.7f), Offset(x, py + 0.9f.dp.toPx()), Offset(x + w, py + 0.9f.dp.toPx()), 1f)
            py += 2.1f.dp.toPx(); i++
        }
        if (diamond) {
            /* Rectifier diamond-plate embossing */
            val step = 11.dp.toPx()
            var ry = y - step
            var row = 0
            while (ry < y + h + step) {
                var rx = x - step + (if (row % 2 == 1) step / 2 else 0f)
                while (rx < x + w + step) {
                    drawLine(Color.White.copy(alpha = 0.10f), Offset(rx - 2.6f.dp.toPx(), ry + 2.6f.dp.toPx()), Offset(rx + 2.6f.dp.toPx(), ry - 2.6f.dp.toPx()), 2.2f.dp.toPx(), StrokeCap.Round)
                    drawLine(Color.Black.copy(alpha = 0.16f), Offset(rx - 2.6f.dp.toPx(), ry - 2.2f.dp.toPx()), Offset(rx + 2.6f.dp.toPx(), ry + 3.0f.dp.toPx()), 1.6f.dp.toPx(), StrokeCap.Round)
                    rx += step
                }
                ry += step; row++
            }
        }
        /* specular band top, falloff bottom */
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.Transparent)),
            topLeft = Offset(x, y), size = Size(w, h * 0.26f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.20f))),
            topLeft = Offset(x, y + h * 0.7f), size = Size(w, h * 0.3f))
    }
    drawRoundRect(Color(0x99000000), topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(corner), style = Stroke(1.2f.dp.toPx()))
    drawRoundRect(Color(0x28FFFFFF), topLeft = Offset(x + 1.dp.toPx(), y + 1.dp.toPx()),
        size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()), cornerRadius = CornerRadius(corner - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
}

/* jewel pilot lamp — brass bezel, glass dome, glow only when powered */
private fun DrawScope.jewelLamp(cx: Float, cy: Float, r: Float, color: Color, on: Boolean, level: Float) {
    if (on) {
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.34f + level * 0.16f), Color.Transparent),
            center = Offset(cx, cy), radius = r * 3.4f), radius = r * 3.4f, center = Offset(cx, cy))
    }
    /* brass bezel */
    drawCircle(Brush.radialGradient(listOf(Color(0xFFB9A268), Color(0xFF6E5C2E), Color(0xFF3A3115)),
        center = Offset(cx - r * 0.3f, cy - r * 0.35f), radius = r * 1.5f), radius = r * 1.45f, center = Offset(cx, cy))
    drawCircle(Color(0x88000000), radius = r * 1.45f, center = Offset(cx, cy), style = Stroke(max(0.8f, r * 0.12f)))
    drawCircle(
        if (on) Brush.radialGradient(listOf(lighten(color, 0.35f), color, darken(color, 0.55f)),
            center = Offset(cx - r * 0.3f, cy - r * 0.3f), radius = r * 1.2f)
        else Brush.radialGradient(listOf(Color(0xFF2A2E36), Color(0xFF0D1015)), center = Offset(cx, cy), radius = r),
        radius = r, center = Offset(cx, cy)
    )
    drawOval(Color.White.copy(alpha = if (on) 0.55f else 0.2f),
        topLeft = Offset(cx - r * 0.55f, cy - r * 0.62f), size = Size(r * 0.62f, r * 0.36f))
}

/* rocker switch with engraved legend below */
private fun DrawScope.rockerSwitch(x: Float, y: Float, w: Float, h: Float, on: Boolean, accent: Color) {
    drawRoundRect(Color(0xFF0A0C10), topLeft = Offset(x - 2.dp.toPx(), y - 2.dp.toPx()),
        size = Size(w + 4.dp.toPx(), h + 4.dp.toPx()), cornerRadius = CornerRadius(4.dp.toPx()))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A414D), Color(0xFF14171D))),
        topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(3.5f.dp.toPx()))
    val plateTop = if (on) y + h * 0.08f else y + h * 0.42f
    val plateH = h * 0.5f
    drawRoundRect(
        if (on) Brush.verticalGradient(listOf(lighten(accent, 0.3f), accent))
        else Brush.verticalGradient(listOf(Color(0xFF6E7684), Color(0xFF3A414D))),
        topLeft = Offset(x + w * 0.12f, plateTop), size = Size(w * 0.76f, plateH), cornerRadius = CornerRadius(2.6f.dp.toPx()))
    drawLine(Color(0x59FFFFFF), Offset(x + w * 0.2f, plateTop + 0.8f.dp.toPx()), Offset(x + w * 0.8f, plateTop + 0.8f.dp.toPx()), 1f)
}

/* 1/4" input jack (hex nut) + cable that exits toward the floor */
private fun DrawScope.inputJack(cx: Float, cy: Float, r: Float, floorY: Float, exitX: Float) {
    drawCircle(Color(0xFF0B0E13), radius = r, center = Offset(cx, cy))
    val hex = Path()
    for (i in 0 until 6) {
        val a = i / 6f * 2f * PI.toFloat() + 0.26f
        val px = cx + cos(a) * r * 1.25f; val py = cy + sin(a) * r * 1.25f
        if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
    }
    hex.close()
    drawPath(hex, Brush.linearGradient(listOf(Color(0xFFD8DEE6), Color(0xFF8A929F), Color(0xFF4E5663)),
        start = Offset(cx - r, cy - r), end = Offset(cx + r, cy + r)))
    drawPath(hex, Color(0x88000000), style = Stroke(max(0.8f, r * 0.12f)))
    drawCircle(Color(0xFF05070A), radius = r * 0.52f, center = Offset(cx, cy))
    /* rubber cable */
    val mid1 = Offset(cx + (exitX - cx) * 0.3f, cy + (floorY - cy) * 0.8f)
    drawLine(Color(0xFF101318), Offset(cx, cy + r * 0.5f), mid1, r * 0.5f, cap = StrokeCap.Round)
    drawLine(Color(0xFF101318), mid1, Offset(exitX, floorY), r * 0.5f, cap = StrokeCap.Round)
    drawLine(Color(0x26FFFFFF), Offset(cx + 1f, cy + r * 0.55f), mid1.copy(x = mid1.x + 1f), max(1f, r * 0.12f), cap = StrokeCap.Round)
}

/* studio backdrop: soft spotlight + vignette (product-shot look) */
private fun DrawScope.studioBackdrop(W: Float, H: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF12151C), Color(0xFF0A0C10), Color(0xFF07080B))),
        topLeft = Offset.Zero, size = Size(W, H))
    drawRect(Brush.radialGradient(
        listOf(Color(214, 226, 246, 30), Color(214, 226, 246, 9), Color.Transparent),
        center = Offset(W / 2f, H * 0.10f), radius = W * 0.66f), topLeft = Offset.Zero, size = Size(W, H))
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)),
        center = Offset(W / 2f, H * 0.62f), radius = W * 0.85f), topLeft = Offset.Zero, size = Size(W, H))
}

/* soft contact shadow pool under a unit (layered = fake gaussian) */
private fun DrawScope.contactShadow(cx: Float, baseY: Float, w: Float) {
    listOf(0.16f to 1.30f, 0.12f to 1.10f, 0.10f to 0.92f).forEach { (a, f) ->
        drawOval(Color.Black.copy(alpha = a),
            topLeft = Offset(cx - w * f / 2f, baseY - 4.dp.toPx()), size = Size(w * f, 9.dp.toPx()))
    }
}

/* ══ shared panel geometry (identical math for drawing AND hit-testing) ══ */
private val AMP_TOP_H = 30.dp          /* top face + strap handle zone */
private val AMP_GRILLE_H = 112.dp      /* woven cloth + script logo zone */
private val AMP_FOOTER_H = 38.dp       /* jewel + rockers + jack zone */
private val PEDAL_TOP_H = 22.dp        /* I/O jack zone */
private val PEDAL_FS_H = 86.dp         /* footswitch / treadle zone */
private val RACK_RAIL_H = 30.dp        /* 19" rack rail */

/* knob row pitch — leaves room for engraved numerals + label, never overlaps */
private fun rowPitchFor(knobR: Float, density: Density): Float = with(density) { 2.9f * knobR + 12.dp.toPx() }

private fun Density.panelKnobR(W: Float, perRow: Int, maxR: Float): Float {
    /* dial numerals extend 1.38·r beyond the skirt — reserve edge room so
       the outermost knobs never clip against the canvas edge */
    return min(maxR, (W - 32.dp.toPx()) / (3.1f + (perRow - 1) * 3.35f))
}

/* centers of n knobs laid out perRow across [panelTop, …]; identical everywhere */
private fun Density.panelKnobCenters(
    W: Float, n: Int, perRow: Int, knobR: Float, panelTop: Float
): List<Offset> {
    val pad = 16.dp.toPx() + 1.55f * knobR
    val pitch = rowPitchFor(knobR, this)
    val out = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val row = i / perRow
        val inRow = min(perRow, n - row * perRow)
        val col = i % perRow
        val cx = if (inRow > 1) pad + (W - 2 * pad) * col / (inRow - 1) else W / 2f
        val cy = panelTop + 6.dp.toPx() + 1.5f * knobR + pitch * row
        out.add(Offset(cx, cy))
    }
    return out
}

private fun panelPerRow(Wdp: Float, max: Int = 6): Int {
    val per = floor((Wdp - 32f) / 50f).toInt().coerceIn(3, max)
    return per
}

/* generous finger radius around a knob center (Density ext for dp→px) */
private fun Density.nearestCenter(pos: Offset, centers: List<Offset>): Int? {
    var best = -1; var bestD = Float.MAX_VALUE
    centers.forEachIndexed { i, c ->
        val d = (c - pos).getDistance()
        if (d < bestD) { bestD = d; best = i }
    }
    return if (bestD < 74.dp.toPx()) best else null
}

/* value fraction of a param spec */
private fun fracOf(spec: com.scriptura.metropulse.rig.ParamSpec, value: Float): Float =
    ((value - spec.min) / (spec.max - spec.min)).coerceIn(0f, 1f)

/* ── HERO ENTRY ────────────────────────────────────────────────────── */
@Composable
fun Interactive3DHardwareStage(
    cell: MatrixSlotUiState,
    sameCategoryModels: List<CatalogModuleItem>,
    midiLearnActive: Boolean,
    onParamChanged: (Int, Float) -> Unit,
    onToggleBypass: () -> Unit,
    onSelectModel: (CatalogModuleItem) -> Unit,
    onRemoveBlock: () -> Unit,
    onAssignMidi: (Int) -> Unit,
    onClose: () -> Unit,
    onTogglePhase: () -> Unit = {},
    levelProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier
) {
    val mod = cell.module ?: return
    val skin = remember(mod.moduleId) { resolveHardware3DSkin(mod) }
    var modelDropdownOpen by remember { mutableStateOf(false) }
    /* smoothed output level 0..1 — drives audio-reactive layers ONLY
       (no idle animation: at rest this is a still product shot) */
    val rawLevel = levelProvider?.invoke() ?: 0f
    val level = remember(rawLevel) {
        1f - kotlin.math.exp(-kotlin.math.max(0f, min(1f, rawLevel)) * 2.2f)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF090B0F))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        /* ── Top Action Bar: model switcher + engage + remove + close ── */
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF161B24))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                        .clickable { modelDropdownOpen = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    ModuleHardwareImage(
                        moduleId = mod.moduleId, size = 26.dp,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = "${mod.badge} • ${mod.name}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text("MODEL LIST ▼", color = skin.ledColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }

                DropdownMenu(
                    expanded = modelDropdownOpen,
                    onDismissRequest = { modelDropdownOpen = false },
                    modifier = Modifier.background(Color(0xFF1A202C)).heightIn(max = 300.dp)
                ) {
                    sameCategoryModels.forEach { peer ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ModuleHardwareImage(moduleId = peer.moduleId, size = 24.dp,
                                        modifier = Modifier.padding(end = 8.dp))
                                    Text("${peer.badge} • ${peer.name}", color = Color.White, fontSize = 12.sp)
                                }
                            },
                            onClick = {
                                onSelectModel(peer)
                                modelDropdownOpen = false
                            }
                        )
                    }
                }
            }
            Button(
                onClick = onToggleBypass,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (cell.bypassed) Color(0xFF334155) else Color(0xFF16A34A)
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(if (cell.bypassed) "BYPASSED" else "ENGAGED", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onRemoveBlock,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.75f)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("REMOVE", color = Color(0xFFF87171), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Text("\u2715", color = Color(0xFF94A3B8), fontSize = 15.sp,
                modifier = Modifier.clip(RoundedCornerShape(7.dp))
                    .clickable(onClick = onClose).padding(7.dp, 4.dp))
        }
        Spacer(Modifier.height(8.dp))

        /* ── HERO 3D hardware unit (amp head · cab + mics · rack · stompbox) ── */
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            when (mod.category) {
                RigCategoryGroup.AMPLIFIERS -> Amp3DChassisView(
                    cell = cell, mod = mod, skin = skin, level = level,
                    onParamChanged = onParamChanged, onToggleBypass = onToggleBypass, onAssignMidi = onAssignMidi
                )
                RigCategoryGroup.CABINETS -> if (skin.isRackFront) Rack3DFrontView(
                    cell = cell, mod = mod, skin = skin, level = level,
                    onParamChanged = onParamChanged, onAssignMidi = onAssignMidi
                ) else Cab3DInteractiveView(
                    cell = cell, mod = mod, skin = skin, level = level,
                    onParamChanged = onParamChanged, onAssignMidi = onAssignMidi,
                    onTogglePhase = onTogglePhase
                )
                else -> Pedal3DStompboxView(
                    cell = cell, mod = mod, skin = skin, level = level,
                    onParamChanged = onParamChanged, onToggleBypass = onToggleBypass, onAssignMidi = onAssignMidi
                )
            }
        }
    }
}

/* ═══ A. PHOTOREAL TUBE & NEURAL AMPLIFIER HEAD ═════════════════════
   One canvas = whole product shot. Knobs drawn ON the brushed panel with
   engraved 0..10 dials; canvas hit-testing drives drag / tap / reset. */
@Composable
private fun Amp3DChassisView(
    cell: MatrixSlotUiState,
    mod: CatalogModuleItem,
    skin: Hardware3DSkin,
    level: Float,
    onParamChanged: (Int, Float) -> Unit,
    onToggleBypass: () -> Unit,
    onAssignMidi: (Int) -> Unit
) {
    val specs = mod.params
    val textMeasurer = rememberTextMeasurer(cacheSize = 128)
    var activeKnob by remember { mutableStateOf<Int?>(null) }
    var dragFrac by remember { mutableStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(22.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
    ) {
    val widthDp = maxWidth
    val perRow = remember(widthDp, specs.size) { panelPerRow(widthDp.value) }
    val rows = remember(perRow, specs.size) { ceil(specs.size.toFloat() / perRow).toInt() }
    val knobRdp = remember(widthDp, perRow) {
        min(14.5f, (widthDp.value - 32f) / (perRow * 3.35f))
    }
    val rowPitch = remember(knobRdp) { 2.9f * knobRdp + 12f }
    val canvasH = (AMP_TOP_H.value + AMP_GRILLE_H.value + 6f +
            (rows - 1) * rowPitch + (1.5f * knobRdp + 20f) + AMP_FOOTER_H.value + 14f).dp

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(canvasH)
            .pointerInput(mod.moduleId, cell.lane, cell.slot, perRow) {
                /* custom drag: only takes over when the touch starts on a knob —
                   elsewhere the parent verticalScroll keeps working */
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val centers = panelCentersOrThrow(size.width.toFloat(), specs.size, perRow, panelTopY = ampPanelTopY(), knobMax = 14.5.dp.toPx())
                    val hit = nearestCenter(down.position, centers)
                    val spec = hit?.let { specs.getOrNull(it) } ?: return@awaitEachGesture
                    activeKnob = hit
                    dragFrac = fracOf(spec, cell.paramValues[spec.index] ?: spec.def)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUp()) break
                        change.consume()
                        dragFrac = (dragFrac - change.positionChange().y / 160f).coerceIn(0f, 1f)
                        onParamChanged(spec.index, spec.min + (spec.max - spec.min) * dragFrac)
                    }
                    activeKnob = null
                }
            }
            .pointerInput(mod.moduleId, cell.lane, cell.slot, perRow) {
                detectTapGestures(
                    onTap = { p ->
                        if (inAmpFooterRockerZone(p, size.width.toFloat(), size.height.toFloat())) {
                            onToggleBypass(); return@detectTapGestures
                        }
                        val centers = panelCentersOrThrow(size.width.toFloat(), specs.size, perRow, panelTopY = ampPanelTopY(), knobMax = 14.5.dp.toPx())
                        nearestCenter(p, centers)?.let { idx ->
                            specs.getOrNull(idx)?.let { onAssignMidi(it.index) }
                        }
                    },
                    onDoubleTap = { p ->
                        val centers = panelCentersOrThrow(size.width.toFloat(), specs.size, perRow, panelTopY = ampPanelTopY(), knobMax = 14.5.dp.toPx())
                        nearestCenter(p, centers)?.let { idx ->
                            specs.getOrNull(idx)?.let { onParamChanged(it.index, it.def) }
                        }
                    }
                )
            }
    ) {
        val W = size.width; val H = size.height
        val accent = if (cell.bypassed) Color(0xFF64748B) else skin.ledColor
        studioBackdrop(W, H)
        /* ── geometry ── */
        val boxL = 12.dp.toPx(); val boxR = W - 12.dp.toPx(); val boxW = boxR - boxL
        val headTop = AMP_TOP_H.toPx()
        val boxBottom = H - 12.dp.toPx(); val boxH = boxBottom - headTop
        val panelTop = ampPanelTopY()
        /* contact shadow on the studio floor */
        contactShadow(W / 2f, boxBottom + 3.dp.toPx(), boxW * 0.92f)
        /* ── top face (depth) + strap handle ── */
        val depth = 13.dp.toPx()
        val shear = depth * 0.55f
        Path().apply {
            moveTo(boxL + 8.dp.toPx(), headTop - 3.dp.toPx())
            lineTo(boxR - 8.dp.toPx(), headTop - 3.dp.toPx())
            lineTo(boxR - 8.dp.toPx() - shear, headTop - depth)
            lineTo(boxL + 8.dp.toPx() + shear, headTop - depth)
            close()
        }.let { p ->
            drawPath(p, Brush.verticalGradient(listOf(darken(skin.bodyBottom, 0.25f), darken(skin.bodyTop, 0.42f))))
            drawPath(p, Color(0x55000000), style = Stroke(1.dp.toPx()))
        }
        /* stitched strap handle */
        drawLine(darken(skin.bodyTop, 0.55f),
            Offset(W / 2 - 46.dp.toPx(), headTop - depth + 6.dp.toPx()),
            Offset(W / 2 + 46.dp.toPx(), headTop - depth + 6.dp.toPx()), 7.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Color(0xFF2E3440), radius = 3.4f.dp.toPx(), center = Offset(W / 2 - 46.dp.toPx(), headTop - depth + 6.dp.toPx()))
        drawCircle(Color(0xFF2E3440), radius = 3.4f.dp.toPx(), center = Offset(W / 2 + 46.dp.toPx(), headTop - depth + 6.dp.toPx()))
        /* ── front box: tolex + seams + corners ── */
        tolexBox(Offset(boxL, headTop), Size(boxW, boxH), skin.bodyTop, skin.bodyBottom)
        drawLine(Color.Black.copy(alpha = 0.40f), Offset(boxL + 9.dp.toPx(), headTop + 10.dp.toPx()),
            Offset(boxL + 9.dp.toPx(), boxBottom - 10.dp.toPx()), 1.dp.toPx(), cap = StrokeCap.Round)
        drawLine(Color.Black.copy(alpha = 0.40f), Offset(boxR - 9.dp.toPx(), headTop + 10.dp.toPx()),
            Offset(boxR - 9.dp.toPx(), boxBottom - 10.dp.toPx()), 1.dp.toPx(), cap = StrokeCap.Round)
        cornerPlates(boxL + 3.dp.toPx(), headTop + 3.dp.toPx(), boxR - 3.dp.toPx(), boxBottom - 3.dp.toPx(), 16.dp.toPx())
        /* ── grille: recess + woven cloth + script logo + reactive glow ── */
        val gx = boxL + 20.dp.toPx(); val gy = headTop + 14.dp.toPx()
        val gw = boxW - 40.dp.toPx(); val gh = AMP_GRILLE_H.toPx() - 24.dp.toPx()
        drawRoundRect(Color(0xFF060505), topLeft = Offset(gx - 4.dp.toPx(), gy - 4.dp.toPx()),
            size = Size(gw + 8.dp.toPx(), gh + 8.dp.toPx()), cornerRadius = CornerRadius(7.dp.toPx()))
        weaveCloth(gx, gy, gw, gh, skin.warmGrille, level, cell.bypassed)
        if (mod.moduleId != 20) {
            if (!cell.bypassed && level > 0.02f) {
                for (i in 1..3) {
                    val hx = gx + gw * i / 4f
                    drawCircle(Brush.radialGradient(
                        listOf(Color(255, 170 - i * 18, 60).copy(alpha = level * 0.16f), Color.Transparent),
                        center = Offset(hx, gy + gh * 0.5f), radius = 42.dp.toPx()),
                        radius = 42.dp.toPx(), center = Offset(hx, gy + gh * 0.5f))
                }
            }
            engrave(textMeasurer, mod.name.uppercase().take(20), Offset(W / 2, gy + gh * 0.46f),
                17.sp, Color(246, 248, 252, 235), serifItalic = true, spacing = 1.2.sp)
            engrave(textMeasurer, "SCRIPTURA CUSTOM SHOP", Offset(W / 2, gy + gh * 0.46f + 15.dp.toPx()),
                6.5.sp, Color(246, 248, 252, 150), spacing = 1.6.sp)
        } else {
            /* neural OLED band */
            drawRoundRect(Color(0xFF05070B), topLeft = Offset(gx, gy), size = Size(gw, gh), cornerRadius = CornerRadius(6.dp.toPx()))
            drawRoundRect(Color(0xFF1C2635), topLeft = Offset(gx, gy), size = Size(gw, gh), cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(2.dp.toPx()))
            /* waveform is a deterministic shape scaled by level — no idle motion */
            var px = 0f; var prev = gy + gh / 2f
            val amp = (4 + level * 30) * gh / 60f
            while (px < gw) {
                val t = px / gw
                val y = gy + gh / 2f + sin(t * 22f) * amp * sin(t * 6f)
                if (px > 0f) drawLine(skin.ledColor.copy(alpha = 0.28f + level * 0.6f), Offset(gx + px - 3f, prev), Offset(gx + px, y), 2.dp.toPx(), StrokeCap.Round)
                prev = y; px += 3f
            }
            engrave(textMeasurer, "N E U R A L   C A P T U R E", Offset(W / 2, gy + 16.dp.toPx()), 9.sp, skin.ledColor.copy(alpha = 0.7f), spacing = 2.sp)
        }
        /* ── brushed control panel ── */
        val footY = H - AMP_FOOTER_H.toPx()
        brushedPanel(boxL + 8.dp.toPx(), panelTop, boxW - 16.dp.toPx(), boxBottom - panelTop,
            skin.panelA, skin.panelB, skin.isDiamondPlate, corner = 7.dp.toPx())
        screwAt(boxL + 20.dp.toPx(), panelTop + 9.dp.toPx(), 3.4f.dp.toPx())
        screwAt(boxR - 20.dp.toPx(), panelTop + 9.dp.toPx(), 3.4f.dp.toPx())
        /* brand hairline */
        engrave(textMeasurer, "SCRIPTURA \u00b7 ${mod.badge}", Offset(boxL + 52.dp.toPx(), panelTop + 9.dp.toPx()),
            6.sp, mix(skin.panelInk, skin.panelB, 0.35f), alpha = 0.62f, spacing = 1.4.sp)
        /* ── knobs: dial + knob + engraved label ── */
        val knobRp = panelKnobR(W, perRow, 14.5.dp.toPx())
        val centers = panelKnobCenters(W, specs.size, perRow, knobRp, panelTop)
        specs.forEachIndexed { i, spec ->
            val (cx, cy) = centers[i]
            val v = cell.paramValues[spec.index] ?: spec.def
            hardKnob(textMeasurer, cx, cy, knobRp, fracOf(spec, v), accent, skin.panelInk, numerals = true, bypassed = cell.bypassed)
            knobLabel(textMeasurer, spec.label, cx, cy + knobRp * 1.42f + 5.dp.toPx(), skin.panelInk)
        }
        /* ── footer: jewel + rockers + input jack + legend ── */
        val fcy = footY + (AMP_FOOTER_H.toPx() - 8.dp.toPx()) / 2f
        jewelLamp(boxL + 30.dp.toPx(), fcy, 6.dp.toPx(), skin.ledColor, !cell.bypassed, level)
        rockerSwitch(boxL + 52.dp.toPx(), fcy - 11.dp.toPx(), 20.dp.toPx(), 22.dp.toPx(), !cell.bypassed, skin.ledColor)
        engrave(textMeasurer, "POWER", Offset(boxL + 62.dp.toPx(), fcy + 15.dp.toPx()), 5.2.sp, mix(skin.panelInk, skin.panelB, 0.3f), alpha = 0.66f, spacing = 0.8.sp)
        rockerSwitch(boxL + 88.dp.toPx(), fcy - 11.dp.toPx(), 20.dp.toPx(), 22.dp.toPx(), cell.bypassed, Color(0xFFB9A268))
        engrave(textMeasurer, "STANDBY", Offset(boxL + 98.dp.toPx(), fcy + 15.dp.toPx()), 5.2.sp, mix(skin.panelInk, skin.panelB, 0.3f), alpha = 0.66f, spacing = 0.8.sp)
        val jx = boxR - 34.dp.toPx(); val jy = fcy - 2.dp.toPx()
        inputJack(jx, jy, 6.4f.dp.toPx(), boxBottom + 2.dp.toPx(), boxR - 6.dp.toPx())
        engrave(textMeasurer, "INPUT \u00bc\u2033", Offset(jx - 26.dp.toPx(), jy), 5.2.sp, mix(skin.panelInk, skin.panelB, 0.3f), alpha = 0.66f, spacing = 0.8.sp)
        if (cell.bypassed) {
            drawRoundRect(Color.Black.copy(alpha = 0.20f), topLeft = Offset(boxL, headTop), size = Size(boxW, boxH), cornerRadius = CornerRadius(11.dp.toPx()))
        }
    }
    }
}

/* panel top Y — the knob region starts right below the grille */
private fun Density.ampPanelTopY(): Float = AMP_TOP_H.toPx() + AMP_GRILLE_H.toPx()

/* amp footer rocker tap zone (POWER/STANDBY pair) */
private fun Density.inAmpFooterRockerZone(p: Offset, W: Float, H: Float): Boolean {
    val footY = H - AMP_FOOTER_H.toPx()
    val boxL = 12.dp.toPx()
    val fcy = footY + (AMP_FOOTER_H.toPx() - 8.dp.toPx()) / 2f
    return p.x > boxL + 46.dp.toPx() && p.x < boxL + 114.dp.toPx() &&
            p.y > fcy - 16.dp.toPx() && p.y < fcy + 18.dp.toPx()
}

/* shared: amp-panel knob centers with the density-aware knob radius */
private fun Density.panelCentersOrThrow(
    W: Float, n: Int, perRow: Int, panelTopY: Float, knobMax: Float
): List<Offset> = panelKnobCenters(W, n, perRow, panelKnobR(W, perRow, knobMax), panelTopY)

/* photoreal speaker driver: surround, paper cone, dust dome, screws */
private fun DrawScope.coneAt(cx: Float, cy: Float, rad: Float, exc: Float) {
    /* mounting basket shadow */
    drawCircle(Color(0xFF050403), radius = rad * 1.06f, center = Offset(cx, cy))
    /* rubber surround */
    drawCircle(Color(0xFF171B22), radius = rad, center = Offset(cx, cy))
    drawCircle(Color(0xFF262C36), radius = rad * 0.9f, center = Offset(cx, cy))
    drawCircle(Color(0x99000000), radius = rad, center = Offset(cx, cy), style = Stroke(2.dp.toPx()))
    /* paper cone */
    drawCircle(Brush.radialGradient(listOf(Color(0xFF333A46), Color(0xFF232830), Color(0xFF14181F)),
        center = Offset(cx - rad * 0.1f, cy - rad * 0.1f), radius = rad * 0.72f), radius = rad * 0.7f, center = Offset(cx, cy))
    for (i in 0 until 12) {
        val a = i / 12f * 2f * PI.toFloat()
        drawLine(Color.White.copy(alpha = 0.05f),
            Offset(cx + cos(a) * rad * 0.3f, cy + sin(a) * rad * 0.3f),
            Offset(cx + cos(a) * rad * 0.66f, cy + sin(a) * rad * 0.66f), 1.dp.toPx())
    }
    /* dust cap — excursion pushes it out (audio only, never idle-animated) */
    val dr = rad * (0.30f + exc * 0.07f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF3A4150), Color(0xFF1B202A), Color(0xFF0B0E13)),
        center = Offset(cx - dr * 0.35f, cy - dr * 0.4f), radius = dr), radius = dr, center = Offset(cx, cy))
    drawCircle(Color(0x1AFFFFFF), radius = dr, center = Offset(cx, cy), style = Stroke(1.2.dp.toPx()))
    for (i in 0 until 4) {
        val a = PI.toFloat() / 4f + i * PI.toFloat() / 2f
        screwAt(cx + cos(a) * rad * 0.94f, cy + sin(a) * rad * 0.94f, rad * 0.07f)
    }
}

/* SM57 on a boom stand — dragged across the cone */
private fun DrawScope.sm57Mic(bx: Float, by: Float, bypassed: Boolean, led: Color, floorY: Float, mastDx: Float = -1f) {
    val mx = if (mastDx > 0f) bx + mastDx else bx + 150.dp.toPx()
    drawLine(Color(0xFF5E6673), Offset(mx, floorY), Offset(mx, by + 26.dp.toPx()), 4.dp.toPx())
    drawLine(Color(0xFF5E6673), Offset(mx, by + 30.dp.toPx()),
        Offset(bx, by + 2.dp.toPx()), 3.4f.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(Color(0xFF39404C), radius = 5.dp.toPx(), center = Offset(mx, by + 32.dp.toPx()))
    rotate(degrees = 18f, pivot = Offset(bx, by)) {
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFF3A414D), Color(0xFF232830), Color(0xFF12151B)),
                startY = by - 9.dp.toPx(), endY = by + 9.dp.toPx()),
            topLeft = Offset(bx - 34.dp.toPx(), by - 9.dp.toPx()),
            size = Size(58.dp.toPx(), 18.dp.toPx()), cornerRadius = CornerRadius(8.dp.toPx())
        )
        drawCircle(Brush.radialGradient(listOf(Color(0xFF9AA3B2), Color(0xFF4E5663), Color(0xFF22272F)),
            center = Offset(bx - 46.dp.toPx(), by - 6.dp.toPx()), radius = 15.dp.toPx()),
            radius = 13.5f.dp.toPx(), center = Offset(bx - 40.dp.toPx(), by))
        drawCircle(Color(0x8A000000), radius = 13.5f.dp.toPx(), center = Offset(bx - 40.dp.toPx(), by), style = Stroke(1.4f.dp.toPx()))
        for (i in 0 until 14) {
            drawCircle(Color.Black.copy(alpha = 0.5f), radius = 0.8.dp.toPx(),
                center = Offset(bx - 46.dp.toPx() + (i % 7) * 3.6f.dp.toPx(), by - 5.dp.toPx() + (i / 7) * 4f.dp.toPx()))
        }
        drawCircle(if (bypassed) Color(0xFF2A303B) else led, radius = 2.6.dp.toPx(), center = Offset(bx + 20.dp.toPx(), by))
    }
}

/* classic cab size tag from the speaker grid (2x2 → 4×12, 2x4 → 8×10 …) */
private fun cabSizeTag(grid: Pair<Int, Int>): String = when (grid.first * grid.second) {
    4 -> "4\u00d712"; 2 -> "2\u00d710"; 8 -> "8\u00d710"; 6 -> "6\u00d710"; else -> "1\u00d712"
}

private val CAB_SCENE_H = 330.dp
private val MIC_KEYS = listOf("hiCut", "highCut")
private val BLEND_KEYS = listOf("micBlend", "micMix")

/* ═══ B. PHOTOREAL SPEAKER CABINET + DRAGGABLE SM57 (studio product shot) ══ */
@Composable
private fun Cab3DInteractiveView(
    cell: MatrixSlotUiState,
    mod: CatalogModuleItem,
    skin: Hardware3DSkin,
    level: Float,
    onParamChanged: (Int, Float) -> Unit,
    onAssignMidi: (Int) -> Unit,
    onTogglePhase: () -> Unit = {}
) {
    /* 0 = center dust cap (bright / bite) … 1 = cone edge (warm / dark) */
    var micOffsetX by remember(cell.lane, cell.slot) { mutableStateOf(0.35f) }
    val cabTm = rememberTextMeasurer(cacheSize = 64)
    val hiCutSpec = remember(mod) { mod.params.firstOrNull { it.key in MIC_KEYS } }
    val blendSpec = remember(mod) { mod.params.firstOrNull { it.key in BLEND_KEYS } }
    val micable = hiCutSpec != null || blendSpec != null
    /* params NOT owned by the mic drag get the brushed control strip */
    val stripSpecs = remember(mod, micable) {
        mod.params.filter { !(micable && (it.key in MIC_KEYS || it.key in BLEND_KEYS)) }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(20.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0B0D11))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CAB_SCENE_H)
                .pointerInput(cell.lane, cell.slot, mod.moduleId) {
                    if (micable) detectDragGestures { change, dragAmount ->
                        change.consume()
                        micOffsetX = (micOffsetX + dragAmount.x / 320f).coerceIn(0f, 1f)
                        /* center cap = bright (11 kHz) → cone edge = warm (4.2 kHz) */
                        hiCutSpec?.let { onParamChanged(it.index, (11000f - micOffsetX * 6800f).coerceIn(it.min, it.max)) }
                        blendSpec?.let { onParamChanged(it.index, (28f + micOffsetX * 44f).coerceIn(it.min, it.max)) }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val W = size.width; val H = size.height
                studioBackdrop(W, H)
                val FX = 12.dp.toPx(); val FY = 26.dp.toPx()
                val FW = W - 30.dp.toPx(); val FH = H - 62.dp.toPx()
                contactShadow(W / 2f, FY + FH + 6.dp.toPx(), FW * 1.02f)
                /* faint floor reflection */
                drawRect(Brush.verticalGradient(listOf(Color(122, 132, 152, 30), Color.Transparent)),
                    topLeft = Offset(FX, FY + FH + 3.dp.toPx()), size = Size(FW, 18.dp.toPx()))
                /* ── perspective depth faces (viewpoint above-left) ── */
                val D = 12.dp.toPx()
                val topShear = D * 0.58f
                Path().apply {
                    moveTo(FX + 6.dp.toPx(), FY + 7.dp.toPx())
                    lineTo(FX + FW - 6.dp.toPx(), FY + 7.dp.toPx())
                    lineTo(FX + FW - 6.dp.toPx() - topShear, FY - D)
                    lineTo(FX + 6.dp.toPx() + topShear, FY - D)
                    close()
                }.let { p ->
                    drawPath(p, Brush.verticalGradient(listOf(darken(skin.bodyBottom, 0.22f), darken(skin.bodyTop, 0.40f))))
                    drawPath(p, Color(0x59000000), style = Stroke(1.dp.toPx()))
                }
                val sideShear = D * 0.42f
                Path().apply {
                    moveTo(FX + FW - 7.dp.toPx(), FY + 5.dp.toPx())
                    lineTo(FX + FW + sideShear, FY + 5.dp.toPx() - sideShear * 0.5f)
                    lineTo(FX + FW + sideShear, FY + FH - 8.dp.toPx())
                    lineTo(FX + FW - 7.dp.toPx(), FY + FH - 2.dp.toPx())
                    close()
                }.let { p ->
                    drawPath(p, Brush.horizontalGradient(listOf(darken(skin.bodyTop, 0.44f), darken(skin.bodyBottom, 0.62f))))
                    drawPath(p, Color(0x66000000), style = Stroke(1.dp.toPx()))
                }
                /* rubber feet */
                listOf(FX + FW * 0.16f, FX + FW * 0.72f).forEach { fx0 ->
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF15181D), Color(0xFF05060A))),
                        topLeft = Offset(fx0, FY + FH), size = Size(20.dp.toPx(), 7.dp.toPx()),
                        cornerRadius = CornerRadius(2.5f.dp.toPx()))
                }
                /* front shell + stitched seams + corners */
                tolexBox(Offset(FX, FY), Size(FW, FH), skin.bodyTop, skin.bodyBottom)
                drawLine(Color.Black.copy(alpha = 0.42f), Offset(FX + 9.dp.toPx(), FY + 9.dp.toPx()),
                    Offset(FX + 9.dp.toPx(), FY + FH - 9.dp.toPx()), 1.dp.toPx(), cap = StrokeCap.Round)
                drawLine(Color.Black.copy(alpha = 0.42f), Offset(FX + FW - 9.dp.toPx(), FY + 9.dp.toPx()),
                    Offset(FX + FW - 9.dp.toPx(), FY + FH - 9.dp.toPx()), 1.dp.toPx(), cap = StrokeCap.Round)
                cornerPlates(FX + 4.dp.toPx(), FY + 4.dp.toPx(), FX + FW - 4.dp.toPx(), FY + FH - 4.dp.toPx(), 16.dp.toPx())
                /* grille + baffle recess + reactive drivers UNDER the cloth */
                val gx = FX + 24.dp.toPx(); val gy = FY + 30.dp.toPx()
                val gw = FW - 48.dp.toPx(); val gh = FH - 88.dp.toPx()
                drawRoundRect(Color(0xFF0A0806), topLeft = Offset(gx - 3.dp.toPx(), gy - 3.dp.toPx()),
                    size = Size(gw + 6.dp.toPx(), gh + 6.dp.toPx()), cornerRadius = CornerRadius(7.dp.toPx()))
                val (cols, rows) = skin.speakerGrid
                val cw = gw / cols; val chh = gh / rows
                for (r in 0 until rows) for (c in 0 until cols) {
                    val cx = gx + cw * (c + 0.5f)
                    val cy = gy + chh * (r + 0.5f)
                    val rad = min(cw, chh) * 0.40f
                    /* audio-only excursion — deterministic per cone, no idle wobble */
                    val exc = if (cell.bypassed) 0f else max(0f, level - 0.04f) *
                            (0.75f + 0.5f * seeded(c * 17 + r * 9 + cell.lane * 3))
                    coneAt(cx, cy, rad, exc)
                    if (level > 0.02f && !cell.bypassed) {
                        drawCircle(Brush.radialGradient(listOf(Color(210, 220, 240, 30), Color.Transparent),
                            center = Offset(cx, cy), radius = rad * 1.5f), radius = rad * 1.5f, center = Offset(cx, cy))
                    }
                }
                /* semi-transparent woven cloth lets the drivers show through */
                weaveCloth(gx, gy, gw, gh, skin.warmGrille, level, cell.bypassed, baseAlpha = 0.62f)
                /* driver silhouettes through the weave */
                for (r in 0 until rows) for (c in 0 until cols) {
                    val cx = gx + cw * (c + 0.5f)
                    val cy = gy + chh * (r + 0.5f)
                    val rad = min(cw, chh) * 0.40f
                    drawCircle(Color(0, 0, 0, 100), radius = rad * 0.92f, center = Offset(cx, cy), style = Stroke(rad * 0.16f))
                    drawCircle(Color(228, 214, 190, 60), radius = rad * 0.34f, center = Offset(cx, cy), style = Stroke(1.4f.dp.toPx()))
                }
                if (skin.goldBeading) goldPiping(gx - 5.dp.toPx(), gy - 5.dp.toPx(), gw + 10.dp.toPx(), gh + 10.dp.toPx())
                /* script logo + size tag */
                engrave(cabTm, "Scriptura", Offset(gx + 44.dp.toPx(), gy + 20.dp.toPx()),
                    14.sp, Color(246, 248, 252, 225), serifItalic = true, spacing = 0.sp)
                engrave(cabTm, cabSizeTag(skin.speakerGrid) + " LOADED \u00b7 " +
                        (skin.speakerGrid.first * skin.speakerGrid.second) +
                        (if (skin.speakerGrid.first * skin.speakerGrid.second == 1) " DRIVER" else " DRIVERS"),
                    Offset(gx + 52.dp.toPx(), gy + 33.dp.toPx()), 6.sp, Color(246, 248, 252, 135), spacing = 0.9.sp)
                /* bottom brushed plate + jack (mic cable lands here) */
                val plateY = FY + FH - 26.dp.toPx(); val plateH = 19.dp.toPx()
                brushedPanel(FX + 14.dp.toPx(), plateY, FW - 28.dp.toPx(), plateH,
                    skin.panelA, skin.panelB, diamond = false, corner = 5.dp.toPx())
                val jx = FX + FW - 20.dp.toPx(); val jy = plateY + plateH / 2f
                inputJack(jx, jy, 5.4f.dp.toPx(), FY + FH + 14.dp.toPx(), jx + 6.dp.toPx())
                /* SM57 proximity shadow pool + mic + cable */
                val mbx = gx + gw * (0.5f + micOffsetX * 0.30f)
                val mby = gy + gh * 0.44f
                drawCircle(Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(mbx, mby), radius = 46.dp.toPx()),
                    radius = 46.dp.toPx(), center = Offset(mbx, mby))
                drawOval(Color.Black.copy(alpha = 0.35f), topLeft = Offset(mbx - 56.dp.toPx(), mby + 10.dp.toPx()),
                    size = Size(44.dp.toPx(), 14.dp.toPx()))
                sm57Mic(mbx, mby, cell.bypassed, skin.ledColor, H - 30.dp.toPx(), mastDx = min(150f, W * 0.24f))
                drawLine(Color(0xFF14171D), Offset(mbx + 20.dp.toPx(), mby + 14.dp.toPx()),
                    Offset(jx, jy), 3.6f.dp.toPx(), cap = StrokeCap.Round)
            }
            /* live readout chips (top-right, subtle studio HUD) */
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val zone = if (micOffsetX < 0.42f) "SM57 · CAP" else if (micOffsetX > 0.62f) "SM57 · EDGE" else "SM57 · MID"
                HeroChip(zone, skin.ledColor)
                hiCutSpec?.let {
                    val v = cell.paramValues[it.index] ?: it.def
                    HeroChip("HI CUT " + if (abs(v) >= 1000f) "${(v / 100f).toInt() / 10f}k" else "${v.toInt()}", Color(0xFFCBD5E1))
                }
                blendSpec?.let {
                    val v = cell.paramValues[it.index] ?: it.def
                    HeroChip("BLEND ${v.toInt()}%", Color(0xFFCBD5E1))
                }
            }
        }
        /* slim brushed control strip for the non-mic params */
        if (stripSpecs.isNotEmpty()) {
            CabControlStrip(cell, stripSpecs, skin, onParamChanged, onAssignMidi)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().background(Color(0xFF101319)).padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("${mod.badge} · ${skin.speakerGrid.first * skin.speakerGrid.second}× SPEAKER",
                color = Color.White.copy(alpha = 0.6f), fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            /* PHASE Ø — native-engine polarity slot (rig_set_phase) */
            Text(
                if (cell.phase) "\u00d8 PHASE ON" else "\u00d8 PHASE 0",
                fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
                color = if (cell.phase) Color(0xFFBFDBFE) else Color.White.copy(alpha = 0.55f),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (cell.phase) Color(0x333B82F6) else Color.White.copy(alpha = 0.07f))
                    .border(1.dp, if (cell.phase) Color(0x803B82F6) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                    .clickable { onTogglePhase() }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(mod.name.uppercase(), fontStyle = FontStyle.Italic, fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp, color = skin.ledColor)
        }
        Text(
            text = if (micable) "DRAG THE SM57 ACROSS THE CONE (CAP ↔ EDGE)" else "STUDIO PRODUCT SHOT · ${mod.name.uppercase()}",
            color = Color(0xFF565D6C), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
            modifier = Modifier.padding(vertical = 5.dp)
        )
    }
}

/* ═══ B2. SLIM BRUSHED CONTROL STRIP (cab params not owned by the mic) ══ */
@Composable
private fun CabControlStrip(
    cell: MatrixSlotUiState,
    specs: List<com.scriptura.metropulse.rig.ParamSpec>,
    skin: Hardware3DSkin,
    onParamChanged: (Int, Float) -> Unit,
    onAssignMidi: (Int) -> Unit
) {
    val tm = rememberTextMeasurer(cacheSize = 64)
    var activeKnob by remember { mutableStateOf<Int?>(null) }
    var dragFrac by remember { mutableStateOf(0f) }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val perRow = remember(maxWidth) { panelPerRow(maxWidth.value) }
        val rows = remember(perRow, specs.size) { ceil(specs.size.toFloat() / perRow).toInt() }
        val knobRdp = remember(maxWidth, perRow) { min(12.5f, (maxWidth.value - 32f) / (perRow * 3.35f)) }
        val rowPitch = remember(knobRdp) { 2.9f * knobRdp + 12f }
        val canvasH = (rows * rowPitch + 1.5f * knobRdp + 46f).dp
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasH)
                .pointerInput(specs.size, perRow) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val centers = panelKnobCenters(size.width.toFloat(), specs.size, perRow,
                            panelKnobR(size.width.toFloat(), perRow, 12.5.dp.toPx()), 20.dp.toPx())
                        val hit = nearestCenter(down.position, centers)
                        val spec = hit?.let { specs.getOrNull(it) } ?: return@awaitEachGesture
                        activeKnob = hit
                        dragFrac = fracOf(spec, cell.paramValues[spec.index] ?: spec.def)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUp()) break
                            change.consume()
                            dragFrac = (dragFrac - change.positionChange().y / 160f).coerceIn(0f, 1f)
                            onParamChanged(spec.index, spec.min + (spec.max - spec.min) * dragFrac)
                        }
                        activeKnob = null
                    }
                }
                .pointerInput(specs.size, perRow) {
                    detectTapGestures(
                        onTap = { p ->
                            val centers = panelKnobCenters(size.width.toFloat(), specs.size, perRow,
                                panelKnobR(size.width.toFloat(), perRow, 12.5.dp.toPx()), 20.dp.toPx())
                            nearestCenter(p, centers)?.let { idx ->
                                specs.getOrNull(idx)?.let { onAssignMidi(it.index) }
                            }
                        },
                        onDoubleTap = { p ->
                            val centers = panelKnobCenters(size.width.toFloat(), specs.size, perRow,
                                panelKnobR(size.width.toFloat(), perRow, 12.5.dp.toPx()), 20.dp.toPx())
                            nearestCenter(p, centers)?.let { idx ->
                                specs.getOrNull(idx)?.let { onParamChanged(it.index, it.def) }
                            }
                        }
                    )
                }
        ) {
            val W = size.width; val H = size.height
            brushedPanel(8.dp.toPx(), 5.dp.toPx(), W - 16.dp.toPx(), H - 10.dp.toPx(),
                skin.panelA, skin.panelB, diamond = false, corner = 6.dp.toPx())
            screwAt(18.dp.toPx(), 14.dp.toPx(), 3f.dp.toPx())
            screwAt(W - 18.dp.toPx(), 14.dp.toPx(), 3f.dp.toPx())
            engrave(tm, "CONTROL DESK", Offset(52.dp.toPx(), 13.dp.toPx()), 5.6.sp,
                mix(skin.panelInk, skin.panelB, 0.3f), alpha = 0.62f, spacing = 1.2.sp)
            jewelLamp(W - 46.dp.toPx(), 14.dp.toPx(), 4.4f.dp.toPx(), skin.ledColor, !cell.bypassed, 0.5f)
            val knobRp = panelKnobR(W, perRow, 12.5.dp.toPx())
            val centers = panelKnobCenters(W, specs.size, perRow, knobRp, 20.dp.toPx())
            specs.forEachIndexed { i, spec ->
                val (cx, cy) = centers[i]
                val v = cell.paramValues[spec.index] ?: spec.def
                hardKnob(tm, cx, cy, knobRp, fracOf(spec, v),
                    if (cell.bypassed) Color(0xFF64748B) else skin.ledColor,
                    skin.panelInk, numerals = true, bypassed = cell.bypassed)
                knobLabel(tm, spec.label, cx, cy + knobRp * 1.42f + 4.dp.toPx(), skin.panelInk, small = true)
            }
        }
    }
}

/* ═══ C. 19" RACK FRONT (EQ / filter / IR-verb bodies in the cab range) ═ */
@Composable
private fun Rack3DFrontView(
    cell: MatrixSlotUiState,
    mod: CatalogModuleItem,
    skin: Hardware3DSkin,
    level: Float,
    onParamChanged: (Int, Float) -> Unit,
    onAssignMidi: (Int) -> Unit
) {
    val tm = rememberTextMeasurer(cacheSize = 96)
    var activeKnob by remember { mutableStateOf<Int?>(null) }
    var dragFrac by remember { mutableStateOf(0f) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
    ) {
        val specs = mod.params
        val perRow = remember(maxWidth) { panelPerRow(maxWidth.value) }
        val rows = remember(perRow, specs.size) { ceil(specs.size.toFloat() / perRow).toInt() }
        val knobRdp = remember(maxWidth, perRow) { min(13f, (maxWidth.value - 32f) / (perRow * 3.35f)) }
        val rowPitch = remember(knobRdp) { 2.9f * knobRdp + 12f }
        val canvasH = (RACK_RAIL_H.value * 2 + 46f + rows * rowPitch + 1.5f * knobRdp + 44f).dp

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasH)
                .pointerInput(mod.moduleId, cell.lane, cell.slot, perRow) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val centers = panelKnobCenters(size.width.toFloat(), specs.size, perRow,
                            panelKnobR(size.width.toFloat(), perRow, 13.dp.toPx()), rackKnobTopY())
                        val hit = nearestCenter(down.position, centers)
                        val spec = hit?.let { specs.getOrNull(it) } ?: return@awaitEachGesture
                        activeKnob = hit
                        dragFrac = fracOf(spec, cell.paramValues[spec.index] ?: spec.def)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUp()) break
                            change.consume()
                            dragFrac = (dragFrac - change.positionChange().y / 160f).coerceIn(0f, 1f)
                            onParamChanged(spec.index, spec.min + (spec.max - spec.min) * dragFrac)
                        }
                        activeKnob = null
                    }
                }
                .pointerInput(mod.moduleId, cell.lane, cell.slot, perRow) {
                    detectTapGestures(
                        onTap = { p ->
                            val centers = panelKnobCenters(size.width.toFloat(), specs.size, perRow,
                                panelKnobR(size.width.toFloat(), perRow, 13.dp.toPx()), rackKnobTopY())
                            nearestCenter(p, centers)?.let { idx ->
                                specs.getOrNull(idx)?.let { onAssignMidi(it.index) }
                            }
                        },
                        onDoubleTap = { p ->
                            val centers = panelKnobCenters(size.width.toFloat(), specs.size, perRow,
                                panelKnobR(size.width.toFloat(), perRow, 13.dp.toPx()), rackKnobTopY())
                            nearestCenter(p, centers)?.let { idx ->
                                specs.getOrNull(idx)?.let { onParamChanged(it.index, it.def) }
                            }
                        }
                    )
                }
        ) {
            val W = size.width; val H = size.height
            studioBackdrop(W, H)
            val rail = RACK_RAIL_H.toPx()
            /* rack rails top + bottom with mounting screws */
            listOf(4.dp.toPx() to rail, H - rail - 4.dp.toPx() to rail).forEach { (ry, rh) ->
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF9AA2AE), Color(0xFF5E6673), Color(0xFF39414F))),
                    topLeft = Offset(6.dp.toPx(), ry), size = Size(W - 12.dp.toPx(), rh), cornerRadius = CornerRadius(3.dp.toPx()))
                screwAt(22.dp.toPx(), ry + rh / 2f, 4.dp.toPx())
                screwAt(W - 22.dp.toPx(), ry + rh / 2f, 4.dp.toPx())
            }
            /* brushed front panel */
            val panelTop = rail + 12.dp.toPx()
            val panelBottom = H - rail - 12.dp.toPx()
            brushedPanel(14.dp.toPx(), panelTop, W - 28.dp.toPx(), panelBottom - panelTop,
                skin.panelA, skin.panelB, diamond = false, corner = 6.dp.toPx())
            /* title band */
            engrave(tm, mod.name.uppercase().take(24), Offset(W / 2, panelTop + 16.dp.toPx()),
                12.sp, skin.panelInk, serifItalic = true, spacing = 1.sp)
            engrave(tm, "SCRIPTURA RACK \u00b7 ${mod.badge}", Offset(W / 2, panelTop + 29.dp.toPx()),
                5.4.sp, mix(skin.panelInk, skin.panelB, 0.3f), alpha = 0.62f, spacing = 1.2.sp)
            jewelLamp(W - 40.dp.toPx(), panelTop + 18.dp.toPx(), 5.dp.toPx(), skin.ledColor, !cell.bypassed, level)
            screwAt(24.dp.toPx(), panelTop + 18.dp.toPx(), 3f.dp.toPx())
            /* knobs */
            val knobRp = panelKnobR(W, perRow, 13.dp.toPx())
            val centers = panelKnobCenters(W, specs.size, perRow, knobRp, rackKnobTopY())
            specs.forEachIndexed { i, spec ->
                val (cx, cy) = centers[i]
                val v = cell.paramValues[spec.index] ?: spec.def
                hardKnob(tm, cx, cy, knobRp, fracOf(spec, v),
                    if (cell.bypassed) Color(0xFF64748B) else skin.ledColor,
                    skin.panelInk, numerals = true, bypassed = cell.bypassed)
                knobLabel(tm, spec.label, cx, cy + knobRp * 1.42f + 4.dp.toPx(), skin.panelInk, small = true)
            }
        }
    }
}

/* rack knob region starts below the title band */
private fun Density.rackKnobTopY(): Float = RACK_RAIL_H.toPx() + 12.dp.toPx() + 38.dp.toPx()

/* ═══ D. PHOTOREAL DIE-CAST STOMPBOX / ROCKER TREADLE ════════════════ */
@Composable
private fun Pedal3DStompboxView(
    cell: MatrixSlotUiState,
    mod: CatalogModuleItem,
    skin: Hardware3DSkin,
    level: Float,
    onParamChanged: (Int, Float) -> Unit,
    onToggleBypass: () -> Unit,
    onAssignMidi: (Int) -> Unit
) {
    val tm = rememberTextMeasurer(cacheSize = 96)
    var activeKnob by remember { mutableStateOf<Int?>(null) }
    var dragFrac by remember { mutableStateOf(0f) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(22.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
    ) {
        val specs = mod.params
        val perRow = remember(maxWidth) { panelPerRow(maxWidth.value - 40f, max = 4) }
        val rows = remember(perRow, specs.size) { ceil(specs.size.toFloat() / perRow).toInt() }
        val knobRdp = remember(maxWidth, perRow) { min(12.5f, (maxWidth.value - 72f) / (perRow * 3.35f)) }
        val rowPitch = remember(knobRdp) { 2.9f * knobRdp + 12f }
        val knobSpan = rows * rowPitch + 1.5f * knobRdp + 16f
        val canvasH = (PEDAL_TOP_H.value + 34f + 6f + 1.5f * knobRdp + rowPitch * (rows - 1) +
                1.42f * knobRdp + 19f + 16f + PEDAL_FS_H.value - 10f + 14f).dp

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasH)
                .pointerInput(mod.moduleId, cell.lane, cell.slot, perRow) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val centers = pedalKnobCenters(size.width.toFloat(), size.height.toFloat(), specs.size, perRow)
                        val hit = nearestCenter(down.position, centers)
                        val spec = hit?.let { specs.getOrNull(it) } ?: return@awaitEachGesture
                        activeKnob = hit
                        dragFrac = fracOf(spec, cell.paramValues[spec.index] ?: spec.def)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUp()) break
                            change.consume()
                            dragFrac = (dragFrac - change.positionChange().y / 160f).coerceIn(0f, 1f)
                            onParamChanged(spec.index, spec.min + (spec.max - spec.min) * dragFrac)
                        }
                        activeKnob = null
                    }
                }
                .pointerInput(mod.moduleId, cell.lane, cell.slot, perRow) {
                    detectTapGestures(
                        onTap = { p ->
                            val (Wd, Hd) = size.width.toFloat() to size.height.toFloat()
                            if (inPedalStompZone(p, Wd, Hd, specs.size, perRow)) {
                                onToggleBypass(); return@detectTapGestures
                            }
                            val centers = pedalKnobCenters(Wd, Hd, specs.size, perRow)
                            nearestCenter(p, centers)?.let { idx ->
                                specs.getOrNull(idx)?.let { onAssignMidi(it.index) }
                            }
                        },
                        onDoubleTap = { p ->
                            val centers = pedalKnobCenters(size.width.toFloat(), size.height.toFloat(), specs.size, perRow)
                            nearestCenter(p, centers)?.let { idx ->
                                specs.getOrNull(idx)?.let { onParamChanged(it.index, it.def) }
                            }
                        }
                    )
                }
        ) {
            val W = size.width; val H = size.height
            val accent = if (cell.bypassed) Color(0xFF64748B) else skin.ledColor
            studioBackdrop(W, H)
            /* body geometry */
            val bodyW = min(W - 24.dp.toPx(), 340.dp.toPx())
            val bx = (W - bodyW) / 2f
            val bodyTop = PEDAL_TOP_H.toPx()
            val knobsTop = bodyTop + 34.dp.toPx()
            val nameY = knobsTop + 6.dp.toPx() + 1.5f * panelKnobR(W, perRow, 12.5.dp.toPx()) +
                    rowPitchFor(panelKnobR(W, perRow, 12.5.dp.toPx()), this) * (rows - 1) + 1.42f * panelKnobR(W, perRow, 12.5.dp.toPx()) + 19.dp.toPx()
            val stompTop = nameY + 16.dp.toPx()
            val bodyBottom = stompTop + PEDAL_FS_H.toPx() - 10.dp.toPx()
            val bodyH = bodyBottom - bodyTop
            contactShadow(W / 2f, bodyBottom + 8.dp.toPx(), bodyW * 0.9f)
            /* die-cast body */
            drawRoundRect(Brush.verticalGradient(listOf(lighten(skin.bodyTop, 0.20f), skin.bodyTop, darken(skin.bodyBottom, 0.08f))),
                topLeft = Offset(bx, bodyTop), size = Size(bodyW, bodyH), cornerRadius = CornerRadius(18.dp.toPx()))
            clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(bx, bodyTop, bx + bodyW, bodyTop + bodyH, CornerRadius(18.dp.toPx()))) }) {
                /* side sheen */
                drawRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.16f))),
                    topLeft = Offset(bx, bodyTop), size = Size(bodyW, bodyH))
                /* cast grain */
                for (i in 0 until 180) {
                    val px = bx + seeded(i + 55) * bodyW
                    val py = bodyTop + seeded(i + 755) * bodyH
                    drawCircle(if (seeded(i + 91) > 0.5f) Color.White.copy(alpha = 0.035f) else Color.Black.copy(alpha = 0.05f),
                        radius = 0.8.dp.toPx(), center = Offset(px, py))
                }
                /* top sheen */
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)),
                    topLeft = Offset(bx, bodyTop), size = Size(bodyW, bodyH * 0.14f))
            }
            drawRoundRect(Color(0x8A000000), topLeft = Offset(bx, bodyTop), size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(18.dp.toPx()), style = Stroke(1.6f.dp.toPx()))
            drawRoundRect(Color(0x30FFFFFF), topLeft = Offset(bx + 1.dp.toPx(), bodyTop + 1.dp.toPx()),
                size = Size(bodyW - 2.dp.toPx(), bodyH - 2.dp.toPx()), cornerRadius = CornerRadius(17.dp.toPx()), style = Stroke(1.dp.toPx()))
            /* corner screws */
            listOf(Offset(bx + 13.dp.toPx(), bodyTop + 13.dp.toPx()),
                Offset(bx + bodyW - 13.dp.toPx(), bodyTop + 13.dp.toPx()),
                Offset(bx + 13.dp.toPx(), bodyBottom - 13.dp.toPx()),
                Offset(bx + bodyW - 13.dp.toPx(), bodyBottom - 13.dp.toPx())).forEach { p -> screwAt(p.x, p.y, 3.6f.dp.toPx()) }
            /* I/O jack plate at the top edge */
            drawRoundRect(Color(0xFF0B0D11), topLeft = Offset(bx + 22.dp.toPx(), bodyTop + 8.dp.toPx()),
                size = Size(bodyW - 44.dp.toPx(), 18.dp.toPx()), cornerRadius = CornerRadius(5.dp.toPx()))
            val jy = bodyTop + 17.dp.toPx()
            inputJack(bx + bodyW * 0.34f, jy, 5.4f.dp.toPx(), bodyBottom + 10.dp.toPx(), bx + bodyW * 0.34f - 4.dp.toPx())
            inputJack(bx + bodyW * 0.66f, jy, 5.4f.dp.toPx(), bodyBottom + 10.dp.toPx(), bx + bodyW * 0.66f + 4.dp.toPx())
            engrave(tm, "IN", Offset(bx + bodyW * 0.34f, bodyTop + 30.dp.toPx()), 5.sp, mix(skin.panelInk, skin.bodyTop, 0.45f), alpha = 0.7f)
            engrave(tm, "OUT", Offset(bx + bodyW * 0.66f, bodyTop + 30.dp.toPx()), 5.sp, mix(skin.panelInk, skin.bodyTop, 0.45f), alpha = 0.7f)
            /* knobs + labels */
            val knobRp = panelKnobR(W, perRow, 12.5.dp.toPx())
            val centers = pedalKnobCenters(W, H, specs.size, perRow)
            specs.forEachIndexed { i, spec ->
                val (cx, cy) = centers[i]
                val v = cell.paramValues[spec.index] ?: spec.def
                hardKnob(tm, cx, cy, knobRp, fracOf(spec, v), accent, skin.panelInk, numerals = true, bypassed = cell.bypassed)
                knobLabel(tm, spec.label, cx, cy + knobRp * 1.42f + 4.dp.toPx(), skin.panelInk, small = true)
            }
            /* nameplate + CHECK LED */
            jewelLamp(bx + 30.dp.toPx(), nameY + 2.dp.toPx(), 5.dp.toPx(), Color(0xFFEF4444), !cell.bypassed, 0.5f + level * 0.4f)
            engrave(tm, mod.name.uppercase().take(20), Offset(bx + bodyW / 2f + 8.dp.toPx(), nameY + 2.dp.toPx()),
                11.sp, skin.panelInk, serifItalic = true, spacing = 1.sp)
            engrave(tm, "SCRIPTURA", Offset(bx + bodyW / 2f + 8.dp.toPx(), nameY + 12.dp.toPx()), 5.sp,
                mix(skin.panelInk, skin.bodyTop, 0.45f), alpha = 0.6f, spacing = 1.6.sp)
            /* footswitch / treadle */
            if (skin.isTreadlePedal) {
                val tY = stompTop + 6.dp.toPx(); val tH = PEDAL_FS_H.toPx() - 22.dp.toPx()
                drawRoundRect(Color(0x88000000), topLeft = Offset(bx + 26.dp.toPx(), tY + 6.dp.toPx()),
                    size = Size(bodyW - 52.dp.toPx(), tH), cornerRadius = CornerRadius(10.dp.toPx()))
                drawRoundRect(Brush.verticalGradient(listOf(lighten(skin.bodyTop, 0.34f), darken(skin.bodyTop, 0.16f))),
                    topLeft = Offset(bx + 26.dp.toPx(), tY), size = Size(bodyW - 52.dp.toPx(), tH), cornerRadius = CornerRadius(10.dp.toPx()))
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)),
                    topLeft = Offset(bx + 30.dp.toPx(), tY + 2.dp.toPx()), size = Size(bodyW - 60.dp.toPx(), tH * 0.35f), cornerRadius = CornerRadius(8.dp.toPx()))
                drawLine(Color(0x66000000), Offset(bx + 34.dp.toPx(), tY + tH / 2f), Offset(bx + bodyW - 34.dp.toPx(), tY + tH / 2f), 2.dp.toPx())
                drawLine(Color(0x24FFFFFF), Offset(bx + 34.dp.toPx(), tY + tH / 2f + 1.dp.toPx()), Offset(bx + bodyW - 34.dp.toPx(), tY + tH / 2f + 1.dp.toPx()), 1.dp.toPx())
                engrave(tm, "ROCKER TREADLE \u2014 TAP", Offset(W / 2, bodyBottom + 9.dp.toPx()), 6.sp,
                    mix(skin.panelInk, skin.bodyTop, 0.5f), alpha = 0.6f, spacing = 1.sp)
            } else {
                val fx = W / 2f; val fy = stompTop + PEDAL_FS_H.toPx() * 0.46f
                drawOval(Color.Black.copy(alpha = 0.45f), topLeft = Offset(fx - 26.dp.toPx(), fy + 4.dp.toPx()), size = Size(52.dp.toPx(), 16.dp.toPx()))
                /* hex nut base */
                val hex = Path()
                for (i in 0 until 6) {
                    val a = i / 6f * 2f * PI.toFloat() + 0.26f
                    val px = fx + cos(a) * 24.dp.toPx(); val py = fy - 2.dp.toPx() + sin(a) * 14.dp.toPx()
                    if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
                }
                hex.close()
                drawPath(hex, Brush.horizontalGradient(listOf(Color(0xFF9AA2AE), Color(0xFF5E6673), Color(0xFF2E3440)),
                    startX = fx - 24.dp.toPx(), endX = fx + 24.dp.toPx()))
                drawPath(hex, Color(0x88000000), style = Stroke(1.4f.dp.toPx()))
                /* chrome dome */
                drawCircle(Brush.radialGradient(listOf(Color(0xFFF2F5F9), Color(0xFFAEB6C2), Color(0xFF5E6673), Color(0xFF39414F)),
                    center = Offset(fx - 8.dp.toPx(), fy - 8.dp.toPx()), radius = 24.dp.toPx()),
                    radius = 19.dp.toPx(), center = Offset(fx, fy - 4.dp.toPx()))
                drawOval(Color.White.copy(alpha = if (cell.bypassed) 0.35f else 0.75f),
                    topLeft = Offset(fx - 15.dp.toPx(), fy - 15.dp.toPx()), size = Size(13.dp.toPx(), 7.dp.toPx()))
                engrave(tm, "3PDT STOMP \u2014 TAP TO ${if (cell.bypassed) "ENGAGE" else "BYPASS"}",
                    Offset(W / 2, bodyBottom + 9.dp.toPx()), 6.sp, mix(skin.panelInk, skin.bodyTop, 0.5f), alpha = 0.6f, spacing = 1.sp)
            }
            if (cell.bypassed) {
                drawRoundRect(Color.Black.copy(alpha = 0.18f), topLeft = Offset(bx, bodyTop), size = Size(bodyW, bodyH), cornerRadius = CornerRadius(18.dp.toPx()))
            }
        }
    }
}

/* pedal knob centers — knobs live inside the die-cast body */
private fun Density.pedalKnobCenters(W: Float, H: Float, n: Int, perRow: Int): List<Offset> {
    val bodyW = min(W - 24.dp.toPx(), 340.dp.toPx())
    val bx = (W - bodyW) / 2f
    val bodyTop = PEDAL_TOP_H.toPx()
    val knobRp = panelKnobR(W, perRow, 12.5.dp.toPx())
    val pitch = rowPitchFor(knobRp, this)
    val pad = 26.dp.toPx()
    val spanL = bx + pad; val spanR = bx + bodyW - pad
    val out = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val row = i / perRow
        val inRow = min(perRow, n - row * perRow)
        val col = i % perRow
        val cx = if (inRow > 1) spanL + (spanR - spanL) * col / (inRow - 1) else (spanL + spanR) / 2f
        val cy = bodyTop + 46.dp.toPx() + 1.5f * knobRp + pitch * row
        out.add(Offset(cx, cy))
    }
    return out
}

/* stomp / treadle tap zone (lower body) */
private fun Density.inPedalStompZone(p: Offset, W: Float, H: Float, n: Int, perRow: Int): Boolean {
    val bodyW = min(W - 24.dp.toPx(), 340.dp.toPx())
    val bx = (W - bodyW) / 2f
    val knobRp = panelKnobR(W, perRow, 12.5.dp.toPx())
    val pitch = rowPitchFor(knobRp, this)
    val rows = ceil(n.toFloat() / perRow).toInt()
    val stompTop = PEDAL_TOP_H.toPx() + 46.dp.toPx() + 1.5f * knobRp + pitch * (rows - 1) +
            1.42f * knobRp + 28.dp.toPx()
    return p.x > bx + 14.dp.toPx() && p.x < bx + bodyW - 14.dp.toPx() && p.y > stompTop
}

/* small glass readout chip used on the cab stage */
@Composable
private fun HeroChip(text: String, accent: Color) {
    Text(
        text,
        color = accent, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xC80A0D12))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

