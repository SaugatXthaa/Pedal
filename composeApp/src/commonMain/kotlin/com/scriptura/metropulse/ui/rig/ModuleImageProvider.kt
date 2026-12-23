/* ModuleImageProvider.kt — 100% procedural hardware art (ZERO image files).
   Per the Scriptura build contract every one of the 230 catalog models is
   drawn at runtime by the pure Compose Multiplatform Canvas renderer —
   no .webp / .png assets, no generated drawable resources, nothing to
   download: the same code path paints Android and iOS identically.
   The small tile glyphs share the visual language of the big
   Interactive3DHardwareStage views (Amp3DChassisView / Cab3DInteractiveView /
   Pedal3DStompboxView): same accent palette, same metal-and-tolex feel. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.scriptura.metropulse.rig.CatalogModuleItem
import com.scriptura.metropulse.rig.DefaultModuleCatalog
import com.scriptura.metropulse.rig.RigCategoryGroup

object ModuleImageProvider {
    /* kept for call-site compatibility — art is procedural, resources are gone */
    fun exists(moduleId: Int): Boolean = true
}

/**
 * Hardware render for a moduleId — always procedural, never an image asset.
 */
@Composable
fun ModuleHardwareImage(
    moduleId: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    tint: Color? = null
) {
    val mod = remember(moduleId) { DefaultModuleCatalog.byId(moduleId) }
    val accent = tint ?: mod?.let { Color(it.category.colorHex) } ?: Color(0xFF8FA1B8)
    ModuleHardwareGlyph(
        moduleId = moduleId,
        category = mod?.category ?: RigCategoryGroup.UTILITY,
        accentColor = accent,
        bypassed = alpha < 0.6f,
        modifier = modifier.size(size),
        alpha = alpha
    )
}

/* ── legacy compact signature (kept for older call sites) ─────────── */
@Composable
fun ModuleHardwareGlyph(
    moduleId: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    alpha: Float = 1f
) {
    val mod = remember(moduleId) { DefaultModuleCatalog.byId(moduleId) }
    ModuleHardwareGlyph(
        moduleId = moduleId,
        category = mod?.category ?: RigCategoryGroup.UTILITY,
        accentColor = mod?.let { Color(it.category.colorHex) } ?: Color(0xFF8FA1B8),
        bypassed = false,
        modifier = modifier.size(size),
        alpha = alpha
    )
}

/* ── the procedural glyph used by the 4-lane matrix tiles ─────────── */
@Composable
fun ModuleHardwareGlyph(
    moduleId: Int,
    category: RigCategoryGroup,
    accentColor: Color,
    bypassed: Boolean = false,
    modifier: Modifier = Modifier,
    alpha: Float = 1f
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val h = size.height
            val u = minOf(w, h) / 26f
            val a = alpha * (if (bypassed) 0.42f else 1f)
            val metal = Color(0xFF39414F).copy(alpha = a)
            val metalHi = Color(0xFF5C6678).copy(alpha = a)
            val edge = Color(0xFF6B7486).copy(alpha = a)
            val accent = accentColor.copy(alpha = a)
            val accentDim = accentColor.copy(alpha = a * 0.35f)
            val skin = resolveGlyphSkin(category)

            fun box(x: Float, y: Float, bw: Float, bh: Float, r: Float = 3f) =
                drawRoundRect(
                    Brush.verticalGradient(listOf(skin.top.copy(alpha = a), skin.bottom.copy(alpha = a))),
                    topLeft = Offset(x * u, y * u), size = Size(bw * u, bh * u),
                    cornerRadius = CornerRadius(r * u, r * u)
                )

            fun knob(cx: Float, cy: Float, r: Float, col: Color = accent) {
                drawCircle(Color(0xFF12161D).copy(alpha = a), r * u, Offset(cx * u, cy * u))
                drawCircle(col, r * u * 0.62f, Offset(cx * u, cy * u), style = Stroke(1.4f * u))
                /* pointer line so the knob reads at 26 dp */
                drawLine(col, Offset(cx * u, cy * u),
                    Offset(cx * u + r * u * 0.55f * 0.7071f, cy * u - r * u * 0.55f * 0.7071f),
                    1.3f * u, StrokeCap.Round)
            }

            fun screw(x: Float, y: Float) {
                drawCircle(Color(0xFF20262F).copy(alpha = a), 1.35f * u, Offset(x * u, y * u))
                drawCircle(metalHi, 1.35f * u, Offset(x * u, y * u), style = Stroke(0.8f * u))
            }

            when (category) {
                RigCategoryGroup.AMPLIFIERS -> {
                    /* amp head: tolex chassis + handle + grill + faceplate strip */
                    box(2f, 4f, 22f, 18f, 2.5f)
                    drawLine(Color(0xFF10141A).copy(alpha = a), Offset(13f * u, 4.4f * u),
                        Offset(13f * u, 6.6f * u), 2.2f * u, StrokeCap.Round)      /* handle */
                    screw(4f, 6f); screw(22f, 6f); screw(4f, 20f); screw(22f, 20f)
                    drawRoundRect(Color(0xFF0C0E13).copy(alpha = a),
                        topLeft = Offset(5f * u, 8f * u), size = Size(16f * u, 7.5f * u),
                        cornerRadius = CornerRadius(1.6f * u))                     /* grill window */
                    for (i in 0..3) drawLine(accentDim,
                        Offset((6.4f + i * 3.1f) * u, 9.2f * u), Offset((6.4f + i * 3.1f) * u, 14.4f * u),
                        1.6f * u, StrokeCap.Round)
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(skin.plateDim.copy(alpha = a), skin.plate.copy(alpha = a))),
                        topLeft = Offset(5f * u, 16.6f * u), size = Size(16f * u, 4f * u),
                        cornerRadius = CornerRadius(1.4f * u))                     /* faceplate */
                    knob(7.5f, 18.6f, 1.25f); knob(11f, 18.6f, 1.25f)
                    drawCircle(Color(0xFFFFC94D).copy(alpha = a), 0.9f * u, Offset(20.6f * u, 18.6f * u)) /* jewel */
                }
                RigCategoryGroup.CABINETS -> {
                    /* cabinet: tolex box + grill cloth + driver rows (grid-aware) */
                    box(3f, 3f, 20f, 20f, 2.5f)
                    screw(5f, 5f); screw(21f, 5f); screw(5f, 21f); screw(21f, 21f)
                    drawRoundRect(Color(0xFF0B0A08).copy(alpha = a),
                        topLeft = Offset(5.6f * u, 5.6f * u), size = Size(14.8f * u, 14.8f * u),
                        cornerRadius = CornerRadius(1.8f * u))
                    /* 2×2 drivers with surround + dust cap */
                    listOf(6.9f to 8.9f, 13.1f to 8.9f, 6.9f to 15.1f, 13.1f to 15.1f).forEach { (cx, cy) ->
                        drawCircle(Color(0xFF1A1712).copy(alpha = a), 2.7f * u, Offset(cx * u, cy * u))
                        drawCircle(Color(0xFF3A342A).copy(alpha = a), 2.7f * u, Offset(cx * u, cy * u), style = Stroke(0.9f * u))
                        drawCircle(Color(0xFF57503F).copy(alpha = a * 0.8f), 1.0f * u, Offset(cx * u, cy * u))
                    }
                    drawLine(accentDim, Offset(5.6f * u, 12f * u), Offset(20.4f * u, 12f * u), 1.2f * u)
                }
                else -> {
                    /* stompbox: chassis + top knobs + footswitch + LED */
                    box(5f, 3f, 16f, 20f, 3f)
                    /* metal side tabs */
                    drawRoundRect(metalHi.copy(alpha = a), topLeft = Offset(3.4f * u, 8f * u), size = Size(1.8f * u, 4.5f * u), cornerRadius = CornerRadius(0.8f * u))
                    drawRoundRect(metalHi.copy(alpha = a), topLeft = Offset(20.8f * u, 8f * u), size = Size(1.8f * u, 4.5f * u), cornerRadius = CornerRadius(0.8f * u))
                    screw(7f, 5f); screw(19f, 5f)
                    knob(9.5f, 8.5f, 1.9f); knob(16.5f, 8.5f, 1.9f)
                    if (category == RigCategoryGroup.DYNAMICS_EQ) {
                        /* EQ/DYN: three vertical faders instead of knobs */
                        knob(9.5f, 8.5f, 1.9f, accentDim); knob(16.5f, 8.5f, 1.9f, accentDim)
                        for (i in 0..2) {
                            val fx = 8.5f + i * 4.5f
                            drawLine(accentDim, Offset(fx * u, 11.5f * u), Offset(fx * u, 15.5f * u), 1.2f * u)
                            drawRoundRect(accent, topLeft = Offset((fx - 1.1f) * u, (12.2f + i * 0.9f) * u),
                                size = Size(2.2f * u, 1.5f * u), cornerRadius = CornerRadius(0.5f * u))
                        }
                    }
                    drawRoundRect(Color(0xFF0A0D12).copy(alpha = a),
                        topLeft = Offset(8f * u, 17.4f * u), size = Size(10f * u, 2.2f * u),
                        cornerRadius = CornerRadius(0.8f * u))                     /* mini screen */
                    drawCircle(Color(0xFFEF4444).copy(alpha = if (bypassed) a * 0.4f else a), 0.85f * u, Offset(9.4f * u, 20.6f * u))
                    drawCircle(Color(0xFF141820).copy(alpha = a), 2.3f * u, Offset(15.6f * u, 20.4f * u))
                    drawCircle(metalHi, 2.3f * u, Offset(15.6f * u, 20.4f * u), style = Stroke(0.9f * u)) /* 3PDT */
                }
            }
        }
    }
}

private data class GlyphSkin(val top: Color, val bottom: Color, val plate: Color, val plateDim: Color)

private fun resolveGlyphSkin(category: RigCategoryGroup): GlyphSkin = when (category) {
    RigCategoryGroup.AMPLIFIERS -> GlyphSkin(Color(0xFF2B303A), Color(0xFF1A1E26), Color(0xFF3B4454), Color(0xFF242B36))
    RigCategoryGroup.CABINETS -> GlyphSkin(Color(0xFF322B24), Color(0xFF1E1A15), Color(0xFF3B4454), Color(0xFF242B36))
    RigCategoryGroup.DRIVE -> GlyphSkin(Color(0xFF2E3440), Color(0xFF1C212B), Color(0xFF3B4454), Color(0xFF242B36))
    RigCategoryGroup.MODULATION -> GlyphSkin(Color(0xFF24303A), Color(0xFF161E26), Color(0xFF35404E), Color(0xFF222A34))
    RigCategoryGroup.DELAY -> GlyphSkin(Color(0xFF26333A), Color(0xFF17222A), Color(0xFF374350), Color(0xFF232C36))
    RigCategoryGroup.REVERB -> GlyphSkin(Color(0xFF2C2A3E), Color(0xFF1C1B2A), Color(0xFF3C3A52), Color(0xFF282638))
    RigCategoryGroup.DYNAMICS_EQ -> GlyphSkin(Color(0xFF22303C), Color(0xFF141E28), Color(0xFF33424F), Color(0xFF202C38))
    RigCategoryGroup.PITCH_SYNTH -> GlyphSkin(Color(0xFF2E2838), Color(0xFF1E1A26), Color(0xFF3E3850), Color(0xFF2A2536))
    else -> GlyphSkin(Color(0xFF2A2F38), Color(0xFF1A1E25), Color(0xFF383F4C), Color(0xFF242B35))
}
