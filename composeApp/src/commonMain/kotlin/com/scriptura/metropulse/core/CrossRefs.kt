package com.scriptura.metropulse.core

/* Cross-reference support.
 *
 * 1. CROSS_REFS below — the web app bundle's hand-picked anchors
 *    (o7 in index.js: 39 anchor verses, 116 references); kept verbatim as the
 *    offline fallback.
 * 2. CrossRefRepo — the full real dataset: OpenBible.info cross references
 *    (343,627 references covering 29,340 verses, CC-BY) split per book into
 *    work/scriptura/public/crossrefs/<bookId>.json and served via
 *    raw.githubusercontent. Each verse's refs are sorted by vote weight, so
 *    the strongest connections come first. Fetched one book at a time and
 *    cached on disk (same pattern as BibleRepo chapters) so previously-read
 *    books stay available offline. */

import com.scriptura.metropulse.core.cacheReadFile
import com.scriptura.metropulse.core.cacheWriteFile
import com.scriptura.metropulse.core.parseJson
import com.scriptura.metropulse.update.httpGetString
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class CrossRef(
    val bookId: String,
    val chapter: Int,
    val verseStart: Int,
    val label: String,
    val verseEnd: Int = 0, // 0 = single verse; >0 = range label like "Heb 1:1-3"
)

val CROSS_REFS: Map<String, List<CrossRef>> = mapOf(
    "1co.13.13" to listOf(CrossRef("gal", 5, 22, "Gal 5:22"), CrossRef("1th", 1, 3, "1 Thes 1:3"), CrossRef("heb", 11, 1, "Heb 11:1")),
    "1co.13.4" to listOf(CrossRef("col", 3, 14, "Col 3:14"), CrossRef("1jn", 4, 8, "1 John 4:8"), CrossRef("rom", 13, 10, "Rom 13:10")),
    "1pe.5.7" to listOf(CrossRef("psa", 55, 22, "Ps 55:22"), CrossRef("php", 4, 6, "Phil 4:6"), CrossRef("mat", 11, 28, "Matt 11:28")),
    "2ti.3.16" to listOf(CrossRef("rom", 15, 4, "Rom 15:4"), CrossRef("psa", 119, 105, "Ps 119:105"), CrossRef("heb", 4, 12, "Heb 4:12")),
    "act.16.31" to listOf(CrossRef("jhn", 3, 16, "John 3:16"), CrossRef("rom", 10, 9, "Rom 10:9"), CrossRef("eph", 2, 8, "Eph 2:8")),
    "eph.2.8" to listOf(CrossRef("rom", 6, 23, "Rom 6:23"), CrossRef("tit", 3, 5, "Tit 3:5"), CrossRef("jhn", 3, 16, "John 3:16")),
    "gal.5.22" to listOf(CrossRef("eph", 5, 9, "Eph 5:9"), CrossRef("col", 3, 12, "Col 3:12"), CrossRef("2pe", 1, 5, "2 Pet 1:5")),
    "gen.1.1" to listOf(CrossRef("jhn", 1, 1, "John 1:1"), CrossRef("heb", 11, 3, "Heb 11:3"), CrossRef("psa", 33, 6, "Ps 33:6"), CrossRef("pro", 8, 22, "Pro 8:22")),
    "gen.1.26" to listOf(CrossRef("gen", 1, 27, "Gen 1:27"), CrossRef("col", 1, 16, "Col 1:16"), CrossRef("psa", 8, 5, "Ps 8:5")),
    "gen.2.24" to listOf(CrossRef("mat", 19, 5, "Matt 19:5"), CrossRef("eph", 5, 31, "Eph 5:31"), CrossRef("mrk", 10, 7, "Mark 10:7")),
    "heb.11.1" to listOf(CrossRef("rom", 8, 24, "Rom 8:24"), CrossRef("2co", 4, 18, "2 Cor 4:18"), CrossRef("1pe", 1, 8, "1 Pet 1:8")),
    "isa.40.31" to listOf(CrossRef("psa", 27, 14, "Ps 27:14"), CrossRef("heb", 12, 1, "Heb 12:1"), CrossRef("2co", 4, 16, "2 Cor 4:16")),
    "isa.53.5" to listOf(CrossRef("1pe", 2, 24, "1 Pet 2:24"), CrossRef("rom", 5, 8, "Rom 5:8"), CrossRef("2co", 5, 21, "2 Cor 5:21")),
    "isa.53.6" to listOf(CrossRef("rom", 3, 23, "Rom 3:23"), CrossRef("jhn", 1, 29, "John 1:29"), CrossRef("1pe", 2, 25, "1 Pet 2:25")),
    "jhn.1.1" to listOf(CrossRef("gen", 1, 1, "Gen 1:1"), CrossRef("col", 1, 16, "Col 1:16"), CrossRef("heb", 1, 1, "Heb 1:1-3"), CrossRef("rev", 19, 13, "Rev 19:13")),
    "jhn.1.14" to listOf(CrossRef("php", 2, 7, "Phil 2:7"), CrossRef("col", 1, 19, "Col 1:19"), CrossRef("isa", 7, 14, "Isa 7:14")),
    "jhn.10.11" to listOf(CrossRef("psa", 23, 1, "Ps 23:1"), CrossRef("isa", 40, 11, "Isa 40:11"), CrossRef("heb", 13, 20, "Heb 13:20")),
    "jhn.14.6" to listOf(CrossRef("act", 4, 12, "Acts 4:12"), CrossRef("jhn", 11, 25, "John 11:25"), CrossRef("heb", 10, 19, "Heb 10:19")),
    "jhn.3.16" to listOf(CrossRef("rom", 5, 8, "Rom 5:8"), CrossRef("1jn", 4, 9, "1 John 4:9"), CrossRef("jhn", 3, 36, "John 3:36"), CrossRef("act", 16, 31, "Acts 16:31"), CrossRef("eph", 2, 8, "Eph 2:8")),
    "jhn.3.17" to listOf(CrossRef("luk", 9, 56, "Luke 9:56"), CrossRef("jhn", 12, 47, "John 12:47")),
    "mat.28.19" to listOf(CrossRef("mrk", 16, 15, "Mark 16:15"), CrossRef("luk", 24, 47, "Luke 24:47"), CrossRef("act", 1, 8, "Acts 1:8")),
    "mat.28.20" to listOf(CrossRef("jhn", 14, 16, "John 14:16"), CrossRef("heb", 13, 5, "Heb 13:5")),
    "mat.5.3" to listOf(CrossRef("luk", 6, 20, "Luke 6:20"), CrossRef("isa", 57, 15, "Isa 57:15"), CrossRef("psa", 34, 18, "Ps 34:18")),
    "mat.5.8" to listOf(CrossRef("psa", 24, 4, "Ps 24:4"), CrossRef("heb", 12, 14, "Heb 12:14"), CrossRef("1jn", 3, 2, "1 John 3:2")),
    "php.4.13" to listOf(CrossRef("2co", 12, 9, "2 Cor 12:9"), CrossRef("jhn", 15, 5, "John 15:5"), CrossRef("eph", 6, 10, "Eph 6:10")),
    "php.4.6" to listOf(CrossRef("mat", 6, 25, "Matt 6:25"), CrossRef("1pe", 5, 7, "1 Pet 5:7"), CrossRef("psa", 55, 22, "Ps 55:22")),
    "php.4.7" to listOf(CrossRef("jhn", 14, 27, "John 14:27"), CrossRef("isa", 26, 3, "Isa 26:3")),
    "pro.3.5" to listOf(CrossRef("psa", 37, 5, "Ps 37:5"), CrossRef("mat", 6, 33, "Matt 6:33"), CrossRef("isa", 26, 3, "Isa 26:3")),
    "pro.3.6" to listOf(CrossRef("psa", 32, 8, "Ps 32:8"), CrossRef("isa", 30, 21, "Isa 30:21")),
    "psa.119.105" to listOf(CrossRef("pro", 6, 23, "Pro 6:23"), CrossRef("psa", 19, 8, "Ps 19:8"), CrossRef("2pe", 1, 19, "2 Pet 1:19")),
    "psa.23.1" to listOf(CrossRef("jhn", 10, 11, "John 10:11"), CrossRef("isa", 40, 11, "Isa 40:11"), CrossRef("rev", 7, 17, "Rev 7:17")),
    "psa.23.4" to listOf(CrossRef("isa", 43, 2, "Isa 43:2"), CrossRef("rom", 8, 38, "Rom 8:38")),
    "rev.21.1" to listOf(CrossRef("isa", 65, 17, "Isa 65:17"), CrossRef("2pe", 3, 13, "2 Pet 3:13"), CrossRef("gen", 1, 1, "Gen 1:1")),
    "rev.21.4" to listOf(CrossRef("isa", 25, 8, "Isa 25:8"), CrossRef("psa", 23, 4, "Ps 23:4"), CrossRef("jhn", 11, 25, "John 11:25")),
    "rom.3.23" to listOf(CrossRef("rom", 3, 10, "Rom 3:10"), CrossRef("psa", 14, 3, "Ps 14:3"), CrossRef("isa", 64, 6, "Isa 64:6")),
    "rom.5.8" to listOf(CrossRef("jhn", 3, 16, "John 3:16"), CrossRef("1jn", 4, 10, "1 John 4:10"), CrossRef("tit", 3, 4, "Tit 3:4")),
    "rom.6.23" to listOf(CrossRef("gen", 2, 17, "Gen 2:17"), CrossRef("jhn", 3, 36, "John 3:36"), CrossRef("eph", 2, 8, "Eph 2:8-9")),
    "rom.8.28" to listOf(CrossRef("gen", 50, 20, "Gen 50:20"), CrossRef("php", 4, 6, "Phil 4:6"), CrossRef("isa", 46, 10, "Isa 46:10")),
    "rom.8.38" to listOf(CrossRef("psa", 23, 4, "Ps 23:4"), CrossRef("psa", 139, 7, "Ps 139:7"), CrossRef("mat", 28, 20, "Matt 28:20")),
)

fun crossRefsFor(bookId: String, chapter: Int, verse: Int): List<CrossRef> =
    CROSS_REFS["$bookId.$chapter.$verse"] ?: emptyList()

/* ── full real dataset (OpenBible.info, CC-BY) ──────────────────────────── */

/* bookId → compact label used in the refs panel (matches the web's label style) */
val CROSS_REF_LABELS: Map<String, String> = mapOf(
    "gen" to "Gen", "exo" to "Exo", "lev" to "Lev", "num" to "Num", "deu" to "Deu",
    "jos" to "Jos", "jdg" to "Jdg", "rut" to "Rut", "1sa" to "1 Sam", "2sa" to "2 Sam",
    "1ki" to "1 Kgs", "2ki" to "2 Kgs", "1ch" to "1 Chr", "2ch" to "2 Chr",
    "ezr" to "Ezr", "neh" to "Neh", "est" to "Est", "job" to "Job", "psa" to "Ps",
    "pro" to "Pro", "ecc" to "Ecc", "sng" to "Song", "isa" to "Isa", "jer" to "Jer",
    "lam" to "Lam", "ezk" to "Ezk", "dan" to "Dan", "hos" to "Hos", "jol" to "Joel",
    "amo" to "Amos", "oba" to "Obad", "jon" to "Jon", "mic" to "Mic", "nam" to "Nah",
    "hab" to "Hab", "zep" to "Zep", "hag" to "Hag", "zec" to "Zec", "mal" to "Mal",
    "mat" to "Matt", "mrk" to "Mark", "luk" to "Luke", "jhn" to "John", "act" to "Acts",
    "rom" to "Rom", "1co" to "1 Cor", "2co" to "2 Cor", "gal" to "Gal", "eph" to "Eph",
    "php" to "Phil", "col" to "Col", "1th" to "1 Thes", "2th" to "2 Thes",
    "1ti" to "1 Tim", "2ti" to "2 Tim", "tit" to "Tit", "phm" to "Phlm", "heb" to "Heb",
    "jas" to "Jas", "1pe" to "1 Pet", "2pe" to "2 Pet", "1jn" to "1 John", "2jn" to "2 John",
    "3jn" to "3 John", "jud" to "Jude", "rev" to "Rev",
)

fun crossRefLabel(bookId: String, chapter: Int, verseStart: Int, verseEnd: Int): String {
    val abbr = CROSS_REF_LABELS[bookId] ?: bookId.uppercase()
    return if (verseEnd > verseStart) "$abbr $chapter:$verseStart-$verseEnd" else "$abbr $chapter:$verseStart"
}

/* Compact per-book JSON produced by scripts/build_crossrefs.py:
 * {"<chapter>":{"<verse>":[[toBookId, ch, verseStart, verseEnd],...]}} */
object CrossRefRepo {
    private const val BASE =
        "https://raw.githubusercontent.com/SaugatXthaa/Scriptura/main/work/scriptura/public/crossrefs"

    /* bookId -> parsed [chapter][verse] lists, kept hot while reading */
    private val memo = mutableMapOf<String, Map<Int, Map<Int, List<CrossRef>>>>()
    private val mutex = Mutex()

    /** refs for one chapter; empty map when the book has no dataset (or offline, uncached). */
    suspend fun forChapter(bookId: String, chapter: Int): Map<Int, List<CrossRef>> {
        val book = memo[bookId]
        if (book != null) return book[chapter] ?: emptyMap()
        mutex.withLock {
            val again = memo[bookId]
            if (again != null) return again[chapter] ?: emptyMap()
            val parsed = loadBook(bookId)
            // keep at most a dozen books hot — parsed Psalms-sized books are a few MB
            if (memo.size >= 12) memo.clear()
            memo[bookId] = parsed
            return parsed[chapter] ?: emptyMap()
        }
    }

    private suspend fun loadBook(bookId: String): Map<Int, Map<Int, List<CrossRef>>> {
        val name = "xref_$bookId.json"
        var json = cacheReadFile(name)
        if (json == null) {
            // network only when uncached — never eager, matches BibleRepo's lazy pattern
            json = runCatching { httpGetString("$BASE/$bookId.json", 20_000) }.getOrNull()
            if (json != null) cacheWriteFile(name, json)
        }
        if (json == null) return emptyMap()
        val node = parseJson(json) ?: return emptyMap()
        val out = mutableMapOf<Int, MutableMap<Int, List<CrossRef>>>()
        val chapters = node.asObjMap() ?: return emptyMap()
        for ((chKey, versesNode) in chapters) {
            val ch = chKey.toIntOrNull() ?: continue
            val verseMap = versesNode.asObjMap() ?: continue
            val verseRefs = mutableMapOf<Int, List<CrossRef>>()
            for ((vKey, refsNode) in verseMap) {
                val v = vKey.toIntOrNull() ?: continue
                val refs = refsNode.asArrItems()?.mapNotNull { item ->
                    val arr = item.asArrItems() ?: return@mapNotNull null
                    val toBook = arr.getOrNull(0)?.asStr() ?: return@mapNotNull null
                    // chapters/verses are JSON numbers (see scripts/build_crossrefs.py)
                    fun part(i: Int): Int? =
                        arr.getOrNull(i)?.let { it.asInt() ?: it.asStr()?.toIntOrNull() }
                    val toCh = part(1) ?: return@mapNotNull null
                    val toVs = part(2) ?: return@mapNotNull null
                    val toVe = part(3) ?: 0
                    CrossRef(toBook, toCh, toVs, crossRefLabel(toBook, toCh, toVs, toVe), toVe)
                } ?: emptyList()
                if (refs.isNotEmpty()) verseRefs[v] = refs
            }
            if (verseRefs.isNotEmpty()) out[ch] = verseRefs
        }
        return out
    }
}