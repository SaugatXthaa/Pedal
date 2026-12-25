package com.scriptura.metropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scriptura.metropulse.bible.BibleVerse
import com.scriptura.metropulse.bible.TranslationDef
import com.scriptura.metropulse.core.BibleBook
import com.scriptura.metropulse.core.ScBody
import com.scriptura.metropulse.core.ScDisplay
import com.scriptura.metropulse.core.encodePngBytes
import com.scriptura.metropulse.core.saveImageBytes
import com.scriptura.metropulse.core.scripturaTheme
import com.scriptura.metropulse.core.shareImageBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* Verse Image editor — the recording's share-as-image feature: pick verses,
 * a card theme (Light / Card stock / Parchment / Dark / Grey / Red), text
 * size, alignment, font and text color, then Download (saves the PNG) or
 * Share (system share sheet). The card preview and the generated PNG use
 * exactly the same styles, fonts and sizes, so what you see is what is
 * shared. */

private data class VerseTheme(val name: String, val bg: Color, val fg: Color, val sub: Color, val accent: Color)

private val VERSE_THEMES = listOf(
    VerseTheme("Light", Color(0xFFFFFFFF), Color(0xFF1F2937), Color(0xFF6B7280), Color(0xFFB45309)),
    VerseTheme("Card", Color(0xFFF4F4F5), Color(0xFF27272A), Color(0xFF71717A), Color(0xFFD97706)),
    VerseTheme("Parchment", Color(0xFFF6EEDA), Color(0xFF453D2E), Color(0xFF8A7E66), Color(0xFFB45309)),
    VerseTheme("Dark", Color(0xFF161E2E), Color(0xFFE7E9EE), Color(0xFF9AA3B2), Color(0xFFF0B429)),
    VerseTheme("Grey", Color(0xFFE7E9ED), Color(0xFF303640), Color(0xFF71798A), Color(0xFF2563EB)),
    VerseTheme("Red", Color(0xFF7E1F1F), Color(0xFFF6E3DC), Color(0xFFD9A18F), Color(0xFFF2C57C)),
)

private val VERSE_TEXT_COLORS = listOf(
    "Auto" to null,
    "Black" to Color(0xFF141414),
    "White" to Color(0xFFFFFFFF),
    "Red" to Color(0xFFB91C1C),
    "Green" to Color(0xFF15803D),
    "Blue" to Color(0xFF1D4ED8),
    "Purple" to Color(0xFF7E22CE),
    "Orange" to Color(0xFFEA580C),
)

@Composable
fun VerseImageEditor(
    book: BibleBook,
    chapter: Int,
    translation: TranslationDef,
    verses: List<BibleVerse>,
    initialVerse: Int,
    dark: Boolean,
    onClose: () -> Unit,
) {
    scripturaTheme(dark)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val ordered = verses.sortedBy { it.verse }
    var selected by remember { mutableStateOf(ordered.filter { it.verse == initialVerse }.map { it.verse }.toSet()) }
    var themeIdx by remember { mutableIntStateOf(2) } // Parchment, like the recording
    var sizeFrac by remember { mutableStateOf(0.35f) } // SIZE slider → verse font
    var align by remember { mutableIntStateOf(1) } // 0 left · 1 center · 2 right
    var serif by remember { mutableStateOf(true) }
    var colorIdx by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    val theme = VERSE_THEMES[themeIdx]
    val textColor = VERSE_TEXT_COLORS[colorIdx].second ?: theme.fg
    val verseSize = 14 + (sizeFrac * 16) // 14..30 sp
    val cardFont = if (serif) ScDisplay else ScBody

    fun toggleVerse(v: Int) {
        selected = if (selected.contains(v)) {
            (selected - v).ifEmpty { setOf(v) } // at least one verse stays selected
        } else {
            selected + v
        }
    }

    fun pick(): List<BibleVerse> = ordered.filter { selected.contains(it.verse) }
        .ifEmpty { ordered.filter { it.verse == initialVerse } }
        .ifEmpty { ordered.take(1) } // never render/share an empty card

    /* Renders the exact preview card into an ImageBitmap (PNG encode + disk
     * IO happen OFF the UI thread at the call sites — v1.39.3). */
    fun buildPng(cardWidthDp: Float): ImageBitmap? {
        return try {
            val d = density
            val px = d.density
            val wPx = (cardWidthDp * px).toInt().coerceAtLeast(64)
            val padPx = (22f * px).toInt()
            val textMax = (wPx - padPx * 2).coerceAtLeast(32)
            val picked = pick()
            val refRange = if (picked.size == 1) {
                "${picked.first().verse}"
            } else {
                "${picked.first().verse}-${picked.last().verse}"
            }

            val alignToAlign = when (align) {
                0 -> androidx.compose.ui.text.style.TextAlign.Left
                2 -> androidx.compose.ui.text.style.TextAlign.Right
                else -> androidx.compose.ui.text.style.TextAlign.Center
            }
            fun measureParas(scale: Float): List<TextLayoutResult> = picked.map { v ->
                val annotated = AnnotatedString.Builder().apply {
                    pushStyle(
                        SpanStyle(
                            fontSize = (verseSize * scale * 0.6f).sp,
                            fontWeight = FontWeight.Bold,
                            baselineShift = BaselineShift.Superscript,
                            color = theme.accent,
                        ),
                    )
                    append("${v.verse}")
                    pop()
                    append("  ${v.text}")
                }.toAnnotatedString()
                textMeasurer.measure(
                    annotated,
                    TextStyle(
                        fontFamily = cardFont,
                        fontSize = (verseSize * scale).sp,
                        lineHeight = (verseSize * scale * 1.55f).sp,
                        color = textColor,
                        textAlign = alignToAlign,
                    ),
                    constraints = Constraints(maxWidth = textMax),
                )
            }

            var paras = measureParas(1f)
            // texture budget: very long selections scale the text down once so
            // the image always stays well inside the platform texture limits
            val gapPx = (8f * px).toInt()
            val padTopPx = (26f * px).toInt()
            val padBottomPx = (26f * px).toInt()
            val budget = 9_000
            fun contentHeight(p: List<TextLayoutResult>) =
                p.sumOf { it.size.height } + gapPx * (p.size - 1) + padTopPx + padBottomPx
            if (contentHeight(paras) > budget) {
                val scale = ((budget - padTopPx - padBottomPx).toFloat() /
                    (contentHeight(paras) - padTopPx - padBottomPx).toFloat()).coerceIn(0.5f, 1f)
                paras = measureParas(scale)
            }

            val refStyle = TextStyle(
                fontFamily = ScBody, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                color = theme.accent, textAlign = alignToAlign,
            )
            val refLr = textMeasurer.measure(
                "— ${book.name} $chapter:$refRange · ${translation.name}",
                refStyle, constraints = Constraints(maxWidth = textMax),
            )

            val h = contentHeight(paras) + refLr.size.height + (6f * px).toInt() + (10f * px).toInt()
            val bmp = ImageBitmap(wPx, h)
            val canvas = Canvas(bmp)
            val drawer = CanvasDrawScope()
            drawer.draw(d, LayoutDirection.Ltr, canvas, Size(wPx.toFloat(), h.toFloat())) {
                drawRoundRect(
                    theme.bg,
                    cornerRadius = CornerRadius(18f * px, 18f * px),
                )
                var y = padTopPx
                paras.forEach { p ->
                    drawText(p, topLeft = Offset(padPx.toFloat(), y.toFloat()))
                    y += p.size.height + gapPx
                }
                y += (10f * px).toInt()
                drawText(refLr, topLeft = Offset(padPx.toFloat(), y.toFloat()))
            }
            /* v1.39.3: returns the rasterized card — the PNG COMPRESS + the
             * MediaStore write moved OFF the UI thread (a 33 MB bitmap
             * compress used to freeze the dialog for hundreds of ms on every
             * Share/Download tap). */
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    val cardWidth = 310.dp
    val previewAlign = when (align) {
        0 -> TextAlign.Left
        2 -> TextAlign.Right
        else -> TextAlign.Center
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(scColors().background)) {
            Column(Modifier.fillMaxSize()) {
                // header — statusBarsPadding keeps the close button below the
                // clock/battery (this Dialog renders its own window, so it
                // does NOT inherit the App root's status-bar padding)
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScIconButton({ m2, c2 -> ScCloseIcon(m2, c2) }, onClose, size = 34.dp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            "Verse Image",
                            fontFamily = ScBody, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().foreground,
                        )
                        Text(
                            "Share verses as a beautiful image card",
                            fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${selected.size} selected",
                        fontFamily = ScBody, fontSize = 11.sp, color = scColors().mutedFg,
                    )
                }

                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    // ── card preview ────────────────────────────────────
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(cardWidth)
                                .aspectRatio(0.8f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(theme.bg)
                                .border(0.5.dp, scColors().border.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 22.dp, vertical = 26.dp),
                        ) {
                            Column(
                                Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                pick().forEach { v ->
                                    Text(
                                        buildAnnotatedVerse(v, theme.accent, verseSize),
                                        style = TextStyle(
                                            fontFamily = cardFont,
                                            fontSize = verseSize.sp,
                                            lineHeight = (verseSize * 1.55f).sp,
                                            color = textColor,
                                            textAlign = previewAlign,
                                        ),
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                val pickedNow = pick()
                                val range = if (pickedNow.size == 1) {
                                    "${pickedNow.first().verse}"
                                } else {
                                    "${pickedNow.first().verse}-${pickedNow.last().verse}"
                                }
                                Text(
                                    "— ${book.name} $chapter:$range · ${translation.name}",
                                    fontFamily = ScBody, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                    color = theme.accent,
                                )
                            }
                        }
                    }

                    // ── styles ──────────────────────────────────────────
                    EditorSection("STYLE")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VERSE_THEMES.forEachIndexed { i, t ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(44.dp, 58.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(t.bg)
                                        .border(
                                            if (themeIdx == i) 2.dp else 1.dp,
                                            if (themeIdx == i) scColors().primary else scColors().border,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .clickable { themeIdx = i },
                                )
                                Text(
                                    t.name,
                                    fontFamily = ScBody, fontSize = 9.sp,
                                    color = if (themeIdx == i) scColors().primary else scColors().mutedFg,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                            }
                        }
                    }

                    EditorSection("SIZE")
                    Slider(
                        value = sizeFrac,
                        onValueChange = { sizeFrac = it },
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = scColors().accent,
                            activeTrackColor = scColors().accent,
                            inactiveTrackColor = scColors().border,
                        ),
                    )

                    EditorSection("ALIGN")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Left" to 0, "Center" to 1, "Right" to 2).forEach { (label, v) ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .border(
                                        1.dp,
                                        if (align == v) scColors().primary else scColors().border,
                                        RoundedCornerShape(9.dp),
                                    )
                                    .background(if (align == v) scColors().primary.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable { align = v }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    label,
                                    fontFamily = ScBody, fontSize = 12.sp,
                                    fontWeight = if (align == v) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (align == v) scColors().primary else scColors().foreground,
                                )
                            }
                        }
                    }

                    EditorSection("FONT")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Serif" to true, "Sans" to false).forEach { (label, v) ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .border(
                                        1.dp,
                                        if (serif == v) scColors().primary else scColors().border,
                                        RoundedCornerShape(9.dp),
                                    )
                                    .background(if (serif == v) scColors().primary.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable { serif = v }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    label,
                                    fontFamily = if (v) ScDisplay else ScBody, fontSize = 12.sp,
                                    fontWeight = if (serif == v) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (serif == v) scColors().primary else scColors().foreground,
                                )
                            }
                        }
                    }

                    EditorSection("TEXT COLOR")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VERSE_TEXT_COLORS.forEachIndexed { i, (label, c) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(c ?: theme.fg)
                                        .border(
                                            if (colorIdx == i) 2.dp else 1.dp,
                                            if (colorIdx == i) scColors().primary else scColors().border,
                                            CircleShape,
                                        )
                                        .clickable { colorIdx = i },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (c == null) {
                                        Text(
                                            "A", fontFamily = ScBody, fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold, color = theme.bg,
                                        )
                                    }
                                }
                                Text(
                                    label,
                                    fontFamily = ScBody, fontSize = 8.5.sp,
                                    color = if (colorIdx == i) scColors().primary else scColors().mutedFg,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                            }
                        }
                    }

                    // ── select verses ───────────────────────────────────
                    EditorSection("SELECT VERSE")
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(scColors().card)
                            .border(0.5.dp, scColors().border.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                    ) {
                        ordered.forEach { v ->
                            val on = selected.contains(v.verse)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { toggleVerse(v.verse) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (on) scColors().primary else scColors().muted.copy(alpha = 0.5f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "${v.verse}",
                                        fontFamily = ScBody, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                                        color = if (on) scColors().primaryFg else scColors().mutedFg,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    v.text,
                                    fontFamily = ScBody, fontSize = 12.sp,
                                    color = scColors().foreground.copy(alpha = if (on) 0.95f else 0.65f),
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f),
                                )
                                if (on) ScCheckIcon(Modifier.size(14.dp), scColors().primary)
                            }
                            ScDivider(alpha = 0.15f)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    // breathing room so the last verse row clears the bottom
                    // action bar while scrolling
                    Spacer(Modifier.navigationBarsPadding().height(4.dp))
                }

                // ── bottom actions ──────────────────────────────────────
                // navigationBarsPadding keeps Share/Download ABOVE the system
                // nav bar / gesture pill — edge-to-edge Android used to draw
                // this row BEHIND the nav bar, cutting the buttons in half
                // (user: "download option not showing / not visible properly").
                // v1.28.0: the places are EXCHANGED — Share (filled) sits on
                // the LEFT, Download sits on the RIGHT ("move the download to
                // right side and share to left side").
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(scColors().card.copy(alpha = 0.95f))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scColors().primary)
                            .clickable(enabled = !busy) {
                                busy = true
                                scope.launch {
                                    val bmp = buildPng(cardWidth.value)
                                    if (bmp != null) {
                                        val png = withContext(Dispatchers.Default) { encodePngBytes(bmp) }
                                        shareImageBytes(png, "verse-${book.id}-$chapter.png")
                                    }
                                    busy = false
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Share",
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().primaryFg,
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, scColors().border, RoundedCornerShape(12.dp))
                            .clickable(enabled = !busy) {
                                busy = true
                                scope.launch {
                                    val bmp = buildPng(cardWidth.value)
                                    if (bmp != null) {
                                        val png = withContext(Dispatchers.Default) { encodePngBytes(bmp) }
                                        withContext(Dispatchers.Default) {
                                            saveImageBytes(png, "verse-${book.id}-$chapter.png")
                                        }
                                    }
                                    busy = false
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (busy) "Working…" else "Download",
                            fontFamily = ScBody, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = scColors().foreground,
                        )
                    }
                }
            }
        }
    }
}

/* Superscript verse number + verse text — shared by the preview card. */
private fun buildAnnotatedVerse(
    v: BibleVerse,
    accent: Color,
    verseSize: Float,
): AnnotatedString = AnnotatedString.Builder().apply {
    pushStyle(
        SpanStyle(
            fontSize = (verseSize * 0.6f).sp,
            fontWeight = FontWeight.Bold,
            baselineShift = BaselineShift.Superscript,
            color = accent,
        ),
    )
    append("${v.verse}")
    pop()
    append("  ${v.text}")
}.toAnnotatedString()

@Composable
private fun EditorSection(title: String) {
    Text(
        title,
        fontFamily = ScBody, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp, color = scColors().mutedFg,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
    )
}
