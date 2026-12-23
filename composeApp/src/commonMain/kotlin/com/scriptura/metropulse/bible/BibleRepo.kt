package com.scriptura.metropulse.bible

import com.scriptura.metropulse.core.BIBLE_API_BOOK_NAMES
import com.scriptura.metropulse.core.BIBLE_BOOK_ID_UPPER
import com.scriptura.metropulse.core.JsonNode
import com.scriptura.metropulse.core.bibleBook
import com.scriptura.metropulse.core.arr
import com.scriptura.metropulse.core.asArrItems
import com.scriptura.metropulse.core.asInt
import com.scriptura.metropulse.core.asObjMap
import com.scriptura.metropulse.core.asStr
import com.scriptura.metropulse.core.bundledTextAsset
import com.scriptura.metropulse.core.cacheReadFile
import com.scriptura.metropulse.core.cacheWriteFile
import com.scriptura.metropulse.core.get
import com.scriptura.metropulse.core.int
import com.scriptura.metropulse.core.parseJson
import com.scriptura.metropulse.core.str
import com.scriptura.metropulse.update.httpGetString
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/* Chapter text provider for the Bible reader — same sources as the web app:
 *  0. BUNDLED OFFLINE PACKS — every translation ships INSIDE the APK/IPA
 *     (assets/bible/<TRANS>.json on Android, <bundle>/bible/ on iOS), so all
 *     translations, books, verses and topics work offline from the very first
 *     launch, exactly like the bundled songbook — nothing to download.
 *  1. bible-api.com  — KJV / ASV / DBY (free, no key) [fallback]
 *  2. bible.helloao.org — BSB / WEB (+ free chapter content API) [fallback]
 *  3. NNRV Nepali — per-book JSON files committed to this very repo
 *     (work/scriptura/public/nnrv/<book>.json), served via raw.githubusercontent
 *     [fallback]
 * Online chapters are cached on disk + in memory so flipping back and forth is
 * instant and previously-read chapters stay available offline. */

data class BibleVerse(
    val verse: Int,
    val label: String,
    val text: String,
    /* The pericope section heading (chapter topic) printed right above this
     * verse — real pericope data from the helloao chapter feeds (BSB English,
     * NCB Nepali), borrowed for the feeds that lack their own. Null = none. */
    val heading: String? = null,
)

data class TranslationDef(
    val id: String,
    val name: String,
    val fullName: String,
    val nepali: Boolean,
    val source: String, // "bibleapi" | "helloao" | "nnrv"
)

val BIBLE_TRANSLATIONS = listOf(
    // ── English (sorted A→Z by id, same set + order as the web TRANSLATIONS) ──
    TranslationDef("ASV", "ASV", "American Standard Version (1901)", false, "bibleapi"),
    TranslationDef("BBE", "BBE", "Bible in Basic English", false, "helloao"),
    TranslationDef("BSB", "BSB", "Berean Standard Bible", false, "helloao"),
    TranslationDef("DBY", "DBY", "Darby Translation (1890)", false, "bibleapi"),
    TranslationDef("DRA", "DRA", "Douay-Rheims Bible (1899 American Ed.)", false, "helloao"),
    TranslationDef("GNV", "GNV", "Geneva Bible (1599)", false, "helloao"),
    TranslationDef("KJV", "KJV", "King James Version", false, "bibleapi"),
    TranslationDef("LEB", "LEB", "Lexham English Bible", false, "helloao"),
    TranslationDef("LSV", "LSV", "Literal Standard Version", false, "helloao"),
    TranslationDef("NET", "NET", "NET Bible", false, "helloao"),
    TranslationDef("RV", "RV", "Revised Version (1881–1885)", false, "helloao"),
    TranslationDef("WEB", "WEB", "World English Bible", false, "helloao"),
    TranslationDef("YLT", "YLT", "Young's Literal Translation (1898)", false, "helloao"),
    // ── Nepali ──
    TranslationDef("NNRV", "NNRV", "नेपाली नयाँ संशोधित संस्करण", true, "nnrv"),
    TranslationDef("NPNCB", "NCB", "Biblica® नेपाली समकालीन सर्वसुलभ संस्करण (Nepali Contemporary Bible)", true, "helloao"),
    TranslationDef("NPIULB", "NPB", "पवित्र बाइबल (Nepali Bible / ULB)", true, "helloao"),
)

fun translation(id: String): TranslationDef =
    BIBLE_TRANSLATIONS.firstOrNull { it.id == id } ?: BIBLE_TRANSLATIONS.first { it.id == "KJV" }

object BibleRepo {
    private const val HELLOAO_BASE = "https://bible.helloao.org/api"
    private const val BIBLE_API_BASE = "https://bible-api.com"
    private const val NNRV_BASE =
        "https://raw.githubusercontent.com/SaugatXthaa/Scriptura/main/work/scriptura/public/nnrv"

    private val HELLOAO_API_IDS = mapOf(
        "BSB" to "BSB",
        "WEB" to "ENGWEBP",
        "BBE" to "eng_bbe",
        "NET" to "eng_net",
        "DRA" to "eng_dra",
        "GNV" to "eng_gnv",
        "LEB" to "eng_leb",
        "LSV" to "eng_lsv",
        "RV" to "eng_rv5",
        "YLT" to "eng_ylt",
        "NPNCB" to "npi_ncb",
        "NPIULB" to "npi_ulb",
    )
    private val BIBLE_API_SLUGS = mapOf("KJV" to "kjv", "ASV" to "asv", "DBY" to "darby")

    private val memo = mutableMapOf<String, List<BibleVerse>>()
    private val mutex = Mutex()

    /* ── bundled offline packs (all translations ship in the binary) ─────
     * Pack layout: {"books":{"GEN":[["v1","v2",…],…],…},"head":{…}} —
     * chapters whose numbering is strictly 1..N store plain string arrays;
     * chapters with gaps store [[n,"text"],…] pairs. "head" (pericope
     * topics) ships only in BSB (English) and NPNCB (Nepali) — every OTHER
     * translation borrows its topics from those, matched by verse number,
     * which is exactly what the online fetchers did. */
    /* The pack cache is read from CONCURRENT background coroutines now (the
     * reader loads the chapter and the cross-references on Dispatchers.Default
     * at the same time), so a mutable HashMap would race. Same pattern as
     * SongsRepo.bookSnapshot: an immutable map swapped atomically by reference
     * — single-reference reads/writes are consistent on JVM and native; the
     * worst case under a race is one redundant asset parse. */
    @kotlin.concurrent.Volatile
    private var packSnapshot: Map<String, JsonNode?> = emptyMap()

    private fun packFor(transId: String): JsonNode? {
        packSnapshot[transId]?.let { return it }
        val node = bundledTextAsset("bible/$transId.json")?.let { parseJson(it) }
        packSnapshot = packSnapshot + (transId to node)
        return node
    }

    /** Verse rows for one bundled chapter, or empty when not bundled. */
    private fun bundledChapter(bookId: String, chapter: Int, transId: String): List<BibleVerse> {
        val upper = BIBLE_BOOK_ID_UPPER[bookId] ?: return emptyList()
        val books = packFor(transId)?.get("books")?.asObjMap() ?: return emptyList()
        val bookNode = books[upper] ?: return emptyList()
        val chNode = bookNode.asArrItems()?.getOrNull(chapter - 1) ?: return emptyList()
        val items = chNode.asArrItems() ?: return emptyList()
        val out = mutableListOf<BibleVerse>()
        items.forEachIndexed { idx, it ->
            val text = it.asStr()
            if (text != null) {
                if (text.isNotBlank()) out.add(BibleVerse(idx + 1, (idx + 1).toString(), text))
            } else {
                val pair = it.asArrItems() ?: return@forEachIndexed
                val n = pair.getOrNull(0)?.asInt() ?: (idx + 1)
                val t = pair.getOrNull(1)?.asStr() ?: return@forEachIndexed
                if (t.isNotBlank()) out.add(BibleVerse(n, n.toString(), t))
            }
        }
        if (out.isEmpty()) return emptyList()
        return applyTopics(out, bundledHeadings(bookId, chapter, translation(transId).nepali))
    }

    /** Topic table for one chapter, taken from the bundled BSB/NPNCB heads. */
    private fun bundledHeadings(bookId: String, chapter: Int, nepali: Boolean): List<Pair<Int, String>> {
        val sourceId = if (nepali) "NPNCB" else "BSB"
        val upper = BIBLE_BOOK_ID_UPPER[bookId] ?: return emptyList()
        val head = packFor(sourceId)?.get("head")?.asObjMap() ?: return emptyList()
        val bookHead = head[upper]?.asObjMap() ?: return emptyList()
        val chHead = bookHead[chapter.toString()]?.asObjMap() ?: return emptyList()
        return chHead.mapNotNull { (k, v) ->
            val n = k.toIntOrNull() ?: return@mapNotNull null
            val h = v.asStr()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            n to h
        }.sortedBy { it.first }
    }

    /** True when the translation ships fully bundled (offline-complete). */
    fun isBundled(transId: String): Boolean = packFor(transId) != null

    /* ── recorded chapter audio (the REAL Audio Bible) ─────────────────────
     * bible.helloao.org mirrors the free human chapter recordings:
     *   BSB → the "david" reader, KJV → the wordproject reader.
     * The app downloads the chapter MP3 once, caches it on disk and plays
     * the local file afterwards (fully offline, no streaming glitches).
     * Translations without free recordings (all Nepali ones + the other
     * English ones) play the offline device-voice reader instead. */
    private const val HELLOAO_AUDIO_BASE = "https://audio.bible.helloao.org/api"
    private val RECORDED_AUDIO = mapOf(
        "BSB" to ("BSB" to "david"),
        "KJV" to ("eng_kjv" to "wordproject"),
    )

    fun recordedAudioUrl(transId: String, bookId: String, chapter: Int): String? {
        val (apiId, reader) = RECORDED_AUDIO[transId] ?: return null
        val apiBook = BIBLE_BOOK_ID_UPPER[bookId] ?: return null
        return "$HELLOAO_AUDIO_BASE/$apiId/$apiBook/$chapter/audio/$reader.mp3"
    }

    /** Chapter verses for a book/translation; empty list when unavailable. */
    suspend fun chapter(bookId: String, chapter: Int, transId: String): List<BibleVerse> {
        val key = "$transId/$bookId/$chapter"
        mutex.withLock { memo[key]?.let { return it } }
        // 1) the bundled offline pack — instant, no network, works on first launch
        val bundled = bundledChapter(bookId, chapter, transId)
        if (bundled.isNotEmpty()) {
            mutex.withLock { memo[key] = bundled }
            return bundled
        }
        // "bible2_" = the cache that carries pericope headings (topics); the
        // old "bible_" files predate topics and must be re-fetched once
        val cached = cacheReadFile("bible2_${transId}_${bookId}_$chapter.json")
        if (cached != null) {
            parseJson(cached)?.let { node ->
                val verses = versesFromCache(node)
                if (verses.isNotEmpty()) {
                    mutex.withLock { memo[key] = verses }
                    return verses
                }
            }
        }
        val verses = fetch(bookId, chapter, transId)
        if (verses.isNotEmpty()) {
            cacheWriteFile("bible2_${transId}_${bookId}_$chapter.json", versesToJson(verses))
            mutex.withLock { memo[key] = verses }
        }
        return verses
    }

    /* ── chapter topics (pericope section headings) ─────────────────────
     * Every book of every translation shows the section topics seen in the
     * reference reading view ("Cornelius Sends for Peter", "पत्रुसको दर्शन").
     * helloao feeds carry them natively; bible-api.com (KJV/ASV/DBY) and the
     * repo's NNRV borrow the same-language dataset's headings, matched by
     * verse number — real pericope data, never invented. */
    private suspend fun headingTable(bookId: String, chapter: Int, nepali: Boolean): List<Pair<Int, String>> {
        val sourceId = if (nepali) "NPNCB" else "BSB"
        if (sourceId.isEmpty()) return emptyList()
        return chapter(bookId, chapter, sourceId).mapNotNull { v -> v.heading?.let { v.verse to it } }
    }

    private fun applyTopics(verses: List<BibleVerse>, table: List<Pair<Int, String>>): List<BibleVerse> {
        if (table.isEmpty() || verses.isEmpty()) return verses
        val byVerse = table.toMap()
        return verses.map { v -> byVerse[v.verse]?.let { h -> if (v.heading == null) v.copy(heading = h) else v } ?: v }
    }

    private fun versesToJson(verses: List<BibleVerse>): String =
        verses.joinToString(",", "[", "]") { v ->
            """{"n":${v.verse},"l":${jsonStr(v.label)},"t":${jsonStr(v.text)},"h":${jsonStr(v.heading ?: "")}}"""
        }

    private fun jsonStr(s: String): String {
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

    private fun versesFromCache(node: JsonNode): List<BibleVerse> =
        node.asArrItems()?.mapNotNull { it ->
            val n = it.int("n") ?: return@mapNotNull null
            val t = it.str("t") ?: return@mapNotNull null
            BibleVerse(n, it.str("l") ?: n.toString(), t, it.str("h")?.takeIf { h -> h.isNotBlank() })
        } ?: emptyList()

    private suspend fun fetch(bookId: String, chapter: Int, transId: String): List<BibleVerse> {
        val t = translation(transId)
        return when (t.source) {
            "bibleapi" -> fetchBibleApi(bookId, chapter, transId)
            "helloao" -> fetchHelloao(bookId, chapter, transId)
            "nnrv" -> fetchNnrv(bookId, chapter)
            else -> emptyList()
        }
    }

    /* A helloao content item's readable text: a bare string, or an object
     * fragment carrying "text" ({"text":"…","poem":1}, {"text":"…",
     * "descriptive":true}); note-id / line-break markers contribute nothing.
     * Joining the fragments keeps poetical books (Psalms etc.) — whose verse
     * content is ALL object fragments — from collapsing to empty verses. */
    private fun itemFragmentText(item: JsonNode): String {
        val content = item.arr("content") ?: return ""
        val parts = content.mapNotNull { frag ->
            frag.asStr() ?: frag["text"]?.asStr()?.takeIf { s -> s.isNotBlank() }
        }
        return parts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }

    /* bible-api.com — {"verses":[{"book_name","chapter","verse","text"},...]}
     * (verse text only, no topics) — the English BSB pericope table fills in
     * the section headings, matched by verse number. */
    private suspend fun fetchBibleApi(bookId: String, chapter: Int, transId: String): List<BibleVerse> {
        val slug = BIBLE_API_SLUGS[transId] ?: return emptyList()
        val bookName = BIBLE_API_BOOK_NAMES[bookId] ?: return emptyList()
        val json = httpGetString("$BIBLE_API_BASE/$bookName+$chapter?translation=$slug", 15_000) ?: return emptyList()
        val node = parseJson(json) ?: return emptyList()
        val verses = (node.arr("verses") ?: emptyList())
            .mapNotNull { v ->
                val num = v.int("verse") ?: return@mapNotNull null
                val text = v.str("text")?.trim()?.replace(Regex("\\s+"), " ") ?: return@mapNotNull null
                if (text.isEmpty()) null else BibleVerse(num, num.toString(), text)
            }
            .sortedBy { it.verse }
        return applyTopics(verses, headingTable(bookId, chapter, nepali = false))
    }

    /* helloao — {"chapter":{"content":[{"type":"heading","content":["…"]},
     * {"type":"verse","number":"1","content":["..."]},...]}} — headings are
     * attached to the verse that follows them, exactly where the print
     * edition shows them. */
    private suspend fun fetchHelloao(bookId: String, chapter: Int, transId: String): List<BibleVerse> {
        val apiTrans = HELLOAO_API_IDS[transId] ?: return emptyList()
        val apiBook = BIBLE_BOOK_ID_UPPER[bookId] ?: return emptyList()
        val json = httpGetString("$HELLOAO_BASE/$apiTrans/$apiBook/$chapter.json", 15_000) ?: return emptyList()
        val node = parseJson(json) ?: return emptyList()
        val content = node["chapter"]?.arr("content") ?: return emptyList()
        val out = mutableListOf<BibleVerse>()
        var seq = 0
        var pendingHeadings = mutableListOf<String>()
        content.forEach { item ->
            when (item.str("type")) {
                "heading" -> {
                    val text = itemFragmentText(item)
                    if (text.isNotEmpty()) pendingHeadings.add(text)
                }
                "verse" -> {
                    val text = itemFragmentText(item)
                    if (text.isNotEmpty()) {
                        seq++
                        val number = item.str("number")?.trim().takeUnless { it.isNullOrEmpty() } ?: seq.toString()
                        val num = number.toIntOrNull() ?: seq
                        val heading = pendingHeadings.joinToString(" ").takeIf { it.isNotBlank() }
                        pendingHeadings = mutableListOf()
                        out.add(BibleVerse(num, number, text, heading))
                    }
                }
            }
        }
        return out
    }

    /* NNRV Nepali — {"id":"jhn","Chapter":[{"Verse":[{"Verseid":"…","Verse":"…"}]}]}
     * (verse text only) — the Nepali NCB pericope table fills in the section
     * topics, matched by verse number. */
    private suspend fun fetchNnrv(bookId: String, chapter: Int): List<BibleVerse> {
        if (bibleBook(bookId) == null) return emptyList()
        val name = "nnrv_$bookId.json"
        var json = cacheReadFile(name)
        if (json == null) {
            json = httpGetString("$NNRV_BASE/$bookId.json", 60_000)
            if (json != null) cacheWriteFile(name, json)
        }
        if (json == null) return emptyList()
        val node = parseJson(json) ?: return emptyList()
        val chapters = node.arr("Chapter") ?: return emptyList()
        val chapterData = chapters.getOrNull(chapter - 1) ?: return emptyList()
        val verseArr = chapterData.arr("Verse") ?: return emptyList()
        val out = mutableListOf<BibleVerse>()
        var seq = 0
        verseArr.forEach { v ->
            val text = v.str("Verse")?.trim() ?: ""
            if (text.isNotEmpty()) {
                seq++
                out.add(BibleVerse(seq, seq.toString(), text))
            }
        }
        return applyTopics(out, headingTable(bookId, chapter, nepali = true))
    }
}
