/* TetradScreens.kt — the Tetrad Grid, docked block editor, model picker and
   Gig View, ported screen-by-screen from tetrad-ui screens/grid.rs, picker.rs,
   gig.rs. Virtual canvas 800×480. */
package com.scriptura.metropulse.tetrad

import androidx.compose.ui.graphics.Color
import com.scriptura.metropulse.rig.*

/* grid geometry (grid.rs constants) */
val ROW_Y = intArrayOf(8, 102, 196, 290)
const val ROW_HEIGHT = 86
/* v1.39.1: the 8 chain slots stretch between the in/out ports — the old
   fixed 66..666 column table left a dead strip of canvas between the last
   slot and the right-hand port whenever the stage widened past 800.
   pitch = (T_WIDTH - 58 - 66 - SLOT) / 7 reproduces the classic 800-canvas
   columns within a pixel (86 px pitch) and grows with the canvas. */
val SLOT_X: IntArray
    get() {
        val pitch = (T_WIDTH - 58 - 66 - SLOT).toFloat() / 7f
        return IntArray(8) { i -> 66 + (i * pitch).toInt() }
    }
const val SLOT = 70
const val PORT_LEFT_X = 8
/* right port hugs the RIGHT edge of the (possibly widened) canvas */
val PORT_RIGHT_X get() = RX(50)
const val PORT_W = 44
const val PORT_H = 76
const val PANEL_TOP = 196
val TITLE_STEPS = intArrayOf(70, 63, 56, 50, 45, 40, 36, 32)
/* scene popover anchored to the right edge (was x 454 of the 800 canvas) */
val SCENE_MENU_RECT get() = TRect(RX(346), 44, 232, 416)

data class SlotRef(val lane: Int, val col: Int)

private const val TETRAD_VERSION = "Tetrad 0.1.3"

/* ── Grid screen ───────────────────────────────────────────────────── */
fun buildGrid(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.canvas, 0f))

    val gridBottom = if (m.editorOpen) PANEL_TOP else T_HEIGHT
    buildGridHeader(m, l, p)
    buildChain(m, l, p, gridBottom)
    l.text(TRect(0, T_HEIGHT - 13, T_WIDTH, 13), TETRAD_VERSION, CAPTION, p.faint, Align.Center)

    if (m.sceneMenuOpen) buildSceneMenu(m, l, p)
}

private fun slotBounds(row: Int, col: Int, top: Int) =
    TRect(SLOT_X[col], top + ROW_Y[row], SLOT, SLOT)

private fun presetSlotLabel(m: TetradModel): Pair<String, Color> {
    val idx = m.presets.indexOfFirst { it.id == m.preset.id }
    val bank = if (idx >= 0) idx / 8 + 1 else 1
    val letterIdx = if (idx >= 0) idx % 8 else 0
    return "$bank${'A' + letterIdx}" to SLOT_COLOURS[letterIdx]
}

private fun buildGridHeader(m: TetradModel, l: TetradLayout, p: TetradPalette) {
    /* ── header icon buttons (44×44 at y 2): undo, scenes, save, menu ──
       right-anchored so the widened canvas keeps them flush right */
    l.control(TRect(RX(57), 2, 44, 44), "Menu", Look.IconButton(TIcon.More, p.surface)) {
        m.mainMenuScroll = 0f
        m.mainMenu = true
    }
    l.control(TRect(RX(107), 2, 44, 44), "Save", Look.IconButton(TIcon.Save, p.surface)) {
        m.keyboard = TKeyboard("Save Preset", m.preset.title, 40) { name ->
            m.keyboard = null
            m.saveAs(name, null)
        }
        m.keyboardPurpose = "save"
    }
    l.control(TRect(RX(154), 2, 44, 44), "Scenes", Look.IconButton(TIcon.ModeScene, p.surface)) {
        m.sceneMenuOpen = !m.sceneMenuOpen
    }
    // scene badge
    l.push(TRect(RX(144), 12, 24, 24), "${'A' + m.selectedScene}",
        Look.Panel(if (m.sceneMenuOpen) p.faint else p.warning, 4f))
    l.control(TRect(RX(202), 2, 44, 44), "Undo", Look.IconButton(TIcon.Undo, p.surface)) {
        m.showToast("Edit history is kept per block — remove or re-add blocks to revert")
    }

    // ── preset title ──
    val (slotLabel, slotColor) = presetSlotLabel(m)
    val left = RX(202)
    l.control(TRect(8, 8, left - 8, 80), "Title", Look.Bar(Color.Transparent, 0f)) {
        m.navigate(TScreen.PRESETS)
    }
    val nameText = m.preset.title + if (m.dirty) " *" else ""
    var size = 70
    val tlMax = left - 8 - 8
    for (step in TITLE_STEPS) {
        size = step
        val test = slotLabel + "  " + nameText
        // approximate width check: 70px title, each step ~0.9x
        val w = estimateTitleWidth(test, step)
        if (w <= tlMax) break
    }
    drawTitle(l, m, 12, 17, slotLabel, slotColor, nameText, size, p)

    // ── mode row (PRESET / SCENE / STOMP) ──
    val stageMode = m.preset.stageMode
    val modeLabel = stageMode.label
    val modeIcon = when (stageMode) {
        RigStageMode.PRESET -> TIcon.ModePreset
        RigStageMode.SCENE -> TIcon.ModeScene
        else -> TIcon.Footswitch
    }
    l.control(TRect(RX(200), 52, 192, 40), "Mode", Look.Bar(Color.Transparent, 0f)) {
        m.cycleStageMode()
    }
    l.push(TRect(RX(200), 52, 192, 40), modeLabel, Look.Text(TetradFont(22, androidx.compose.ui.text.font.FontWeight.Bold),
        p.text, Align.Right).let { it })
    // glyph before the label
    val labelW = estimateTextWidth(modeLabel, 22)
    l.push(TRect(RX(200) + 192 - 26 - labelW.toInt() - 36, 60, 24, 24), modeLabel, Look.Glyph(modeIcon, 24, p.text))
}

private fun drawTitle(l: TetradLayout, m: TetradModel, x: Int, y: Int, slotLabel: String,
                      slotColor: Color, name: String, size: Int, p: TetradPalette) {
    // bank number white, slot letter coloured, name white
    val numTl = slotLabel.takeWhile { it.isDigit() }
    val letter = slotLabel.drop(numTl.length)
    val numW = estimateTextWidth(numTl, size)
    l.push(TRect(x, y, numW.toInt(), 80), numTl, Look.Text(TetradFont(size, androidx.compose.ui.text.font.FontWeight.Bold), p.text, Align.Left))
    val letterW = estimateTextWidth(letter, size)
    l.push(TRect(x + numW.toInt() + 4, y, letterW.toInt(), 80), letter, Look.Text(TetradFont(size, androidx.compose.ui.text.font.FontWeight.Bold), slotColor, Align.Left))
    val nameX = x + numW.toInt() + letterW.toInt() + 4 + (if (numTl.isEmpty()) 0 else 15)
    l.push(TRect(nameX, y, T_WIDTH - nameX - 8, 80), name,
        Look.Text(TetradFont(size, androidx.compose.ui.text.font.FontWeight.Bold), p.text, Align.Left))
}

/* rough width estimate: Plex Sans caps ≈ 0.62×size per char */
fun estimateTextWidth(text: String, size: Int): Float = text.length * size * 0.62f

private fun estimateTitleWidth(text: String, size: Int): Float = estimateTextWidth(text, size)

/* ── chain region ──────────────────────────────────────────────────── */
private fun buildChain(m: TetradModel, l: TetradLayout, p: TetradPalette, bottom: Int) {
    val top = HEADER
    val viewport = TRect(0, top, T_WIDTH, bottom - top)
    val rowCenter = { row: Int -> top + ROW_Y[row] + 43 }

    // cable lines (2 px), cut at occupied non-bypassed slots
    for (row in 0 until 4) {
        val hasBlocks = (0 until 8).any { m.slotAt(row, it) != null }
        if (!hasBlocks) continue
        val cy = rowCenter(row).toFloat()
        var x0 = PORT_LEFT_X + PORT_W + 2f
        for (i in 0 until 8) {
            val slot = m.slotAt(row, i)
            val b = slotBounds(row, i, top)
            val cut = slot != null && !slot.bypassed
            if (cut) {
                if (x0 < b.x - 3f) {
                    l.push(TRect(x0.toInt(), cy.toInt() - 1, (b.x - 3f - x0).toInt(), 2), "", Look.Bar(p.cable, 0f))
                }
                x0 = b.x + SLOT + 3f
            }
        }
        if (x0 < PORT_RIGHT_X - 2f) {
            l.push(TRect(x0.toInt(), cy.toInt() - 1, (PORT_RIGHT_X - 2f - x0).toInt(), 2), "", Look.Bar(p.cable, 0f))
        }
    }

    // port tiles + add-slot "+" tiles per row
    val portLabels = listOf(
        "In 1" to "Multi Out", "Prev. Row" to "Out 1/2", "In 2" to "Out 3/4", "In 2" to "Out 3/4"
    )
    for (row in 0 until 4) {
        val hasBlocks = (0 until 8).any { m.slotAt(row, it) != null }
        val cy = rowCenter(row)
        val portY = cy - 38
        if (hasBlocks) {
            val (pl, pr) = portLabels[row]
            l.push(TRect(PORT_LEFT_X, portY, PORT_W, PORT_H), pl, Look.Port(pl, faded = false, clip = false, pressed = false))
            l.push(TRect(PORT_RIGHT_X, portY, PORT_W, PORT_H), pr, Look.Port(pr, faded = false, clip = false, pressed = false))
        } else {
            l.control(TRect(PORT_LEFT_X, portY, PORT_W, PORT_H), "+", Look.Port("", false, false, false)) {}
            l.control(TRect(PORT_RIGHT_X, portY, PORT_W, PORT_H), "+", Look.Port("", false, false, false)) {}
        }
        // slots
        for (col in 0 until 8) {
            val b = slotBounds(row, col, top)
            val slot = m.slotAt(row, col)
            val ref = SlotRef(row, col)
            if (slot == null) {
                l.control(b, "Add", Look.Block(null, p.canvas, null, null, false, false, false, false),
                    onTap = { m.selectSlotOrPicker(row, col) },
                    onLongPress = { m.openPicker(row, col, false) },
                    tag = ref)
            } else {
                val def = RigCatalog.byId(slot.moduleId)
                val hue = def?.let { blockHue(it) }
                val selected = m.selectedSlot == row to col
                val ghostDrag = m.blockDrag?.first == row to col
                l.control(b, def?.name ?: "", Look.Block(hue, p.canvas, def?.let { blockIcon(it) },
                    if (def?.params?.isEmpty() == true) def.badge else null,
                    slot.bypassed, selected, ghostDrag, false),
                    onTap = {
                        if (m.selectedSlot == row to col) m.openPicker(row, col, true)
                        else m.selectSlot(row, col)
                    },
                    tag = ref)
            }
        }
    }

    // bypassed blocks: cable drawn over their tile
    for (row in 0 until 4) {
        val cy = rowCenter(row).toFloat()
        for (col in 0 until 8) {
            val slot = m.slotAt(row, col)
            if (slot?.bypassed == true) {
                val b = slotBounds(row, col, top)
                l.push(TRect(b.x, cy.toInt() - 1, SLOT, 2), "", Look.Bar(p.cable, 0f))
            }
        }
    }

    // block drag ghost
    m.blockDrag?.let { (origin, off) ->
        val (lane, col) = origin
        val slot = m.slotAt(lane, col) ?: return
        val def = RigCatalog.byId(slot.moduleId) ?: return
        val b = slotBounds(lane, col, top)
        val gx = (b.x + off.first).toInt()
        val gy = (b.y + off.second).toInt()
        l.push(TRect(gx, gy, SLOT, SLOT), def.name,
            Look.Block(blockHue(def), p.canvas, blockIcon(def), null,
                false, false, true, false))
    }
}

/* ── docked block editor panel (parameter_panel) ───────────────────── */
fun buildEditorPanel(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val (lane, col) = m.selectedSlot ?: return
    val slot = m.slotAt(lane, col) ?: return
    val def = RigCatalog.byId(slot.moduleId) ?: return
    val hue = blockHue(def)

    l.push(TRect(0, PANEL_TOP, T_WIDTH, T_HEIGHT - PANEL_TOP), "", Look.Bar(p.background, 0f))
    val header = PANEL_TOP + 8

    /* right-anchored header controls (scene stepper, bypass, close) — the
       widened canvas keeps them flush right with the same spacing */
    val sceneX = RX(298)
    val bypassX = RX(148)
    val closeX = RX(74)

    // ⋮ menu
    l.control(TRect(8, header, 44, 44), "Menu", Look.IconButton(TIcon.More, TAB_IDLE)) {
        m.rowMenu = 0 to def.name
    }
    // name box
    val nameRight = if (def.params.isNotEmpty()) sceneX - 80 else sceneX - 8
    l.push(TRect(60, header, nameRight - 60, 44), "", Look.Bar(Color.Transparent, 0f))
    l.text(TRect(60, header + 1, nameRight - 60, 18), def.category.name.uppercase(), CAPTION, p.muted)
    l.control(TRect(60, header + 20, nameRight - 60, 26), "Name", Look.Bar(Color.Transparent, 0f)) {
        m.openPicker(lane, col, true)
    }
    l.push(TRect(60, header + 20, nameRight - 60, 26), def.name, Look.Text(LARGE, hue, Align.Left))

    // scene selector
    l.push(TRect(sceneX, header, 132, 44), "", Look.Panel(TAB_IDLE, 8f))
    l.control(TRect(sceneX + 4, header, 40, 44), "Prev", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene((m.selectedScene + 7) % 8)
    }
    l.push(TRect((sceneX + 12f).toInt(), (header + 16f).toInt(), 16, 16), "", Look.Glyph(TIcon.StepBack, 16, p.text))
    l.push(TRect(sceneX + 54, header + 10, 24, 24), "${'A' + m.selectedScene}",
        Look.Panel(p.warning, 5f))
    l.text(TRect(sceneX + 54, header + 10, 24, 24), "${'A' + m.selectedScene}", MEDIUM_BOLD, p.onAccent, Align.Center)
    l.control(TRect(sceneX + 92, header, 40, 44), "Next", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene((m.selectedScene + 1) % 8)
    }
    l.push(TRect((sceneX + 100f).toInt(), (header + 16f).toInt(), 16, 16), "", Look.Glyph(TIcon.StepForward, 16, p.text))

    // bypass
    l.control(TRect(bypassX, header, 66, 44), "Bypass", Look.Bar(TAB_IDLE, 8f)) {
        m.toggleBypass(lane, col)
    }
    if (slot.bypassed) {
        drawBypassedGlyph(l, bypassX + 33 - 12, header + 22 - 12, hue, p)
    } else {
        l.push(TRect((bypassX + 33f - 12f).toInt(), (header + 22f - 12f).toInt(), 24, 24), "", Look.Glyph(TIcon.Power, 24, p.text))
    }

    // ✓ close
    l.control(TRect(closeX, header, 66, 44), "Close", Look.IconButton(TIcon.Check, p.panel)) {
        m.closeEditor()
    }

    // parameter card — full width of the widened canvas
    val cardTop = header + 52
    val card = TRect(8, cardTop, T_WIDTH - 16, T_HEIGHT - 8 - cardTop)
    val specs = def.params
    if (specs.isEmpty()) {
        l.push(card, "", Look.Panel(CARD_GREY, 8f))
        l.text(card, "No editable parameters", BODY, p.faint, Align.Center)
        return
    }
    /* v1.39.3 — 31 catalog modules (incl. the .nam capture host) carry 12
       params and the old card hard-capped at 2 rows × 5 = 10 knobs: their
       last knobs (e.g. TILT/MIX on neural captures) were invisible and
       untunable. The card now renders EVERY param row and SCROLLS when the
       rows exceed the available height, exactly like the menus do. */
    val rows = ((specs.size + 4) / 5).coerceIn(1, 4)
    val contentH = rows * 109 - 2
    val viewH = minOf(contentH, card.h)
    val viewport = TRect(card.x, card.y, card.w, viewH)
    l.push(viewport, "", Look.Panel(CARD_GREY, 8f))
    if (contentH > card.h) {
        l.scrollers.add(TScroller(viewport) { dy ->
            m.editorParamScroll = (m.editorParamScroll + dy)
                .coerceIn(0f, (contentH - card.h).toFloat())
        })
    }
    val sc = m.editorParamScroll.toInt()
    /* five columns stretch to the full (widened) card instead of a fixed
       157 px pitch — knobs keep their internal geometry (dial anchored to
       each cell's right edge) and the row spans edge to edge */
    val colW = card.w / 5
    val n = specs.size
    // dividers (clipped to the viewport)
    for (i in 0 until n) {
        val colIdx = i % 5
        val rowIdx = i / 5
        if (colIdx > 0) {
            val d = TRect(card.x + colIdx * colW - 1, card.y + rowIdx * 109 + 15 - sc, 1, 78)
            if (d.intersect(viewport) != null) l.push(d, "", Look.Bar(p.divider, 0f))
        }
    }
    for (i in 0 until n) {
        val colIdx = i % 5
        val rowIdx = i / 5
        val cell = TRect(card.x + colIdx * colW, card.y + rowIdx * 109 - sc, colW - 1, 107)
        if (cell.intersect(viewport) == null) continue
        val spec = specs[i]
        val pos = m.paramPos(lane, col, spec)
        val value = m.paramValue(lane, col, spec)
        val focused = m.focusedKnob == i
        l.control(cell, "Param ${spec.key}", Look.Knob(
            label = spec.label.uppercase(),
            value = formatSpec(spec, value),
            unit = spec.unit,
            color = hue,
            pos = pos,
            centered = spec.min < 0f,
            focused = focused,
            disabled = false,
            sceneMark = false,
        ),
            onTap = { m.focusedKnob = if (focused) -1 else i },
            /* v1.39 knob fix — "increases or decreases the knobs it doesn't
             * work": the old closure captured `pos` from THIS layout build,
             * so every move event during a drag reset the parameter to
             * startPos + perEventDelta and the knob never accumulated. The
             * current position is now re-read from the live rig state for
             * every event, so consecutive deltas stack like any normal knob. */
            onDrag = { dx, dy ->
                val cur = m.paramPos(lane, col, spec)
                val newPos = (cur + (dx - dy) / 160f).coerceIn(0f, 1f)
                m.adjustParam(lane, col, spec, newPos)
            },
            dragLock = true,
            tag = ParamRef(lane, col, spec, value))
        // numeric entry on the value text
        l.control(TRect(cell.x + 4, cell.y + 58, 81, 36), "Value", Look.Bar(Color.Transparent, 0f)) {
            val decimals = if (spec.unit == "Hz" || spec.unit == "ms") 0 else 1
            m.numeric = TNumeric(spec.label.uppercase(), spec.min, spec.max, decimals, spec.unit, value) { v ->
                m.numeric = null
                m.rig.setParam(lane, col, spec.key, v.coerceIn(spec.min, spec.max))
                m.dirty = true
            }
        }
    }
}

data class ParamRef(val lane: Int, val col: Int, val spec: com.scriptura.metropulse.rig.ParamSpec, val start: Float)

private fun drawBypassedGlyph(l: TetradLayout, x: Int, y: Int, hue: Color, p: TetradPalette) {
    l.push(TRect(x + 3, y + 3, 18, 18), "", Look.Panel(hue, 4f))
    l.push(TRect(x + 5, y + 5, 14, 14), "", Look.Panel(TAB_IDLE, 2f))
    l.push(TRect(x + 3, y + 10, 18, 4), "", Look.Bar(TAB_IDLE, 0f))
    l.push(TRect(x, y + 11, 24, 2), "", Look.Bar(p.text, 0f))
}

/* ── scene dropdown (grid header popover) ──────────────────────────── */
private fun buildSceneMenu(m: TetradModel, l: TetradLayout, p: TetradPalette) {
    // v1.39.3: tap outside the panel now closes the menu (dismiss wired into
    // the popover bands; also cancels a pending scene-copy arm)
    l.popover(SCENE_MENU_RECT) {
        m.sceneMenuOpen = false
        m.sceneMenuCopy = false
    }
    val title = if (m.sceneMenuCopy) "Copy Scene ${'A' + m.selectedScene} into" else "Scenes"
    l.push(SCENE_MENU_RECT, "", Look.Panel(SCENE_MENU_FILL, 10f))
    for (i in 0 until 8) {
        val row = TRect(SCENE_MENU_RECT.x, SCENE_MENU_RECT.y + i * 52, SCENE_MENU_RECT.w, 52)
        val active = !m.sceneMenuCopy && i == m.selectedScene
        if (active) l.push(row, "", Look.Bar(p.canvas.mix(p.panel, 55), 0f))
        l.push(TRect(row.x + 16, row.y + 14, 24, 24), "${'A' + i}", Look.Panel(p.warning, 4f))
        l.text(TRect(row.x + 16, row.y + 14, 24, 24), "${'A' + i}",
            TetradFont(23, androidx.compose.ui.text.font.FontWeight.Medium), p.onAccent, Align.Center)
        l.control(TRect(row.x + 48, row.y, row.w - 48, 52), m.scenes[i].name, Look.Bar(Color.Transparent, 0f)) {
            if (m.sceneMenuCopy) {
                m.sceneMenuOpen = false
                m.sceneMenuCopy = false
                m.copySceneTo(m.selectedScene, i)
            } else {
                m.sceneMenuOpen = false
                m.selectScene(i)
            }
        }
        l.text(TRect(row.x + 48, row.y + 1, row.w - 56, 50), m.scenes[i].name,
            BODY, if (active) p.accent else p.text, Align.Left)
    }
}

/* ── model picker drawer ───────────────────────────────────────────── */
private const val DRAWER_W = 400
private const val CATEGORY_ROW = 78
private const val RAIL_W = 100
private const val MODEL_ROW = 60

fun buildPicker(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val drawerX = if (m.pickerCategory == null) T_WIDTH - DRAWER_W else 0
    val drawer = TRect(drawerX, 0, DRAWER_W, T_HEIGHT)

    l.veil(GREY_VEIL, GREY_VEIL_ALPHA)
    // rebuild grid behind (simplified: darken + drawer); content behind stays from grid build order
    if (m.pickerCategory == null) {
        // step 1: categories (scrollable)
        val categories = RigCategoryGroup.PICKER_ORDER
        val contentH = categories.size * CATEGORY_ROW + CATEGORY_ROW + 12
        l.scrollers.add(TScroller(drawer) { dy ->
            m.pickerCatScroll = (m.pickerCatScroll + dy).coerceIn(0f, (contentH - T_HEIGHT).toFloat().coerceAtLeast(0f))
        })
        val clip = drawer
        var y = drawer.y + 6 - m.pickerCatScroll.toInt()
        for (cat in categories) {
            val row = TRect(drawer.x, y, drawer.w, CATEGORY_ROW)
            if (row.intersect(clip) != null) {
                val hue = Color(cat.colorHex)
                l.control(row, cat.name, Look.Bar(Color.Transparent, 0f)) { m.pickerCategory = cat }
                l.push(TRect(row.x + 18, row.y + 7, 64, 64), "", Look.Panel(hue, 10f))
                l.push(TRect(row.x + 20, row.y + 9, 60, 60), "", Look.Panel(hue.mix(p.canvas, 60), 8f))
                l.push(TRect(row.x + 18, row.y + 7, 64, 64), "", Look.Glyph(blockIconForCategory(cat), 40, p.text))
                l.text(TRect(row.x + 102, row.y, 280, CATEGORY_ROW), categoryName(cat), BODY, p.text, Align.Left)
            }
            y += CATEGORY_ROW
        }
        // search row
        val row = TRect(drawer.x, y, drawer.w, CATEGORY_ROW)
        if (row.intersect(clip) != null) {
            l.control(row, "Search", Look.Bar(Color.Transparent, 0f)) {
                m.keyboard = TKeyboard("Search Models", "", 40) { q ->
                    m.keyboard = null
                    m.pickerQuery = q
                    m.pickerCategory = RigCategoryGroup.DYNAMICS_EQ // pseudo-category drives the search list
                    m.searchMode = true
                }
            }
            l.push(TRect(row.x + 18, row.y + 7, 64, 64), "", Look.IconButton(TIcon.Search, p.surface))
            l.text(TRect(row.x + 102, row.y, 280, CATEGORY_ROW), "Search", BODY,
                if (m.searchMode) p.accent else p.text, Align.Left)
        }
    } else {
        // step 2: rail + models
        // v1.39.1 — "all models are not showing": the rail stacked 9 categories
        // × 78 px = 702 px on a 480-px canvas with NO scroller — the bottom
        // three categories (Reverb tail, Pitch/Synth, Utility) were drawn past
        // the bottom edge and could never be opened. The rail now scrolls,
        // same mechanism as the category drawer in step 1.
        val rail = TRect(0, 0, RAIL_W, T_HEIGHT)
        l.push(rail, "", Look.Bar(p.surface, 0f))
        val categories = RigCategoryGroup.PICKER_ORDER
        val railContentH = categories.size * 78 + 12
        val railViewport = TRect(0, 0, RAIL_W, T_HEIGHT)
        l.scrollers.add(TScroller(railViewport) { dy ->
            m.pickerRailScroll = (m.pickerRailScroll + dy)
                .coerceIn(0f, (railContentH - T_HEIGHT).toFloat().coerceAtLeast(0f))
        })
        var ry = 6 - m.pickerRailScroll.toInt()
        for (cat in categories) {
            val rowH = 78
            val row = TRect(0, ry, RAIL_W, rowH)
            if (row.intersect(railViewport) != null) {
                val active = cat == m.pickerCategory && !m.searchMode
                if (active) l.push(row, "", Look.Bar(p.canvas.mix(p.panel, 55), 0f))
                l.push(TRect(row.x + 18, row.y + 7, 64, 64), "", Look.Panel(Color(cat.colorHex), 10f))
                l.push(TRect(row.x + 18, row.y + 7, 64, 64), "", Look.Glyph(blockIconForCategory(cat), 40, p.text))
                l.control(row, cat.name, Look.Bar(Color.Transparent, 0f)) {
                    m.pickerCategory = cat
                    m.searchMode = false
                    m.pickerModelScroll = 0f
                }
            }
            ry += rowH
        }
        // device list (scrollable) — full canvas height (was a fixed 420 that
        // stranded the bottom of taller canvases)
        val list = TRect(104, 60, 296, T_HEIGHT - 60)
        l.push(list, "", Look.Bar(p.panel, 0f))
        val title = if (m.searchMode) "SEARCH" else categoryName(m.pickerCategory!!)
        l.push(TRect(104, 8, 236, 44), title, Look.Panel(p.panel, 8f))
        l.text(TRect(104, 8, 236, 44), title, BODY, p.text, Align.Center)
        l.control(TRect(348, 8, 44, 44), "Clear", Look.IconButton(TIcon.Close, p.surface)) {
            m.pickerCategory = null; m.searchMode = false; m.pickerQuery = ""
        }
        val cat = m.pickerCategory!!
        var models = if (m.searchMode) {
            RigCatalog.all.filter { it.name.contains(m.pickerQuery, ignoreCase = true) }
        } else RigCatalog.byCategory(cat)
        models = models.sortedBy { it.name }
        val contentH = models.size * MODEL_ROW + 12
        l.scrollers.add(TScroller(list) { dy ->
            m.pickerModelScroll = (m.pickerModelScroll + dy).coerceIn(0f, (contentH - list.h).toFloat().coerceAtLeast(0f))
        })
        var y = list.y + 6 - m.pickerModelScroll.toInt()
        if (models.isEmpty()) {
            l.text(list, "No models found", BODY, p.faint, Align.Center)
        }
        for (def in models) {
            val row = TRect(list.x, y, list.w, MODEL_ROW)
            if (row.intersect(list) != null) {
                val hue = blockHue(def)
                l.control(row, def.name, Look.Bar(Color.Transparent, 0f)) { m.pickModule(def.moduleId) }
                l.push(TRect(row.x + 12, row.cy.toInt() - 16, 32, 32), "", Look.Panel(hue, 6f))
                l.push(TRect(row.x + 12, row.cy.toInt() - 16, 32, 32), "", Look.Glyph(blockIcon(def), 24, p.text))
                l.text(TRect(row.x + 56, row.y, list.w - 64, MODEL_ROW), def.name, BODY, p.text, Align.Left)
            }
            y += MODEL_ROW
        }
    }
    // close tap-zones OUTSIDE the drawer only (v1.39 fix — "non of these
    // options are working and cannot choose anything no cabs, no amps or any
    // effects"): the old fullscreen Dismiss control sat TOPMOST over the
    // whole stage and hit() returns the topmost item, so EVERY tap on a
    // category or model row landed on Dismiss and just closed the picker.
    // The drawer interior is now untouchable-by-dismiss; only the area left
    // / right of it closes, exactly like the popover() bands.
    if (m.pickerCategory == null) {
        l.control(TRect(0, 0, drawer.x, T_HEIGHT), "Dismiss", Look.Bar(Color.Transparent, 0f)) {
            m.closePicker()
        }
    } else {
        l.control(TRect(DRAWER_W, 0, (T_WIDTH - DRAWER_W).coerceAtLeast(1), T_HEIGHT), "Dismiss",
            Look.Bar(Color.Transparent, 0f)) {
            m.closePicker()
        }
    }
}

/* ── Gig View ──────────────────────────────────────────────────────── */
const val TILE_W = 190
const val TILE_H = 194

fun buildGig(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.background, 0f))

    // header
    val (slotLabel, slotColor) = presetSlotLabel(m)
    val modeRight = RX(232)
    val titleRight = modeRight - 8
    val titleW = titleRight - 28
    val title = "$slotLabel ${m.preset.title}${if (m.dirty) " *" else ""}"
    var f = TetradFont(32, androidx.compose.ui.text.font.FontWeight.Bold)
    while (estimateTextWidth(title, f.size) > titleW && f.size > 18) f = TetradFont(f.size - 2, f.weight)
    l.push(TRect(16, 8, titleW, 44), title, Look.Text(f, p.text, Align.Left))
    // slot letter colour overlay is inside the text (same-to-same simplified to white)

    // mode button
    val modeLabel = when (m.preset.stageMode) {
        RigStageMode.PRESET -> "PRESET"
        RigStageMode.SCENE -> "SCENE"
        RigStageMode.STOMP -> "STOMP"
        RigStageMode.HYBRID -> "HYB"
    }
    l.control(TRect(RX(232), 8, 66, 44), "Mode", Look.Bar(p.panel, 8f)) {
        m.cycleStageMode()
    }
    l.text(TRect(RX(232), 8, 66, 44), modeLabel, SMALL_BOLD, p.text, Align.Center)

    // scene badge
    l.control(TRect(RX(158), 8, 44, 44), "Scene", Look.Bar(Color.Transparent, 0f)) { m.sceneMenuOpen = true }
    l.push(TRect(RX(148), 18, 24, 24), "", Look.Panel(p.warning, 4f))
    l.text(TRect(RX(148), 18, 24, 24), "${'A' + m.selectedScene}", SMALL_BOLD, p.onAccent, Align.Center)

    // ✓ close
    l.control(TRect(RX(106), 8, 98, 44), "Close", Look.IconButton(TIcon.Check, p.panel)) {
        m.navigate(TScreen.GRID)
    }

    // progress/tuner bar
    val note = noteFor(m.pitchHz, m.tunerRef)
    val inTune = note != null && kotlin.math.abs(note.second) <= 3f
    l.push(TRect(8, 60, T_WIDTH - 16, 8), "", Look.Bar(if (inTune) TUNER_IN else p.surface, 4f))
    if (note != null && !inTune) {
        val segW = 171
        val x = 8 + (((note.second.coerceIn(-50f, 50f) / 100f) + 0.5f) * (T_WIDTH - 16 - segW)).toInt()
        l.push(TRect(x, 60, segW, 8), "", Look.Bar(p.text, 4f))
    }

    // 4×2 tiles — spread across the full (widened) canvas: at 800 wide the
    // pitch is exactly the classic 198
    val stomps = stompAssignments(m.preset)
    val tilePitch = (T_WIDTH - 16 - TILE_W) / 3
    for (i in 0 until 8) {
        val tx = 8 + (i % 4) * tilePitch
        val ty = 76 + (i / 4) * 202
        val tile = TRect(tx, ty, TILE_W, TILE_H)
        when (m.preset.stageMode) {
            RigStageMode.STOMP, RigStageMode.HYBRID -> buildStompTile(m, l, p, tile, i, stomps)
            RigStageMode.PRESET -> buildPresetTile(m, l, p, tile, i)
            else -> buildSceneTile(m, l, p, tile, i)
        }
    }
    if (m.sceneMenuOpen) buildSceneMenu(m, l, p)
}

private fun buildSceneTile(m: TetradModel, l: TetradLayout, p: TetradPalette, tile: TRect, i: Int) {
    val scene = m.scenes[i]
    val hue = SWATCHES[m.swatchIdx[i] % SWATCHES.size]
    val active = i == m.selectedScene
    l.push(tile, "", Look.Bar(if (active) hue else hue.mix(p.canvas, 214), 0f))
    // tool icons
    val marks = if (active) hue.mix(p.onAccent, 60) else p.muted
    l.control(TRect(tile.x + 8, tile.y + 4, 48, 44), "Edit", Look.Bar(Color.Transparent, 0f)) {
        m.openSceneDraft(i)
    }
    l.push(TRect((tile.x + 8f + 12f).toInt(), (tile.y + 4f + 14f).toInt(), 24, 24), "", Look.Glyph(TIcon.Edit, 24, marks))
    l.control(TRect(tile.x + 72, tile.y + 4, 48, 44), "Swap", Look.Bar(Color.Transparent, 0f)) {
        val from = m.selectedScene
        val scenes = m.scenes.toMutableList()
        val tmp = scenes[from]
        scenes[from] = scenes[i]
        scenes[i] = tmp
        m.rig.loadPreset(m.preset.copy(scenes = scenes))
        m.rig.recallScene(from)
        m.showToast("Scene ${'A' + from} swapped with ${'A' + i}")
    }
    l.push(TRect((tile.x + 72f + 12f).toInt(), (tile.y + 4f + 14f).toInt(), 24, 24), "", Look.Glyph(TIcon.Swap, 24, marks))
    l.control(TRect(tile.x + 136, tile.y + 4, 48, 44), "Copy", Look.Bar(Color.Transparent, 0f)) {
        m.copySceneTo(m.selectedScene, i)
    }
    l.push(TRect((tile.x + 136f + 12f).toInt(), (tile.y + 4f + 14f).toInt(), 24, 24), "", Look.Glyph(TIcon.Copy, 24, marks))
    // ghost letter
    val ghostColor = if (active) hue.mix(p.canvas, 40) else hue.mix(p.surface, 150)
    l.push(TRect(tile.x, tile.y + 40, TILE_W, 120), "${'A' + i}",
        Look.Text(TetradFont(96, androidx.compose.ui.text.font.FontWeight.Normal), ghostColor, Align.Center))
    // name
    l.control(TRect(tile.x, tile.y + 52, tile.w, tile.h - 52), "Scene", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene(i)
        if (m.screen != TScreen.GRID) m.navigate(TScreen.GRID)
    }
    l.push(TRect(tile.x + 10, tile.y + 100 - 24, tile.w - 20, 48), scene.name,
        Look.Text(XLARGE_BOLD, if (active) p.onAccent else p.text, Align.Center))
}

private fun buildStompTile(m: TetradModel, l: TetradLayout, p: TetradPalette, tile: TRect, i: Int,
                           stomps: List<Pair<Int, Int>>) {
    if (i >= stomps.size) {
        l.push(tile, "", Look.Bar(p.surface, 0f))
        l.text(tile, "-", XLARGE_BOLD, p.faint, Align.Center)
        return
    }
    val (lane, col) = stomps[i]
    val slot = m.slotAt(lane, col) ?: return
    val def = RigCatalog.byId(slot.moduleId) ?: return
    val hue = blockHue(def)
    val engaged = !slot.bypassed
    l.push(tile, "", Look.Bar(if (engaged) hue else hue.mix(p.surface, 228), 0f))
    // icon box
    val box = TRect(tile.x + 12, tile.y + 12, 70, 70)
    l.push(box, "", Look.Bar(if (engaged) p.canvas else hue.mix(p.canvas, 230), 14f))
    if (engaged) {
        l.push(box.inset(3, 3), "", Look.Panel(hue, 11f))
        l.push(box.inset(5, 5), "", Look.Panel(p.canvas, 9f))
    }
    l.push(TRect((box.cx - 16f).toInt(), (box.cy - 16f).toInt(), 32, 32), "", Look.Glyph(blockIcon(def), 32, p.text))
    // edit
    l.control(TRect(tile.x + 92, tile.y + 6, 48, 44), "Edit", Look.Bar(Color.Transparent, 0f)) {
        m.selectSlot(lane, col)
        m.navigate(TScreen.GRID)
    }
    l.push(TRect((tile.x + 92f + 12f).toInt(), (tile.y + 6f + 12f).toInt(), 24, 24), "", Look.Glyph(TIcon.Edit, 24, p.text))
    // letter
    l.text(TRect(tile.right - 48, tile.y + 8, 40, 48), "${'A' + i}",
        TetradFont(40, androidx.compose.ui.text.font.FontWeight.Normal),
        if (engaged) p.onAccent else p.text, Align.Right)
    // name + tap
    l.control(TRect(tile.x, tile.y + 52, tile.w, tile.h - 52), "Stomp", Look.Bar(Color.Transparent, 0f)) {
        m.toggleBypass(lane, col)
    }
    l.push(TRect(tile.x + 16, tile.bottom - 12 - 64, tile.w - 24, 64), def.name,
        Look.Text(XLARGE_BOLD, if (engaged) p.onAccent else p.text, Align.Left))
}

private fun buildPresetTile(m: TetradModel, l: TetradLayout, p: TetradPalette, tile: TRect, i: Int) {
    val idx = m.presetBank * 8 + i
    val entry = m.presets.getOrNull(idx)
    val current = entry?.id == m.preset.id
    l.push(tile, "", Look.Bar(if (current) p.accent else p.surface, 0f))
    val id = "${idx / 8 + 1}${'A' + idx % 8}"
    l.text(TRect(tile.x + 16, tile.y + 6, 120, 52), id.take(1), TetradFont(40, androidx.compose.ui.text.font.FontWeight.Normal),
        if (current) p.onAccent else p.text, Align.Left)
    l.text(TRect(tile.x + 16 + 22, tile.y + 6, 120, 52), id.drop(1), TetradFont(40, androidx.compose.ui.text.font.FontWeight.Normal),
        SLOT_COLOURS[i % 8], Align.Left)
    if (entry != null) {
        l.control(TRect(tile.x + 16, tile.y + 64, tile.w - 24, 124), "Preset", Look.Bar(Color.Transparent, 0f)) {
            m.loadPreset(entry)
        }
        l.push(TRect(tile.x + 16, tile.y + 64, tile.w - 24, 124), entry.title,
            Look.Text(XLARGE_BOLD, if (current) p.onAccent else p.text, Align.Left))
    } else {
        l.text(TRect(tile.x + 16, tile.y + 64, tile.w - 24, 124), "-", XLARGE_BOLD, p.faint, Align.Left)
    }
}
