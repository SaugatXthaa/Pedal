package com.scriptura.metropulse.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/* Scriptura app-wide design system — ported 1:1 from the web app's Tailwind
 * theme (index.css :root / .dark HSL tokens). Warm parchment surfaces, deep
 * navy ink, gold accent; Crimson Pro serif display + Inter body. */

data class ScripturaColors(
    val background: Color,
    val foreground: Color,
    val card: Color,
    val primary: Color,
    val primaryFg: Color,
    val secondary: Color,
    val muted: Color,
    val mutedFg: Color,
    val accent: Color,
    val border: Color,
    val isDark: Boolean,
)

/* HSL(40 30% 97%) … exact hex conversions of the web tokens */
val SCRIPTURA_LIGHT = ScripturaColors(
    background = Color(0xFFFAF8F5),
    foreground = Color(0xFF0F1729),
    card = Color(0xFFFDFDFC),
    primary = Color(0xFF1F2B51),
    primaryFg = Color(0xFFFAF8F5),
    secondary = Color(0xFFF5EDE0),
    muted = Color(0xFFF3F1ED),
    mutedFg = Color(0xFF6A7181),
    accent = Color(0xFFD99726),
    border = Color(0xFFE7E2DA),
    isDark = false,
)

/* .dark — the theme the reference screenshots use */
val SCRIPTURA_DARK = ScripturaColors(
    background = Color(0xFF0B111E),
    foreground = Color(0xFFF3F1ED),
    card = Color(0xFF111827),
    primary = Color(0xFFDDA23C),
    primaryFg = Color(0xFF0B111E),
    secondary = Color(0xFF20283C),
    muted = Color(0xFF1B2232),
    mutedFg = Color(0xFF8F96A3),
    accent = Color(0xFFD99726),
    border = Color(0xFF242D42),
    isDark = true,
)

val LocalScriptura = staticCompositionLocalOf { SCRIPTURA_DARK }

/* The selected App Theme PALETTE ("cold" | "metal") — Settings' COLD BLUES /
 * METAL chips (web THEMES). Provided once at the App root so every screen's
 * scripturaTheme() call — and the tuner palette — follows the palette the
 * user picked (user: "settings theme is not working for any tabs, only
 * working for metronome — fix it to work for all tabs and settings and
 * options"). Default "cold" = the original navy family, unchanged. */
val LocalMetroPal = staticCompositionLocalOf { "cold" }

/* font-display: "Crimson Pro", Georgia, serif → system serif
 * font-body: "Inter", system-ui, sans-serif → system sans */
val ScDisplay: FontFamily = FontFamily.Serif
val ScBody: FontFamily = FontFamily.SansSerif

/* METAL — the steel-surface variants of the same palettes (web METAL theme:
 * neutral steel-gray surfaces instead of the navy/parchment blue tint). Only
 * the surface colors shift; ink, brand gold primary/accent and isDark are
 * shared, so every screen keeps its exact structure and contrast. */
val SCRIPTURA_METAL_DARK = SCRIPTURA_DARK.copy(
    background = Color(0xFF10151B),
    card = Color(0xFF181F27),
    secondary = Color(0xFF232B34),
    muted = Color(0xFF1C232B),
    border = Color(0xFF2A333D),
)

val SCRIPTURA_METAL_LIGHT = SCRIPTURA_LIGHT.copy(
    background = Color(0xFFECEEF1),
    card = Color(0xFFF8F9FA),
    secondary = Color(0xFFE0E4E8),
    muted = Color(0xFFE7EAED),
    border = Color(0xFFD5DBDF),
    foreground = Color(0xFF3A434E),
    primary = Color(0xFF454F5E),
    primaryFg = Color(0xFFECEEF1),
    mutedFg = Color(0xFF6B7682),
)

/** User-selectable app theme: "dark" | "light" mode × "cold" | "metal"
 * palette. [pal] defaults to the App-root-provided [LocalMetroPal], so every
 * existing scripturaTheme(dark) call site follows the Settings palette with
 * zero per-screen changes. */
@Composable
@ReadOnlyComposable
fun scripturaTheme(dark: Boolean, pal: String? = null): ScripturaColors {
    val p = pal ?: LocalMetroPal.current
    return if (p == "metal") (if (dark) SCRIPTURA_METAL_DARK else SCRIPTURA_METAL_LIGHT)
    else (if (dark) SCRIPTURA_DARK else SCRIPTURA_LIGHT)
}
