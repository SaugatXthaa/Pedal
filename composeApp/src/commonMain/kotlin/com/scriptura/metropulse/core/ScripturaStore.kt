package com.scriptura.metropulse.core

/* Persistent state for the Scriptura app — mirrors the web app's localStorage
 * keys (bible_progress_v2, bookmarks, verse_notes, verse_highlights,
 * …). Backed by SettingsStore. The calling/messaging
 * stores (chat_profile, bible_studies) were removed with the feature. */

class ScripturaStore(private val kv: SettingsStore) {

    /* raw passthrough (used for last-position keys etc.) */
    fun getString(key: String): String? = kv.getString(key)
    fun putString(key: String, value: String) = kv.putString(key, value)

    /* ── Reading progress ──────────────────────────────────────────────── */

    /** Marks a chapter read. Progress is stored per book ("b_<id>" = CSV). */
    fun markChapterRead(bookId: String, chapter: Int) {
        val cur = kv.getString("b_$bookId")?.split(",")?.filter { it.isNotBlank() }?.toMutableSet()
            ?: mutableSetOf()
        cur.add(chapter.toString())
        kv.putString("b_$bookId", cur.joinToString(","))
    }

    fun isChapterRead(bookId: String, chapter: Int): Boolean =
        kv.getString("b_$bookId")
            ?.split(",")
            ?.any { it.toIntOrNull() == chapter } ?: false

    /** ALL per-book read-chapter sets in ONE pass — the Home reading-progress
     *  section used to scan every book AND every chapter on every recomposition
     *  (~1,189 individual [isChapterRead] KV hits + string splits on the UI
     *  thread); reading each book's CSV once and scanning the parsed sets in
     *  memory afterwards is two orders of magnitude cheaper and removes the
     *  Home-tab jank. */
    fun readProgress(): Map<String, Set<Int>> = buildMap {
        for (b in BIBLE_ALL_BOOKS) {
            val set = kv.getString("b_${b.id}")
                ?.split(",")?.filter { it.isNotBlank() }?.mapNotNull { it.toIntOrNull() }?.toSet()
                ?: emptySet()
            put(b.id, set)
        }
    }

    fun readCount(bookId: String): Int =
        kv.getString("b_$bookId")
            ?.split(",")
            ?.count { it.isNotBlank() && (it.toIntOrNull() ?: 0) > 0 } ?: 0

    /* ── Bookmarks ─────────────────────────────────────────────────────── */

    private fun bookmarksRaw(): MutableList<String> =
        kv.getString("bookmarks")?.split("\u0001")?.filter { it.isNotBlank() }?.toMutableList()
            ?: mutableListOf()

    /** Bookmark record: bookId\u0002bookName\u0002chapter\u0002verse\u0002text\u0002translation */
    fun toggleBookmark(b: Bookmark): Boolean {
        val list = bookmarksRaw()
        val existing = list.indexOfFirst { it.startsWith("${b.bookId}\u0002${b.chapter}\u0002${b.verse}\u0002") }
        if (existing >= 0) {
            list.removeAt(existing)
            kv.putString("bookmarks", list.joinToString("\u0001"))
            return false
        }
        list.add(0, b.bookId + "\u0002" + b.chapter + "\u0002" + b.verse + "\u0002" + b.bookName + "\u0002" + b.text + "\u0002" + b.translation)
        kv.putString("bookmarks", list.joinToString("\u0001"))
        return true
    }

    fun bookmarks(): List<Bookmark> = bookmarksRaw().mapNotNull { raw ->
        val p = raw.split("\u0002")
        if (p.size >= 6) Bookmark(
            bookId = p[0], chapter = p[1].toIntOrNull() ?: 1, verse = p[2].toIntOrNull() ?: 1,
            bookName = p[3], text = p[4], translation = p[5],
            note = p.getOrElse(6) { "" }, noteTitle = p.getOrElse(7) { "" },
        ) else null
    }

    fun isBookmarked(bookId: String, chapter: Int, verse: Int): Boolean =
        bookmarksRaw().any { it.startsWith("$bookId\u0002$chapter\u0002$verse\u0002") }

    fun bookmarkNote(bookId: String, chapter: Int, verse: Int): String =
        bookmarksRaw().firstOrNull { it.startsWith("$bookId\u0002$chapter\u0002$verse\u0002") }
            ?.split("\u0002")?.getOrElse(6) { "" } ?: ""

    /** Optional note title (recording-style "Add Notes" sheet — Title field). */
    fun bookmarkNoteTitle(bookId: String, chapter: Int, verse: Int): String =
        bookmarksRaw().firstOrNull { it.startsWith("$bookId\u0002$chapter\u0002$verse\u0002") }
            ?.split("\u0002")?.getOrElse(7) { "" } ?: ""

    fun setBookmarkNote(bookId: String, chapter: Int, verse: Int, note: String) {
        setBookmarkNote(bookId, chapter, verse, bookmarkNoteTitle(bookId, chapter, verse), note)
    }

    fun setBookmarkNote(bookId: String, chapter: Int, verse: Int, title: String, note: String) {
        val list = bookmarksRaw()
        val idx = list.indexOfFirst { it.startsWith("$bookId\u0002$chapter\u0002$verse\u0002") }
        if (idx >= 0) {
            val p = list[idx].split("\u0002").toMutableList()
            while (p.size < 8) p.add("")
            p[6] = note
            p[7] = title
            list[idx] = p.joinToString("\u0002")
            kv.putString("bookmarks", list.joinToString("\u0001"))
        }
    }

    fun deleteBookmark(bookId: String, chapter: Int, verse: Int) {
        val list = bookmarksRaw()
        val idx = list.indexOfFirst { it.startsWith("$bookId\u0002$chapter\u0002$verse\u0002") }
        if (idx >= 0) {
            list.removeAt(idx)
            kv.putString("bookmarks", list.joinToString("\u0001"))
        }
    }

    /* ── Verse highlights ──────────────────────────────────────────────── */

    /** "book.chapter.verse" → color id (yellow/green/blue/pink/orange/purple) */
    fun setHighlight(key: String, color: String?) {
        if (color == null) kv.putString("hl_$key", "") else kv.putString("hl_$key", color)
    }

    fun getHighlight(key: String): String? =
        kv.getString("hl_$key")?.takeIf { it.isNotBlank() }


    /* ── My Notes (free-standing, NESTED, dated) ──────────────────────────
     * The reference app's Notes page: title + body notes saved on the phone,
     * each stamped with the date and day it was written. One note can hold
     * ANOTHER NOTE inside it (parentId → parent note), any depth, so a study
     * note can grow sub-points as its own notes. Stored as one JSON array in
     * the KV store ("my_notes_v1"), parsed with the shared JsonNode helpers. */

    fun myNotes(): List<MyNote> {
        val node = kv.getString("my_notes_v1")?.let { parseJson(it) } ?: return emptyList()
        return node.asArrItems()?.mapNotNull { it ->
            val id = it.str("id") ?: return@mapNotNull null
            MyNote(
                id = id,
                title = it.str("t") ?: "",
                body = it.str("b") ?: "",
                // "c"/"u" are written as JSON NUMBERS (myNotesToJson) — reading
                // them as strings returned null, stamping every saved note 0
                // and BLANKING the card date/day chips. Accept both shapes.
                createdAt = it.str("c")?.toLongOrNull() ?: it.get("c").asNum()?.toLong() ?: 0L,
                updatedAt = it.str("u")?.toLongOrNull() ?: it.get("u").asNum()?.toLong() ?: 0L,
                parentId = it.str("p")?.takeIf { p -> p.isNotBlank() },
            )
        } ?: emptyList()
    }

    /** Insert or replace one note, keeping the list newest-first. */
    fun putMyNote(note: MyNote) {
        val list = myNotes().filter { it.id != note.id }.toMutableList()
        list.add(0, note)
        kv.putString("my_notes_v1", myNotesToJson(list))
    }

    fun myNote(id: String): MyNote? = myNotes().firstOrNull { it.id == id }

    /** Delete a note AND every note inside it (all descendants). */
    fun deleteMyNote(id: String) {
        val doomed = mutableSetOf(id)
        var grew = true
        val all = myNotes()
        while (grew) {
            grew = false
            all.forEach { n ->
                if (n.parentId != null && n.parentId in doomed && n.id !in doomed) {
                    doomed.add(n.id)
                    grew = true
                }
            }
        }
        kv.putString("my_notes_v1", myNotesToJson(all.filter { it.id !in doomed }))
    }

    /* ONE valid JSON object per note — the previous version closed the object
     * after "b" (`}},""`), pushing "c"/"u"/"p" OUTSIDE it, so every stored
     * array was malformed, parseJson returned null and NOTHING was ever
     * persisted ("notes saved" toast, empty list on reopen). */
    private fun myNotesToJson(list: List<MyNote>): String =
        list.joinToString(",", "[", "]") { n ->
            """{"id":${jsonEsc(n.id)},"t":${jsonEsc(n.title)},"b":${jsonEsc(n.body)},"c":${n.createdAt},"u":${n.updatedAt},"p":${jsonEsc(n.parentId ?: "")}}"""
        }

    private fun jsonEsc(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c.code < 32) sb.append("\\u").append(c.code.toString(16).padStart(4, '0')) else sb.append(c)
        }
        return sb.append('"').toString()
    }
}

data class Bookmark(
    val bookId: String,
    val chapter: Int,
    val verse: Int,
    val bookName: String,
    val text: String,
    val translation: String,
    val note: String = "",
    val noteTitle: String = "",
)

/* A free-standing note on the Notes page: title + body, stamped with the
 * date/day it was created and last touched, and optionally INSIDE another
 * note (parentId) — the "note inside a note" tree. */
data class MyNote(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val parentId: String? = null,
)
