/* TetradTheme.kt — the Tetrad (Quad Cortex stock look) chrome palette, fonts and
   fixed data colours, ported 1:1 from tetrad-theme / tetrad-assets (GPL-3.0).
   Canvas is a fixed 800×480 virtual stage; all screen builders draw in those
   coordinates so the layout matches the reference UI pixel for pixel. */
package com.scriptura.metropulse.tetrad

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.Font
import scriptura.composeapp.generated.resources.Res
import scriptura.composeapp.generated.resources.ibm_plex_sans_bold
import scriptura.composeapp.generated.resources.ibm_plex_sans_medium
import scriptura.composeapp.generated.resources.ibm_plex_sans_regular

/* ── Stock palette (tokens §2) — exact stock QColor constants ─────── */
data class TetradPalette(
    val background: Color,
    val canvas: Color,
    val panel: Color,
    val surface: Color,
    val rowSelected: Color,
    val section: Color,
    val divider: Color,
    val scrollbar: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val cable: Color,
    val accent: Color,
    val accentFill: Color,
    val onAccent: Color,
    val action: Color,
    val danger: Color,
    val warning: Color,
) {
    /** Linear mix of one colour role toward [other]; amount 0..255 (Rgb::mix semantics). */
    private fun roleMix(base: Color, other: Color, amount: Int): Color = base.mix(other, amount)

    companion object {
        val STOCK = TetradPalette(
            background = Color(0xFF121212), canvas = Color(0xFF000000),
            panel = Color(0xFF2E2E2E), surface = Color(0xFF1E1E1E),
            rowSelected = Color(0xFF252525), section = Color(0xFF404040),
            divider = Color(0xFF121212), scrollbar = Color(0xFF373737),
            text = Color(0xFFFFFFFF), muted = Color(0xFF959595),
            faint = Color(0xFF616161), cable = Color(0xFFC1C1C1),
            accent = Color(0xFF45F862), accentFill = Color(0xFF17291A),
            onAccent = Color(0xFF000000), action = Color(0xFF1A3AF8),
            danger = Color(0xFFFF2727), warning = Color(0xFFFFD236),
        )
        val STAGE_CONTRAST = TetradPalette(
            background = Color(0xFF101010), canvas = Color(0xFF000000),
            panel = Color(0xFF2A2A2A), surface = Color(0xFF1A1A1A),
            rowSelected = Color(0xFF242424), section = Color(0xFF3A3A3A),
            divider = Color(0xFF101010), scrollbar = Color(0xFF4A4A4A),
            text = Color(0xFFFFFFFF), muted = Color(0xFFC8C8C8),
            faint = Color(0xFF8C8C8C), cable = Color(0xFFFFFFFF),
            accent = Color(0xFFFFE100), accentFill = Color(0xFF1A1700),
            onAccent = Color(0xFF000000), action = Color(0xFF2F6BFF),
            danger = Color(0xFFFF3B3B), warning = Color(0xFFFF9F1A),
        )
        val SLATE = TetradPalette(
            background = Color(0xFF10151B), canvas = Color(0xFF090C10),
            panel = Color(0xFF26303B), surface = Color(0xFF1A222B),
            rowSelected = Color(0xFF202932), section = Color(0xFF354251),
            divider = Color(0xFF10151B), scrollbar = Color(0xFF2F3A46),
            text = Color(0xFFEEF3F8), muted = Color(0xFF9AA8B6),
            faint = Color(0xFF627080), cable = Color(0xFFB8C4D0),
            accent = Color(0xFF5AA9FF), accentFill = Color(0xFF14243A),
            onAccent = Color(0xFF000000), action = Color(0xFF3B5BDB),
            danger = Color(0xFFFF5C5C), warning = Color(0xFFFFD166),
        )
        val EMBER = TetradPalette(
            background = Color(0xFF15110E), canvas = Color(0xFF0B0806),
            panel = Color(0xFF2F2621), surface = Color(0xFF211A16),
            rowSelected = Color(0xFF29211C), section = Color(0xFF42362F),
            divider = Color(0xFF15110E), scrollbar = Color(0xFF3A2F28),
            text = Color(0xFFFFF6EE), muted = Color(0xFFB8A596),
            faint = Color(0xFF75665B), cable = Color(0xFFD6C4B5),
            accent = Color(0xFFFFA53A), accentFill = Color(0xFF2E1F10),
            onAccent = Color(0xFF000000), action = Color(0xFFC4471C),
            danger = Color(0xFFFF4D4D), warning = Color(0xFFFFD23F),
        )
    }
}

/** Linear mix toward [other]; amount 0..255 (Rgb::mix semantics) — the display-list
 *  colour algebra used everywhere (bypassed tiles, pressed fills, dimmed arcs). */
fun Color.mix(other: Color, amount: Int): Color {
    val t = amount.coerceIn(0, 255) / 255f
    fun ch(a: Float, b: Float) = a + (b - a) * t
    return Color(ch(red, other.red), ch(green, other.green), ch(blue, other.blue), 1f)
}

/* Tone constants (tone.rs) */
val TAB_IDLE = Color(0xFF181C18)
val TAB_ACTIVE = Color(0xFF102818)
val TAB_ACTIVE_EDGE = Color(0xFF30C848)
val CARD_GREY = Color(0xFF282C28)
val PAGE_GREY = Color(0xFF101010)
val GREY_VEIL = Color(0xFF636763)
const val GREY_VEIL_ALPHA = 166
val LOADING_VEIL = Color(0xFF323232)
val SCENE_MENU_FILL = Color(0xFF313431)
val STACK_FILL = Color(0xFF373737)
val CLIP_FILL = Color(0xFF510909)
val GATE_REDUCTION = Color(0xFFFF7000)
val TUNER_IN = Color(0xFF00FF00)

/* ── Fixed data colours (not themed) ──────────────────────────────── */

/** Stock swatch palette in stock order (scene colours). */
val SWATCHES: List<Color> = listOf(
    Color(0xFFFF2727), Color(0xFF6954FF), Color(0xFFFFD236), Color(0xFF0A74E0),
    Color(0xFFFF7000), Color(0xFF00FFDD), Color(0xFFFF02C2), Color(0xFF87DAFF),
    Color(0xFF45F862), Color(0xFF3500F1), Color(0xFFFFFFFF),
)

/** Slot letter colours A–H (Gig title / preset list ids). */
val SLOT_COLOURS: List<Color> = listOf(
    SWATCHES[8], SWATCHES[3], SWATCHES[4], SWATCHES[6],
    SWATCHES[7], SWATCHES[1], SWATCHES[2], SWATCHES[0],
)

/** Stock block category colours (fixed data). */
object BlockHue {
    val DRIVE = Color(0xFFFF7000)
    val AMP = Color(0xFFFF2727)
    val DYNAMICS = Color(0xFF45F862)
    val TIME = Color(0xFF00FFDD)
    val MODULATION = Color(0xFF3500F1)
    val NEUTRAL = Color(0xFF959595)
    val EQ = Color(0xFF0A74E0)
    val MIXER = Color(0xFFFF0756)
    val CAB = Color(0xFF6954FF)
    val PITCH = Color(0xFFFFD236)
    val FILTER = Color(0xFF87DAFF)
    val SYNTH = Color(0xFFE44A5D)
    val OTHER = Color(0xFFFFFFFF)
}

/* ── Fonts: IBM Plex Sans, the stock ZenUI family (vendored OFL) ──── */
object TetradFonts {
    /* State so the probe flip (Sans → Plex) invalidates whatever read it in
     * composition/draw — stale Sans frames self-correct the next frame. */
    val family = mutableStateOf<FontFamily>(FontFamily.SansSerif)
    /* bumped ONCE per actual family switch — TetradTexter keys its layout
     * cache on it, without per-recomposition identity churn */
    var generation: Int = 0
        private set

    internal fun onFamilySwitched() {
        generation++
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
fun rememberTetradFontFamily() {
    /* iOS loads font bytes synchronously during composition (runBlocking in
     * ResourceState.blocking) and composable calls can't sit inside
     * try/catch/remember-lambdas. So probe ONE font resource first — suspend,
     * catchable — and build the Plex family directly in composition only when
     * it succeeded. A missing/incomplete compose-resources set (bad IPA
     * packaging, container-host extraction quirks) now degrades to the system
     * sans family instead of crashing the whole app (the v1.38.1
     * MissingResourceException startup crash). */
    var plexReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        plexReady = runCatching {
            Res.readBytes("font/ibm_plex_sans_regular.ttf").isNotEmpty()
        }.getOrDefault(false)
    }
    var published by remember { mutableStateOf(false) }
    if (published != plexReady) {
        published = plexReady
        TetradFonts.family.value = if (plexReady) FontFamily(
            Font(Res.font.ibm_plex_sans_regular, FontWeight.Normal),
            Font(Res.font.ibm_plex_sans_medium, FontWeight.Medium),
            Font(Res.font.ibm_plex_sans_bold, FontWeight.Bold),
        ) else FontFamily.SansSerif
        TetradFonts.onFamilySwitched()
    }
}

/* ── Stock size/weight pairs (tokens §3) ──────────────────────────── */
data class TetradFont(val size: Int, val weight: FontWeight)

val SMALL_BOLD = TetradFont(14, FontWeight.Medium)
val CAPTION = TetradFont(14, FontWeight.Normal)
val BODY = TetradFont(16, FontWeight.Normal)
val BODY_BOLD = TetradFont(16, FontWeight.Medium)
val MEDIUM = TetradFont(18, FontWeight.Normal)
val MEDIUM_BOLD = TetradFont(18, FontWeight.Medium)
val LARGE = TetradFont(20, FontWeight.Normal)
val LARGE_BOLD = TetradFont(20, FontWeight.Medium)
val XLARGE_BOLD = TetradFont(32, FontWeight.Bold)
val HUGE_BOLD = TetradFont(70, FontWeight.Medium)

/** Stage size — the Quad Cortex display is the design MINIMUM. The stage
 *  always FILLS the window with NO letterbox black bars: TetradStage scales
 *  the canvas by min(winW/800, winH/480) and then GROWS the virtual canvas
 *  (T_WIDTH when the window is wider than 5:3, T_HEIGHT when it is taller)
 *  to the exact window aspect, so the design grid stays intact and the
 *  leftover space is painted canvas, not black letterbox. */
var T_WIDTH = 800
    private set
var T_HEIGHT = 480
    private set

/** Grows the virtual stage to the window aspect (never below the design
 *  minimum). Called by TetradStage before every layout rebuild. */
fun setStageDims(widthPx: Int, heightPx: Int) {
    T_WIDTH = widthPx.coerceAtLeast(800)
    T_HEIGHT = heightPx.coerceAtLeast(480)
}

/** x of a control whose RIGHT edge sits [inset] virtual px from the right
 *  edge — right-anchored layout survives the widened canvas. */
fun RX(inset: Int): Int = T_WIDTH - inset
const val TOP_BAR = 52
const val HEADER = 96
