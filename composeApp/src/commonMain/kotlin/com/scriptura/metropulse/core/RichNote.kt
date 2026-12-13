package com.scriptura.metropulse.core

/* Rich-note text — the same B / I / U / S̶ / x² / x₂ formatting options the
 * reference notes app shows above the note field.
 *
 * ARCHITECTURE (v1.26.3 — the fix for "notes options still not working"):
 * the editor field holds PLAIN text only and the styles live in a parallel
 * list of (start, end, style) ranges over that plain text. The field renders
 * them through a VisualTransformation that changes NO character (identity
 * OffsetMapping), so the IME sees exactly the characters the user sees —
 * autocorrect commits, composing regions, backspace, selection handles and
 * predictive text all work natively. The previous design hid <b>…</b> markers
 * INSIDE the field text with a length-changing transformation; every IME edit
 * then had to be mapped back through guessed offset tables and a corruption
 * guard that rejected edits — measured failures: an autocorrect commit
 * ("helo" → "hello") inside a styled run produced "hel", double-space
 * → period mangled the word, keystrokes were swallowed. Tags are written ONCE
 * at save time (buildRichRaw) and parsed ONCE at open time (parseRichNote);
 * the stored format (<b> <i> <u> <s> <sup> <sub>) is unchanged, so notes
 * saved by older builds still load. */

data class RichNoteSpan(val start: Int, val end: Int, val style: RichStyle)

enum class RichStyle(val tag: String) {
    BOLD("b"), ITALIC("i"), UNDERLINE("u"), STRIKE("s"), SUP("sup"), SUB("sub");
    companion object {
        val byTag: Map<String, RichStyle> = entries.associateBy { it.tag }
    }
}

data class RichNoteParse(
    val plain: String,
    val spans: List<RichNoteSpan>,
)

private val TAGS = RichStyle.entries
private const val TAG_MAX = 5 // len("<sup>")

/** A literal "<" the user typed is escaped to this sentinel when saved, so it
 *  can never be mistaken for one of our markup tags after a reload (control
 *  characters cannot be typed on a normal keyboard, so no stored note can
 *  already contain it). */
private const val LT_ESC = '\u0001'

private fun tagAt(raw: String, i: Int): Pair<RichStyle, Boolean>? {
    if (i >= raw.length || raw[i] != '<') return null
    val close = raw.indexOf('>', i)
    if (close < 0 || close - i > TAG_MAX + 1) return null
    val inner = raw.substring(i + 1, close)
    if (inner.startsWith("/")) {
        val st = RichStyle.byTag[inner.substring(1)] ?: return null
        return st to false
    }
    val st = RichStyle.byTag[inner] ?: return null
    return st to true
}

/** Parses a stored rich-note body into plain text + styled ranges. Never
 *  throws — malformed tags render as literal text, escaped "<" restores. */
fun parseRichNote(raw: String): RichNoteParse {
    val plain = StringBuilder(raw.length)
    val spans = ArrayList<RichNoteSpan>(4)
    val stack = ArrayDeque<RichStyle>()
    var runStart = 0

    fun currentStyles(): Set<RichStyle> = LinkedHashSet(stack.reversed())
    fun flushRun(upto: Int) {
        if (upto > runStart) {
            val styles = currentStyles()
            styles.forEach { st -> spans.add(RichNoteSpan(runStart, upto, st)) }
        }
        runStart = upto
    }

    var i = 0
    while (i < raw.length) {
        if (raw[i] == LT_ESC) {
            // escaped literal "<" from the user's own typing
            plain.append('<')
            i++
            continue
        }
        val tag = tagAt(raw, i)
        if (tag != null) {
            flushRun(plain.length)
            val (st, open) = tag
            if (open) {
                stack.addLast(st)
            } else {
                // kotlin ArrayDeque has no removeLastOccurrence — drop the
                // LAST matching entry (the innermost open tag) manually
                val idx = stack.lastIndexOf(st)
                if (idx >= 0) stack.removeAt(idx)
            }
            i += if (open) st.tag.length + 2 else st.tag.length + 3
        } else {
            plain.append(raw[i])
            i++
        }
    }
    flushRun(plain.length)

    // merge adjacent/overlapping spans of the same style (runs split by inner
    // tag flips normalize into one range per style)
    val merged = ArrayList<RichNoteSpan>(spans.size)
    val byStyle = RichStyle.entries.associateWith { mutableListOf<RichNoteSpan>() }
    spans.forEach { byStyle[it.style]?.add(it) }
    byStyle.forEach { (_, list) ->
        list.sortBy { it.start }
        var cur: RichNoteSpan? = null
        list.forEach { s ->
            val c = cur
            cur = if (c != null && s.start <= c.end) {
                RichNoteSpan(c.start, maxOf(c.end, s.end), c.style)
            } else {
                if (c != null) merged.add(c)
                s
            }
        }
        cur?.let { merged.add(it) }
    }
    return RichNoteParse(plain.toString(), merged.filter { it.end > it.start })
}

/** The plain text of a rich-note body (card snippets, search). */
fun richNotePlain(raw: String): String = parseRichNote(raw).plain

/** Serializes plain text + styled ranges back to the stored tag format — the
 *  exact inverse of [parseRichNote]. Tags are emitted as a stack (opens in
 *  [RichStyle] order at run starts, closes in reverse at run ends), so the
 *  output is always well-formed by construction. A literal "<" typed by the
 *  user that would parse as one of our tags is escaped, making the round trip
 *  save → load lossless for ANY typed text. */
fun buildRichRaw(plain: String, spans: List<RichNoteSpan>): String {
    if (plain.isEmpty()) return ""
    val sb = StringBuilder(plain.length + 16)
    val open = ArrayDeque<RichStyle>()
    for (i in plain.indices) {
        val active = TAGS.filter { st -> spans.any { it.style == st && it.start <= i && it.end > i } }
        while (open.isNotEmpty() && open.last() !in active) {
            sb.append("</").append(open.last().tag).append('>')
            open.removeLast()
        }
        for (st in TAGS) if (st in active && st !in open) {
            sb.append('<').append(st.tag).append('>')
            open.addLast(st)
        }
        val c = plain[i]
        sb.append(if (c == '<' && tagAt(plain, i) != null) LT_ESC else c)
    }
    while (open.isNotEmpty()) {
        sb.append("</").append(open.last().tag).append('>')
        open.removeLast()
    }
    return sb.toString()
}

/* ── span-set operations (the editor's style engine, plain coordinates) ── */

/** Maps every span through a replacement of [at, oldEnd) → [at, newEnd):
 *  insertions extend spans that reach across the insertion point (typing
 *  inside a run or at its END continues the style — the left-character rule),
 *  while a span STARTING exactly at the insertion point shifts right so the
 *  typed characters stay unstyled (typing at a run's START does not grab it).
 *  Deletions clamp to [at] and empty spans are dropped. Pure list math — no
 *  hidden markers. */
fun adjustRichSpans(spans: List<RichNoteSpan>, at: Int, oldEnd: Int, newEnd: Int): List<RichNoteSpan> {
    val delta = newEnd - oldEnd
    fun map(o: Int): Int = when {
        o < at -> o
        o >= oldEnd -> o + delta
        else -> at
    }
    return spans.mapNotNull { s ->
        val a = map(s.start)
        val b = map(s.end)
        if (b > a) RichNoteSpan(a, b, s.style) else null
    }
}

/** Styles covering the character at [offset] (pass caret-1 for "the style the
 *  caret continues"). */
fun richStylesAt(spans: List<RichNoteSpan>, offset: Int): Set<RichStyle> =
    if (offset < 0) emptySet()
    else spans.filter { it.start <= offset && offset < it.end }.map { it.style }.toSet()

/** Styles covering the WHOLE range [start, end) (selection chip state). */
fun richStylesOver(spans: List<RichNoteSpan>, start: Int, end: Int): Set<RichStyle> =
    if (end <= start) emptySet()
    else spans.filter { it.start <= start && it.end >= end }.map { it.style }.toSet()

/** Adds [style] over [start, end), absorbing any overlapping span of the same
 *  style into one range. Overlaps with other styles stack (B+U together). */
fun addRichStyle(spans: List<RichNoteSpan>, style: RichStyle, start: Int, end: Int): List<RichNoteSpan> {
    if (end <= start) return spans
    var a = start
    var b = end
    val out = mutableListOf<RichNoteSpan>()
    for (s in spans) {
        if (s.style == style && s.start <= b && s.end >= a) {
            a = minOf(a, s.start)
            b = maxOf(b, s.end)
        } else {
            out.add(s)
        }
    }
    out.add(RichNoteSpan(a, b, style))
    return out.sortedBy { it.start }
}

/** Removes [style] from [start, end), splitting spans that straddle. */
fun removeRichStyle(spans: List<RichNoteSpan>, style: RichStyle, start: Int, end: Int): List<RichNoteSpan> {
    if (end <= start) return spans
    val out = mutableListOf<RichNoteSpan>()
    for (s in spans) {
        if (s.style != style || s.end <= start || s.start >= end) {
            out.add(s)
            continue
        }
        if (s.start < start) out.add(RichNoteSpan(s.start, start, s.style))
        if (s.end > end) out.add(RichNoteSpan(end, s.end, s.style))
    }
    return out
}

/** Removes EVERY style overlapping [start, end) — the clear-format chip. */
fun clearRichSpans(spans: List<RichNoteSpan>, start: Int, end: Int): List<RichNoteSpan> {
    if (end <= start) return spans
    val out = mutableListOf<RichNoteSpan>()
    for (s in spans) {
        if (s.end <= start || s.start >= end) {
            out.add(s)
            continue
        }
        if (s.start < start) out.add(RichNoteSpan(s.start, start, s.style))
        if (s.end > end) out.add(RichNoteSpan(end, s.end, s.style))
    }
    return out
}

/* ── local day + date + time (reference: "Thursday, December 10, 2026 05:12 PM") ── */

private val NOTE_MONTHS_FULL = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

private data class LocalStamp(
    val year: Int, val month: Int, val day: Int, val weekday: Int,
    val hour12: Int, val minute: Int, val pm: Boolean,
)

private fun localStamp(ts: Long): LocalStamp {
    val shifted = ts + tzOffsetMinutes(ts) * 60_000L
    val days = shifted.floorDiv(86_400_000L)
    val millis = shifted.mod(86_400_000L)
    val z = (days + 719_468L).toInt()
    val era = z / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val wdRaw = (days + 4).mod(7).toInt()
    val totalMinutes = millis / 60_000
    val hour24 = (totalMinutes / 60).toInt()
    return LocalStamp(
        year = if (m <= 2) y + 1 else y,
        month = m, day = d, weekday = wdRaw,
        hour12 = (if (hour24 % 12 == 0) 12 else hour24 % 12),
        minute = (totalMinutes % 60).toInt(),
        pm = hour24 >= 12,
    )
}

/** "Dec 10, 2026 · Thursday" — the note card / editor stamp, in the device's
 *  own timezone (day + date together, user request). */
fun noteDateDay(ts: Long): String {
    if (ts <= 0L) return ""
    val s = localStamp(ts)
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val days = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    return "${months[s.month - 1]} ${s.day}, ${s.year} · ${days[s.weekday]}"
}

/** "Thu, Dec 10, 2026" — compact day+date for the note CARD date chip (the
 *  reference card chip shows the short date; the user asked for the DAY to
 *  be included with the date, so the 3-letter weekday leads). */
fun noteDateDayShort(ts: Long): String {
    if (ts <= 0L) return ""
    val s = localStamp(ts)
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val days = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    return "${days[s.weekday]}, ${months[s.month - 1]} ${s.day}, ${s.year}"
}

/** "Thursday, December 10, 2026 05:12 PM" — the full day·date·time stamp the
 *  reference note detail shows under the title. */
fun noteDateTimeFull(ts: Long): String {
    if (ts <= 0L) return ""
    val s = localStamp(ts)
    val days = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    val hh = s.hour12.toString().padStart(2, '0')
    val mm = s.minute.toString().padStart(2, '0')
    return "${days[s.weekday]}, ${NOTE_MONTHS_FULL[s.month - 1]} ${s.day}, ${s.year} ${hh}:${mm} ${if (s.pm) "PM" else "AM"}"
}
