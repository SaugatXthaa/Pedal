/* ModuleCatalogSheet.kt — every engine module grouped by category; tapping a
   card assigns it to the target slot and pushes the assignment to native. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.RigCatalog
import com.scriptura.metropulse.rig.RigCategory

@Composable
fun ModuleCatalogSheet(targetLabel: String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99040508))
            .clickable(onClick = onDismiss)
    ) {
        GlassPanel(
            Modifier.fillMaxWidth(0.92f).fillMaxHeight(0.78f).align(Alignment.Center),
            RoundedCornerShape(16.dp), elevation = 8.dp
        ) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Text("MODULE CATALOG   →   $targetLabel", fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold, color = RigColors.Ink)
                Spacer(Modifier.height(10.dp))
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    RigCategory.entries.forEach { cat ->
                        val mods = RigCatalog.byCategory(cat)
                        if (mods.isEmpty()) return@forEach
                        Text(cat.name, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.6.sp, color = RigColors.category(cat),
                            modifier = Modifier.padding(vertical = 6.dp))
                        mods.chunked(4).forEach { rowMods ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                rowMods.forEach { mod ->
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(RigColors.category(cat).copy(alpha = 0.07f))
                                            .border(1.dp, RigColors.category(cat).copy(alpha = 0.4f), RoundedCornerShape(9.dp))
                                            .clickable { onPick(mod.id) }
                                            .padding(10.dp, 8.dp)
                                    ) {
                                        Text(mod.badge, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = RigColors.category(cat))
                                        Text(mod.name, fontSize = 10.sp, color = RigColors.Ink, maxLines = 1)
                                    }
                                }
                                repeat(4 - rowMods.size) { Spacer(Modifier.weight(1f)) }
                            }
                            Spacer(Modifier.height(7.dp))
                        }
                    }
                }
            }
        }
    }
}
