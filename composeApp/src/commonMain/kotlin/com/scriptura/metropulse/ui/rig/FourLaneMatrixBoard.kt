/* FourLaneMatrixBoard.kt — redesigned as the STAGE BOARD: two wired signal
   chains (reference art) of gradient block tiles with badge chips, glyphs
   and hex I/O nodes, replacing the old 4x8 grid.
     Chain A (In 1 / USB):  GATE > DRV > AMP(.nam) > CAB > AMP 2 > DLY
       parallel sub:        + > EQ > CHORUS > PITCH
     Chain B (In 2 / KEYS-BASS): FUZZ > COMP > CAB(IR) > TREM > SYNTH > DLY > REV
       send sub:            + > LOOPER > Send 1/2
   Lane mapping (engine parity with LiveRigManager):
     A main = lanes[0][0..5], A sub = lanes[1][0..]
     B main = lanes[2][0..6], B sub = lanes[3][..] (LOOPER/Send are UI-only). */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import com.scriptura.metropulse.rig.CatalogModuleItem
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.RigCatalog
import com.scriptura.metropulse.rig.RigSlot

private class StageItem(val lane: Int, val slot: Int, val label: String, val kind: String,
                        val badge: String? = null, val color: Color? = null)

private object StageSpec {
    val aMain = listOf(
        StageItem(0, 0, "GATE", "gate", "GATE"),
        StageItem(0, 1, "DRV", "pedal", "808"),
        StageItem(0, 2, "AMP", "amp", "NAM"),
        StageItem(0, 3, "CAB", "cab", "4x12"),
        StageItem(0, 4, "AMP 2", "amp", "PLX"),
        StageItem(0, 5, "DLY", "dly", "PP")
    )
    val aSub = listOf(
        StageItem(1, 0, "EQ", "eq"),
        StageItem(1, 1, "CHORUS", "chorus"),
        StageItem(1, 2, "PITCH", "pitch")
    )
    val aLane = 1
    val bMain = listOf(
        StageItem(2, 0, "FUZZ", "fuzz"),
        StageItem(2, 1, "COMP", "comp"),
        StageItem(2, 2, "CAB", "cab", "IR"),
        StageItem(2, 3, "TREM", "trem", color = RigColors.TremGold),
        StageItem(2, 4, "SYNTH", "synth", color = RigColors.SynthSilver),
        StageItem(2, 5, "DLY", "dly"),
        StageItem(2, 6, "REV", "rev")
    )
    val bLane = 3
}

@Composable
fun StageBoard(
    rig: LiveRigManager,
    modifier: Modifier = Modifier,
    onSlotTap: (lane: Int, slot: Int, filled: Boolean) -> Unit
) {
    val preset by rig.preset.collectAsState()
    val selected by rig.selectedSlot.collectAsState()

    fun tileColor(it: StageItem, slot: RigSlot?): Color {
        if (it.color != null) return it.color
        val def = slot?.let { s -> RigCatalog.byId(s.moduleId) }
        return def?.let { RigColors.category(it.category) } ?: RigColors.InkFaint
    }

    Column(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {

        /* ── chain A ── */
        WiredRow {
            HexNode("In 1", "(USB)")
            preset.lanes[0].forEachIndexed { s, slot ->
                val spec = StageSpec.aMain.firstOrNull { it.slot == s }
                if (slot != null) {
                    BlockTile(
                        label = spec?.label ?: RigCatalog.byId(slot.moduleId)?.badge ?: "MOD",
                        kind = spec?.kind ?: "pedal",
                        badge = spec?.badge ?: RigCatalog.byId(slot.moduleId)?.badge,
                        color = tileColor(spec ?: StageItem(0, s, "", "pedal"), slot),
                        selected = selected == 0 to s,
                        bypassed = slot.bypassed,
                        onTap = { onSlotTap(0, s, true) },
                        moduleId = slot.moduleId
                    )
                } else if (spec != null) {
                    EmptyTile(spec.label, onTap = { onSlotTap(0, s, false) })
                }
            }
            HexNode("Out 1/2", "STEREO")
        }
        WiredRow(indent = 108.dp) {
            PlusTile(onTap = {
                val free = (0..7).firstOrNull { preset.lanes[StageSpec.aLane][it] == null } ?: -1
                if (free >= 0) onSlotTap(StageSpec.aLane, free, false)
            })
            StageSpec.aSub.forEach { it2 ->
                val slot = preset.lanes[it2.lane][it2.slot]
                if (slot != null) BlockTile(
                    it2.label, it2.kind, null, tileColor(it2, slot),
                    selected = selected == it2.lane to it2.slot,
                    bypassed = slot.bypassed,
                    onTap = { onSlotTap(it2.lane, it2.slot, true) },
                    moduleId = slot.moduleId
                ) else EmptyTile(it2.label, onTap = { onSlotTap(it2.lane, it2.slot, false) })
            }
        }

        Spacer(Modifier.height(6.dp))

        /* ── chain B ── */
        WiredRow {
            HexNode("In 2", "(KEYS/BASS)")
            StageSpec.bMain.forEach { it2 ->
                val slot = preset.lanes[it2.lane][it2.slot]
                if (slot != null) BlockTile(
                    it2.label, it2.kind, it2.badge, tileColor(it2, slot),
                    selected = selected == it2.lane to it2.slot,
                    bypassed = slot.bypassed,
                    onTap = { onSlotTap(it2.lane, it2.slot, true) },
                    moduleId = slot.moduleId
                ) else EmptyTile(it2.label, onTap = { onSlotTap(it2.lane, it2.slot, false) })
            }
            HexNode("Out 3/4", "")
        }
        WiredRow(indent = 108.dp) {
            PlusTile(onTap = {
                val free = (0..7).firstOrNull { preset.lanes[StageSpec.bLane][it] == null } ?: -1
                if (free >= 0) onSlotTap(StageSpec.bLane, free, false)
            })
            Spacer(Modifier.weight(1f))
            LooperTile(onTap = { onSlotTap(-1, -1, false) })   /* UI-only: flashes the looper dock */
            HexNode("Send 1/2", "")
        }
    }
}

/* row with a center wire drawn behind the children (tiles cover it in gaps) */
@Composable
private fun WiredRow(indent: Dp = 0.dp, content: @Composable RowScope.() -> Unit) {
    Box(Modifier.padding(start = indent)) {
        Canvas(Modifier.matchParentSize()) {
            val y = size.height / 2
            drawLine(RigColors.Wire, Offset(0f, y), Offset(size.width, y), 2f, StrokeCap.Round)
        }
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
private fun HexNode(title: String, sub: String) {
    Column(
        Modifier.clip(HexNodeShape).background(Color(0xFF17191E))
            .clickable { }.padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RigColors.Ink)
        if (sub.isNotEmpty()) Text(sub, fontSize = 7.5.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp, color = RigColors.InkFaint)
    }
}

@Composable
private fun BlockTile(
    label: String, kind: String, badge: String?, color: Color,
    selected: Boolean, bypassed: Boolean, onTap: () -> Unit,
    moduleId: Int? = null
) {
    /* outer box stays unclipped so the badge / BYP chips can overlap the edge */
    Box(Modifier.size(62.dp).clickable(onClick = onTap)) {
        Box(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(blockTileBrush(color))
                .border(if (selected) 2.5.dp else 0.dp, if (selected) Color.White else Color.Transparent, RoundedCornerShape(16.dp))
        )
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            if (moduleId != null) {
                /* the offline .webp hardware render (42dp in a 62dp tile —
                   pill badge on top, category label below) */
                ModuleHardwareImage(
                    moduleId = moduleId, size = 42.dp,
                    alpha = if (bypassed) 0.45f else 1f
                )
            } else {
                BlockGlyph(kind, Color.White, 22.dp)
            }
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color.White,
                maxLines = 1, textAlign = TextAlign.Center)
        }
        if (badge != null) Text(
            badge, fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp,
            color = Color(0xFF101318),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-7).dp)
                .clip(RoundedCornerShape(6.dp)).background(color)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        )
        if (bypassed) Text(
            "BYP", fontSize = 7.sp, fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF0B0D10),
            modifier = Modifier.align(Alignment.BottomCenter).offset(y = 6.dp)
                .clip(RoundedCornerShape(5.dp)).background(RigColors.InkFaint)
                .padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun EmptyTile(hint: String, onTap: () -> Unit) {
    Box(
        Modifier.size(62.dp).clip(RoundedCornerShape(16.dp))
            .background(Color.Transparent)
            .border(2.dp, Color(0xFF2E323B), RoundedCornerShape(16.dp))
            .clickable(onClick = onTap),
        contentAlignment = Alignment.Center
    ) { Text("+", fontSize = 20.sp, fontWeight = FontWeight.Light, color = RigColors.InkFaint) }
}

@Composable
private fun PlusTile(onTap: () -> Unit) {
    Box(
        Modifier.size(62.dp).clip(RoundedCornerShape(16.dp))
            .background(Color.Transparent)
            .border(2.dp, Color(0xFF2E323B), RoundedCornerShape(16.dp))
            .clickable(onClick = onTap),
        contentAlignment = Alignment.Center
    ) { Text("+", fontSize = 20.sp, fontWeight = FontWeight.Light, color = RigColors.InkFaint) }
}

@Composable
private fun LooperTile(onTap: () -> Unit) {
    Box(
        Modifier.size(62.dp).clip(RoundedCornerShape(16.dp))
            .background(blockTileBrush(Color(0xFFF43F5E)))
            .clickable(onClick = onTap)
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            BlockGlyph("looper", Color.White, 22.dp)
            Text("LOOPER", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
    }
}

/* line-art glyphs mirroring the reference block icons (Canvas, no assets) */
@Composable
fun BlockGlyph(kind: String, tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val u = s / 30f
        val stroke = Stroke(1.9f * u, cap = StrokeCap.Round)
        fun p(block: Path.() -> Unit) = Path().apply(block).also { drawPath(it, tint, style = stroke) }
        fun circ(cx: Number, cy: Number, r: Number) = drawCircle(tint, r.toFloat() * u, Offset(cx.toFloat() * u, cy.toFloat() * u), style = stroke)
        fun line(x1: Number, y1: Number, x2: Number, y2: Number) = drawLine(tint, Offset(x1.toFloat() * u, y1.toFloat() * u), Offset(x2.toFloat() * u, y2.toFloat() * u), 1.9f * u, StrokeCap.Round)
        when (kind) {
            "gate" -> { p { moveTo(4*u,7*u); lineTo(26*u,7*u); lineTo(26*u,23*u); lineTo(4*u,23*u); close() }
                        p { moveTo(7*u,18*u); quadraticBezierTo(11*u,9*u,15*u,14*u); quadraticBezierTo(19*u,19*u,23*u,11*u) } }
            "pedal" -> { p { moveTo(7*u,4*u); lineTo(23*u,4*u); lineTo(23*u,26*u); lineTo(7*u,26*u); close() }
                         circ(11,10,1.7f); circ(19,10,1.7f); circ(15,19,3.4f) }
            "amp" -> { p { moveTo(4*u,6*u); lineTo(26*u,6*u); lineTo(26*u,24*u); lineTo(4*u,24*u); close() }
                       line(8,11,12,11); line(18,11,22,11)
                       for (x in intArrayOf(8,12,16,20)) line(x.toFloat(), 16f, x.toFloat(), 21f) }
            "cab" -> { p { moveTo(5*u,5*u); lineTo(25*u,5*u); lineTo(25*u,25*u); lineTo(5*u,25*u); close() }
                       circ(15,14,5f); circ(15,14,1.4f); circ(15,21.5f,1.6f) }
            "dly" -> { circ(10.5f,15,5.5f); circ(19.5f,15,5.5f) }
            "eq" -> { line(10,7,10,23); line(15,7,15,23); line(20,7,20,23)
                      line(7.5f,12,12.5f,12); line(12.5f,17,17.5f,17); line(17.5f,9,22.5f,9) }
            "chorus" -> { p { moveTo(4*u,15*u); cubicTo(7*u,7.5f*u,10*u,7.5f*u,13*u,15*u); cubicTo(16*u,22.5f*u,19*u,22.5f*u,22*u,15*u) }
                          drawCircle(tint, 1.4f*u, Offset(24.5f*u, 15*u)) }
            "pitch" -> { line(9,7,9,23); line(15,7,15,23); line(21,7,21,23)
                         line(6.5f,10,9,7); line(9,7,11.5f,10); line(12.5f,20,15,23); line(15,23,17.5f,20) }
            "fuzz" -> { p { moveTo(9*u,4*u); lineTo(21*u,4*u); lineTo(24*u,26*u); lineTo(6*u,26*u); close() }
                        circ(15,11,1.7f); circ(15,18.5f,3.2f) }
            "comp" -> { p { moveTo(6*u,23*u); cubicTo(11*u,23*u,13.5f*u,20*u,15.5f*u,15*u); cubicTo(17.5f*u,10*u,20*u,7.5f*u,24*u,7*u) }
                        line(24,7,20,7.5f); line(24,7,23.5f,11) }
            "trem" -> { p { moveTo(5*u,8*u); lineTo(25*u,8*u); lineTo(25*u,22*u); lineTo(5*u,22*u); close() }
                        p { moveTo(8*u,15*u); cubicTo(9.6f*u,11.6f*u,11*u,11.6f*u,12.6f*u,15*u); cubicTo(14.2f*u,18.4f*u,15.6f*u,18.4f*u,17.2f*u,15*u); cubicTo(18.8f*u,11.6f*u,20.2f*u,11.6f*u,21.8f*u,15*u) } }
            "synth" -> { p { moveTo(4*u,8*u); lineTo(26*u,8*u); lineTo(26*u,22*u); lineTo(4*u,22*u); close() }
                         line(4,17,26,17); line(9.5f,8,9.5f,17); line(15,8,15,17); line(20.5f,8,20.5f,17) }
            "rev" -> { p { moveTo(7*u,19*u); quadraticBezierTo(15*u,7*u,23*u,19*u) }
                       p { moveTo(11*u,19*u); quadraticBezierTo(15*u,12.5f*u,19*u,19*u) }
                       drawCircle(tint, 1.3f*u, Offset(15*u, 17*u)) }
            "looper" -> { circ(9.5f,15,5f); circ(20.5f,15,5f)
                          drawCircle(tint, 1.2f*u, Offset(9.5f*u, 15*u)); drawCircle(tint, 1.2f*u, Offset(20.5f*u, 15*u)) }
        }
    }
}
