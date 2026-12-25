/* TetradGfx.kt — the display-list looks and their Canvas renderers, ported from
   tetrad-ui layout.rs/draw.rs/widgets.rs: buttons, list rows, knob cells, switches,
   dropdown fields, block tiles, port tiles, action tiles, meters, veils, toasts. */
package com.scriptura.metropulse.tetrad

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/* ── geometry (int virtual px, like the Rust Rect) ─────────────────── */
data class TRect(val x: Int, val y: Int, val w: Int, val h: Int) {
    val right: Int get() = x + w
    val bottom: Int get() = y + h
    val cx: Float get() = x + w / 2f
    val cy: Float get() = y + h / 2f
    fun contains(px: Float, py: Float) = px >= x && px < right && py >= y && py < bottom
    fun inset(dx: Int, dy: Int) = TRect(x + dx, y + dy, w - 2 * dx, h - 2 * dy)
    fun grow(dx: Int, dy: Int) = TRect(x - dx, y - dy, w + 2 * dx, h + 2 * dy)
    fun intersect(o: TRect): TRect? {
        val x0 = maxOf(x, o.x); val y0 = maxOf(y, o.y)
        val x1 = minOf(right, o.right); val y1 = minOf(bottom, o.bottom)
        return if (x1 > x0 && y1 > y0) TRect(x0, y0, x1 - x0, y1 - y0) else null
    }
}

enum class Align { Left, Center, Right }

enum class BtnStyle { Primary, Secondary, Inset, Ghost, Danger, TabSelected, TabIdle }

/* ── looks ─────────────────────────────────────────────────────────── */
sealed class Look {
    data class Panel(val fill: Color, val radius: Float, val border: Color? = null) : Look()
    data class Line(val from: Pair<Float, Float>, val to: Pair<Float, Float>, val width: Float, val color: Color) : Look()
    data class Dot(val color: Color, val radius: Float = 2f) : Look()
    data class HexNut(val color: Color) : Look()
    data class Arc(val width: Float, val start: Float, val sweep: Float, val color: Color) : Look()
    data class Text(val font: TetradFont, val color: Color, val align: Align = Align.Left) : Look()
    data class Paragraph(val font: TetradFont, val color: Color, val maxLines: Int = 3) : Look()
    data class Button(val style: BtnStyle, val icon: TIcon? = null, val font: TetradFont? = null) : Look()
    data class IconButton(val icon: TIcon, val fill: Color) : Look()
    data class DropdownField(val value: String, val compact: Boolean = false) : Look()
    data class ListRow(
        val icon: TIcon?, val value: String, val selected: Boolean,
        val divider: Boolean, val menu: Boolean, val font: TetradFont
    ) : Look()
    data class Switch(val on: Boolean?) : Look()
    data class Block(
        val hue: Color?, val fill: Color, val icon: TIcon?, val label: String?,
        val bypassed: Boolean, val selected: Boolean, val ghost: Boolean, val pressed: Boolean
    ) : Look()
    data class Port(val label: String, val faded: Boolean, val clip: Boolean, val pressed: Boolean) : Look()
    data class Knob(
        val label: String, val value: String, val unit: String?, val color: Color, val pos: Float,
        val centered: Boolean, val focused: Boolean, val disabled: Boolean,
        val sceneMark: Boolean, val switchCell: Boolean = false, val dropdownCell: String? = null
    ) : Look()
    data class Progress(val fraction: Float, val color: Color) : Look()
    data class Meter(val level: Float, val wide: Boolean) : Look()
    object Scrim : Look()
    data class Veil(val color: Color, val alpha: Int) : Look()
    data class ActionTile(
        val letter: Char, val title: String, val markIcon: TIcon?, val markText: String?,
        val hue: Color, val active: Boolean, val pressed: Boolean
    ) : Look()
    data class Glyph(val icon: TIcon, val size: Int, val color: Color) : Look()
    object Toast : Look()
    data class Bar(val fill: Color, val radius: Float) : Look()
    data class Stepper(val value: String) : Look()
}

/* ── one display item: bounds + look + optional touch handlers ─────── */
class TItem(
    val bounds: TRect,
    val label: String,
    val look: Look,
    val onTap: (() -> Unit)? = null,
    val onLongPress: (() -> Unit)? = null,
    val onDrag: ((dx: Float, dy: Float) -> Unit)? = null,
    val dragLock: Boolean = false,
    val enabled: Boolean = true,
    val tag: Any? = null,
)

class TScroller(val viewport: TRect, val onScroll: (dy: Float) -> Unit)

class TetradLayout {
    val items = ArrayList<TItem>()
    val scrollers = ArrayList<TScroller>()
    var layer = 0

    fun push(bounds: TRect, label: String, look: Look) {
        items.add(TItem(bounds, label, look))
    }

    fun control(
        bounds: TRect, label: String, look: Look, enabled: Boolean = true,
        onLongPress: (() -> Unit)? = null, onDrag: ((Float, Float) -> Unit)? = null, dragLock: Boolean = false,
        tag: Any? = null, onTap: (() -> Unit)? = null
    ) {
        items.add(TItem(bounds, label, look, onTap, onLongPress, onDrag, dragLock, enabled, tag))
    }

    /** Start a modal layer: earlier items stay drawn but stop receiving input. */
    fun overlay() {
        push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Scrim)
        layer = items.size
    }

    fun veil(color: Color, alpha: Int) {
        push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Veil(color, alpha))
        layer = items.size
    }

    /** Popover layer: taps outside `panel` close it.
     *  v1.39.3 bug-hunt fix: the CLOSE bands were pushed WITHOUT a tap
     *  handler, so hit() looked straight through them (they carry no
     *  onTap/onDrag/tag) and a tap outside the popover did NOTHING at all —
     *  the scene menu / ⋮ menus / settings group picker could only ever be
     *  closed via their toggle button, which read as "the UI is frozen".
     *  The bands now carry the caller's dismiss callback. */
    fun popover(panel: TRect, onDismiss: () -> Unit) {
        layer = items.size
        val w = T_WIDTH; val h = T_HEIGHT
        val top = panel.y.coerceIn(0, h); val bottom = panel.bottom.coerceIn(0, h)
        val left = panel.x.coerceIn(0, w); val right = panel.right.coerceIn(0, w)
        val bands = listOf(
            intArrayOf(0, 0, w, top), intArrayOf(0, bottom, w, h),
            intArrayOf(0, top, left, bottom), intArrayOf(right, top, w, bottom)
        )
        for (b in bands) {
            if (b[2] - b[0] >= 40 && b[3] - b[1] >= 40) {
                control(TRect(b[0], b[1], b[2] - b[0], b[3] - b[1]), "CLOSE",
                    Look.Bar(Color(0, 0, 0, 0), 0f), onTap = onDismiss)
            }
        }
    }

    fun button(bounds: TRect, label: String, style: BtnStyle, enabled: Boolean = true,
               icon: TIcon? = null, font: TetradFont? = null, onTap: (() -> Unit)? = null) {
        control(bounds, label, Look.Button(style, icon, font), enabled = enabled, onTap = onTap)
    }

    fun text(bounds: TRect, text: String, font: TetradFont, color: Color, align: Align = Align.Left) {
        push(bounds, text, Look.Text(font, color, align))
    }

    fun paragraph(bounds: TRect, text: String, font: TetradFont, color: Color, maxLines: Int = 3) {
        push(bounds, text, Look.Paragraph(font, color, maxLines))
    }

    /** Hit test: topmost INTERACTIVE layer wins, topmost item within it wins.
     *  v1.39.2 — "still not selecting anything no cabs, no amps, effects":
     *  every builder draws its row's label/icon AFTER the control, so the
     *  decorative text item landed on top of the tap area and the old
     *  topmost-any-item rule returned that text (onTap = null) — the tap
     *  died. Hit-testing now looks THROUGH handler-less decorative items
     *  (push/text/panel/glyph/veil/scrim) and returns the topmost item that
     *  actually carries a handler (onTap/onDrag/onLongPress/tag). */
    fun hit(x: Float, y: Float): TItem? {
        for (i in items.indices.reversed()) {
            val item = items[i]
            if (i < layer) continue
            if (item.bounds.contains(x, y)) {
                if (item.onTap == null && item.onDrag == null &&
                    item.onLongPress == null && item.tag == null
                ) continue
                return item
            }
        }
        return null
    }

    fun scrollerAt(x: Float, y: Float): TScroller? =
        scrollers.lastOrNull { it.viewport.contains(x, y) }
}

/* ── text engine (IBM Plex Sans at virtual-px sizes) ───────────────── */
class TetradTexter(private val measurer: androidx.compose.ui.text.TextMeasurer,
                   private val spPerPx: Float) {
    private val cache = HashMap<String, TextLayoutResult>()

    private fun style(font: TetradFont) = TextStyle(
        fontFamily = TetradFonts.family.value,
        fontSize = (font.size * spPerPx).sp,
        fontWeight = font.weight,
    )


    fun layout(text: String, font: TetradFont, maxLines: Int = Int.MAX_VALUE, widthPx: Int = 1600): TextLayoutResult {
        // generation in the key: when the probe flips Sans → Plex the cached
        // Sans layouts must NOT survive (stale glyph widths forever)
        val key = "$text|${font.size}|${font.weight}|$maxLines|$widthPx|${TetradFonts.generation}"
        val cached = cache[key]
        if (cached != null) return cached
        val fresh = measurer.measure(
            text, style(font), softWrap = true, maxLines = maxLines,
            constraints = Constraints(maxWidth = widthPx)
        )
        /* The cache holds the UI's distinct (text, size, weight, width)
         * combinations. Screens with per-frame-changing strings (tuner cents,
         * Hz readout, loop head) allocate a handful of new entries per second;
         * a small cap cleared WHOLESALE every time it filled (the old 600)
         * threw away every static layout too — measurer re-shaping hundreds
         * of strings per frame (visible as scroll jank + meter-screen lag).
         * 4096 entries ≈ a few MB worst case and never thrashes on any
         * screen. */
        if (cache.size > 4096) cache.clear()
        cache[key] = fresh
        return fresh
    }

    fun width(text: String, font: TetradFont): Float = layout(text, font).size.width.toFloat()
}

/* danger ink that stays legible on section grey (draw.rs legible_danger) */
fun legibleDanger(danger: Color, text: Color): Color = danger.mix(text, 96)

/* ── renderers ─────────────────────────────────────────────────────── */
fun DrawScope.renderLayout(l: TetradLayout, p: TetradPalette, t: TetradTexter, pressedItem: TItem?) {
    drawRect(p.background)
    for (item in l.items) render(item, p, t, pressedItem)
}

private fun DrawScope.render(item: TItem, p: TetradPalette, t: TetradTexter, pressedItem: TItem?) {
    val b = item.bounds
    val pressed = item === pressedItem
    fun fillC(color: Color, radius: Float, border: Color? = null) {
        drawRoundRect(color, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
            size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(radius))
        if (border != null) drawRoundRect(border, topLeft = Offset(b.x.toFloat() + 0.5f, b.y.toFloat() + 0.5f),
            size = Size(b.w.toFloat() - 1f, b.h.toFloat() - 1f),
            cornerRadius = CornerRadius(radius), style = Stroke(1f))
    }
    when (val look = item.look) {
        is Look.Bar -> fillC(look.fill, look.radius)
        is Look.Panel -> fillC(look.fill, look.radius, look.border)
        is Look.Line -> drawLine(look.color, Offset(look.from.first, look.from.second),
            Offset(look.to.first, look.to.second), strokeWidth = look.width)
        is Look.Dot -> drawCircle(look.color, look.radius, Offset(b.cx, b.cy))
        is Look.HexNut -> {
            val cx = b.cx; val cy = b.cy
            val rx = b.w / 2f; val ry = b.h / 2f
            val path = Path()
            for (i in 0 until 6) {
                val a = (i * 60.0 + 30.0) * kotlin.math.PI / 180.0
                val px = cx + rx * cos(a).toFloat(); val py = cy + ry * sin(a).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path, look.color)
        }
        is Look.Arc -> drawArc(look.color, startAngle = look.start, sweepAngle = look.sweep, useCenter = false,
            topLeft = Offset(b.cx - look.width, b.cy - look.width),
            size = Size(look.width * 2, look.width * 2),
            style = Stroke(look.width, cap = StrokeCap.Butt))
        is Look.Text -> drawAlignedText(item.label, b, look.font, look.color, look.align, t)
        is Look.Paragraph -> {
            val tl = t.layout(item.label, look.font, look.maxLines, b.w)
            drawText(tl, color = look.color, topLeft = Offset(b.x.toFloat(), b.cy - tl.size.height / 2f))
        }
        is Look.Button -> {
            val font = look.font ?: if (b.h >= 44) MEDIUM else CAPTION
            var fill = when (look.style) {
                BtnStyle.Primary -> p.action
                BtnStyle.Secondary -> p.section
                BtnStyle.Inset -> p.canvas
                BtnStyle.Ghost -> Color.Transparent
                BtnStyle.Danger -> p.section
                BtnStyle.TabSelected -> TAB_ACTIVE
                BtnStyle.TabIdle -> p.surface
            }
            if (!item.enabled) fill = if (look.style == BtnStyle.Inset) p.canvas else p.surface
            if (pressed && item.enabled) fill = fill.mix(p.text, 40)
            if (fill != Color.Transparent) fillC(fill, 8f)
            if (look.style == BtnStyle.TabSelected) {
                drawRoundRect(p.accent, topLeft = Offset(b.x + 0.5f, b.y + 0.5f),
                    size = Size(b.w - 1f, b.h - 1f), cornerRadius = CornerRadius(8f), style = Stroke(1f))
            }
            val ink = when {
                !item.enabled -> p.faint
                look.style == BtnStyle.TabSelected -> p.accent
                look.style == BtnStyle.TabIdle -> p.muted
                look.style == BtnStyle.Danger -> legibleDanger(p.danger, p.text)
                else -> p.text
            }
            if (look.icon != null) {
                icon(look.icon, b.x + 16f, b.cy - 12f, 24, ink)
                drawFitted(item.label, (b.x + 16 + 24 + 8), b.right - 8, b.cy.toInt(), font, ink, t, Align.Left)
            } else {
                drawFitted(item.label, b.x + 8, b.right - 8, b.cy.toInt(), font, ink, t, Align.Center)
            }
        }
        is Look.IconButton -> {
            var fill = look.fill
            if (pressed && item.enabled) fill = fill.mix(p.text, 40)
            fillC(fill, 8f)
            icon(look.icon, b.cx - 12f, b.cy - 12f, 24, if (item.enabled) p.text else p.faint)
        }
        is Look.DropdownField -> {
            fillC(if (pressed) p.background.mix(p.text, 30) else p.background, 4f)
            val font = if (look.compact) CAPTION else MEDIUM
            drawFitted(look.value, b.x + 8, b.right - 26, b.cy.toInt(), font, p.text, t, Align.Left)
            val tri = Path().apply {
                moveTo(b.right - 24f, b.cy - 3.5f); lineTo(b.right - 12f, b.cy - 3.5f); lineTo(b.right - 18f, b.cy + 3.5f); close()
            }
            drawPath(tri, p.text)
        }
        is Look.ListRow -> {
            if (look.selected || pressed) fillC(if (pressed) p.rowSelected else p.surface, 0f)
            val ink = if (!item.enabled) p.faint else if (look.selected) p.accent else p.text
            var textX = b.x + 16
            if (look.icon != null) {
                icon(look.icon, b.x + 16f, b.cy - 12f, 24, ink)
                textX = b.x + 54
            }
            val menuW = if (look.menu) 48 else 0
            val valueW = if (look.value.isNotEmpty()) min(t.width(look.value, BODY), b.w / 2f) else 0f
            val valueRight = b.right - 16 - menuW
            drawFitted(item.label, textX, (valueRight - valueW - 12).toInt(), b.cy.toInt(), look.font, ink, t, Align.Left)
            if (look.value.isNotEmpty()) {
                drawFitted(look.value, (valueRight - valueW).toInt(), valueRight, b.cy.toInt(), BODY, p.muted, t, Align.Right)
            }
            if (look.menu) icon(TIcon.More, b.right - 48f + 12f, b.cy - 12f, 24, p.faint)
            if (look.divider) drawLine(p.divider, Offset(b.x.toFloat(), b.bottom - 1f),
                Offset(b.right.toFloat(), b.bottom - 1f), 1f)
        }
        is Look.Switch -> drawSwitch(b, look.on, p, t)
        is Look.Block -> drawBlock(b, look, p, t, pressed)
        is Look.Port -> drawPort(b, look, p, t, pressed)
        is Look.Knob -> drawKnob(b, look, p, t, pressed)
        is Look.Progress -> {
            drawRoundRect(p.background, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
                size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(b.h / 2f))
            val w = (b.w * look.fraction).toInt().coerceAtLeast(b.h)
            drawRoundRect(look.color, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
                size = Size(w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(b.h / 2f))
        }
        is Look.Meter -> {
            drawRoundRect(p.background, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
                size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(2f))
            val color = when {
                look.level > 0.95f -> p.danger
                look.level > 0.75f -> p.warning
                else -> p.accent
            }
            val w = b.w * look.level.coerceIn(0f, 1f)
            if (look.wide) drawRoundRect(color, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
                size = Size(w, b.h.toFloat()), cornerRadius = CornerRadius(2f))
            else drawRoundRect(color, topLeft = Offset(b.x.toFloat(), b.bottom - w),
                size = Size(b.w.toFloat(), w), cornerRadius = CornerRadius(2f))
        }
        Look.Scrim -> drawRect(p.canvas.copy(alpha = 96 / 255f))
        is Look.Veil -> drawRect(look.color.copy(alpha = look.alpha / 255f))
        is Look.ActionTile -> drawActionTile(b, look, p, t, pressed)
        is Look.Glyph -> icon(look.icon, b.cx - look.size / 2f, b.cy - look.size / 2f, look.size, look.color)
        Look.Toast -> {
            drawRoundRect(p.section, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
                size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(b.h / 2f))
            drawAlignedText(item.label, b.inset(16, 0), BODY, p.text, Align.Center, t)
        }
        is Look.Stepper -> {
            drawAlignedText(look.value, b, MEDIUM_BOLD, p.text, Align.Center, t)
        }
    }
}

/* stock switch: vertical 22×46 track, On/Off labels right, accent ring at the active end */
private fun DrawScope.drawSwitch(b: TRect, on: Boolean?, p: TetradPalette, t: TetradTexter) {
    val track = TRect(b.x, (b.cy - 23).toInt(), 22, 46)
    drawRoundRect(p.canvas, topLeft = Offset(track.x.toFloat(), track.y.toFloat()),
        size = Size(track.w.toFloat(), track.h.toFloat()), cornerRadius = CornerRadius(11f))
    val onActive = on == true
    drawCircle(if (onActive) p.accent else p.faint, 9.5f, Offset(track.x + 11f, track.y + (if (onActive) 11.5f else 34.5f)))
    drawCircle(p.canvas, 6.5f, Offset(track.x + 11f, track.y + (if (onActive) 11.5f else 34.5f)))
    val onTl = t.layout("On", BODY)
    drawText(onTl, color = if (onActive) p.text else p.faint, topLeft = Offset(track.right + 16f, track.y + 5f - onTl.size.height * 0.15f))
    val offTl = t.layout("Off", BODY)
    drawText(offTl, color = if (onActive) p.faint else p.text, topLeft = Offset(track.right + 16f, track.y + 28f - offTl.size.height * 0.15f))
}

private fun DrawScope.drawAlignedText(text: String, b: TRect, font: TetradFont, color: Color,
                                     align: Align, t: TetradTexter) {
    if (text.isEmpty()) return
    val tl = t.layout(text, font)
    val x = when (align) {
        Align.Left -> b.x.toFloat()
        Align.Center -> b.cx - tl.size.width / 2f
        Align.Right -> b.right - tl.size.width.toFloat()
    }
    drawText(tl, color = color, topLeft = Offset(x, b.cy - tl.size.height / 2f))
}

private fun DrawScope.drawFitted(text: String, x0: Int, x1: Int, cy: Int, font: TetradFont, color: Color,
                                 t: TetradTexter, align: Align) {
    if (text.isEmpty() || x1 <= x0) return
    var f = font
    var tl = t.layout(text, f)
    while (tl.size.width > x1 - x0 && f.size > 10) {
        f = TetradFont(f.size - 2, f.weight)
        tl = t.layout(text, f)
    }
    val x = when (align) {
        Align.Left -> x0.toFloat()
        Align.Center -> (x0 + x1) / 2f - tl.size.width / 2f
        Align.Right -> x1 - tl.size.width.toFloat()
    }
    drawText(tl, color = color, topLeft = Offset(x, cy - tl.size.height / 2f))
}

/* ── Grid block tile (draw.rs Look::Block) ─────────────────────────── */
private fun DrawScope.drawBlock(b: TRect, look: Look.Block, p: TetradPalette, t: TetradTexter, pressed: Boolean) {
    val hue = look.hue
    if (hue == null) {
        if (pressed || look.ghost) {
            drawRoundRect(p.canvas, topLeft = Offset(b.x + 3f, b.y + 3f),
                size = Size(64f, 64f), cornerRadius = CornerRadius(13f))
            icon(TIcon.Plus, b.cx - 16f, b.cy - 16f, 32, p.text)
        }
        return
    }
    val tile = b.inset(3, 3)
    val outline = if (look.bypassed) hue.mix(p.canvas, 206) else hue
    val ringW = if (look.selected) 6f else 2f
    val bodyFill = if (pressed) p.surface else look.fill
    drawRoundRect(bodyFill, topLeft = Offset(tile.x.toFloat(), tile.y.toFloat()),
        size = Size(tile.w.toFloat(), tile.h.toFloat()), cornerRadius = CornerRadius(13f))
    drawRoundRect(outline, topLeft = Offset(tile.x.toFloat(), tile.y.toFloat()),
        size = Size(tile.w.toFloat(), tile.h.toFloat()), cornerRadius = CornerRadius(13f),
        style = Stroke(ringW))
    val ink = if (look.bypassed) p.text.mix(p.canvas, 206) else p.text
    if (look.icon != null) {
        icon(look.icon, tile.cx - 16f, tile.cy - 16f, 32, ink)
    } else if (look.label != null) {
        val tl = t.layout(look.label, SMALL_BOLD, 3, tile.w - 8)
        drawText(tl, color = ink, topLeft = Offset(tile.x + 4f, tile.cy - tl.size.height / 2f))
    }
}

/* ── row I/O port tile (Look::Port) ───────────────────────────────── */
private fun DrawScope.drawPort(b: TRect, look: Look.Port, p: TetradPalette, t: TetradTexter, pressed: Boolean) {
    if (look.faded) {
        drawRoundRect(p.background.copy(alpha = 0.2f), topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
            size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(14f))
        icon(TIcon.Plus, b.cx - 11f, b.cy - 11f, 22, Color(0xFF181818))
        return
    }
    val fill = if (pressed) p.surface else p.background
    drawRoundRect(fill, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
        size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(14f))
    if (look.clip) {
        drawRoundRect(p.danger, topLeft = Offset(b.x - 1f, b.y - 1f),
            size = Size(b.w + 2f, b.h + 2f), cornerRadius = CornerRadius(15f), style = Stroke(1.5f))
        drawRoundRect(CLIP_FILL, topLeft = Offset(b.x + 1f, b.y + 1f),
            size = Size(b.w - 2f, b.h - 2f), cornerRadius = CornerRadius(13f))
    }
    if (look.label.isEmpty()) {
        icon(TIcon.Plus, b.cx - 11f, b.cy - 11f, 22, p.text)
        return
    }
    val parts = look.label.split(" ", limit = 2)
    val line1 = parts[0]; val line2 = parts.getOrNull(1) ?: ""
    val tl1 = t.layout(line1, BODY)
    drawText(tl1, color = p.text, topLeft = Offset(b.cx - tl1.size.width / 2f, b.y + 16f))
    if (line2.isNotEmpty()) {
        val tl2 = t.layout(line2, BODY)
        drawText(tl2, color = p.text, topLeft = Offset(b.cx - tl2.size.width / 2f, b.y + 37f))
    }
}

/* ── knob cell (draw.rs::knob + parameter cells) ──────────────────── */
private fun DrawScope.drawKnob(b: TRect, look: Look.Knob, p: TetradPalette, t: TetradTexter, pressed: Boolean) {
    if (look.focused || pressed) {
        drawRect(p.panel.mix(p.text, 12), topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
            size = Size(b.w.toFloat(), b.h.toFloat()))
    }
    drawFitted(look.label, b.x + 10, b.right - 10, b.y + 20, BODY, p.text, t, Align.Left)

    if (look.switchCell) {
        drawSwitch(TRect(b.x + 16, b.y + 38, b.w - 32, 52), look.pos >= 0.5f, p, t)
        return
    }
    if (look.dropdownCell != null) {
        drawKnobDropdown(b, look.dropdownCell, p, t, pressed)
        return
    }
    val dialCx = b.right - 41.5f
    val dialCy = b.y + 71.5f
    drawArc(p.rowSelected, startAngle = 135f, sweepAngle = 270f, useCenter = false,
        topLeft = Offset(dialCx - 30.5f, dialCy - 30.5f), size = Size(61f, 61f),
        style = Stroke(4f, cap = StrokeCap.Butt))
    val arcColor = if (look.disabled) p.rowSelected.mix(look.color, 112) else look.color
    val start: Float; val sweep: Float
    if (look.centered) {
        start = min(270f, 270f * look.pos); sweep = abs(270f * look.pos - 270f)
    } else {
        start = 135f; sweep = 270f * look.pos.coerceIn(0f, 1f)
    }
    if (sweep > 0.5f) drawArc(arcColor, startAngle = start, sweepAngle = sweep, useCenter = false,
        topLeft = Offset(dialCx - 32.5f, dialCy - 32.5f), size = Size(65f, 65f),
        style = Stroke(4f, cap = StrokeCap.Butt))
    drawCircle(if (look.disabled) p.rowSelected.mix(p.canvas, 64) else p.canvas, 24.5f, Offset(dialCx, dialCy))
    drawCircle(p.rowSelected, 21.5f, Offset(dialCx, dialCy))
    val ang = (135.0 + 270.0 * look.pos) * kotlin.math.PI / 180.0
    drawLine(p.text,
        Offset(dialCx + 10f * cos(ang).toFloat(), dialCy + 10f * sin(ang).toFloat()),
        Offset(dialCx + 24f * cos(ang).toFloat(), dialCy + 24f * sin(ang).toFloat()),
        3f, StrokeCap.Round)
    val tl = t.layout(look.value, BODY)
    val unit = look.unit ?: ""
    val unitW = if (unit.isNotEmpty()) t.width(unit, CAPTION) + 4f else 0f
    val maxX = dialCx - 34f
    val vx = if (b.x + 12f + tl.size.width + unitW > maxX) maxX - tl.size.width - unitW else b.x + 12f
    drawText(tl, color = p.text, topLeft = Offset(vx, b.y + 88f - tl.size.height * 0.8f))
    if (unitW > 0) {
        val ut = t.layout(unit, CAPTION)
        drawText(ut, color = p.muted, topLeft = Offset(vx + tl.size.width + 4f, b.y + 88f - ut.size.height * 0.8f))
    }
    if (look.sceneMark) drawSceneMark(b.x + 10, b.y + 36, p, t)
}

private fun DrawScope.drawKnobDropdown(b: TRect, value: String, p: TetradPalette, t: TetradTexter, pressed: Boolean) {
    val field = TRect(b.x + 10, b.bottom - 48, b.w - 20, 36)
    drawRoundRect(if (pressed) p.background.mix(p.text, 30) else p.background,
        topLeft = Offset(field.x.toFloat(), field.y.toFloat()),
        size = Size(field.w.toFloat(), field.h.toFloat()), cornerRadius = CornerRadius(4f))
    drawFitted(value, field.x + 8, field.right - 26, field.cy.toInt(), MEDIUM, p.text, t, Align.Left)
    val tri = Path().apply {
        moveTo(field.right - 24f, field.cy - 3.5f); lineTo(field.right - 12f, field.cy - 3.5f)
        lineTo(field.right - 18f, field.cy + 3.5f); close()
    }
    drawPath(tri, p.text)
}

private fun DrawScope.drawSceneMark(x: Int, y: Int, p: TetradPalette, t: TetradTexter) {
    val letters = listOf("A", "B", "C", "D")
    for (i in 0 until 4) {
        val sx = x + (i % 2) * 13; val sy = y + (i / 2) * 13
        drawRoundRect(p.text, topLeft = Offset(sx.toFloat(), sy.toFloat()),
            size = Size(11f, 11f), cornerRadius = CornerRadius(1f))
        val tl = t.layout(letters[i], SMALL_BOLD)
        drawText(tl, color = p.panel, topLeft = Offset(sx + 5.5f - tl.size.width / 2f, sy + 5.5f - tl.size.height / 2f))
    }
}

/* ── Looper action tile (Look::ActionTile) ────────────────────────── */
private fun DrawScope.drawActionTile(b: TRect, look: Look.ActionTile, p: TetradPalette, t: TetradTexter, pressed: Boolean) {
    val fill = when {
        pressed -> p.surface
        look.active -> look.hue.mix(p.canvas, 150)
        else -> p.panel
    }
    drawRoundRect(fill, topLeft = Offset(b.x.toFloat(), b.y.toFloat()),
        size = Size(b.w.toFloat(), b.h.toFloat()), cornerRadius = CornerRadius(8f))
    drawFitted(look.title, b.x + 10, b.right - 50, b.y + 16, BODY, p.text, t, Align.Left)
    val lt = t.layout(look.letter.toString(), TetradFont(40, FontWeight.Normal))
    drawText(lt, color = p.text, topLeft = Offset(b.right - 14f - lt.size.width, b.y + 41f - lt.size.height * 0.8f))
    val cx = b.cx; val cy = b.y + 57f
    if (look.markIcon != null) {
        icon(look.markIcon, cx - 20f, cy - 20f, 40, p.text)
    } else if (look.markText != null) {
        val mt = t.layout(look.markText!!, TetradFont(40, FontWeight.Bold))
        drawText(mt, color = p.text, topLeft = Offset(cx - mt.size.width / 2f, cy + 15f - mt.size.height * 0.8f))
    }
}
