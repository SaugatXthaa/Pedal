@file:OptIn(ExperimentalLayoutApi::class)

package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.scriptura.metropulse.audio.AudioBible
import com.scriptura.metropulse.bible.BIBLE_TRANSLATIONS
import com.scriptura.metropulse.bible.BibleRepo
import com.scriptura.metropulse.bible.BibleVerse
import com.scriptura.metropulse.bible.translation
import com.scriptura.metropulse.core.trackedFor
import com.scriptura.metropulse.core.ScBackHandler
import com.scriptura.metropulse.core.BIBLE_ALL_BOOKS
import com.scriptura.metropulse.core.BIBLE_NEW_TESTAMENT
import com.scriptura.metropulse.core.BIBLE_OLD_TESTAMENT
import com.scriptura.metropulse.core.BibleBook
import com.scriptura.metropulse.core.Bookmark
import com.scriptura.metropulse.core.CrossRef
import com.scriptura.metropulse.core.CrossRefRepo
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.copyToClipboard
import com.scriptura.metropulse.core.shareText
import com.scriptura.metropulse.core.crossRefsFor
import com.scriptura.metropulse.core.scripturaTheme

/* Bible tab — port of the web reader (u7 + WH picker):
 * top book/chapter pill, translation picker, single/side-by-side toggle,
 * chapter header, verses with Bookmark/Copy/Share/Cross Refs/Note/Highlight
 * actions. The Audio Bible is the GLOBAL player now: the speaker icon in the
 * top bar plays/pauses the chapter and the floating mini bar (rendered by
 * App.kt) keeps it playable across every tab. */

private val HIGHLIGHTS = listOf(
    "yellow" to Color(0x59FDE047),
    "green" to Color(0x5986EF78),
    "blue" to Color(0x5991C8FA),
    "pink" to Color(0x59F8ADC8),
    "orange" to Color(0x59FDB277),
    "purple" to Color(0x59D0ABF5),
    "red" to Color(0x59F87171),
    "teal" to Color(0x592DD4BF),
    "brown" to Color(0x59C08A5E),
)

@Composable
fun BibleScreen(
    store: ScripturaStore,
    dark: Boolean,
    initialBook: BibleBook?,
    initialChapter: Int,
    initialTransId: String = "BSB",
    onTransIdChanged: (String) -> Unit = {},
    onOpenSidebar: () -> Unit = {},
) {
    scripturaTheme(dark)
    // The Bible tab opens straight into the reader — Genesis chapter 1 on the
    // very first launch, the last read book/chapter/verse afterwards (no
    // verse-of-the-day placeholder screen).
    val fallbackBook = remember {
        initialBook
            ?: BIBLE_ALL_BOOKS.firstOrNull { it.id == store.getString("bible_book") }
            ?: BIBLE_ALL_BOOKS.first { it.id == "gen" }
    }
    val fallbackChapter = remember {
        if (initialBook != null) initialChapter
        else store.getString("bible_ch")?.toIntOrNull()?.coerceIn(1, fallbackBook.chapters) ?: 1
    }
    val fallbackVerse = remember {
        if (initialBook != null) 0
        else store.getString("bible_verse")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }
    var book by remember { mutableStateOf(fallbackBook) }
    var chapter by remember { mutableIntStateOf(fallbackChapter) }
    // translation starts from the session state App holds (web: Home.jsx owns
    // the same state) and reports every change back, so the sidebar + Home
    // book lists switch to Nepali/English names together with the reader
    var transId by remember { mutableStateOf(initialTransId) }
    var trans2Id by remember { mutableStateOf("NNRV") }
    var sideBySide by remember { mutableStateOf(false) }
    // WH dropdown visibility (web: one open at a time). Books open the
    // slide-in sidebar (user request) — only chapter/verse/translation
    // popups remain here.
    var showChapters by remember { mutableStateOf(false) }
    var showVerses by remember { mutableStateOf(false) }
    var showTrans by remember { mutableStateOf(false) }
    var showTrans2 by remember { mutableStateOf(false) }
    var focusVerse by remember { mutableIntStateOf(fallbackVerse) } // selected verse for the "v. N" button
    var verses by remember { mutableStateOf<List<BibleVerse>>(emptyList()) }
    var verses2 by remember { mutableStateOf<List<BibleVerse>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    // verse-image editor (recording feature): tapped verse number or null
    var imageVerse by remember { mutableStateOf<Int?>(null) }
    // the one verse whose options box is open (tap a verse → instant box)
    var selectedVerse by remember { mutableIntStateOf(0) }
    // real cross references for the current chapter (OpenBible dataset, per-book JSON)
    var refsByVerse by remember { mutableStateOf<Map<Int, List<CrossRef>>>(emptyMap()) }
    // Settings → Font Size (web V6): the reader honours the user's choice;
    // A− / A+ beside the verse selector change it live and persist it
    var readerFontSize by remember { mutableStateOf(store.getString("font_size")?.toIntOrNull() ?: 16) }
    fun bumpFontSize(delta: Int) {
        readerFontSize = (readerFontSize + delta).coerceIn(12, 24) // same range as Settings → Font Size
        store.putString("font_size", readerFontSize.toString())
    }
    // audio lives in the GLOBAL AudioBible controller (audio/AudioBible.kt):
    // playback keeps running across tabs (Home, Songs, …) and is controlled
    // from the reader's speaker icon + the floating mini player — the reader
    // itself no longer owns any audio state (user request)

    // external navigation (Home "Read Chapter") re-opens the sheet target
    LaunchedEffect(initialBook, initialChapter) {
        if (initialBook != null) {
            book = initialBook
            chapter = initialChapter
        }
    }

    /* BACK GESTURE (user request: "all back gestures" walk the in-app stack):
     * the reader closes its own layers first — chapter/verse/translation
     * dropdowns and the verse options box, then the verse-image editor —
     * and only then the App root's handler pops the Bible tab to Home. */
    ScBackHandler(enabled = showChapters || showVerses || showTrans || showTrans2 || selectedVerse != 0) {
        showChapters = false; showVerses = false; showTrans = false; showTrans2 = false
        selectedVerse = 0
    }
    ScBackHandler(enabled = imageVerse != null) { imageVerse = null }

    // remember the last position — book, chapter AND verse — so reopening the
    // app lands exactly where the user left off
    LaunchedEffect(book?.id, chapter, focusVerse) {
        book?.let { store.putString("bible_book", it.id) }
        store.putString("bible_ch", chapter.toString())
        store.putString("bible_verse", focusVerse.toString())
    }

    LaunchedEffect(book, chapter, transId, sideBySide, reloadKey) {
        val b = book ?: return@LaunchedEffect
        loading = true
        val t = transId
        // PERF: chapter loads read assets/disk and parse multi-MB JSON (the
        // first open of a translation parses its WHOLE bundled pack) — run on
        // the background dispatcher so the reader never freezes a frame
        val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            BibleRepo.chapter(b.id, chapter, t)
        }
        verses = got
        if (got.isNotEmpty()) store.markChapterRead(b.id, chapter)
        if (sideBySide) {
            verses2 = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                BibleRepo.chapter(b.id, chapter, trans2Id)
            }
        } else verses2 = emptyList()
        loading = false
        // a restored "v. N" only survives while the new chapter actually has it
        if (focusVerse > got.size) focusVerse = 0
        // Audio Bible prefetch — while the network is up the chapter's human
        // recording silently downloads into the app cache ("comes with the
        // app", user request): an offline session later plays the REAL
        // recorded voice instead of falling back to the device voice
        AudioBible.prefetch(t, b.id, chapter)
    }

    val bk = book
    val tr = translation(transId)
    val tr2 = translation(trans2Id)
    val isNe = tr.nepali

    // cross references load independently of the chapter text — never block the reader
    LaunchedEffect(book?.id, chapter) {
        val b = book
        // same dispatcher discipline as the chapter load above (and it can run
        // CONCURRENTLY with it — see the pack snapshot note in BibleRepo)
        refsByVerse = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            b?.let { CrossRefRepo.forChapter(it.id, chapter) } ?: emptyMap()
        }
    }

    Column(Modifier.fillMaxSize().background(scColors().background)) {
        // ── top bar (web: WH book/chapter/verse dropdowns + SBS + M2) ──────
        // two rows: row 1 = book/chapter/verse + toggle, row 2 (side-by-side
        // only) = BOTH translation pickers on their own full-width row so the
        // second one is always visible and sized exactly like the first
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Row 1 — navigation: book · chapter · verse. The book pill
            // flexes (weight, fill=false) so a long book name shrinks
            // gracefully instead of crushing the rest of the row off-screen.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Book dropdown button (web WH: icon + name + chevron, bordered)
                // enlarged per user request for comfortable touch targets
                Box(Modifier.weight(1f, fill = false)) {
                    HeaderPill(highlighted = false, onClick = {
                        // the book picker IS the slide-in menu now (user request:
                        // "make the books selection for slide menu")
                        showChapters = false; showVerses = false; showTrans = false; showTrans2 = false
                        onOpenSidebar()
                    }) {
                        ScBibleIcon(Modifier.size(15.dp), scColors().mutedFg)
                        Text(
                            // web ChapterNav.jsx: current-book label follows the bible language
                            bk.let { if (isNe) it.nepali else it.name },
                            fontFamily = ScBody, fontSize = 14.5.sp, fontWeight = FontWeight.Medium,
                            color = scColors().foreground, maxLines = 1,
                            modifier = Modifier.widthIn(max = 118.dp),
                        )
                        ScChevronDown(Modifier.size(14.dp), scColors().mutedFg)
                    }
                }
                // Chapter dropdown (web: "Ch. N")
                Box {
                    HeaderPill(highlighted = showChapters, onClick = {
                        showChapters = !showChapters
                        showVerses = false; showTrans = false; showTrans2 = false
                    }) {
                        Text(
                            "Ch. $chapter",
                            fontFamily = ScBody, fontSize = 14.5.sp, fontWeight = FontWeight.Medium,
                            color = scColors().foreground,
                        )
                        ScChevronDown(Modifier.size(14.dp), scColors().mutedFg)
                    }
                    if (showChapters) {
                        DropdownPopup(onDismiss = { showChapters = false }) {
                            GridDropdown("Select Chapter", (1..bk.chapters).toList(), chapter) { c ->
                                showChapters = false
                                chapter = c
                                focusVerse = 0
                                selectedVerse = 0
                                reloadKey++
                            }
                        }
                    }
                }
                // Verse dropdown (web: "v. N" — once the chapter has verses)
                if (verses.isNotEmpty()) {
                    Box {
                        HeaderPill(highlighted = showVerses, onClick = {
                            showVerses = !showVerses
                            showChapters = false; showTrans = false; showTrans2 = false
                        }) {
                            Text(
                                if (focusVerse > 0) "v. $focusVerse" else "Verse",
                                fontFamily = ScBody, fontSize = 14.5.sp, fontWeight = FontWeight.Medium,
                                color = scColors().foreground,
                            )
                            ScChevronDown(Modifier.size(14.dp), scColors().mutedFg)
                        }
                        if (showVerses) {
                            DropdownPopup(onDismiss = { showVerses = false }) {
                                GridDropdown("Select Verse", verses.map { it.verse }, focusVerse) { v ->
                                    showVerses = false
                                    focusVerse = v
                                }
                            }
                        }
                    }
                }
                // A− / A+ reader text size, right beside the verse selector
                // (user request) — persists into Settings → Font Size
                FontStepPill("A−", readerFontSize) { bumpFontSize(-2) }
                FontStepPill("A+", readerFontSize) { bumpFontSize(2) }
            }
            // Row 2 — the translation pickers get a full-width row of their
            // own (single mode: one wide pill; side-by-side: both pills at
            // equal width) with the reading-mode toggle at the end. On phones
            // the old single-row header squeezed the translation pill into a
            // clipped circle — comfortable touch targets are restored here.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sideBySide) {
                    Box(Modifier.weight(1f)) {
                        TranslationPill(tr.name, highlighted = showTrans, fill = true, onClick = {
                            showTrans = !showTrans
                            showChapters = false; showVerses = false; showTrans2 = false
                        })
                        if (showTrans) {
                            DropdownPopup(onDismiss = { showTrans = false }) {
                                TranslationsDropdown(transId) {
                                    transId = it
                                    onTransIdChanged(it)
                                    showTrans = false
                                    reloadKey++
                                }
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        TranslationPill(tr2.name, highlighted = showTrans2, fill = true, onClick = {
                            showTrans2 = !showTrans2
                            showChapters = false; showVerses = false; showTrans = false
                        })
                        if (showTrans2) {
                            DropdownPopup(onDismiss = { showTrans2 = false }, endAligned = true) {
                                TranslationsDropdown(trans2Id) {
                                    trans2Id = it
                                    showTrans2 = false
                                    reloadKey++
                                }
                            }
                        }
                    }
                } else {
                    Box(Modifier.weight(1f)) {
                        TranslationPill(tr.name, highlighted = showTrans, fill = true, onClick = {
                            showTrans = !showTrans
                            showChapters = false; showVerses = false; showTrans2 = false
                        })
                        if (showTrans) {
                            DropdownPopup(onDismiss = { showTrans = false }, endAligned = true) {
                                TranslationsDropdown(transId) {
                                    transId = it
                                    // keep App's session state in sync so the sidebar +
                                    // Home book lists switch language with the reader
                                    onTransIdChanged(it)
                                    showTrans = false
                                    reloadKey++
                                }
                            }
                        }
                    }
                }
                // single / side-by-side toggle (web: ghost icon button)
                ScIconButton(
                    { m2, c2 -> if (sideBySide) ScLyricsIcon(m2, c2) else ScBibleIcon(m2, c2) },
                    {
                        sideBySide = !sideBySide
                        showChapters = false; showVerses = false
                        showTrans = false; showTrans2 = false
                        reloadKey++
                    },
                    tint = if (sideBySide) scColors().primary else scColors().mutedFg,
                )
                // Audio Bible speaker — at the very END of the row, beside the
                // side-by-side icon (user request: "move to at end beside of
                // side by side mode icon"). The SAME ScSpeakerIcon is used by
                // the global mini player. Tap plays/pauses THIS chapter through
                // the global controller (keeps playing across tabs; not in the
                // tuner); accent while this chapter is audibly playing.
                ScIconButton(
                    { m2, c2 -> ScSpeakerIcon(m2, c2) },
                    {
                        AudioBible.toggle(
                            transId, bk.id,
                            if (isNe) bk.nepali else bk.name,
                            chapter, verses,
                        )
                    },
                    tint = if (AudioBible.isCurrentPlaying(transId, bk.id, chapter)) scColors().accent else scColors().mutedFg,
                )
            }
        }
        // breadcrumb (web: BookName bold · Chapter N · translation in accent)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val name = if (isNe) bk.nepali else bk.name
            Text(name, fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
            Text("·", fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg)
            Text(
                if (isNe) "अध्याय $chapter" else "Chapter $chapter",
                fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
            )
            Text("·", fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg)
            Text(tr.name, fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scColors().accent)
        }

        Box(Modifier.weight(1f)) {
            val listState = rememberLazyListState()
            // "v. N" jump — scroll the verse below the two header items; also
            // re-runs when the chapter finishes loading so a restored last
            // verse scrolls into view right after the verses arrive
            LaunchedEffect(focusVerse, verses.size) {
                if (focusVerse > 0 && verses.isNotEmpty()) {
                    val idx = verses.indexOfFirst { it.verse == focusVerse }
                    /* v1.39.3 off-by-one: ONE header item precedes the verses,
                     * so verse idx sits at list index idx+1 — the old idx+2
                     * pinned the NEXT verse to the viewport top and scrolled
                     * the target just out of view. */
                    if (idx >= 0) listState.animateScrollToItem(idx + 1)
                }
            }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    // chapter header (web: text-center py-8)
                    item(key = "header") {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                (if (sideBySide) "${tr.name} · ${tr2.name}" else tr.name).uppercase(),
                                fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                letterSpacing = 2.sp.trackedFor(tr.name + (tr2?.name ?: "")), color = scColors().accent,
                            )
                            Text(
                                if (isNe) bk.nepali else bk.name,
                                fontFamily = ScDisplay,
                                fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                                color = scColors().foreground,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                Box(Modifier.size(40.dp, 1.dp).background(scColors().border))
                                Text(
                                    if (isNe) "अध्याय $chapter" else "Chapter $chapter",
                                    fontFamily = ScDisplay, fontSize = 17.sp, color = scColors().mutedFg,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                                Box(Modifier.size(40.dp, 1.dp).background(scColors().border))
                            }
                        }
                    }
                    if (loading && verses.isEmpty()) {
                        item(key = "loading") {
                            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                repeat(6) {
                                    Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(6.dp)).background(scColors().muted))
                                }
                            }
                        }
                    } else if (verses.isEmpty()) {
                        item(key = "empty") {
                            ScEmptyState(
                                { m2, c2 -> ScBibleIcon(m2, c2) },
                                if (isNe) "अध्याय चयन गर्नुहोस्" else "Chapter unavailable",
                                if (isNe) "पढ्न सुरु गर्न एउटा पुस्तक र अध्याय छान्नुहोस्।" else "This chapter could not be loaded — check your connection, or try another translation.",
                            )
                        }
                    } else {
                        items(verses, key = { "${transId}-${chapter}-${it.verse}" }) { v ->
                            // chapter topic (pericope section heading) — sits
                            // above its verse in EVERY translation, exactly
                            // where the print/reference editions show it
                            v.heading?.let { TopicHeading(it) }
                            VerseRow(
                                verse = v,
                                book = bk,
                                chapter = chapter,
                                translation = transId,
                                parallel = if (sideBySide) verses2.firstOrNull { it.verse == v.verse } else null,
                                parallelTransId = trans2Id,
                                remoteRefs = refsByVerse[v.verse] ?: emptyList(),
                                store = store,
                                readerFontSize = readerFontSize,
                                onNavigate = { bid, ch ->
                                    BIBLE_ALL_BOOKS.firstOrNull { it.id == bid }?.let {
                                        book = it; chapter = ch; focusVerse = 0; selectedVerse = 0; reloadKey++
                                    }
                                },
                                onOpenImage = { imageVerse = it },
                                selected = selectedVerse == v.verse,
                                onSelect = { selectedVerse = if (selectedVerse == v.verse) 0 else v.verse },
                            )
                        }
                    }
                    item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
                }
        }
    }

    // verse image editor (recording feature) — themes, size, alignment, text
    // color, multi-verse selection, share + save as a real PNG image
    if (imageVerse != null) {
        VerseImageEditor(
            book = bk,
            chapter = chapter,
            translation = translation(transId),
            verses = verses,
            initialVerse = imageVerse ?: 1,
            dark = dark,
            onClose = { imageVerse = null },
        )
    }
}

/* ── verse row (web u7 verse loop) ────────────────────────────────────────
 * Tapping a verse instantly opens its options box (Bookmark · Copy · Share ·
 * Cross Refs · Note · Highlight · Verse Image) — the panel and every sub
 * panel (highlight colors, note editor, cross references) render locally, so
 * they appear the same frame the verse is tapped. The actions row wraps
 * (FlowRow) so no option is ever pushed horizontally off-screen — including
 * the narrow side-by-side column. Verse rows stay compact (no long gaps). */

/* Chapter section topic (pericope heading) — the same inline section title
 * the reference reading view shows ("Cornelius Sends for Peter" /
 * "पत्रुसको दर्शन"): bold body type, drawn above its verse in every
 * translation, outside the highlight box so highlights never tint it. */
@Composable
private fun TopicHeading(text: String) {
    Text(
        text,
        fontFamily = ScBody,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 21.sp,
        color = scColors().foreground,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 3.dp),
    )
}

@Composable
private fun VerseRow(
    verse: BibleVerse,
    book: BibleBook,
    chapter: Int,
    translation: String,
    parallel: BibleVerse?,
    parallelTransId: String,
    remoteRefs: List<CrossRef>,
    store: ScripturaStore,
    readerFontSize: Int,
    onNavigate: (String, Int) -> Unit,
    onOpenImage: (Int) -> Unit,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val key = "${book.id}.$chapter.${verse.verse}"
    var bookmarked by remember(key) { mutableStateOf(store.isBookmarked(book.id, chapter, verse.verse)) }
    var highlight by remember(key) { mutableStateOf(store.getHighlight(key)) }
    var showNote by remember { mutableStateOf(false) }
    var showHl by remember { mutableStateOf(false) }
    var showRefs by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val note = store.bookmarkNote(book.id, chapter, verse.verse)
    val noteTitle = store.bookmarkNoteTitle(book.id, chapter, verse.verse)
    val hlColor = HIGHLIGHTS.firstOrNull { it.first == highlight }?.second

    // full real dataset first (OpenBible, sorted by vote weight); the web's
    // hand-picked anchors stay as the offline fallback for verses the dataset misses
    val refs = if (remoteRefs.isNotEmpty()) remoteRefs else crossRefsFor(book.id, chapter, verse.verse)

    // reset the Copy confirmation after a beat
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1500)
            copied = false
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    hlColor != null -> hlColor
                    selected -> scColors().primary.copy(alpha = 0.07f)
                    bookmarked -> scColors().accent.copy(alpha = 0.1f)
                    else -> Color.Transparent
                },
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        if (parallel != null) {
            // web: grid grid-cols-2 gap-2 — equal columns, BOTH at the reader's
            // font size (the second column must never look compact)
            Row(
                Modifier.fillMaxWidth().clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) { onSelect() },
            ) {
                Row(Modifier.weight(1f)) {
                    Text("${verse.verse} ", fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = scColors().accent)
                    Text(
                        verse.text,
                        fontFamily = ScDisplay, fontSize = readerFontSize.sp, fontStyle = FontStyle.Italic, lineHeight = (readerFontSize * 27 / 16).sp,
                        color = scColors().foreground,
                    )
                }
                Box(Modifier.width(1.dp).height(30.dp).background(scColors().border.copy(alpha = 0.4f)))
                val nep2 = translation(parallelTransId).nepali
                Text(
                    parallel.text,
                    fontFamily = if (nep2) ScBody else ScDisplay,
                    fontSize = readerFontSize.sp,
                    fontStyle = if (nep2) FontStyle.Normal else FontStyle.Italic,
                    lineHeight = (readerFontSize * 27 / 16).sp,
                    color = scColors().foreground.copy(alpha = 0.92f),
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
            }
        } else {
            Row(
                Modifier.clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) { onSelect() },
            ) {
                Text("${verse.verse} ", fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = scColors().accent)
                val nep = translation(translation).nepali
                Text(
                    verse.text,
                    fontFamily = if (nep) ScBody else ScDisplay,
                    fontSize = readerFontSize.sp,
                    fontStyle = if (nep) FontStyle.Normal else FontStyle.Italic,
                    lineHeight = (readerFontSize * 27 / 16).sp,
                    color = scColors().foreground,
                )
            }
        }
        // options box — appears the moment the verse is tapped
        if (selected) {
            ScDivider()
            // action chips — FlowRow so they wrap to the next line on narrow
            // widths (side-by-side halves) instead of running off-screen
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ScVerseAction(
                    icon = { m, c -> ScBookmarkIcon(m, c) },
                    label = if (bookmarked) "Saved" else "Bookmark",
                    tint = if (bookmarked) Color(0xFFEF4444) else scColors().mutedFg,
                    bg = if (bookmarked) Color(0x14EF4444) else Color.Transparent,
                ) {
                    val savedNow = store.toggleBookmark(
                        Bookmark(book.id, chapter, verse.verse, book.name, verse.text, translation),
                    )
                    bookmarked = savedNow
                }
                ScVerseAction(
                    icon = { m, c -> if (copied) ScCheckIcon(m, c) else ScCopyIcon(m, c) },
                    label = "Copy",
                    tint = if (copied) Color(0xFF22C55E) else scColors().mutedFg,
                ) {
                    copyToClipboard("${book.name} $chapter:${verse.verse} (${translation(translation).name})\n\u201C${verse.text}\u201D")
                    copied = true
                }
                ScVerseAction(
                    icon = { m, c -> ScShareIcon(m, c) },
                    label = "Share",
                    tint = scColors().mutedFg,
                ) {
                    shareText("${book.name} $chapter:${verse.verse} (${translation(translation).name})\n\u201C${verse.text}\u201D")
                }
                // web: the Cross Refs button shows on every verse (panel appears
                // empty when a verse has no refs — with the full dataset nearly
                // all have them)
                ScVerseAction(
                    icon = { m, c -> ScCrossRefIcon(m, c) },
                    label = "Cross Refs",
                    tint = if (showRefs) scColors().primary else scColors().mutedFg,
                    bg = if (showRefs) scColors().primary.copy(alpha = 0.1f) else Color.Transparent,
                ) { showRefs = !showRefs }
                ScVerseAction(
                    icon = { m, c -> ScNoteIcon(m, c) },
                    label = if (note.isNotBlank()) "Note ✓" else "Note",
                    tint = if (note.isNotBlank()) Color(0xFFEAB308) else scColors().mutedFg,
                    bg = if (note.isNotBlank()) Color(0x14EAB308) else Color.Transparent,
                ) { showNote = !showNote }
                ScVerseAction(
                    icon = { m, c -> ScHighlightIcon(m, c) },
                    label = if (highlight != null) "Highlighted" else "Highlight",
                    tint = if (highlight != null) scColors().primary else scColors().mutedFg,
                    bg = if (highlight != null) scColors().primary.copy(alpha = 0.1f) else Color.Transparent,
                ) { showHl = !showHl }
                ScVerseAction(
                    icon = { m, c -> ScImageIcon(m, c) },
                    label = "Verse Image",
                    tint = scColors().mutedFg,
                ) { onOpenImage(verse.verse) }
            }
            if (highlight != null) {
                val dot = HIGHLIGHTS.firstOrNull { it.first == highlight }?.second ?: scColors().primary
                Row(
                    Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
                    Text(
                        "Highlighted",
                        fontFamily = ScBody, fontSize = 10.5.sp, color = scColors().mutedFg,
                    )
                }
            }
            // highlight colors — a proper panel card like the other option
            // panels (never a bare horizontal strip running off the edge)
            if (showHl) {
                Column(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(scColors().card)
                        .border(1.dp, scColors().border.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScHighlightIcon(Modifier.size(13.dp), scColors().accent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Highlight Color",
                            fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground,
                        )
                        Spacer(Modifier.weight(1f))
                        ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, { showHl = false }, size = 22.dp)
                    }
                    FlowRow(
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HIGHLIGHTS.forEach { (id, color) ->
                            Box(
                                Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        if (highlight == id) 2.dp else 1.dp,
                                        if (highlight == id) scColors().primary else scColors().border,
                                        CircleShape,
                                    )
                                    .clickable {
                                        highlight = if (highlight == id) null else id
                                        store.setHighlight(key, highlight)
                                        showHl = false
                                    },
                            )
                        }
                        // remove highlight
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .border(1.dp, scColors().border, CircleShape)
                                .clickable {
                                    highlight = null
                                    store.setHighlight(key, null)
                                    showHl = false
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            ScCloseIcon(Modifier.size(12.dp), scColors().mutedFg)
                        }
                    }
                }
            }
            if (showNote) {
                Column(Modifier.padding(top = 8.dp)) {
                    ScDivider()
                    Text(
                        "Personal Reflection / Note",
                        fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg,
                        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
                    )
                    NoteField(
                        initialTitle = noteTitle,
                        initial = note,
                        verseRef = "${book.name} $chapter:${verse.verse} (${translation(translation).name})",
                        verseText = verse.text,
                        onDone = { showNote = false },
                    ) { t, n -> store.setBookmarkNote(book.id, chapter, verse.verse, t, n) }
                }
            }
            if (showRefs && refs.isEmpty()) {
                Text(
                    "No cross references for this verse.",
                    fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                )
            }
            if (showRefs && refs.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scColors().card)
                        .border(1.dp, scColors().border.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(scColors().muted.copy(alpha = 0.4f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ScCrossRefIcon(Modifier.size(13.dp), scColors().accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Cross References (${refs.size})", fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
                        Spacer(Modifier.weight(1f))
                        ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, { showRefs = false }, size = 22.dp)
                    }
                    var openRef by remember { mutableStateOf<String?>(null) }
                    refs.forEach { r ->
                        val rk = "${r.bookId}.${r.chapter}.${r.verseStart}"
                        var refText by remember(rk) { mutableStateOf<String?>(null) }
                        Column(Modifier.fillMaxWidth().clickable {
                            openRef = if (openRef == rk) null else rk
                        }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(r.label, fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scColors().primary)
                                ScChevronRight(Modifier.size(11.dp), scColors().mutedFg)
                            }
                            if (openRef == rk) {
                                LaunchedEffect(rk) {
                                    /* v1.39.3: chapter loads parse a whole
                                     * bundled pack / hit the disk or network —
                                     * the reader already runs its own loader on
                                     * Dispatchers.Default; this path bypassed it
                                     * and froze the reader frame on expand. */
                                    refText = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                        BibleRepo.chapter(r.bookId, r.chapter, translation)
                                            .firstOrNull { it.verse == r.verseStart }?.text
                                    }
                                }
                                if (refText != null) {
                                    Text(
                                        "\u201C${refText}\u201D",
                                        fontFamily = ScDisplay, fontSize = 14.sp, fontStyle = FontStyle.Italic, lineHeight = 22.sp,
                                        color = scColors().foreground.copy(alpha = 0.8f),
                                        modifier = Modifier.padding(top = 6.dp, start = 10.dp),
                                    )
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            // web: "Read →" jumps to the referenced chapter
                            Text(
                                "Read →",
                                fontFamily = ScBody, fontSize = 10.sp, color = scColors().mutedFg,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onNavigate(r.bookId, r.chapter) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        ScDivider(alpha = 0.2f)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScVerseAction(
    icon: @Composable (Modifier, Color) -> Unit,
    label: String,
    tint: Color,
    bg: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon(Modifier.size(13.dp), tint)
        Text(label, fontFamily = ScBody, fontSize = 11.sp, color = tint)
    }
}

@Composable
private fun NoteField(
    initialTitle: String,
    initial: String,
    verseRef: String,
    verseText: String,
    onDone: () -> Unit,
    onSave: (title: String, note: String) -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var text by remember { mutableStateOf(initial) }
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxWidth()) {
        // Title (recording "Add Notes" sheet: Title + Note + the quoted verse)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(scColors().muted.copy(alpha = 0.4f))
                .padding(10.dp),
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = title,
                onValueChange = { title = it; onSave(title, text) },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                // Done on the keyboard closes the IME instead of a newline
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) Text(
                            "Insert Your Note Title",
                            fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg,
                        )
                        inner()
                    }
                },
            )
        }
        // the verse this note belongs to (like the recording's quoted verse)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scColors().muted.copy(alpha = 0.25f))
                .border(0.5.dp, scColors().border.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                .padding(10.dp),
        ) {
            Text(
                verseRef,
                fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = scColors().accent,
            )
            Text(
                "\u201C$verseText\u201D",
                fontFamily = ScDisplay, fontSize = 12.sp, fontStyle = FontStyle.Italic, lineHeight = 18.sp,
                color = scColors().foreground.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Text(
            "Note",
            fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg,
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(scColors().muted.copy(alpha = 0.4f))
                .padding(10.dp),
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = text,
                onValueChange = { text = it; onSave(title, text) },
                textStyle = TextStyle(fontFamily = ScBody, fontSize = 14.sp, color = scColors().foreground),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                // Done on the keyboard hides the IME instead of a newline
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    focusManager.clearFocus()
                    onDone()
                }),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) Text("Write your reflection or note here...", fontFamily = ScBody, fontSize = 13.sp, color = scColors().mutedFg)
                        inner()
                    }
                },
            )
        }
        // a ghost Done button closes the note panel (and the keyboard)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            Text(
                "Done",
                fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        focusManager.clearFocus()
                        onDone()
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/* ── header dropdowns (web WH + M2) ────────────────────────────────────── */

/* Popup anchored below a header button (web: absolute top-full left-0 mt-1).
 * focusable=true makes an outside tap fire onDismissRequest. */
@Composable
private fun DropdownPopup(endAligned: Boolean = false, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Popup(
        alignment = if (endAligned) Alignment.BottomEnd else Alignment.BottomStart,
        offset = androidx.compose.ui.unit.IntOffset(0, 6),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) { content() }
}

/* Bordered header pill — the book/chapter/verse dropdown buttons.
 * Bigger touch targets than before (user request). */
@Composable
private fun HeaderPill(
    highlighted: Boolean,
    onClick: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (highlighted) scColors().primary else scColors().border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .background(if (highlighted) scColors().primary.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/* A− / A+ reader font-size stepper pill — sits beside the verse selector so
 * the reader text can be resized without a trip to Settings. Shows the
 * current size between the steps; persists via Settings' font_size key. */
@Composable
private fun FontStepPill(label: String, current: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, scColors().border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            label,
            fontFamily = ScBody,
            fontSize = if (label.endsWith("-")) 11.sp else 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = scColors().mutedFg,
        )
        Text(
            "$current",
            fontFamily = ScBody, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            color = scColors().accent,
        )
    }
}

/* Translation picker pill (web M2: search icon + name + chevron). In
 * side-by-side row 2 both pills fill their half at exactly the same size. */
@Composable
private fun TranslationPill(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    fill: Boolean = false,
) {
    Row(
        (if (fill) Modifier.fillMaxWidth() else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (highlighted) scColors().primary else scColors().border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ScSearchIcon(Modifier.size(14.dp), scColors().mutedFg)
        Text(
            label,
            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = scColors().foreground, maxLines = 1,
        )
        if (fill) Spacer(Modifier.weight(1f))
        ScChevronDown(Modifier.size(13.dp), scColors().mutedFg)
    }
}

/* Chapter / verse picker (web WH): 5-column grid, selected cell filled. */
@Composable
private fun GridDropdown(title: String, values: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column(
        Modifier
            .width(300.dp)
            .heightIn(max = 380.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(scColors().card)
            .border(1.dp, scColors().border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Text(
            title.uppercase(),
            fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp.trackedFor(title), color = scColors().mutedFg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
        Column(Modifier.verticalScroll(rememberScrollState())) {
            values.chunked(5).forEach { rowVals ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowVals.forEach { v ->
                        val active = v == selected
                        Box(
                            Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) scColors().primary else scColors().muted.copy(alpha = 0.6f))
                                .clickable { onSelect(v) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$v",
                                fontFamily = ScBody, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                color = if (active) scColors().primaryFg else scColors().foreground,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/* Translation picker (web M2): English group, then Nepali, with the
 * audio badge and a check on the active row. */
@Composable
private fun TranslationsDropdown(current: String, onSelect: (String) -> Unit) {
    Column(
        Modifier
            .width(320.dp)
            .heightIn(max = 460.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(scColors().card)
            .border(1.dp, scColors().border.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
    ) {
        val en = BIBLE_TRANSLATIONS.filter { !it.nepali }
        val ne = BIBLE_TRANSLATIONS.filter { it.nepali }
        Text(
            "English",
            fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp, color = scColors().mutedFg,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
        en.forEach { t ->
            TranslationRow(t.id, t.name, t.fullName, t.id == "BSB" || t.id == "KJV", current == t.id) { onSelect(t.id) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(scColors().border.copy(alpha = 0.4f)).padding(vertical = 2.dp))
        Text(
            "नेपाली (Nepali)",
            fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp.trackedFor("नेपाली"), color = scColors().mutedFg,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
        ne.forEach { t ->
            TranslationRow(t.id, t.name, t.fullName, false, current == t.id) { onSelect(t.id) }
        }
    }
}

@Composable
private fun TranslationRow(id: String, name: String, fullName: String, audio: Boolean, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .background(if (active) scColors().accent.copy(alpha = 0.15f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = scColors().foreground)
                if (audio) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x1422C55E)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                        Text("🔊", fontFamily = ScBody, fontSize = 9.sp, color = Color(0xFF16A34A))
                    }
                }
            }
            Text(fullName, fontFamily = ScBody, fontSize = 12.sp, color = scColors().mutedFg)
        }
        if (active) Text("✓", fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = scColors().primary)
    }
}
