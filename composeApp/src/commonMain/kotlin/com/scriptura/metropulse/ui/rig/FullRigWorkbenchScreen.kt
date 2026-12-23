/* FullRigWorkbenchScreen.kt — Full Rig workbench, reference layout:
   4-lane frosted-glass signal routing matrix strip on top, and the
   interactive 3D Hardware Stage (procedural Canvas renderer:
   Amp3DChassisView / Cab3DInteractiveView with draggable microphones /
   Pedal3DStompboxView) mounted in the center stage BELOW the strip.
   Tap a filled block → opens its 3D hero unit (drawer expands under the
   matrix). Tap an empty "+" slot → 2-step strict category-filtered picker.
   Long-press-drag a filled block to move it across lanes/slots. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.rig.CatalogModuleItem
import com.scriptura.metropulse.rig.RigCategoryGroup

/* category accent — single source of truth is the catalog color token */
private val RigCategoryGroup.accent: Color get() = Color(colorHex)

@Composable
fun FullRigWorkbenchScreen(
    grid: List<List<MatrixSlotUiState>>,           // 4 lanes x 8 slots from LiveRigManager
    allCatalogModels: List<CatalogModuleItem>,     // DefaultModuleCatalog.ALL_MODULES + local .nam/.wav
    isParallelSplit: Boolean,
    midiLearnActive: Boolean,
    onAssignSlot: (lane: Int, slot: Int, module: CatalogModuleItem) -> Unit,
    onMoveBlock: (fromLane: Int, fromSlot: Int, toLane: Int, toSlot: Int) -> Unit,
    onParamChanged: (lane: Int, slot: Int, paramIdx: Int, value: Float) -> Unit,
    onToggleBypass: (lane: Int, slot: Int) -> Unit,
    onRemoveBlock: (lane: Int, slot: Int) -> Unit,
    onAssignMidiLearn: (lane: Int, slot: Int, paramIdx: Int) -> Unit,
    onTogglePhase: (lane: Int, slot: Int) -> Unit = { _, _ -> },
    onImportNamOrIr: () -> Unit,
    topConsoleContent: @Composable () -> Unit,
    bottomLooperFlacDockContent: @Composable () -> Unit,
    /* engine output peaks (−60..0 dB → 0..1) drive the audio-reactive
       cones / jewel lamps / neural OLED inside the 3D stage */
    levelProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier
) {
    // Tracks which block is currently opened in the center 3D Hardware Stage (null = hidden)
    var selectedCoord by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // Tracks which empty '+' slot opened the 2-step category picker
    var pendingAddCoord by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val selectedCell = selectedCoord?.let { (l, s) ->
        grid.getOrNull(l)?.getOrNull(s)?.takeIf { it.module != null }
    }

    Scaffold(
        topBar = topConsoleContent,
        bottomBar = bottomLooperFlacDockContent,
        containerColor = Color(0xFF101116),   /* QC app-shell background */
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF101116))
        ) {
            // 1. 4-Lane Frosted-Glass Signal Routing Matrix Strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (selectedCell != null) 0.44f else 1f)
            ) {
                FourLaneMatrixStrip(
                    grid = grid,
                    isParallelSplit = isParallelSplit,
                    selectedCoord = selectedCoord,
                    onSlotTapped = { lane, slot ->
                        val clicked = grid.getOrNull(lane)?.getOrNull(slot)
                        if (clicked?.module == null) {
                            selectedCoord = null
                            pendingAddCoord = lane to slot
                        } else {
                            selectedCoord = if (selectedCoord == (lane to slot)) null else (lane to slot)
                        }
                    },
                    onMoveBlock = { fromL, fromS, toL, toS ->
                        onMoveBlock(fromL, fromS, toL, toS)
                        if (selectedCoord == (fromL to fromS)) {
                            selectedCoord = toL to toS
                        }
                    },
                    onClearSelection = { selectedCoord = null }
                )
            }

            // 2. Interactive 3D Hardware Stage (3D Amp Head, Draggable 3D Cab + Mics, or 3D Stompbox)
            // Hidden by default until user taps an amp, cab, or pedal in the chain!
            AnimatedVisibility(
                visible = selectedCell != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.56f)
            ) {
                selectedCell?.let { activeCell ->
                    val mod = activeCell.module ?: return@let
                    Interactive3DHardwareStage(
                        cell = activeCell,
                        sameCategoryModels = remember(mod.category, allCatalogModels) {
                            allCatalogModels.filter { it.category == mod.category }
                        },
                        midiLearnActive = midiLearnActive,
                        onParamChanged = { idx, v -> onParamChanged(activeCell.lane, activeCell.slot, idx, v) },
                        onToggleBypass = { onToggleBypass(activeCell.lane, activeCell.slot) },
                        onSelectModel = { newMod -> onAssignSlot(activeCell.lane, activeCell.slot, newMod) },
                        onRemoveBlock = {
                            onRemoveBlock(activeCell.lane, activeCell.slot)
                            selectedCoord = null
                        },
                        onAssignMidi = { idx -> onAssignMidiLearn(activeCell.lane, activeCell.slot, idx) },
                        onClose = { selectedCoord = null },
                        onTogglePhase = { onTogglePhase(activeCell.lane, activeCell.slot) },
                        levelProvider = levelProvider
                    )
                }
            }
        }
    }

    // 3. 2-Step Strict Category-Filtered '+' Module Picker Dialog
    pendingAddCoord?.let { (targetLane, targetSlot) ->
        ModuleCatalogDialog(
            targetLane = targetLane,
            targetSlot = targetSlot,
            allModules = allCatalogModels,
            onImportNamOrIr = onImportNamOrIr,
            onModuleSelected = { chosenModule ->
                onAssignSlot(targetLane, targetSlot, chosenModule)
                pendingAddCoord = null
                selectedCoord = targetLane to targetSlot
            },
            onDismiss = { pendingAddCoord = null }
        )
    }
}

@Composable
fun FourLaneMatrixStrip(
    grid: List<List<MatrixSlotUiState>>,
    isParallelSplit: Boolean,
    selectedCoord: Pair<Int, Int>?,
    onSlotTapped: (lane: Int, slot: Int) -> Unit,
    onMoveBlock: (fromLane: Int, fromSlot: Int, toLane: Int, toSlot: Int) -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draggingCoord by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF07080B))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) { onClearSelection() }
            .horizontalScroll(hScroll)
            .verticalScroll(vScroll)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // 1. Background Orthogonal Routing Bus Lines (IN -> L1..L4 -> OUT)
        Canvas(modifier = Modifier.width(860.dp).height(368.dp)) {
            val laneY = listOf(42.dp.toPx(), 134.dp.toPx(), 226.dp.toPx(), 318.dp.toPx())
            val busColor = Color.White.copy(alpha = 0.55f)
            val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            val startX = 62.dp.toPx()
            val endX = 798.dp.toPx()

            laneY.forEach { y ->
                drawLine(busColor, Offset(startX, y), Offset(endX, y), strokeWidth = 1.5.dp.toPx())
            }

            if (isParallelSplit) {
                val splitX = 86.dp.toPx()
                val mergeX = 774.dp.toPx()
                drawLine(busColor, Offset(splitX, laneY[0]), Offset(splitX, laneY[1]), strokeWidth = 1.5.dp.toPx())
                drawLine(busColor, Offset(mergeX, laneY[0]), Offset(mergeX, laneY[1]), strokeWidth = 1.5.dp.toPx())
                drawLine(busColor, Offset(splitX, laneY[2]), Offset(splitX, laneY[3]), strokeWidth = 1.5.dp.toPx())
                drawLine(busColor, Offset(mergeX, laneY[2]), Offset(mergeX, laneY[3]), strokeWidth = 1.5.dp.toPx())
            } else {
                for (l in 0..2) {
                    val midY = (laneY[l] + laneY[l + 1]) / 2f
                    val path = Path().apply {
                        moveTo(endX - 10.dp.toPx(), laneY[l])
                        lineTo(endX, laneY[l])
                        lineTo(endX, midY)
                        lineTo(startX, midY)
                        lineTo(startX, laneY[l + 1])
                    }
                    drawPath(path, busColor, style = stroke)
                }
            }
        }

        // 2. Foreground 4-Lane Grid (IN Ports + 8 Draggable Slots per Lane + OUT Ports)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            grid.forEachIndexed { laneIdx, rowSlots ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PortBadge(
                        title = if (laneIdx % 2 == 0) "IN 1" else "IN 2",
                        subtitle = if (laneIdx == 0) "USB" else "BUS",
                        accent = Color(0xFF38BDF8)
                    )
                    rowSlots.forEachIndexed { slotIdx, cell ->
                        val isSelected = selectedCoord == (laneIdx to slotIdx)
                        val isDragged = draggingCoord == (laneIdx to slotIdx)
                        MatrixNodeTile(
                            cell = cell,
                            isSelected = isSelected,
                            isDragged = isDragged,
                            onClick = { onSlotTapped(laneIdx, slotIdx) },
                            modifier = Modifier.pointerInput(laneIdx, slotIdx, cell.module?.moduleId) {
                                if (cell.module != null) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { draggingCoord = laneIdx to slotIdx },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val (curL, curS) = draggingCoord ?: return@detectDragGesturesAfterLongPress
                                            val nextS = when {
                                                dragAmount.x > 42f && curS < 7 -> curS + 1
                                                dragAmount.x < -42f && curS > 0 -> curS - 1
                                                else -> curS
                                            }
                                            val nextL = when {
                                                dragAmount.y > 46f && curL < 3 -> curL + 1
                                                dragAmount.y < -46f && curL > 0 -> curL - 1
                                                else -> curL
                                            }
                                            if (nextL != curL || nextS != curS) {
                                                onMoveBlock(curL, curS, nextL, nextS)
                                                draggingCoord = nextL to nextS
                                            }
                                        },
                                        onDragEnd = { draggingCoord = null },
                                        onDragCancel = { draggingCoord = null }
                                    )
                                }
                            }
                        )
                    }
                    PortBadge(
                        title = if (laneIdx < 2) "OUT 1/2" else "SEND",
                        subtitle = if (laneIdx < 2) "STEREO" else "BUS",
                        accent = Color(0xFF10B981)
                    )
                }
            }
        }
    }
}

@Composable
private fun MatrixNodeTile(
    cell: MatrixSlotUiState,
    isSelected: Boolean,
    isDragged: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mod = cell.module
    val scale by animateFloatAsState(if (isDragged) 1.07f else 1.0f)
    if (mod == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(76.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF11151D).copy(alpha = 0.88f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .clickable { onClick() }
        ) {
            Text("+", color = Color(0xFF64748B), fontSize = 22.sp, fontWeight = FontWeight.Light)
        }
        return
    }
    val accent = if (cell.bypassed) Color(0xFF475569) else mod.category.accent
    val borderColor = when {
        isDragged -> Color(0xFF22D3EE)
        isSelected -> Color.White
        else -> accent.copy(alpha = 0.78f)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .scale(scale)
            .size(76.dp)
            .shadow(if (isDragged || isSelected) 14.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1B212C).copy(alpha = 0.94f), Color(0xFF10131A).copy(alpha = 0.96f))
                )
            )
            .border(if (isSelected) 2.dp else 1.2.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(accent.copy(alpha = 0.22f))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
            Text(mod.badge, color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        ModuleHardwareGlyph(
            moduleId = mod.moduleId,
            category = mod.category,
            accentColor = accent,
            bypassed = cell.bypassed,
            modifier = Modifier.size(26.dp)
        )
        Text(
            text = when (mod.category) {
                RigCategoryGroup.AMPLIFIERS -> "AMP"
                RigCategoryGroup.CABINETS -> "CAB"
                RigCategoryGroup.DRIVE -> "DRV"
                RigCategoryGroup.MODULATION -> "MOD"
                RigCategoryGroup.DELAY -> "DLY"
                RigCategoryGroup.REVERB -> "REV"
                RigCategoryGroup.DYNAMICS_EQ -> "EQ/DYN"
                RigCategoryGroup.PITCH_SYNTH -> "PITCH"
                RigCategoryGroup.UTILITY -> "UTIL"
            },
            color = if (cell.bypassed) Color(0xFF64748B) else Color(0xFFE2E8F0),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

@Composable
private fun PortBadge(title: String, subtitle: String, accent: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .width(52.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(4.dp)
    ) {
        Text(title, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(subtitle, color = Color(0xFF94A3B8), fontSize = 8.sp, maxLines = 1)
    }
}
