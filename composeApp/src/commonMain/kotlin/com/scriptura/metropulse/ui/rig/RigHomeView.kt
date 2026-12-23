/* RigHomeView.kt — QC Control 4.2.0 HOME, same-to-same: greeting header,
   search field, instrument filter capsules, ALL RIGS / FAVORITES / RECENT
   tabs, preset card grid with orange spines + star favorites, and module
   family tiles that jump to the STAGE tab. */
package com.scriptura.metropulse.ui.rig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import com.scriptura.metropulse.rig.DefaultModuleCatalog
import com.scriptura.metropulse.rig.FactoryPresets
import com.scriptura.metropulse.rig.LiveRigManager
import com.scriptura.metropulse.rig.RigCategoryGroup
import com.scriptura.metropulse.rig.RigInstrument
import com.scriptura.metropulse.rig.RigPreset

private val QcCard = Color(0xFF1B1C22)
private val QcCard2 = Color(0xFF23242B)
private val QcLine = Color(0x14FFFFFF)
private val QcAccent = Color(0xFFFF6A00)
private val QcInk = Color(0xFFE7EAEE)
private val QcDim = Color(0xFF79839A)

@Composable
fun RigHomeView(
    rig: LiveRigManager,
    onOpenStage: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var inst by remember { mutableStateOf("ALL") }
    var tab by remember { mutableStateOf("all") }
    val favorites = remember { mutableStateListOf<String>() }
    val recents = remember { mutableStateListOf<String>() }
    var refresh by remember { mutableStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(greeting(), fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, color = QcInk)
        Spacer(Modifier.height(6.dp))
        Text("SCRIPTURA · NEURAL CAPTURE STAGE RIG · ${DefaultModuleCatalog.ALL_MODULES.size} MODELS · ${FactoryPresets.all.size} FACTORY RIGS",
            fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp, color = QcDim)
        Spacer(Modifier.height(14.dp))

        /* search */
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(QcCard)
                .border(1.dp, QcLine, RoundedCornerShape(13.dp))
                .padding(horizontal = 12.dp, vertical = 13.dp)
        ) {
            Text("⌕", fontSize = 16.sp, color = QcDim)
            Spacer(Modifier.width(8.dp))
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = { query = it; refresh++ },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, color = QcInk),
                cursorBrush = Brush.verticalGradient(listOf(QcAccent, QcAccent)),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty())
                            Text("Search presets, amps, pedals, cabs…", fontSize = 12.sp, color = Color(0xFF5F6673))
                        inner()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(10.dp))

        /* instrument capsules */
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val instLabels = listOf("ALL") + RigInstrument.entries.map { it.label.replace("PIANO-KEYS", "PIANO") }
            instLabels.forEach { lbl ->
                val active = inst == lbl
                Text(
                    lbl,
                    fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                    color = if (active) Color(0xFF140900) else QcDim,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) QcAccent else Color(0x0DFFFFFF))
                        .clickable { inst = lbl; refresh++ }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        /* tabs */
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all" to "ALL RIGS", "favorites" to "FAVORITES", "recent" to "RECENT").forEach { (k, lbl) ->
                val active = tab == k
                Text(
                    lbl,
                    fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
                    color = if (active) Color(0xFF140900) else QcDim,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) QcAccent else Color(0x0DFFFFFF))
                        .clickable { tab = k; refresh++ }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        /* preset cards */
        val pool = remember(inst, tab, query, refresh, favorites.size, recents.size) {
            var p = FactoryPresets.all
            if (inst != "ALL") p = p.filter {
                it.instrument.label.replace("PIANO-KEYS", "PIANO") == inst
            }
            when (tab) {
                "favorites" -> p.filter { favorites.contains(it.title) }
                "recent" -> recents.mapNotNull { r -> p.firstOrNull { it.title == r } }
                else -> p
            }.filter { it.title.contains(query.trim(), ignoreCase = true) }
        }
        if (pool.isEmpty()) {
            Text(
                when (tab) {
                    "favorites" -> "No favorites yet — tap the star on any rig card."
                    "recent" -> "No recent rigs yet — load one from ALL RIGS."
                    else -> "No rig matches \"$query\""
                },
                fontSize = 11.sp, color = QcDim, modifier = Modifier.padding(vertical = 18.dp)
            )
        }
        pool.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                rowItems.forEach { p -> Box(Modifier.weight(1f)) { PresetCardQc(p, favorites.contains(p.title),
                    onStar = {
                        if (favorites.contains(p.title)) favorites.remove(p.title) else favorites.add(p.title)
                        refresh++
                    },
                    onLoad = { rig.loadPreset(p); if (!recents.contains(p.title)) recents.add(0, p.title); onOpenStage() }) } }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("MODULE FAMILIES · TAP TO BROWSE", fontSize = 9.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp, color = QcDim, modifier = Modifier.padding(bottom = 8.dp))
        RigCategoryGroup.entries.chunked(3).forEach { rowCats ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                rowCats.forEach { cat -> Box(Modifier.weight(1f)) { FamilyTileQc(cat, onOpenStage) } }
                if (rowCats.size == 2) Spacer(Modifier.weight(1f))
                if (rowCats.size == 1) Spacer(Modifier.weight(2f))
            }
        }
    }
}

private fun greeting(): String {
    /* local hour of day without any java.* API: epoch minutes + the platform
     * timezone offset (android.util TimeZone / ios NSTimeZone), mod 24 */
    val now = com.scriptura.metropulse.core.epochMillis()
    val localMinutes = now / 60_000 + com.scriptura.metropulse.core.tzOffsetMinutes(now)
    val h = Math.floorMod(localMinutes / 60, 24)
    return when {
        h < 5 -> "LATE NIGHT TONE"
        h < 12 -> "GOOD MORNING"
        h < 18 -> "GOOD AFTERNOON"
        else -> "GOOD EVENING"
    }
}

@Composable
private fun PresetCardQc(p: RigPreset, fav: Boolean, onStar: () -> Unit, onLoad: () -> Unit) {
    val blocks = p.lanes.sumOf { row -> row.count { it != null } }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(QcCard)
            .border(1.dp, QcLine, RoundedCornerShape(14.dp))
            .clickable { onLoad() }
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 11.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(QcAccent.copy(alpha = 0.85f))
        )
        Spacer(Modifier.height(8.dp))
        Text(p.title, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = QcInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text("${p.instrument.label} · $blocks BLOCKS · ${p.mode.label}", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = QcDim)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("LOAD RIG ›", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, color = QcAccent,
                modifier = Modifier.clickable { onLoad() })
            Spacer(Modifier.weight(1f))
            Text(
                if (fav) "★" else "☆",
                fontSize = 16.sp,
                color = if (fav) Color(0xFFF5B301) else Color(0xFF565D6C),
                modifier = Modifier.clickable { onStar() }
            )
        }
    }
}

@Composable
private fun FamilyTileQc(cat: RigCategoryGroup, onOpenStage: () -> Unit) {
    val count = DefaultModuleCatalog.ALL_MODULES.count { it.category == cat }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(QcCard)
            .border(1.dp, QcLine, RoundedCornerShape(13.dp))
            .clickable { onOpenStage() }
            .padding(12.dp)
    ) {
        Text(cat.name.replace("_", " "), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = QcInk, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text("$count MODELS ›", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color(cat.colorHex))
    }
}
