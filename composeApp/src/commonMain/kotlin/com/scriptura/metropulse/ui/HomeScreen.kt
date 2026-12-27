package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.BIBLE_ALL_BOOKS
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.BibleBook
import com.scriptura.metropulse.core.DAILY_VERSES
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.dayOfYearUtc
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.core.weekdayIndexUtc

/* Home tab — exact port of the web app's DailyHome (YB): Reading Progress,
 * Verse of the Day, Quick Access grid, Weekly Reading Plan. Prayer Requests
 * and Prayer Reminders were removed at the user's request. */

@Composable
fun HomeScreen(
    store: ScripturaStore,
    dark: Boolean,
    nepaliNames: Boolean,
    onReadChapter: (String, Int) -> Unit,
    onOpenTab: (String) -> Unit,
    onOpenGuitarTool: (String) -> Unit,
) {
    scripturaTheme(dark)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
    ) {
        Box(Modifier.padding(horizontal = 16.dp)) {
            Column {
                Spacer(Modifier.height(20.dp))
                ReadingProgressSection(store, onReadChapter, nepaliNames)
                Spacer(Modifier.height(28.dp))
                VerseOfTheDaySection(store)
                Spacer(Modifier.height(28.dp))
                QuickAccessSection(store, onOpenTab, onOpenGuitarTool)
                Spacer(Modifier.height(28.dp))
                WeeklyPlanSection()
            }
        }
    }
}

/* ── Reading Progress (web HB) ─────────────────────────────────────────── */

@Composable
private fun ReadingProgressSection(
    store: ScripturaStore,
    onReadChapter: (String, Int) -> Unit,
    nepaliNames: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    // Recompute on each ENTRY so marking chapters read reflects instantly.
    // PERF: the old code ran ~1,189 store.isChapterRead KV hits + string
    // splits on the UI thread on EVERY recomposition (the next-chapter scan
    // alone walks all 66 books × up to 150 chapters). One readProgress()
    // snapshot per entry + in-memory set math removes that jank; remember
    // without keys re-runs exactly when this section enters composition
    // (Home tab re-opened), which is when progress can have changed.
    val progress = remember { store.readProgress() }
    val total = BIBLE_ALL_BOOKS.sumOf { it.chapters }
    val read = BIBLE_ALL_BOOKS.sumOf { progress[it.id]?.size ?: 0 }
    val pct = if (total == 0) 0 else (read * 100 + total / 2) / total

    var nextBook: BibleBook? = null
    var nextChapter = 0
    for (b in BIBLE_ALL_BOOKS) {
        val set = progress[b.id] ?: emptySet()
        var found = false
        for (c in 1..b.chapters) {
            if (c !in set) { nextBook = b; nextChapter = c; found = true; break }
        }
        if (found) break
    }
    val inProgress = BIBLE_ALL_BOOKS.filter {
        val r = progress[it.id]?.size ?: 0
        r > 0 && r < it.chapters
    }

    Column {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScTrendingIcon(Modifier.size(16.dp), scColors().accent)
                Spacer(Modifier.width(8.dp))
                Text(ne("Reading Progress", "पढाइ प्रगति"), fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
            }
            Text("$pct%", fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scColors().accent)
        }
        Spacer(Modifier.height(12.dp))
        ScProgressBar(pct / 100f)
        Spacer(Modifier.height(12.dp))
        Text("$read of $total chapters read", fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg)

        if (nextBook != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scColors().primary.copy(alpha = 0.05f))
                    .clickable { onReadChapter(nextBook.id, nextChapter) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(ne("NEXT CHAPTER", "अर्को अध्याय"), fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp.trackedFor(ne("NEXT CHAPTER", "अर्को अध्याय")), color = scColors().mutedFg)
                    Text(
                        // web ReadingProgress.jsx: book name follows the bible
                        // language — Nepali bible → "नेपाली" name + "अध्याय N"
                        "${if (nepaliNames) nextBook.nepali else nextBook.name} ${if (nepaliNames) "अध्याय $nextChapter" else "Chapter $nextChapter"}",
                        fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                ScChevronRight(Modifier.size(16.dp), scColors().primary)
            }
        }

        if (inProgress.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(ne("IN PROGRESS", "प्रगतिमा"), fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp.trackedFor(ne("IN PROGRESS", "प्रगतिमा")), color = scColors().mutedFg)
            Spacer(Modifier.height(8.dp))
            val shown = if (expanded) inProgress else inProgress.take(3)
            shown.forEach { b ->
                val r = progress[b.id]?.size ?: 0
                val p = r * 100 / b.chapters
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(scColors().card)
                        .clickable {
                            for (c in 1..b.chapters) {
                                if (!store.isChapterRead(b.id, c)) { onReadChapter(b.id, c); break }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (nepaliNames) b.nepali else b.name, fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scColors().foreground, maxLines = 1)
                            Text("$r/${b.chapters}", fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg)
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(scColors().muted)) {
                            Box(Modifier.fillMaxWidth(p / 100f).height(6.dp).clip(RoundedCornerShape(50)).background(scColors().accent.copy(alpha = 0.7f)))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    ScChevronRight(Modifier.size(14.dp), scColors().mutedFg.copy(alpha = 0.6f))
                }
                Spacer(Modifier.height(8.dp))
            }
            if (inProgress.size > 3) {
                Text(
                    if (expanded) ne("Show less", "कम देखाउनुहोस्") else "Show ${inProgress.size - 3} more",
                    fontFamily = ScBody, fontSize = 12.sp, color = scColors().primary,
                    modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }

        if (read == 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Start reading the Bible — your progress will appear here.",
                fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
    }
}

/* ── Verse of the Day (web: Home section + zB card) ────────────────────── */

@Composable
private fun VerseOfTheDaySection(store: ScripturaStore) {
    val day = remember { dayOfYearUtc() }
    val v = DAILY_VERSES[day % DAILY_VERSES.size]

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScBibleIcon(Modifier.size(16.dp), scColors().accent)
            Spacer(Modifier.width(8.dp))
            Text(ne("Verse of the Day", "आजको आयात"), fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
        }
        Spacer(Modifier.height(12.dp))
        // web YB section 2: quote + ref, divider, Nepali quote + ref — no action footer
        ScCard {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "\u201C${v.text}\u201D",
                    fontFamily = ScDisplay, fontSize = 16.sp, fontStyle = FontStyle.Italic, lineHeight = 26.sp,
                    color = scColors().foreground.copy(alpha = 0.9f),
                )
                Text("— ${v.ref}", fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg, modifier = Modifier.padding(top = 10.dp))
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).height(1.dp).background(scColors().border.copy(alpha = 0.5f)))
                    Text("नेपाली", fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg, modifier = Modifier.padding(horizontal = 10.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(scColors().border.copy(alpha = 0.5f)))
                }
                Text(
                    "\u201C${v.textNe}\u201D",
                    fontFamily = ScBody, fontSize = 15.sp, lineHeight = 25.sp,
                    color = scColors().foreground.copy(alpha = 0.85f),
                )
                Text("— ${v.refNe}", fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/* ── Quick Access (web: 2-col grid of tiles) ─────────────────────────── */

private data class QuickTile(
    val id: String,
    val label: String,
    val color: Color,
    val icon: @Composable (Modifier, Color) -> Unit,
)

@Composable
private fun QuickAccessSection(store: ScripturaStore, onOpenTab: (String) -> Unit, onOpenGuitarTool: (String) -> Unit) {
    val tiles = listOf(
        QuickTile("favorites", ne("Bookmarks", "बुकमार्कहरू"), Color(0xFFEF4444)) { m, c -> ScBookmarkIcon(m, c) },
        QuickTile("notes", ne("Notes", "नोटहरू"), Color(0xFFF59E0B)) { m, c -> ScNoteIcon(m, c) },
        QuickTile("chords", ne("Chords Library", "कोर्ड सङ्ग्रह"), Color(0xFFA855F7)) { m, c -> ScGuitarIcon(m, c) },
        QuickTile("metronome", ne("Metronome", "मेट्रोनोम"), Color(0xFF6366F1)) { m, c -> ScClockIcon(m, c) },
        QuickTile("pedals", ne("Pedals", "पेडलहरू"), Color(0xFF38BDF8)) { m, c -> ScPedalIcon(m, c) },
        QuickTile("theory", ne("Music Theory", "सङ्गीत सिद्धान्त"), Color(0xFF10B981)) { m, c -> ScMusicNoteIcon(m, c) },
        QuickTile("visualizer", ne("Guitar Visualizer", "गिटार भिजुअलाइजर"), Color(0xFF27C8E8)) { m, c -> ScGuitarIcon(m, c) },
        // v1.58.0 — the master spec's ear-training quiz, one tile like every
        // other section, FREE (user: "no need to add paywall")
        QuickTile("ear", ne("Ear Training", "कान तालिम"), Color(0xFFF97316)) { m, c -> ScEarIcon(m, c) },
    )
    // PERF: one parsed bookmarks snapshot per entry — the old code parsed the
    // whole bookmark list TWICE per recomposition (tile count + notes badge)
    val bookmarkCount = remember { store.bookmarks().size }
    val notesCount = remember { store.bookmarks().count { it.note.isNotBlank() } }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScChartIcon(Modifier.size(16.dp), scColors().accent)
            Spacer(Modifier.width(8.dp))
            Text(ne("Quick Access", "द्रुत पहुँच"), fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
        }
        Spacer(Modifier.height(12.dp))
        tiles.chunked(2).forEach { rowTiles ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowTiles.forEach { t ->
                    val badge = when (t.id) {
                        "favorites" -> bookmarkCount
                        "notes" -> notesCount
                        else -> 0
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(scColors().card)
                            .clickable {
                                when (t.id) {
                                    "favorites" -> onOpenTab("favorites")
                                    "notes" -> onOpenTab("notes")
                                    "chords" -> onOpenGuitarTool("chords")
                                    "metronome" -> onOpenGuitarTool("metronome")
                                    "pedals" -> onOpenGuitarTool("pedals")
                                    "theory" -> onOpenGuitarTool("theory")
                                    "visualizer" -> onOpenGuitarTool("visualizer")
                                    "ear" -> onOpenGuitarTool("ear_training")
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(t.color.copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center,
                        ) { t.icon(Modifier.size(20.dp), t.color) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.label, fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground, maxLines = 1)
                            if (badge > 0) {
                                Text("$badge items", fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg)
                            }
                        }
                    }
                }
                if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/* ── Weekly Reading Plan (web YB section 4) ────────────────────────────── */

@Composable
private fun WeeklyPlanSection() {
    val days = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val today = remember { weekdayIndexUtc() }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScBookmarkIcon(Modifier.size(16.dp), scColors().accent)
            Spacer(Modifier.width(8.dp))
            Text(ne("Weekly Reading Plan", "साप्ताहिक पठन योजना"), fontFamily = ScDisplay, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
        }
        Spacer(Modifier.height(12.dp))
        days.forEachIndexed { i, d ->
            val v = DAILY_VERSES[i % DAILY_VERSES.size]
            val isToday = i == today
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isToday) scColors().primary.copy(alpha = 0.05f) else scColors().card.copy(alpha = 0.5f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(d, fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (isToday) scColors().primary else scColors().mutedFg, modifier = Modifier.width(32.dp))
                Text(
                    "\u201C${v.text.take(60)}\u2026\u201D",
                    fontFamily = ScBody, fontSize = 12.sp, color = scColors().foreground.copy(alpha = 0.7f),
                    maxLines = 1, modifier = Modifier.weight(1f),
                )
                Text(v.ref, fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
