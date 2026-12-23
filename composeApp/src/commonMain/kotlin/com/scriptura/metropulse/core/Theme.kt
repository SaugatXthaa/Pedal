package com.scriptura.metropulse.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/* MetroPulse palettes — ported from the web app THEMES + METAL overrides.
 * Two palettes (COLD BLUES / METAL) × two modes (dark / light).
 *
 * DARK retint (user: "metronome is not adopting dark mode"): the old dark
 * palettes were MEDIUM surfaces (slate-blue #59699A / steel #54606F) lifted
 * from the web design — next to the app's deep navy dark mode they read as
 * a light screen that ignores the theme. The dark palettes now use the SAME
 * tokens as the app's dark mode (Scriptura bg #0B111E / card #111827 and
 * METAL #10151B / #181F27), so the metronome genuinely looks dark like
 * every other section; layout, geometry, accents and the light mode stay
 * untouched. */

data class MetroPalette(
    val bg: Color,
    val sheet: Color,
    val ink: Color,
    val dim: Color,
    val faint: Color,
    val acc: Color,
    val knobHi: Color,
    val knobLo: Color,
    val tick: Color,
)

private val COLD_DARK = MetroPalette(
    bg = Color(0xFF0B111E), sheet = Color(0xFF111827), ink = Color(0xFFFFFFFF),
    dim = Color(0xB3FFFFFF), faint = Color(0x59FFFFFF),
    acc = Color(0xFF8FE7F7), knobHi = Color(0xFF1F2B47), knobLo = Color(0xFF121B30),
    tick = Color(0x66FFFFFF),
)

private val COLD_LIGHT = MetroPalette(
    bg = Color(0xFFF2F3F7), sheet = Color(0xFFFFFFFF), ink = Color(0xFF3B4262),
    dim = Color(0x9E3B4262), faint = Color(0x4D3B4262),
    acc = Color(0xFF7B6FEA), knobHi = Color(0xFFFFFFFF), knobLo = Color(0xFFE2E4EF),
    tick = Color(0x4D3B4262),
)

private val METAL_DARK = MetroPalette(
    bg = Color(0xFF10151B), sheet = Color(0xFF181F27), ink = Color(0xFFFFFFFF),
    dim = Color(0xB3FFFFFF), faint = Color(0x59FFFFFF),
    acc = Color(0xFF8FE7F7), knobHi = Color(0xFF27313D), knobLo = Color(0xFF171E26),
    tick = Color(0x66FFFFFF),
)

private val METAL_LIGHT = MetroPalette(
    bg = Color(0xFFECEEF1), sheet = Color(0xFFFFFFFF), ink = Color(0xFF454F5E),
    dim = Color(0x9E454F5E), faint = Color(0x4D454F5E),
    acc = Color(0xFF8FE7F7), knobHi = Color(0xFF67737F), knobLo = Color(0xFFDCE0E6),
    tick = Color(0x4D454F5E),
)

fun metroPalette(pal: String, theme: String): MetroPalette =
    if (pal == "metal") (if (theme == "light") METAL_LIGHT else METAL_DARK)
    else (if (theme == "light") COLD_LIGHT else COLD_DARK)

/* Tuner page palette — THEME-AWARE. The tuner used to be hardcoded to the
 * light reference look (user: "guitar tuner is not adopting any themes, its
 * only showing white even when the app is dark"). Now every screen, including
 * the whole Guitar tab, follows the App Theme selected in Settings:
 * LIGHT = the original IMG_5907/IMG_6254 reference palette (pixel-identical),
 * DARK  = the Scriptura dark navy family (same tokens as the reader). The
 * gauge panel itself stays a black instrument display in both themes, exactly
 * like the reference screenshots. */
data class TunerPalette(
    val pageBg: Color,
    val ink: Color,
    val titleInk: Color,
    val pillBg: Color,
    val gaugeStroke1: Color,
    val gaugeStroke2: Color,
    val gaugeStroke3: Color,
    val labelBright: Color,
    val labelDim: Color,
    val statusIdle: Color,
    val statusOff: Color,
    val statusGood: Color,
    val glowGood: Color,
    val glowOff: Color,
    val stringLabel: Color,
    val pegBg: Color,
    val pegInk: Color,
    val pegOn: Color,
    val sheetBg: Color,
    val sheetCard: Color,
    val sheetText: Color,
    val sheetSub: Color,
    val sheetHead: Color,
    val mint: Color,
)

/* LIGHT — the original reference palette (IMG_5907 / IMG_6254), unchanged */
private val TUNER_LIGHT = TunerPalette(
    pageBg = Color(0xFFECEDEF),
    ink = Color(0xFF1B1F24),
    titleInk = Color(0xFF111827),
    pillBg = Color(0xFFFFFFFF),
    gaugeStroke1 = Color(0xFFFAFAFA),
    gaugeStroke2 = Color(0xFFFCFDFD),
    gaugeStroke3 = Color(0xFFFFFFFF),
    labelBright = Color(0xFFEFF1F3),
    labelDim = Color(0xFFC7CCD2),
    statusIdle = Color(0xFFA8ADB5),
    statusOff = Color(0xFFFF5252),   // RED off-tune indicator (user: "show red indicator with pull up / pull down"),
    statusGood = Color(0xFF7CEFC8),
    glowGood = Color(0xFF7CEFC8),
    glowOff = Color(0xFFFF5A3C),
    stringLabel = Color(0xFF9AA1A9),
    pegBg = Color(0xFFFFFFFF),
    pegInk = Color(0xFF1B1F24),
    pegOn = Color(0xFFF05A3C),
    sheetBg = Color(0xFF101013),
    sheetCard = Color(0xFF1C1C21),
    sheetText = Color(0xFFE4E4E7),
    sheetSub = Color(0xFFA1A1AA),
    sheetHead = Color(0xFF71717A),
    mint = Color(0xFF4ECDA2),
)

/* DARK — the Scriptura dark family so the tuner melts into the rest of the app */
private val TUNER_DARK = TunerPalette(
    pageBg = Color(0xFF0B111E),
    ink = Color(0xFFF3F1ED),
    titleInk = Color(0xFFF3F1ED),
    pillBg = Color(0xFF111827),
    gaugeStroke1 = Color(0xFFFAFAFA),
    gaugeStroke2 = Color(0xFFFCFDFD),
    gaugeStroke3 = Color(0xFFFFFFFF),
    labelBright = Color(0xFFEFF1F3),
    labelDim = Color(0xFFC7CCD2),
    statusIdle = Color(0xFFA8ADB5),
    statusOff = Color(0xFFFF5252),   // RED off-tune indicator (user: "show red indicator with pull up / pull down"),
    statusGood = Color(0xFF7CEFC8),
    glowGood = Color(0xFF7CEFC8),
    glowOff = Color(0xFFFF5A3C),
    stringLabel = Color(0xFF9AA1A9),
    pegBg = Color(0xFF1B2232),
    pegInk = Color(0xFFF3F1ED),
    pegOn = Color(0xFFF05A3C),
    sheetBg = Color(0xFF0B111E),
    sheetCard = Color(0xFF111827),
    sheetText = Color(0xFFF3F1ED),
    sheetSub = Color(0xFF8F96A3),
    sheetHead = Color(0xFF6A7181),
    mint = Color(0xFF4ECDA2),
)

@Composable
@ReadOnlyComposable
fun tunerColors(dark: Boolean, pal: String? = null): TunerPalette {
    val base = if (dark) TUNER_DARK else TUNER_LIGHT
    // the selected App Theme palette ("cold" | "metal") — the whole Guitar
    // tab (tuner, heads, pickers) follows it like every other screen; only
    // the page/surface tints shift for METAL, the gauge internals, arcs,
    // indicators and the calibration geometry never change
    val p = pal ?: LocalMetroPal.current
    if (p != "metal") return base
    return if (dark) base.copy(
        pageBg = Color(0xFF10151B),
        pillBg = Color(0xFF1A212B),
        pegBg = Color(0xFF232C36),
        sheetBg = Color(0xFF10151B),
        sheetCard = Color(0xFF181F27),
    ) else base.copy(
        pageBg = Color(0xFFECEEF1),
    )
}
