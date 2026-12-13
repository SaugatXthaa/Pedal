package com.scriptura.metropulse.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.scriptura.metropulse.core.Bookmark
import com.scriptura.metropulse.core.PlatformBackHandler
import com.scriptura.metropulse.core.ne
import com.scriptura.metropulse.core.MyNote
import com.scriptura.metropulse.core.RichNoteSpan
import com.scriptura.metropulse.core.RichStyle
import com.scriptura.metropulse.core.ScripturaStore
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.addRichStyle
import com.scriptura.metropulse.core.adjustRichSpans
import com.scriptura.metropulse.core.buildRichRaw
import com.scriptura.metropulse.core.clearRichSpans
import com.scriptura.metropulse.core.epochMillis
import com.scriptura.metropulse.core.noteDateDay
import com.scriptura.metropulse.core.noteDateDayShort
import com.scriptura.metropulse.core.noteDateTimeFull
import com.scriptura.metropulse.core.parseRichNote
import com.scriptura.metropulse.core.removeRichStyle
import com.scriptura.metropulse.core.richNotePlain
import com.scriptura.metropulse.core.richStylesAt
import com.scriptura.metropulse.core.richStylesOver
import com.scriptura.metropulse.core.scripturaTheme

/* Home overlay routes — Saved Verses (bookmarks + notes),
 * matching the web app's favorites / notes pages (BB / uH):
 * "← Home" header, then the list. (Prayer Requests was removed at the
 * user's request.) */

@Composable
private fun OverlayHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(scColors().background.copy(alpha = 0.9f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clickable { onBack() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScArrowLeft(Modifier.size(18.dp), scColors().mutedFg)
            Spacer(Modifier.width(6.dp))
            Text("Home", fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg)
        }
        Text(
            title,
            fontFamily = ScDisplay, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            color = scColors().foreground,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

/* ── Saved Verses (bookmarks with notes) ───────────────────────────────── */

@Composable
fun FavoritesScreen(store: ScripturaStore, dark: Boolean, onBack: () -> Unit, onReadChapter: (String, Int) -> Unit) {
    scripturaTheme(dark)
    var bookmarks by remember { mutableStateOf(store.bookmarks()) }
    var onlyNotes by remember { mutableStateOf(false) }

    val shown = if (onlyNotes) bookmarks.filter { it.note.isNotBlank() } else bookmarks

    Column(Modifier.fillMaxSize().background(scColors().background)) {
        OverlayHeader("Saved Verses", onBack)
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScChip("All (${bookmarks.size})", !onlyNotes) { onlyNotes = false }
            ScChip("With notes (${bookmarks.count { it.note.isNotBlank() }})", onlyNotes) { onlyNotes = true }
        }
        if (shown.isEmpty()) {
            ScEmptyState({ m2, c2 -> ScBookmarkIcon(m2, c2) }, "No saved verses yet", "Tap Bookmark on any verse to keep it here.")
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp).padding(bottom = 96.dp)) {
                items(shown, key = { "${it.bookId}.${it.chapter}.${it.verse}" }) { b ->
                    BookmarkCard(b, store, onReadChapter = { onReadChapter(b.bookId, b.chapter) }, onChanged = { bookmarks = store.bookmarks() })
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun BookmarkCard(b: Bookmark, store: ScripturaStore, onReadChapter: () -> Unit, onChanged: () -> Unit) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scColors().card)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${b.bookName} ${b.chapter}:${b.verse}", fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scColors().primary)
            Spacer(Modifier.width(8.dp))
            Text(b.translation, fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg)
            Spacer(Modifier.weight(1f))
            ScIconButton({ m2, c2 -> ScBibleIcon(m2, c2) }, onReadChapter, size = 26.dp, tint = scColors().mutedFg)
            ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, {
                store.deleteBookmark(b.bookId, b.chapter, b.verse)
                onChanged()
            }, size = 26.dp)
        }
        Text(
            "\u201C${b.text}\u201D",
            fontFamily = ScDisplay, fontSize = 15.sp, fontStyle = FontStyle.Italic, lineHeight = 24.sp,
            color = scColors().foreground.copy(alpha = 0.9f),
            modifier = Modifier.padding(top = 6.dp),
        )
        if (b.note.isNotBlank()) {
            Text(
                "Personal Reflection / Note",
                fontFamily = ScBody, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = scColors().mutedFg,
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
                    value = b.note,
                    onValueChange = { store.setBookmarkNote(b.bookId, b.chapter, b.verse, it); onChanged() },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = ScBody, fontSize = 13.5.sp,
                        color = scColors().foreground,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                    // Done on the keyboard closes the IME instead of a newline
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                    ),
                )
            }
        }
    }
}

/* ── Notes ───────────────────────────────────────────────────────────────
 * The reference app's Notes page (IMG_6264 / IMG_6265): a searchable list of
 * free-standing notes — title, body preview, date chip — a floating new-note
 * button, and a full editor (Title + note body + Cancel/Save). On top of the
 * reference we add what was asked: a note can hold ANOTHER NOTE inside it
 * (nested, any depth, "Add note inside"), and every note is stamped with its
 * date AND day ("Dec 9, 2026 · Tuesday"). The Bible reader's verse notes
 * stay listed underneath, read-only, exactly like the web NotesPage. */

/* ── rich-note rendering (the reference app's B I U S̶ x² x₂ toolbar) ────── */

/** The SpanStyle each rich-note tag renders with. Superscript/subscript also
 *  shrink (em units resolve against the surrounding text size). */
private fun RichStyle.noteSpanStyle(): SpanStyle = when (this) {
    RichStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
    RichStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
    RichStyle.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
    RichStyle.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    RichStyle.SUP -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.72.em)
    RichStyle.SUB -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.72.em)
}

/** WYSIWYG note editor rendering: the styles are a parallel list of ranges
 *  over the field's PLAIN text — the transformation changes NO character
 *  (identity OffsetMapping), it only paints. With zero hidden characters the
 *  IME sees exactly the text the user sees, so autocorrect, composing
 *  regions, backspace and selection handles all behave natively. The
 *  previous design hid <b>…</b> markers inside the field text and mapped
 *  every edit back through guessed offset tables — measured failures: an
 *  autocorrect commit inside a styled run produced "hel" for "helo"→"hello",
 *  double-space→period mangled words, keystrokes were swallowed after styled
 *  text. The identity mapping removes that entire bug class by construction. */
private fun richRenderTransformation(
    spans: List<RichNoteSpan>,
): VisualTransformation = VisualTransformation { text ->
    val b = AnnotatedString.Builder()
    b.append(text)
    val n = text.length
    spans.forEach { s ->
        if (s.start < s.end && s.end <= n) b.addStyle(s.style.noteSpanStyle(), s.start, s.end)
    }
    TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
}

/* The reference notes editor's formatting bar — B · 𝘐 · U · T̶ | ⌦ · X² · X₂,
 * one row of chips above the note body (same to same with the reference
 * recording: the first group is the four text styles, a thin divider, then
 * the momentary clear-format chip and the two script toggles). Style chips
 * apply/remove their style over the editor's current selection in plain-text
 * coordinates (or arm typing mode at a collapsed caret); the field renders
 * the result WYSIWYG so the styles appear as soon as the chip is tapped. The
 * clear chip never latches — it strips every style overlapping the selection
 * and disarms typing mode (onClear). */
@Composable
private fun RichFormatBar(active: Set<RichStyle>, onToggle: (RichStyle) -> Unit, onClear: () -> Unit) {
    val inkOn = scColors().primary
    val inkOff = scColors().mutedFg
    Row(
        Modifier
            .fillMaxWidth()
            // a little more room above (user: "for this above option to show
            // little more above") and below, so the bar and the body text
            // both read clearly
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the four style chips: B · 𝘐 · U · T̶ (the reference's serif italic
        // and struck-T glyphs drawn exactly)
        listOf(RichStyle.BOLD, RichStyle.ITALIC, RichStyle.UNDERLINE, RichStyle.STRIKE).forEach { st ->
            val on = st in active
            Box(
                Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) scColors().primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { onToggle(st) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                when (st) {
                    RichStyle.BOLD -> Text(
                        "B", fontFamily = ScBody, fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (on) inkOn else inkOff,
                    )
                    RichStyle.ITALIC -> Text(
                        "I", fontFamily = ScDisplay, fontSize = 19.sp,
                        fontStyle = FontStyle.Italic,
                        color = if (on) inkOn else inkOff,
                    )
                    RichStyle.UNDERLINE -> Text(
                        "U", fontFamily = ScBody, fontSize = 18.sp,
                        textDecoration = TextDecoration.Underline,
                        color = if (on) inkOn else inkOff,
                    )
                    // the reference's strikethrough glyph: a T crossed by a
                    // diagonal slash (drawn, so it cannot depend on a font's
                    // strikethrough metrics)
                    RichStyle.STRIKE -> Canvas(
                        Modifier
                            .size(width = 20.dp, height = 20.dp)
                            .padding(horizontal = 1.dp),
                    ) {
                        val w = size.width
                        val h = size.height
                        val ink = if (on) inkOn else inkOff
                        val stroke = 1.9.dp.toPx()
                        // T top bar
                        drawLine(ink, Offset(w * 0.12f, h * 0.20f), Offset(w * 0.88f, h * 0.20f), stroke)
                        // T stem
                        drawLine(ink, Offset(w * 0.50f, h * 0.20f), Offset(w * 0.50f, h * 0.88f), stroke)
                        // diagonal slash, corner to corner
                        drawLine(ink, Offset(w * 0.02f, h * 0.92f), Offset(w * 0.98f, h * 0.10f), stroke)
                    }
                    else -> {}
                }
            }
        }
        // the reference toolbar's thin divider between the style group and
        // the clear/script group
        Box(
            Modifier
                .padding(horizontal = 7.dp)
                .size(1.dp, 24.dp)
                .background(scColors().border),
        )
        // momentary clear-format chip (never latches — strips every style
        // around the selection; the reference flashes it on press only)
        Box(
            Modifier
                .clickable { onClear() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Canvas(Modifier.size(width = 21.dp, height = 21.dp)) {
                val w = size.width
                val h = size.height
                val ink = inkOff
                val stroke = 1.9.dp.toPx()
                // T top bar
                drawLine(ink, Offset(w * 0.22f, h * 0.12f), Offset(w * 0.78f, h * 0.12f), stroke)
                // stem running into the strike line
                drawLine(ink, Offset(w * 0.50f, h * 0.12f), Offset(w * 0.50f, h * 0.55f), stroke)
                // wide horizontal strike across the glyph
                drawLine(ink, Offset(w * 0.02f, h * 0.58f), Offset(w * 0.98f, h * 0.58f), stroke * 0.85f)
                // small square dot below the line
                drawRect(
                    ink,
                    topLeft = Offset(w * 0.43f, h * 0.74f),
                    size = androidx.compose.ui.geometry.Size(w * 0.14f, h * 0.14f),
                )
            }
        }
        // the two script toggles: X² then X₂ (reference order)
        listOf(RichStyle.SUP, RichStyle.SUB).forEach { st ->
            val on = st in active
            Box(
                Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) scColors().primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { onToggle(st) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("X", fontFamily = ScBody, fontSize = 18.sp, color = if (on) inkOn else inkOff)
                    Text(
                        "2", fontFamily = ScBody, fontSize = 12.sp,
                        color = if (on) inkOn else inkOff,
                        style = androidx.compose.ui.text.TextStyle(
                            baselineShift = if (st == RichStyle.SUP) BaselineShift.Superscript else BaselineShift.Subscript,
                        ),
                    )
                }
            }
        }
    }
}

/* Chip state for the toolbar — plain-text coordinates, no tag mapping:
 * • a real selection → the styles covering the WHOLE selection (tapping one
 *   toggles it over the selection);
 * • a collapsed caret → the styles the next typed characters will inherit
 *   (the style of the character to the LEFT of the caret — the standard
 *   editor rule — minus the ones the user switched off), plus the armed
 *   typing-mode styles. This is what keeps the B chip lit while bold text is
 *   being typed. */
private fun richActiveStyles(
    spans: List<RichNoteSpan>,
    selStart: Int,
    selEnd: Int,
    pending: Set<RichStyle>,
    suppressed: Set<RichStyle>,
): Set<RichStyle> {
    val a = minOf(selStart, selEnd)
    val b = maxOf(selStart, selEnd)
    return if (a == b) {
        val inherited = if (a > 0) richStylesAt(spans, a - 1) else emptySet()
        (inherited - suppressed) + pending
    } else {
        richStylesOver(spans, a, b)
    }
}

/* Editor target: noteId == null → a NEW note (inside parentId when nesting);
 * otherwise the saved note being edited. readOnly = the note is OPEN (viewing
 * mode) — the exact same layout as the editor, fields not editable (user:
 * "make the same note layout for creating notes and saved note layout. And
 * when pressed open the note."). */
private data class NotesEditorTarget(val noteId: String?, val parentId: String?, val readOnly: Boolean = false)

@Composable
fun NotesScreen(store: ScripturaStore, dark: Boolean, onBack: () -> Unit, onReadChapter: (String, Int) -> Unit) {
    scripturaTheme(dark)
    var notes by remember { mutableStateOf(store.myNotes()) }
    var query by remember { mutableStateOf("") }
    // parents whose nested notes are visible
    var expanded by remember { mutableStateOf(setOf<String>()) }
    // editor stack — top entry is on screen; a child editor pops back to the
    // note that holds it
    val editorStack = remember { mutableStateListOf<NotesEditorTarget>() }
    var justSaved by remember { mutableStateOf(false) }
    // saved-note context menu (three-dot / long-press → Read · Edit · Delete)
    var menuNote by remember { mutableStateOf<MyNote?>(null) }
    // "Delete this note?" confirmation (user request: deleting a note asks
    // first — the delete lives ONLY in the list's Read·Edit·Delete menu now)
    var confirmDeleteNote by remember { mutableStateOf<MyNote?>(null) }

    fun refresh() { notes = store.myNotes() }

    // system back pops the note editor / dialogs like the on-screen back
    PlatformBackHandler(enabled = editorStack.isNotEmpty()) { editorStack.removeAt(editorStack.lastIndex) }
    PlatformBackHandler(enabled = editorStack.isEmpty() && confirmDeleteNote != null) { confirmDeleteNote = null }
    PlatformBackHandler(enabled = editorStack.isEmpty() && menuNote != null) { menuNote = null }

    /* ── editor view (stack top) ── */
    if (editorStack.isNotEmpty()) {
        val target = editorStack.last()
        NoteEditorView(
            store = store,
            target = target,
            onClose = {
                editorStack.removeAt(editorStack.lastIndex)
                refresh()
            },
            onSaved = { justSaved = true; refresh() },
            onEditRequest = {
                val i = editorStack.lastIndex
                editorStack[i] = editorStack[i].copy(readOnly = false)
            },
        )
        return
    }

    /* ── list view ── */
    val roots = notes
        .filter { it.parentId == null }
        .sortedByDescending { it.updatedAt }
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) roots else roots.filter { r ->
        subtreeMatches(r, notes, q)
    }
    // verse notes (from the reader's bookmarks) — parsed ONCE per entry into
    // the Notes overlay; the old key (notes.size) went stale when a verse note
    // was edited without the free-notes count changing
    val verseNotes = remember { store.bookmarks().filter { it.note.isNotBlank() } }

    /* Box root so the floating + button and the toast can pin to the bottom
     * edges over the scrolling list (Column align only knows Horizontal). */
    Box(Modifier.fillMaxSize().background(scColors().background)) {
        Column(Modifier.fillMaxSize()) {
            OverlayHeader("Notes", onBack)
        if (notes.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(scColors().muted.copy(alpha = 0.4f))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScSearchIcon(Modifier.size(16.dp), scColors().mutedFg)
                Spacer(Modifier.width(8.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = ScBody, fontSize = 14.sp, color = scColors().foreground,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) {
                                Text("Search", fontFamily = ScBody, fontSize = 14.sp, color = scColors().mutedFg)
                            }
                            inner()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, { query = "" }, size = 24.dp)
                }
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .padding(bottom = 132.dp),
        ) {
            if (shown.isEmpty()) {
                ScEmptyState(
                    { m2, c2 -> ScNoteIcon(m2, c2) },
                    if (notes.isEmpty()) "No notes yet" else "No notes match your search",
                    if (notes.isEmpty())
                        "Tap + to write your first note. Notes are saved on your phone — they work offline."
                    else "Try another word, or create a note inside a note.",
                )
            } else {
                /* two-column GRID of note cards — the reference Notes screen
                 * lays the cards out side by side (search above, red + FAB
                 * bottom-right, ⋮ menu on every card). Expanded children of a
                 * nested note still render full-width beneath their parent
                 * card, so no note can ever be lost from view. */
                var i = 0
                while (i < shown.size) {
                    val root = shown[i]
                    if (root.id in expanded) {
                        // expanded parent renders full-width, with its children
                        NoteCardRow(
                            note = root,
                            depth = 0,
                            notes = notes,
                            expandedSet = expanded,
                            onToggle = { id ->
                                expanded = if (id in expanded) expanded - id else expanded + id
                            },
                            onOpen = { id -> editorStack.add(NotesEditorTarget(id, null, readOnly = true)) },
                            onMenu = { menuNote = it },
                        )
                        Spacer(Modifier.height(10.dp))
                        i++
                    } else {
                        val root2 = shown.getOrNull(i + 1)?.takeIf { it.id !in expanded }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) {
                                NoteCardRow(
                                    note = root,
                                    depth = 0,
                                    notes = notes,
                                    expandedSet = expanded,
                                    onToggle = { id ->
                                        expanded = if (id in expanded) expanded - id else expanded + id
                                    },
                                    onOpen = { id -> editorStack.add(NotesEditorTarget(id, null, readOnly = true)) },
                                    onMenu = { menuNote = it },
                                )
                            }
                            Box(Modifier.weight(1f)) {
                                if (root2 != null) {
                                    NoteCardRow(
                                        note = root2,
                                        depth = 0,
                                        notes = notes,
                                        expandedSet = expanded,
                                        onToggle = { id ->
                                            expanded = if (id in expanded) expanded - id else expanded + id
                                        },
                                        onOpen = { id -> editorStack.add(NotesEditorTarget(id, null, readOnly = true)) },
                                        onMenu = { menuNote = it },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        i += if (root2 != null) 2 else 1
                    }
                }
            }

            /* Verse notes — read-only, written from the Bible reader (web NotesPage) */
            if (verseNotes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                ScGoldLabel("Verse notes")
                Spacer(Modifier.height(8.dp))
                verseNotes.forEach { b ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(scColors().card)
                            .clickable { onReadChapter(b.bookId, b.chapter) }
                            .padding(14.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${b.bookName} ${b.chapter}:${b.verse}", fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scColors().primary)
                            Text(
                                b.note,
                                fontFamily = ScBody, fontSize = 14.sp, color = scColors().foreground,
                                modifier = Modifier.padding(top = 4.dp), lineHeight = 21.sp,
                                maxLines = 3,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        ScChevronRight(Modifier.size(15.dp), scColors().mutedFg.copy(alpha = 0.4f))
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        }

        /* floating new-note button (reference: red round + FAB) — Box scope,
         * pinned to the bottom-end over the list */
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 96.dp)
                .size(56.dp)
                .shadow(8.dp, RoundedCornerShape(50))
                .clip(RoundedCornerShape(50))
                .background(scColors().primary)
                .clickable { editorStack.add(NotesEditorTarget(null, null)) },
            contentAlignment = Alignment.Center,
        ) {
            ScPlusIcon(Modifier.size(24.dp), scColors().primaryFg)
        }

        /* "Note saved." confirmation toast (reference IMG_6265) */
        var toastVisible by remember { mutableStateOf(false) }
        LaunchedEffect(justSaved) {
            if (justSaved) {
                toastVisible = true
                kotlinx.coroutines.delay(1600)
                toastVisible = false
                justSaved = false
            }
        }
        if (toastVisible) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 88.dp)
                    .clip(RoundedCornerShape(50))
                    .background(scColors().card.copy(alpha = 0.96f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScCheckIcon(Modifier.size(14.dp), Color(0xFFEF4444))
                Spacer(Modifier.width(8.dp))
                Text("Note saved.", fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
            }
        }

        /* saved-note context menu — the reference IMG_6284 sheet: dim scrim,
         * then Read / Edit / Delete (delete in the warning red). Opens from
         * the card's three-dot button OR a long-press on the card. */
        if (menuNote != null) {
            val target = menuNote!!
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { menuNote = null },
            ) {}
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(scColors().card)
                    .padding(vertical = 6.dp),
            ) {
                NoteMenuRow(
                    icon = { m2, c2 -> ScNoteIcon(m2, c2) },
                    label = "Read",
                    labelColor = scColors().foreground,
                ) {
                    menuNote = null
                    editorStack.add(NotesEditorTarget(target.id, null, readOnly = true))
                }
                NoteMenuRow(
                    icon = { m2, c2 -> ScEditIcon(m2, c2) },
                    label = "Edit",
                    labelColor = scColors().foreground,
                ) {
                    menuNote = null
                    editorStack.add(NotesEditorTarget(target.id, null, readOnly = false))
                }
                NoteMenuRow(
                    icon = { m2, c2 -> ScTrashIcon(m2, c2) },
                    label = "Delete",
                    labelColor = Color(0xFFEF4444),
                ) {
                    menuNote = null
                    // ask before destroying (user request) — a delete removes
                    // every note inside it too, so the dialog names the count
                    confirmDeleteNote = target
                }
            }
        }

        /* "Delete this note?" confirmation — scrim + centered card in the
         * app's own style (Cancel / Delete in the warning red). A delete
         * removes every note inside it too, so the message says so. */
        if (confirmDeleteNote != null) {
            val doomed = confirmDeleteNote!!
            val insideCount = notes.count { it.parentId == doomed.id }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { confirmDeleteNote = null },
            ) {}
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(scColors().card)
                    .padding(20.dp),
            ) {
                Text(
                    "Delete this note?",
                    fontFamily = ScDisplay, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground,
                )
                Text(
                    "“" + doomed.title.ifBlank { "Untitled note" } + "” will be permanently deleted" +
                        if (insideCount > 0) ", along with the $insideCount note${if (insideCount == 1) "" else "s"} inside it." else ".",
                    fontFamily = ScBody, fontSize = 13.5.sp, lineHeight = 19.sp,
                    color = scColors().mutedFg,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, scColors().border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .clickable { confirmDeleteNote = null }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(ne("Cancel", "रद्द"), fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scColors().foreground)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFEF4444))
                            .clickable {
                                store.deleteMyNote(doomed.id)
                                confirmDeleteNote = null
                                refresh()
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Delete", fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        }
    }
}

/* one row of the note context menu sheet */
@Composable
private fun NoteMenuRow(
    icon: @Composable (Modifier, Color) -> Unit,
    label: String,
    labelColor: Color,
    onTap: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onTap() }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(Modifier.size(17.dp), labelColor.copy(alpha = 0.85f))
        Spacer(Modifier.width(12.dp))
        Text(label, fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = labelColor)
    }
}

/* Does the note — or ANY note inside it — match the search? Rich-note tags
 * (<b> …) never count toward a match and never leak into it — search sees the
 * PLAIN text only. */
private fun subtreeMatches(note: MyNote, all: List<MyNote>, q: String): Boolean {
    fun hit(n: MyNote) = n.title.lowercase().contains(q) || richNotePlain(n.body).lowercase().contains(q)
    if (hit(note)) return true
    val kids = all.filter { it.parentId == note.id }
    return kids.any { subtreeMatches(it, all, q) }
}

/* One note row — nested rows indent and render their own children when the
 * parent is expanded ("N inside" chip). Tap opens the note (read mode);
 * long-press or the three-dot button opens the Read·Edit·Delete menu
 * (reference IMG_6284). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCardRow(
    note: MyNote,
    depth: Int,
    notes: List<MyNote>,
    expandedSet: Set<String>,
    onToggle: (String) -> Unit,
    onOpen: (String) -> Unit,
    onMenu: (MyNote) -> Unit,
) {
    val kids = notes.filter { it.parentId == note.id }.sortedByDescending { it.updatedAt }
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = (depth * 16).dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scColors().card)
                .combinedClickable(
                    onClick = { onOpen(note.id) },
                    onLongClick = { onMenu(note) },
                )
                .padding(14.dp),
        ) {
            // title + ⋮ context menu (Read · Edit · Delete) — reference card
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    note.title.ifBlank { "Untitled note" },
                    fontFamily = ScBody, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = scColors().foreground,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onMenu(note) },
                    contentAlignment = Alignment.Center,
                ) {
                    ScMoreIcon(Modifier.size(19.dp), scColors().mutedFg)
                }
            }
            if (note.body.isNotBlank()) {
                Text(
                    richNotePlain(note.body),
                    fontFamily = ScBody, fontSize = 14.5.sp, color = scColors().mutedFg,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(top = 5.dp),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            // date chip (day + date, user request) — the reference pill with
            // the clock icon; "N inside" joins it when the note has children
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(scColors().muted.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScClockIcon(Modifier.size(13.dp), scColors().primary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        noteDateDayShort(note.updatedAt),
                        fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        color = scColors().primary,
                    )
                }
                if (kids.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${kids.size} inside",
                        fontFamily = ScBody, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        color = scColors().accent,
                    )
                    ScIconButton(
                        { m2, c2 -> if (note.id in expandedSet) ScChevronDown(m2, c2) else ScChevronRight(m2, c2) },
                        { onToggle(note.id) },
                        size = 24.dp,
                        tint = scColors().accent,
                    )
                }
            }
        }
        if (note.id in expandedSet) {
            Spacer(Modifier.height(8.dp))
            kids.forEach { kid ->
                NoteCardRow(kid, depth + 1, notes, expandedSet, onToggle, onOpen, onMenu)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/* ── note editor — reference IMG_6264: back · "Add Notes" · Save ──────────
 * Title field ("Insert Your Note Title"), the note body ("Insert your note
 * here") and the date·day line. The "Notes inside" section and the "Delete
 * note" footer were removed at the user's request (create AND edit) —
 * deleting happens from the list's Read·Edit·Delete menu, behind a
 * confirmation. Save writes the note and exits immediately. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteEditorView(
    store: ScripturaStore,
    target: NotesEditorTarget,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    onEditRequest: () -> Unit,
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val existing = remember(target) { target.noteId?.let { store.myNote(it) } }
    // stored body → plain text + styled ranges ONCE at open time
    val seed = remember(target) { existing?.body?.let { parseRichNote(it) } }
    var title by remember(target) { mutableStateOf(existing?.title ?: "") }
    // THE FIX (v1.26.3): the field holds PLAIN text only — no hidden <b>…</b>
    // markers — and the styles live in this parallel range list. The field
    // paints them through an identity-mapped VisualTransformation, so every
    // IME interaction (autocorrect, composing, backspace, selection) works
    // natively. Tags exist only at save time (buildRichRaw). The previous
    // hidden-tag design broke exactly where the user kept reporting: typed
    // characters were swallowed, autocorrect mangled styled words, the field
    // froze after a styled run.
    var bodyField by remember(target) { mutableStateOf(TextFieldValue(seed?.plain ?: "")) }
    var bodySpans by remember(target) { mutableStateOf(seed?.spans ?: emptyList<RichNoteSpan>()) }
    val bodyFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var savedId by remember(target) { mutableStateOf(target.noteId) }
    var createdTs by remember(target) { mutableStateOf(existing?.createdAt ?: 0L) }
    // typing-mode styles: a chip tapped while the caret has NO selection arms
    // the style for the NEXT typed characters (the reference editor lights the
    // chip while bold text is being typed)
    var pendingStyles by remember(target) { mutableStateOf(emptySet<RichStyle>()) }
    // styles the user explicitly switched OFF at the caret — typing there must
    // NOT inherit them from the surrounding run (tapping the lit B chip stops
    // bold). Cleared whenever the caret moves, like every mainstream editor.
    var suppressedStyles by remember(target) { mutableStateOf(emptySet<RichStyle>()) }

    // AUTO-SCROLL WHILE TYPING (user, v1.28.0: "after reaching the end of the
    // display make it auto scroll when user typing without manually
    // scrolling"): the editor column is a verticalScroll container, but a
    // BasicTextField that GROWS never moved it — the caret silently slid
    // under the keyboard. The field now publishes its layout and requests
    // the caret line through a BringIntoViewRequester; the scroll container
    // scrolls the minimum amount needed on every caret move (typing at the
    // end, tapping mid-document, everything).
    val caretIntoView = remember { BringIntoViewRequester() }
    var bodyLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(bodyField.selection.end, bodyField.text.length) {
        val tl = bodyLayout ?: return@LaunchedEffect
        if (tl.layoutInput.text.isEmpty()) return@LaunchedEffect
        val off = bodyField.selection.end.coerceIn(0, tl.layoutInput.text.length)
        val line = tl.getLineForOffset(off)
        caretIntoView.bringIntoView(
            Rect(0f, tl.getLineTop(line).toFloat(), tl.size.width.toFloat(), tl.getLineBottom(line).toFloat()),
        )
    }

    // the WYSIWYG paint: same length, identity mapping — rebuilt only when the
    // style ranges change, never during typing
    val richPaint = remember(bodySpans) { richRenderTransformation(bodySpans) }

    fun save(): String {
        val now = epochMillis()
        val id = savedId ?: "n$now"
        val created = if (createdTs == 0L) now else createdTs
        val parentId = existing?.parentId ?: target.parentId
        store.putMyNote(
            MyNote(
                id = id,
                title = title.trim().ifBlank { "Untitled note" },
                // plain field text + parallel style ranges → the stored tag
                // format, written ONCE here (well-formed by construction)
                body = buildRichRaw(bodyField.text, bodySpans),
                createdAt = created,
                updatedAt = now,
                parentId = parentId,
            ),
        )
        createdTs = created
        savedId = id
        focusManager.clearFocus()
        onSaved()
        return id
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(scColors().background)
            .imePadding(),
    ) {
        /* top bar — "< Add Notes / Edit Notes / Notes" (reference header:
         * back chevron + centered title; Save moved to the BOTTOM bar, the
         * read view keeps its Edit pill) */
        Row(
            Modifier
                .fillMaxWidth()
                .background(scColors().background.copy(alpha = 0.9f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(34.dp).clickable { onClose() }, contentAlignment = Alignment.Center) {
                ScArrowLeft(Modifier.size(19.dp), scColors().mutedFg)
            }
            Text(
                when {
                    savedId == null -> "Add Notes"
                    target.readOnly -> "Note"
                    else -> "Edit Notes"
                },
                fontFamily = ScDisplay, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().foreground,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (target.readOnly) {
                // viewing a saved note — same layout, fields locked, Edit pill
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(scColors().primary)
                        .clickable { onEditRequest() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScEditIcon(Modifier.size(13.dp), scColors().primaryFg)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Edit",
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().primaryFg,
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(34.dp))
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            /* "Title" label + the boxed title input — the reference editor */
            Text(
                "Title",
                fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().mutedFg,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
            )
            androidx.compose.foundation.text.BasicTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                readOnly = target.readOnly,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = ScBody, fontSize = 17.sp,
                    color = scColors().foreground,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onDone = { focusManager.clearFocus() },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, scColors().border.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .background(scColors().card)
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) {
                            Text(
                                "Insert Your Note Title",
                                fontFamily = ScBody, fontSize = 17.sp,
                                color = scColors().mutedFg.copy(alpha = 0.5f),
                            )
                        }
                        inner()
                    }
                },
            )

            /* the note's date AND day (user: "include the day as well together
             * with date") — full clock time on the saved-note read view */
            Text(
                if (target.readOnly)
                    noteDateTimeFull(if (createdTs == 0L) epochMillis() else createdTs)
                else
                    noteDateDay(if (createdTs == 0L) epochMillis() else createdTs),
                fontFamily = ScBody, fontSize = 14.sp,
                color = scColors().mutedFg.copy(alpha = 0.9f),
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
            )

            Spacer(Modifier.height(8.dp))
            /* "Note" label + the big boxed note area — the reference editor's
             * B I U S̶ | x² x₂ toolbar sits INSIDE the box at the top, the
             * body text flows below it in the same box. v1.28.0: the label is
             * bigger (14sp) and the format bar carries a touch more room
             * above and below so it and the body text both breathe, same as
             * the reference. */
            Text(
                "Note",
                fontFamily = ScBody, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = scColors().mutedFg,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, scColors().border.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .background(scColors().card),
            ) {
                if (!target.readOnly) {
                    val sel = bodyField.selection
                    RichFormatBar(
                        active = richActiveStyles(
                            bodySpans,
                            sel.min, sel.max,
                            pendingStyles, suppressedStyles,
                        ),
                        onClear = {
                            // the reference's momentary clear-format chip: strip
                            // EVERY style around the selection and disarm
                            // typing mode (never latches)
                            pendingStyles = emptySet()
                            val a = minOf(sel.min, sel.max)
                            val b = maxOf(sel.min, sel.max)
                            if (a != b) {
                                bodySpans = clearRichSpans(bodySpans, a, b)
                            } else {
                                // collapsed caret: nothing the next typed
                                // characters could inherit stays on
                                suppressedStyles =
                                    if (a > 0) richStylesAt(bodySpans, a - 1) else emptySet()
                            }
                            bodyFocus.requestFocus()
                        },
                        onToggle = { st ->
                            val a = minOf(sel.min, sel.max)
                            val b = maxOf(sel.min, sel.max)
                            if (a != b) {
                                // a real selection: apply/remove the style over
                                // it right away and end typing mode
                                pendingStyles = emptySet()
                                suppressedStyles = emptySet()
                                bodySpans = if (st in richStylesOver(bodySpans, a, b)) {
                                    removeRichStyle(bodySpans, st, a, b)
                                } else {
                                    addRichStyle(bodySpans, st, a, b)
                                }
                            } else {
                                // collapsed caret: typing mode — the chip lights
                                // while the style is armed (reference behavior).
                                // Tapping a lit chip stops the surrounding style
                                // from being inherited by the next characters.
                                when {
                                    st in pendingStyles -> {
                                        pendingStyles = pendingStyles - st
                                        suppressedStyles = suppressedStyles + st
                                    }
                                    st in suppressedStyles -> {
                                        suppressedStyles = suppressedStyles - st
                                        pendingStyles = pendingStyles + st
                                    }
                                    a > 0 && st in richStylesAt(bodySpans, a - 1) -> {
                                        suppressedStyles = suppressedStyles + st
                                    }
                                    else -> pendingStyles = pendingStyles + st
                                }
                            }
                            bodyFocus.requestFocus()
                        },
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = bodyField,
                    onValueChange = { tf ->
                        val oldT = bodyField.text
                        val newT = tf.text
                        if (newT == oldT) {
                            // selection-only change — keep the armed typing
                            // mode. (Clearing it here would let a focus-driven
                            // selection re-fire on iOS disarm a chip the user
                            // JUST tapped — the armed style stays sticky until
                            // the chip is toggled again, exactly like the
                            // reference editor's bold mode.)
                            bodyField = tf
                        } else {
                            // locate the changed region by common prefix/suffix
                            // — exact for plain typing, autocorrect commits,
                            // composing replacements AND deletions. There are no
                            // hidden markers to dodge, so nothing can be
                            // "rejected" or mangled: every edit is applied as
                            // the IME produced it.
                            var p = 0
                            val minLen = minOf(oldT.length, newT.length)
                            while (p < minLen && oldT[p] == newT[p]) p++
                            var s = 0
                            while (s < minLen - p && oldT[oldT.length - 1 - s] == newT[newT.length - 1 - s]) s++
                            val oldEnd = oldT.length - s
                            val newEnd = newT.length - s
                            // map the style ranges through the replacement —
                            // spans reaching across the insertion point extend
                            // over the typed characters automatically (typing
                            // inside a run or at its end continues the style)
                            var spans = adjustRichSpans(bodySpans, p, oldEnd, newEnd)
                            if (newEnd > p) {
                                // styles the user switched OFF at the caret
                                // cancel that automatic continuation over the
                                // freshly typed characters (tap the lit B chip
                                // → the next characters are NOT bold)
                                suppressedStyles.forEach { st ->
                                    spans = removeRichStyle(spans, st, p, newEnd)
                                }
                                // armed chips force their style onto the typed
                                // characters (tap B at an unstyled caret → the
                                // next characters ARE bold)
                                pendingStyles.forEach { st ->
                                    spans = addRichStyle(spans, st, p, newEnd)
                                }
                            }
                            bodySpans = spans
                            bodyField = tf
                        }
                    },
                    readOnly = target.readOnly,
                    visualTransformation = richPaint,
                    onTextLayout = { bodyLayout = it },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = ScBody, fontSize = 17.sp,
                        lineHeight = 26.sp, color = scColors().foreground,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(scColors().accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 260.dp)
                        .focusRequester(bodyFocus)
                        .bringIntoViewRequester(caretIntoView)
                        .padding(horizontal = 13.dp, vertical = 14.dp),
                    decorationBox = { inner ->
                        Box {
                            if (bodyField.text.isEmpty()) {
                                Text(
                                    "Insert your note here",
                                    fontFamily = ScBody, fontSize = 17.sp,
                                    color = scColors().mutedFg.copy(alpha = 0.5f),
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }


        /* bottom action bar — the reference editor's Cancel + Save buttons
         * (Cancel = outlined, Save = filled primary) pinned to the bottom
         * edge; rises above the keyboard with imePadding */
        if (!target.readOnly) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(scColors().background.copy(alpha = 0.95f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, scColors().border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .clickable { onClose() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Cancel",
                        fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = scColors().foreground,
                    )
                }
                Box(
                    Modifier
                        .weight(1.6f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scColors().primary)
                        // save AND exit (user request) — the note is written,
                        // the editor closes, the list shows the "Note saved."
                        // toast
                        .clickable {
                            save()
                            onClose()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScCheckIcon(Modifier.size(14.dp), scColors().primaryFg)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Save",
                            fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().primaryFg,
                        )
                    }
                }
            }
        }
    }
}
