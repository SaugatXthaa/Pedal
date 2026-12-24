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
import com.scriptura.metropulse.rig.RigCategory
import com.scriptura.metropulse.ui.GlassSurface

object RigColors {
    val Stage = Color(0xFF07080B)
    val Glass = Color(0xFF141820).copy(alpha = 0.74f)
    val GlassSolid = Color(0xFF141820)
    val Ink = Color(0xFFE7ECF3)
    val InkDim = Color(0xFF8B94A7)
    val InkFaint = Color(0xFF4A5164)
    fun category(c: RigCategory): Color = Color(c.colorHex)
    fun categoryDim(c: RigCategory, a: Float = 0.45f): Color = Color(c.colorHex).copy(alpha = a)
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
