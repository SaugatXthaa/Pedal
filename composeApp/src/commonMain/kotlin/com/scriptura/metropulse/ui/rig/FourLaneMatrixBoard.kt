/* FourLaneMatrixBoard.kt — the 4×8 frosted-glass routing matrix.
   Tap selects (opens the context drawer); long-press drags a block across
   any slot and rewrites the native routing graph live. Parallel mode shows
   the two lane-split balance cells (L1↔L2, L3↔L4). */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.RigCatalog
import com.scriptura.metropulse.rig.RigRoutingMode
import com.scriptura.metropulse.rig.RigSlot

@Composable
fun FourLaneMatrixBoard(
    rig: LiveRigManager,
    modifier: Modifier = Modifier,
    onSlotLongPressForDrag: (Int, Int) -> Unit
) {
    val preset by rig.preset.collectAsState()
    val selected by rig.selectedSlot.collectAsState()

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        preset.lanes.forEachIndexed { lane, row ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                /* lane rail */
                GlassPanel(Modifier.width(42.dp).fillMaxHeight(), RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("L${lane + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = RigColors.InkDim)
                        Text("BYP", fontSize = 8.sp, color = RigColors.InkFaint)
                    }
                }
                /* 8 slots */
                row.forEachIndexed { slotIdx, slot ->
                    val isSel = selected == lane to slotIdx
                    Box(
                        Modifier
                            .weight(1f)
                            .height(74.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (slot == null) Color(0x06FFFFFF) else RigColors.Glass)
                            .then(
                                if (slot != null) Modifier.border(
                                    1.dp,
                                    RigColors.categoryDim(RigCatalog.byId(slot.moduleId)?.category ?: return@forEachIndexed) ,
                                    RoundedCornerShape(9.dp)
                                ) else Modifier
                            )
                            .pointerInput(lane, slotIdx) {
                                detectTapGestures(
                                    onTap = { rig.selectSlot(lane, slotIdx) },
                                    onLongPress = { onSlotLongPressForDrag(lane, slotIdx) }
                                )
                            }
                    ) {
                        when (slot) {
                            null -> Text(
                                "TAP +", Modifier.align(Alignment.Center),
                                fontSize = 9.sp, color = RigColors.InkFaint, letterSpacing = 1.sp
                            )
                            else -> BlockTile(slot, isSel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockTile(slot: RigSlot, selected: Boolean) {
    val def = RigCatalog.byId(slot.moduleId) ?: return
    val cat = def.category
    Column(
        Modifier
            .fillMaxSize()
            .padding(1.dp)
            .background(Color.Transparent)
            .border(if (selected) 2.dp else 0.dp, RigColors.category(cat), RoundedCornerShape(9.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            def.badge, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
            color = RigColors.category(cat),
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(RigColors.category(cat).copy(alpha = 0.14f))
                .padding(horizontal = 7.dp, vertical = 2.dp)
        )
        Text(def.name, fontSize = 9.5.sp, color = RigColors.Ink, maxLines = 1)
        if (slot.bypassed) Text("BYP", fontSize = 8.sp, color = RigColors.InkFaint)
    }
}
