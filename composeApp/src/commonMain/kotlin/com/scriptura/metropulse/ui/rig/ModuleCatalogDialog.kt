/* ModuleCatalogDialog.kt — the 2-step strict category-filtered module picker
   opened by the empty "+" slots of the 4-lane matrix strip.
   Step 1: category grid (RigCategoryGroup.PICKER_ORDER) with live model
           counts + the ".NAM / .WAV IR IMPORT" host row.
   Step 2: every model of the chosen category (strict filter — no cross-
           category leakage), tap to assign into the target lane/slot. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.CatalogModuleItem
import com.scriptura.metropulse.rig.RigCategoryGroup

@Composable
fun ModuleCatalogDialog(
    targetLane: Int,
    targetSlot: Int,
    allModules: List<CatalogModuleItem>,
    onImportNamOrIr: () -> Unit,
    onModuleSelected: (CatalogModuleItem) -> Unit,
    onDismiss: () -> Unit
) {
    var stepCategory by remember { mutableStateOf<RigCategoryGroup?>(null) }
    val accentOf: (RigCategoryGroup) -> Color = { Color(it.colorHex) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB207080B))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.82f)
                .fillMaxHeight(0.72f)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF171C26), Color(0xFF10141B)))
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                .clickable(enabled = false) { }   /* swallow taps inside the sheet */
                .padding(16.dp)
        ) {
            /* header */
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(
                        "ADD MODULE",
                        color = Color(0xFFF1F5F9), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "LANE ${targetLane + 1} · SLOT ${targetSlot + 1}" +
                                (stepCategory?.let { "  →  ${it.badge}" } ?: "  ·  PICK A CATEGORY"),
                        color = Color(0xFF7C8798), fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                if (stepCategory != null) {
                    Text(
                        "← BACK",
                        color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0x14FFFFFF))
                            .clickable { stepCategory = null }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "✕",
                    color = Color(0xFF94A3B8), fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onDismiss() }
                        .padding(6.dp)
                )
            }
            Spacer(Modifier.height(12.dp))

            val chosen = stepCategory
            if (chosen == null) {
                /* ── STEP 1 · strict category grid ── */
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(RigCategoryGroup.PICKER_ORDER) { group ->
                        val accent = accentOf(group)
                        val count = allModules.count { it.category == group }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .height(96.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.verticalGradient(listOf(accent.copy(alpha = 0.16f), Color(0xFF12161D)))
                                )
                                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .clickable { stepCategory = group }
                                .padding(8.dp)
                        ) {
                            ModuleHardwareGlyph(
                                moduleId = allModules.firstOrNull { it.category == group }?.moduleId ?: 0,
                                category = group,
                                accentColor = accent,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(group.badge, color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            Text("$count MODELS", color = Color(0xFF8B94A5), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    /* host units: .NAM capture + .WAV IR loaders */
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .height(96.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.verticalGradient(listOf(Color(0x33F59E0B), Color(0xFF12161D))))
                                .border(1.dp, Color(0x88F59E0B), RoundedCornerShape(14.dp))
                                .clickable { onImportNamOrIr() }
                                .padding(8.dp)
                        ) {
                            Text("＋", color = Color(0xFFFBBF24), fontSize = 20.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(6.dp))
                            Text(".NAM / .WAV", color = Color(0xFFFBBF24), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            Text("IMPORT", color = Color(0xFF8B94A5), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                /* ── STEP 2 · strict category-filtered model list ── */
                val models = remember(chosen, allModules) {
                    allModules.filter { it.category == chosen }
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    models.forEach { mod ->
                        val accent = accentOf(mod.category)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF131720).copy(alpha = 0.92f))
                                .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                .clickable { onModuleSelected(mod) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            ModuleHardwareGlyph(
                                moduleId = mod.moduleId,
                                category = mod.category,
                                accentColor = accent,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    mod.name, color = Color(0xFFE2E8F0), fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (mod.desc.isNotBlank()) Text(
                                    mod.desc, color = Color(0xFF64748B), fontSize = 9.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                mod.badge, color = accent, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
