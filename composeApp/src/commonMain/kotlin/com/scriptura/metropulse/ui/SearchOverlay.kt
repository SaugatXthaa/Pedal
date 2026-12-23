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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.BIBLE_ALL_BOOKS
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.BibleBook
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.asArrItems
import com.scriptura.metropulse.core.int
import com.scriptura.metropulse.core.parseJson
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.core.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/* Full Bible search — opened from the header ne("Search Bible...", "बाइबल खोज्नुहोस्…") pill (web
 * Z6 onOpenFullSearch). Matches book names first (jump straight to the
 * book), then verse text inside the chapters already on disk (cached from
 * reading), so results are instant and work offline. Tapping a verse opens
 * it in the reader. */

private data class VerseHit(val book: BibleBook, val chapter: Int, val verse: Int, val text: String)

@Composable
fun SearchOverlay(
    store: ScripturaStore,
    dark: Boolean,
    onClose: () -> Unit,
    onOpenChapter: (String, Int) -> Unit,
) {
    scripturaTheme(dark)
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var verseHits by remember { mutableStateOf<List<VerseHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    val q = query.trim()
    val bookHits = remember(q) {
        if (q.isEmpty()) emptyList()
        else BIBLE_ALL_BOOKS.filter { it.name.contains(q, ignoreCase = true) || it.nepali.contains(q) }.take(6)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(scColors().background)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, onClose, size = 36.dp)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(scColors().muted.copy(alpha = 0.4f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = ScBody, fontSize = 15.sp, color = scColors().foreground),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                    decorationBox = { inner ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ScSearchIcon(Modifier.size(15.dp), scColors().mutedFg)
                            Spacer(Modifier.width(8.dp))
                            Box {
                                if (query.isEmpty()) {
                                    Text(ne("Search Bible...", "बाइबल खोज्नुहोस्…"), fontFamily = ScBody, fontSize = 15.sp, color = scColors().mutedFg)
                                }
                                inner()
                            }
                        }
                    },
                )
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 40.dp),
        ) {
            if (q.isEmpty()) {
                Text(
                    ne("Search by book name or any words in a verse. Chapters you have already opened are searchable offline.", "पुस्तकको नाम वा आयातका शब्दहरूले खोज्नुहोस्। पहिले खोलेका अध्यायहरू अफलाइन खोज्न मिल्छ।"),
                    fontFamily = ScBody, fontSize = 13.sp, lineHeight = 19.sp,
                    color = scColors().mutedFg,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                if (bookHits.isNotEmpty()) {
                    Text(ne("BOOKS", "पुस्तकहरू"), fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp.trackedFor(ne("BOOKS", "पुस्तकहरू")), color = scColors().mutedFg)
                    Spacer(Modifier.height(6.dp))
                    bookHits.forEach { b ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(scColors().card)
                                .clickable { onOpenChapter(b.id, 1); onClose() }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ScBibleIcon(Modifier.size(15.dp), scColors().accent)
                            Spacer(Modifier.width(10.dp))
                            Text("${b.name} (${b.chapters} chapters)", fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                }

                Text(ne("VERSES", "आयातहरू"), fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp.trackedFor(ne("VERSES", "आयातहरू")), color = scColors().mutedFg)
                Spacer(Modifier.height(6.dp))

                if (searching) {
                    Text(ne("Searching…", "खोजि हुँदै…"), fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg, modifier = Modifier.padding(vertical = 8.dp))
                }
                if (verseHits.isEmpty() && !searching && bookHits.isEmpty()) {
                    Text(
                        "No matches found for \"$q\".",
                        fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                verseHits.take(60).forEach { hit ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(scColors().card)
                            .clickable { onOpenChapter(hit.book.id, hit.chapter); onClose() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column {
                            Text(
                                "${hit.book.name} ${hit.chapter}:${hit.verse}",
                                fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                color = scColors().accent,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                hit.text,
                                fontFamily = ScBody, fontSize = 13.sp, lineHeight = 18.sp,
                                color = scColors().foreground.copy(alpha = 0.85f),
                                maxLines = 3,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    // live verse-text search over cached chapters (debounced by recomposition)
    androidx.compose.runtime.LaunchedEffect(q) {
        if (q.length < 3) {
            verseHits = emptyList()
            return@LaunchedEffect
        }
        searching = true
        val hits = kotlinx.coroutines.withContext(Dispatchers.Default) {
            searchCachedVerses(store, q)
        }
        verseHits = hits
        searching = false
    }
}

private fun searchCachedVerses(store: ScripturaStore, q: String): List<VerseHit> {
    val out = mutableListOf<VerseHit>()
    val lower = q.lowercase()
    // the reader caches chapters as "bible2_<trans>_<book>_<ch>.json" (the
    // v1.21+ format that carries pericope topics) — the old scan looked for
    // the PREHISTORIC "bible_BSB_*"/"bible_KJV_*" names only, so a fresh
    // install searched zero files and verse search came up always empty.
    // Scan the CURRENT format, the user's last-used translation first.
    val trans = store.getString("bible_trans")?.takeIf { it.isNotBlank() } ?: "BSB"
    val transIds = listOf(trans) + listOf("BSB", "KJV", "NPNCB").filter { it != trans }
    // search the reader position and every book the user has progress in first
    val preferred = BIBLE_ALL_BOOKS.filter { store.readCount(it.id) > 0 }
    val books = preferred + BIBLE_ALL_BOOKS.filter { b -> preferred.none { it.id == b.id } }
    for (b in books) {
        for (c in 1..b.chapters) {
            val json = transIds.firstNotNullOfOrNull { t ->
                com.scriptura.metropulse.core.cacheReadFile("bible2_${t}_${b.id}_$c.json")
            } ?: continue
            val node = parseJson(json) ?: continue
            val items = node.asArrItems() ?: continue
            for (vNode in items) {
                val n = vNode.int("n") ?: continue
                val text = vNode.str("t") ?: continue
                if (lower in text.lowercase()) {
                    out.add(VerseHit(b, c, n, text))
                    if (out.size >= 60) return out
                }
            }
        }
    }
    return out
}
