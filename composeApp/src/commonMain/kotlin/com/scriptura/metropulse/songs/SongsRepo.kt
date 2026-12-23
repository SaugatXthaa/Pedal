package com.scriptura.metropulse.songs

import com.scriptura.metropulse.core.JsonNode
import com.scriptura.metropulse.core.arr
import com.scriptura.metropulse.core.asArrItems
import com.scriptura.metropulse.core.asObjMap
import com.scriptura.metropulse.core.asStr
import com.scriptura.metropulse.core.cacheDeleteFile
import com.scriptura.metropulse.core.cacheReadFile
import com.scriptura.metropulse.core.cacheWriteFile
import com.scriptura.metropulse.core.get
import com.scriptura.metropulse.core.int
import com.scriptura.metropulse.core.parseJson
import com.scriptura.metropulse.core.bundledTextAsset
import com.scriptura.metropulse.core.str
import com.scriptura.metropulse.update.httpGetString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/* Songbook data layer — the full 4,142-song library (Nepali worship books,
 * English and Tagalog songs) lives in this repo (work/scriptura/public/songs
 * JSON files) AND is bundled inside the app itself (Android assets/songs/,
 * iOS .app bundle songs/ — copied by iosApp/build-ipa.sh and
 * build-kt-ipa.sh) — every song and lyric therefore works fully OFFLINE from
 * the very first launch, with no fetch that can fail. The repo copies remain
 * a freshness fallback for the index so a manual "Reload library" can still
 * pick up post-release additions when online. */

data class SongEntry(
    val id: String,
    val title: String,
    val number: Int?,
    val book: String,
    val artists: List<String>,
    val key: String?,
    val beat: String?,
    val youtube: String?,
    val audioUrl: String?,
    val chords: List<String>,
    val hasNepali: Boolean,
    val hasRoman: Boolean,
)

/** One lyric line: text + chord placements (char index → chord). */
data class LyricLine(val text: String, val chords: List<Pair<Int, String>>)

data class SongLyrics(val nepali: List<LyricLine>, val roman: List<LyricLine>)

/* 12 chromatic roots (sharp spelling, same as the web transposer) */
private val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
private val FLAT_TO_SHARP = mapOf("Db" to "C#", "Eb" to "D#", "Gb" to "F#", "Ab" to "G#", "Bb" to "A#")

/** Shifts a chord symbol ([chord] like "Am7", "Bb", "F#m") by [delta] semitones. */
fun transposeChord(chord: String, delta: Int): String {
    if (delta == 0) return chord
    val m = Regex("^([A-G][#b]?)(.*)$").find(chord.trim()) ?: return chord
    var base = FLAT_TO_SHARP[m.groupValues[1]] ?: m.groupValues[1]
    val suffix = m.groupValues[2]
    val idx = NOTE_NAMES.indexOf(base)
    if (idx < 0) return chord
    return NOTE_NAMES[(idx + delta % 12 + 12) % 12] + suffix
}

object SongsRepo {
    private const val SONGS_BASE =
        "https://raw.githubusercontent.com/SaugatXthaa/Scriptura/main/work/scriptura/public/songs"

    /** Network read timeout for the multi-MB songbook JSON files — 15 s was
     *  not enough for a 2–3 MB book on LTE, and a failed fetch must not look
     *  like "lyrics not found". */
    private const val BOOK_READ_TIMEOUT_MS = 60_000

    /** Songbook names shown as filter chips (English songs book first, then
     *  the web app's Nepali books) plus the Tagalog book. */
    val BOOKS = listOf("english", "tagalog", "bhajan", "songs", "chorus", "kids")

    /** Cache file for the song index. VERSIONED name: builds before this
     *  release cached the index under "songs_index_v4.json"; a fresh name
     *  forces every device that updates to drop the old generation and pick
     *  up the current one (now served instantly from the bundled copy). The
     *  legacy files are deleted on the next library load. */
    private const val INDEX_CACHE = "songs_index_v5.json"
    private val LEGACY_INDEX_CACHES = listOf("songs_index.json", "songs_index_v3.json", "songs_index_v4.json")

    /** Lyric-book cache files carry a GENERATION suffix, for the same reason
     *  as [INDEX_CACHE]: a device that updates must never keep serving an old
     *  generation of a book when the release ships a new one. The legacy
     *  files are deleted on the next library load. */
    private fun bookCacheName(book: String) = "songs_lyr3_$book.json"
    private val LEGACY_BOOK_CACHES = BOOKS.flatMap { listOf("songs_lyr_$it.json", "songs_lyr2_$it.json") }

    /** Book fetch with ONE automatic retry — a flaky mobile network must not
     *  blank a whole songbook because a single multi-MB read timed out. */
    private suspend fun fetchBookWithRetry(book: String): String? {
        val url = "$SONGS_BASE/lyrics-$book.json"
        return httpGetString(url, BOOK_READ_TIMEOUT_MS)
            ?: httpGetString(url, BOOK_READ_TIMEOUT_MS)
    }

    /* ---- Bundled songbook (offline guarantee) ---------------------------
     *  Same mechanism as the offline bible packs: the release ships every
     *  songs JSON INSIDE the app binary (Android assets/, iOS .app bundle —
     *  copied by iosApp/build-ipa.sh and build-kt-ipa.sh). These reads never
     *  touch the network, cannot time out and cannot 404 — the full song
     *  list and every lyric book are available offline, instantly, every
     *  time. */

    private fun bundledIndexJson(): String? = bundledTextAsset("songs/index.json")

    private fun bundledBookJson(book: String): String? =
        bundledTextAsset("songs/lyrics-$book.json")

    /** Parses the bundled index into the merged library (seeds first), or
     *  null when the bundled copy is somehow unavailable/unparseable. */
    private fun mergedFromBundled(seed: List<SongEntry>): List<SongEntry>? {
        val json = bundledIndexJson() ?: return null
        val entries = parseJson(json)?.let { parseIndex(it) } ?: return null
        if (entries.isEmpty()) return null
        return seed + entries.filter { r -> seed.none { it.id == r.id } }
    }

    /** Parses a downloaded/cached book JSON into id → lyrics entries. Null
     *  when the content is not valid JSON (never trust such a file). */
    private fun expandBookJson(json: String): MutableMap<String, SongLyrics?>? {
        val node = parseJson(json) ?: return null
        val expanded = mutableMapOf<String, SongLyrics?>()
        (node.asObjMap() ?: emptyMap()).forEach { (id, entry) ->
            expanded[id] = parseLyrics(entry)
        }
        return expanded
    }

    /** "Retry lyrics" path (song detail): drops the book's cached file and
     *  every memoized lookup so the next [lyrics] call does a clean fetch. */
    suspend fun refreshBook(book: String) = mutex.withLock {
        lyricsMemo.clear()
        bookLyrics.remove(book)
        bookSnapshot = bookLyrics.toMap()
        cacheDeleteFile(bookCacheName(book))
        LEGACY_BOOK_CACHES.forEach { cacheDeleteFile(it) }
    }

    private var index: List<SongEntry>? = null
    private val lyricsMemo = mutableMapOf<String, SongLyrics?>()

    /** Immutable SNAPSHOT of parsed books, swapped atomically after each book
     *  parse (never mutated in place). The composition-time instant lookup
     *  ([cachedLyrics]) reads this without a lock — a single-reference read of
     *  an immutable map is always consistent, on both JVM and native. */
    @kotlin.concurrent.Volatile
    private var bookSnapshot: Map<String, Map<String, SongLyrics?>> = emptyMap()

    /** Books parsed into memory (guard all writes with [mutex]). */
    private val bookLyrics = mutableMapOf<String, Map<String, SongLyrics?>>()
    private var remoteAvailable = false
    private val mutex = Mutex()

    /** Non-suspending best-effort lookup used by the song detail screen so an
     *  already-parsed song renders instantly (first frame, no loading text).
     *  Reads ONLY immutable/atomic state — no shared mutable maps. */
    fun cachedLyrics(song: SongEntry): SongLyrics? {
        SEED_SONGS.firstOrNull { it.id == song.id }?.let { return seedLyrics(it) }
        return bookSnapshot[song.book]?.get(song.id)
    }

    /** Background warm-up: fetch/parse every book once (disk cache first, then
     *  the network) and expand all entries into the snapshot. [first] (when
     *  given) is warmed BEFORE everything else — the Songs tab passes the
     *  category the user is actually looking at, so the first book they open
     *  is parsed first (the "songs are loading too slow in the first try"
     *  report). The remaining books then load IN PARALLEL instead of one
     *  multi-MB fetch after another, so a cold first visit warms the whole
     *  library in the time the slowest single book needs. The lock is taken
     *  per BOOK, never across the whole loop, so a user opening a song
     *  mid-preload only ever waits for one book. Never throws; failures just
     *  leave the book to load on demand. */
    suspend fun preloadBooks(first: String? = null) {
        // one-time cleanup: the pre-1.35.0 book cache files are stale on
        // every device that updates — delete them so nothing old lingers
        LEGACY_BOOK_CACHES.forEach { cacheDeleteFile(it) }
        val ordered = buildList {
            if (first != null && BOOKS.contains(first)) add(first)
            BOOKS.forEach { if (it != first) add(it) }
        }
        // suspend: the disk/bundled/network reads below are suspending calls
        suspend fun loadBook(book: String) {
            if (bookSnapshot.containsKey(book)) return // plain read: worst case redundant work
            val map = mutableMapOf<String, SongLyrics?>()
            var json = cacheReadFile(bookCacheName(book))
            // a cached book that does not parse is DELETED, never trusted —
            // and the bundled/network source is always tried afterwards (the
            // old chain silently gave up for the whole session on a corrupt cache)
            if (json != null && expandBookJson(json) == null) {
                cacheDeleteFile(bookCacheName(book))
                json = null
            }
            var fromBundled = false
            if (json == null) {
                json = bundledBookJson(book)
                fromBundled = json != null
            }
            if (json == null) {
                json = fetchBookWithRetry(book) ?: return
            }
            val expanded = expandBookJson(json) ?: return
            // cache only downloaded content that parsed — a bad download must
            // never poison the disk cache for later runs; the bundled copy
            // needs no cache (it is inside the app and always available)
            if (!fromBundled) cacheWriteFile(bookCacheName(book), json)
            expanded.forEach { (id, entry) -> map[id] = entry }
            mutex.withLock {
                if (bookLyrics.containsKey(book)) return@withLock
                bookLyrics[book] = map
                bookSnapshot = bookLyrics.toMap()
            }
        }
        // the book on screen first (sequential, so it lands ASAP), then the
        // rest concurrently off the UI thread
        if (ordered.isNotEmpty()) loadBook(ordered.first())
        val rest = ordered.drop(1)
        if (rest.isNotEmpty()) {
            kotlinx.coroutines.coroutineScope {
                rest.map { book ->
                    launch(Dispatchers.Default) { loadBook(book) }
                }.forEach { it.join() }
            }
        }
    }

    /** True when songs came from the repo (cache or network); false means
     *  only the embedded offline seeds are present right now. */
    val isRemoteAvailable: Boolean get() = remoteAvailable

    /** Song entries: the embedded seed songs always come first (same as the
     *  web app, where the built-in bhajans merge on top of the platform DB),
     *  followed by the full remote songbook (Nepali books + English songs)
     *  when fetchable/cached. [force] bypasses the memo AND the disk cache —
     *  used by the library "Reload library" action. */
    suspend fun songIndex(force: Boolean = false): List<SongEntry> = mutex.withLock {
        songIndexLocked(force)
    }

    /** Mutex already held by the caller (kotlinx Mutex is NOT reentrant).
     *
     *  Resilience rules (each one fixes a real "songs not showing" failure):
     *  1. A cached index that fails to parse is DELETED, never trusted — a
     *     truncated cache file used to poison the app until cache clear.
     *  2. When the cache is unusable the BUNDLED library (inside the app)
     *     is used — the full songbook works offline on every fresh install.
     *  3. When even the bundled copy is unavailable the network is tried.
     *  4. When the network fails too, the previous index (if any) is kept;
     *     otherwise the offline seeds are returned WITHOUT memoizing, so the
     *     very next call retries instead of showing 5 songs for the session. */
    private suspend fun songIndexLocked(force: Boolean): List<SongEntry> {
        if (!force) index?.let { return it }
        val seed = seedEntries()

        // 1) disk cache — self-healing
        if (!force) {
            cacheReadFile(INDEX_CACHE)?.let { json ->
                val entries = parseJson(json)?.let { parseIndex(it) } ?: emptyList()
                if (entries.isNotEmpty()) {
                    remoteAvailable = true
                    val merged = seed + entries.filter { r -> seed.none { it.id == r.id } }
                    index = merged
                    return merged
                }
                cacheDeleteFile(INDEX_CACHE)
            }
        }

        // 2) BUNDLED — the release ships the whole songbook inside the app, so
        //    the full library is there offline from the very first launch: no
        //    fetch that can time out or 404 (the exact failure that used to
        //    leave fresh installs on the 5 seed songs). Skipped on force: a
        //    reload wants the freshest remote data first (step 3) — and when
        //    that fetch fails offline, step 4 still falls back to bundled.
        if (!force) {
            mergedFromBundled(seed)?.let { merged ->
                remoteAvailable = true
                index = merged
                return merged
            }
        }

        // 3) network
        val json = httpGetString("$SONGS_BASE/index.json", BOOK_READ_TIMEOUT_MS)
        if (json != null) {
            val entries = parseJson(json)?.let { parseIndex(it) } ?: emptyList()
            if (entries.isNotEmpty()) {
                cacheWriteFile(INDEX_CACHE, json)
                remoteAvailable = true
                val merged = seed + entries.filter { r -> seed.none { it.id == r.id } }
                index = merged
                return merged
            }
        }

        // 4) unreachable — even a forced reload must not collapse to the 5
        //    seeds when the network is down: the bundled library is always
        //    there. Retry on the next call instead of caching the failure.
        remoteAvailable = false
        mergedFromBundled(seed)?.let { merged ->
            remoteAvailable = true
            index = merged
            return merged
        }
        index?.let { return it }
        return seed
    }

    /** "Reload library": drops every cached songbook file + memoized state so
     *  the next read picks up the freshest data — the network index when
     *  online, the bundled library (always present) when offline. Returns
     *  true when the full library actually loaded. */
    suspend fun hardRefresh(): Boolean = mutex.withLock {
        index = null
        lyricsMemo.clear()
        bookLyrics.clear()
        bookSnapshot = emptyMap()
        remoteAvailable = false
        cacheDeleteFile(INDEX_CACHE)
        LEGACY_INDEX_CACHES.forEach { cacheDeleteFile(it) }
        BOOKS.forEach { cacheDeleteFile(bookCacheName(it)) }
        LEGACY_BOOK_CACHES.forEach { cacheDeleteFile(it) }
        val fresh = songIndexLocked(force = true)
        fresh.size > SEED_SONGS.size
    }

    private fun parseIndex(node: JsonNode): List<SongEntry> =
        (node.asArrItems() ?: emptyList()).mapNotNull { it ->
            val id = it.str("id") ?: return@mapNotNull null
            val title = it.str("t") ?: return@mapNotNull null
            SongEntry(
                id = id,
                title = title,
                number = it.int("n"),
                book = it.str("b") ?: "songs",
                artists = (it.arr("a") ?: emptyList()).mapNotNull { a -> a.asStr() },
                key = it.str("k"),
                beat = it.str("bt"),
                youtube = it.str("v")?.takeUnless { v -> v.isBlank() },
                audioUrl = it.str("au")?.takeUnless { v -> v.isBlank() },
                chords = (it.arr("c") ?: emptyList()).mapNotNull { c -> c.asStr() },
                hasNepali = (it.int("ne") ?: 0) != 0,
                hasRoman = (it.int("ro") ?: 0) != 0,
            )
        }

    private fun seedEntries(): List<SongEntry> = SEED_SONGS.map { s ->
        SongEntry(
            id = s.id,
            title = s.title,
            number = s.number,
            book = s.book,
            artists = emptyList(),
            key = s.mainChords,
            beat = s.beat,
            youtube = null,
            audioUrl = null,
            chords = s.mainChords.split(" ").filter { it.isNotBlank() },
            hasNepali = s.nepaliLyrics != null,
            hasRoman = s.romanizedLyrics != null,
        )
    }

    /** Lyrics for one song. Failure modes are handled so a song never gets
     *  stuck on "Lyrics not found":
     *  - a corrupt/truncated cached book is deleted (self-heal), the network
     *    is then tried — previously the corrupt cache blocked the network
     *    forever because `cached ?: fetch` preferred it unconditionally;
     *  - a failed network fetch is NOT memoized — the next open retries
     *    (the web loader does the same: `delete gc[e]` on error); only a
     *    book that parsed fine but genuinely lacks the id is a stable miss.
     *  Once the book file is cached, every later lookup is a local parse. */
    suspend fun lyrics(song: SongEntry): SongLyrics? = mutex.withLock {
        if (lyricsMemo.containsKey(song.id)) return lyricsMemo[song.id]

        // seed songs have inline lyrics and never exist in the remote books
        val seed = SEED_SONGS.firstOrNull { it.id == song.id }
        if (seed != null) {
            val l = seedLyrics(seed)
            lyricsMemo[song.id] = l
            return l
        }

        // books warmed by preloadBooks(): a plain map lookup, no parse at all
        bookLyrics[song.book]?.let { bookMap ->
            if (bookMap.containsKey(song.id)) {
                val l = bookMap[song.id]
                lyricsMemo[song.id] = l
                return l
            }
        }

        val name = bookCacheName(song.book)

        // 1) disk cache — self-healing; parse the whole book once and expand
        //    every entry so later lookups (and preloadBooks) never re-parse it.
        //    A cached book that does not parse OR parses but does not contain
        //    this song's id is STALE (older data generation / bad download):
        //    delete it and let the network decide — the old code memoized a
        //    permanent miss here, which blanked every song until a manual
        //    cache clear (the "Lyrics not found for every song" report).
        cacheReadFile(name)?.let { json ->
            val expanded = expandBookJson(json)
            if (expanded != null && expanded.containsKey(song.id)) {
                bookLyrics[song.book] = expanded
                bookSnapshot = bookLyrics.toMap()
                val l = expanded[song.id]!!
                lyricsMemo[song.id] = l
                return l
            }
            cacheDeleteFile(name)
        }

        // 2) bundled book — the release ships every lyric book inside the app,
        //    so an on-demand open works offline too (no network, no timeout)
        bundledBookJson(song.book)?.let { json ->
            val expanded = expandBookJson(json)
            if (expanded != null) {
                bookLyrics[song.book] = expanded
                bookSnapshot = bookLyrics.toMap()
                expanded[song.id]?.let { l ->
                    lyricsMemo[song.id] = l
                    return l
                }
            }
        }

        // 3) network — one automatic retry for a transient timeout; a failure
        //    stays un-memoized so the next open retries. Only a book fetched
        //    fresh that genuinely lacks the id is a stable miss.
        val json = fetchBookWithRetry(song.book) ?: return null
        val expanded = expandBookJson(json) ?: return null
        // cache only content that parsed
        cacheWriteFile(name, json)
        bookLyrics[song.book] = expanded
        bookSnapshot = bookLyrics.toMap()
        val l = expanded[song.id]
        lyricsMemo[song.id] = l
        return l
    }

    /* lyrics-<book>.json entry: {"ne": [[text, [[idx, "chord"], ...]], ...], "ro": [...]} */
    private fun parseLyrics(entry: JsonNode): SongLyrics {
        fun section(key: String): List<LyricLine> =
            (entry.arr(key) ?: emptyList()).mapNotNull { lineNode ->
                val items = lineNode.asArrItems() ?: return@mapNotNull null
                val text = items.getOrNull(0).asStr() ?: return@mapNotNull null
                val chords = (items.getOrNull(1)?.asArrItems() ?: emptyList()).mapNotNull { p ->
                    val pv = p.asArrItems() ?: return@mapNotNull null
                    val rawIdx = (pv.getOrNull(0) as? JsonNode.Num)?.value?.toInt()
                        ?: return@mapNotNull null
                    // defense-in-depth: scraped data (English/Tagalog books) contains
                    // offsets at or past the line end — clamp into [0, text.length]
                    // so no downstream renderer can ever index out of bounds.
                    val idx = rawIdx.coerceIn(0, text.length)
                    val ch = pv.getOrNull(1).asStr() ?: return@mapNotNull null
                    idx to ch
                }
                LyricLine(text, chords)
            }
        return SongLyrics(nepali = section("ne"), roman = section("ro"))
    }

    /* seed lyrics carry inline [G] / [D7] tokens — convert to positions */
    private fun seedLyrics(s: SeedSong): SongLyrics {
        fun parse(body: String?): List<LyricLine> {
            if (body == null) return emptyList()
            return body.split("\n").map { raw ->
                val text = StringBuilder()
                val chords = mutableListOf<Pair<Int, String>>()
                var i = 0
                while (i < raw.length) {
                    val c = raw[i]
                    if (c == '[') {
                        val close = raw.indexOf(']', i)
                        if (close > i) {
                            chords.add(text.length to raw.substring(i + 1, close))
                            i = close + 1
                            continue
                        }
                    }
                    text.append(c)
                    i++
                }
                LyricLine(text.toString(), chords)
            }
        }
        return SongLyrics(nepali = parse(s.nepaliLyrics), roman = parse(s.romanizedLyrics))
    }
}
