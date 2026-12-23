/* GlassStudioTheme.kt — dark stage + frosted glass tokens for the Full Rig.
   Spec palette: bg #07080B, glass Color(0xFF141820).copy(alpha 0.74f),
   category strokes per RigCategory.colorHex. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.scriptura.metropulse.rig.RigCategoryGroup
import com.scriptura.metropulse.ui.GlassSurface

/** type-scale tokens used across the workstation panels */
object RigType {
    const val MICRO = 7.5f
    const val TINY = 8.5f
    const val BODY = 10f
    const val TITLE = 12f
}

object RigColors {
    val Stage = Color(0xFF07080B)
    val Glass = Color(0xFF141820).copy(alpha = 0.74f)
    val GlassSolid = Color(0xFF17191F)
    val Ink = Color(0xFFE9EDF4)
    val InkDim = Color(0xFF9AA1B0)
    val InkFaint = Color(0xFF565D6C)
    val Wire = Color(0xFF333842)
    val WireDot = Color(0xFF454B57)
    val Mint = Color(0xFF4ADE80)
    val Amber = Color(0xFFF5A623)
    fun group(c: RigCategoryGroup): Color = Color(c.colorHex)
    fun groupDim(c: RigCategoryGroup, a: Float = 0.45f): Color = Color(c.colorHex).copy(alpha = a)
    /* legacy alias used across the rig screens */
    fun category(c: RigCategoryGroup): Color = Color(c.colorHex)
    /** Per-block colour overrides matching the approved reference art. */
    val TremGold = Color(0xFFEAB308)
    val SynthSilver = Color(0xFFB9C2CF)
}

/**
 * Frosted glass panel with a 1.dp [stroke] (category colour) — the visual
 * building block of every lane block, drawer and dock surface.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    stroke: Color = Color.Transparent,
    elevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .shadow(elevation, shape)
            .clip(shape)
            .background(RigColors.Glass)
            .border(1.dp, stroke, shape)
    ) {
        Box(Modifier.fillMaxSize().padding(0.dp), content = content)
    }
}

/** Full-screen stage backdrop: subtle cyan/rose bloom on near-black. */
@Composable
fun RigStageBackdrop(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0B0E14), RigColors.Stage))
            )
    ) { content() }
}

/** Vertical gradient tile brush for chain blocks — bright top-left, deep bottom. */
fun blockTileBrush(c: Color): Brush = Brush.verticalGradient(
    listOf(
        lerp(c, Color.White, 0.30f),
        c.copy(alpha = 0.92f),
        lerp(c, Color.Black, 0.45f)
    ),
    startY = 0f, endY = 1000f
)

private fun lerp(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t
)

/** Elongated hexagon for the In/Out/Send chain nodes (reference art). */
val HexNodeShape: Shape = object : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val p = androidx.compose.ui.graphics.Path().apply {
            val k = size.height * 0.22f
            moveTo(k, 0f); lineTo(size.width - k, 0f)
            lineTo(size.width, size.height / 2); lineTo(size.width - k, size.height)
            lineTo(k, size.height); lineTo(0f, size.height / 2); close()
        }
        return androidx.compose.ui.graphics.Outline.Generic(p)
    }
}
