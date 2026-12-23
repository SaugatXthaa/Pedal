/* ModuleCatalogSheet.kt — the module / amp list (the "earlier" 2-step UX):
   category chips filter first, search narrows further; tapping a card
   assigns it to the target slot and pushes the assignment to native. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.DefaultModuleCatalog
import com.scriptura.metropulse.rig.RigCatalog
import com.scriptura.metropulse.rig.RigCategoryGroup

@Composable
fun ModuleCatalogSheet(targetLabel: String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<RigCategoryGroup?>(null) }

    val mods = DefaultModuleCatalog.ALL_MODULES
        .filter { filter == null || it.category == filter }
        .filter {
            query.isBlank() || it.name.contains(query, true) ||
                it.badge.contains(query, true) || it.category.name.contains(query, true)
        }

    Box(
        Modifier.fillMaxSize().background(Color(0x99040508))
            .clickable(onClick = onDismiss)
    ) {
        GlassPanel(
            Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.82f).align(Alignment.Center),
            RoundedCornerShape(16.dp), elevation = 8.dp
        ) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MODULE LIST  \u2192  $targetLabel", fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold, color = RigColors.Ink)
                    Spacer(Modifier.width(8.dp))
                    Text("\u00B7 ${DefaultModuleCatalog.MODEL_COUNT} MODELS", fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, color = RigColors.Amber)
                    Spacer(Modifier.weight(1f))
                    Text("\u2715", fontSize = 13.sp, color = RigColors.InkDim,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp))
                            .background(Color(0x08FFFFFF))
                            .clickable(onClick = onDismiss).padding(8.dp, 4.dp))
                }
                Spacer(Modifier.height(10.dp))
                /* search */
                TextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text("search models...", fontSize = 11.sp, color = RigColors.InkFaint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0x0AFFFFFF),
                        unfocusedContainerColor = Color(0x0AFFFFFF),
                        cursorColor = RigColors.Amber,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 11.sp, color = RigColors.Ink, fontWeight = FontWeight.SemiBold
                    )
                )
                Spacer(Modifier.height(8.dp))
                /* step 1: category chips */
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    CategoryChip("ALL", RigColors.InkDim, filter == null) { filter = null }
                    RigCategoryGroup.PICKER_ORDER.forEach { cat ->
                        val n = RigCatalog.byCategory(cat).size
                        if (n > 0) CategoryChip("${cat.badge}\u00B7$n", RigColors.category(cat), filter == cat) {
                            filter = if (filter == cat) null else cat
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                /* step 2: model cards */
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(mods) { mod ->
                        val c = RigColors.category(mod.category)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.copy(alpha = 0.07f))
                                .border(1.dp, c.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .clickable { onPick(mod.moduleId) }
                                .padding(9.dp)
                        ) {
                            ModuleHardwareImage(moduleId = mod.moduleId, size = 44.dp,
                                modifier = Modifier.padding(end = 9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(mod.badge, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = c)
                                Text(mod.name, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                                    color = RigColors.Ink, maxLines = 2)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, tint: Color, active: Boolean, onClick: () -> Unit) {
    Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold,
        color = if (active) Color(0xFF101318) else RigColors.InkDim,
        modifier = Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (active) tint else Color(0x08FFFFFF))
            .clickable(onClick = onClick).padding(12.dp, 7.dp))
}
