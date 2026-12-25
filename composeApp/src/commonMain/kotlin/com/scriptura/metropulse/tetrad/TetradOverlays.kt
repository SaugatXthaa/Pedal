/* TetradOverlays.kt — ⋮ main menu, confirm dialogs, on-screen keyboard, numeric
   keypad, scene editor draft, save-as target grid, ported from tetrad-ui
   screens/overlay.rs, numeric.rs, state.rs. Virtual canvas 800×480. */
package com.scriptura.metropulse.tetrad

import androidx.compose.ui.graphics.Color

/* ── ⋮ main menu (overlay.rs) ──────────────────────────────────────── */
/* v1.39.1 — "all features, options … not showing … going out of display":
 * the old fixed 472×16 270×420 panel stacked 2 headers + 11 rows of 60 px
 * = 748 px of content on a 480-px canvas — the bottom five rows (Delete,
 * Capture, Modes, Tempo, SETTINGS) were drawn past the bottom edge and
 * could never be tapped. The menu is now right-anchored, compacted and
 * SCROLLABLE: every row is on-screen and reachable on any canvas height. */
val MAIN_MENU_W = 288
val MAIN_MENU_RECT get() = TRect(RX(MAIN_MENU_W + 12), 12, MAIN_MENU_W, T_HEIGHT - 24)
private const val MENU_HEADER_H = 38
private const val MENU_ROW_H = 52

private fun menuContentHeight(rows: Int, headers: Int): Int =
    headers * MENU_HEADER_H + rows * MENU_ROW_H + 16

fun buildMainMenu(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val panel = MAIN_MENU_RECT
    val contentH = menuContentHeight(rows = 11, headers = 2)
    val viewport = panel.inset(0, 8)
    // v1.39.3: tap outside the menu now closes it (the old close bands were
    // handler-less, so taps outside did nothing at all)
    l.popover(panel) { m.mainMenu = false }
    l.push(panel, "", Look.Panel(p.canvas, 8f))
    l.scrollers.add(TScroller(viewport) { dy ->
        m.mainMenuScroll = (m.mainMenuScroll + dy)
            .coerceIn(0f, (contentH - viewport.h).toFloat().coerceAtLeast(0f))
    })
    var y = panel.y + 8 - m.mainMenuScroll.toInt()

    fun header(caption: String) {
        val r = TRect(panel.x + 16, y, panel.w - 32, MENU_HEADER_H)
        val c = r.intersect(viewport)
        if (c != null)
            l.text(TRect(c.x, c.y + 10, c.w, 20), caption, CAPTION, p.muted)
        y += MENU_HEADER_H
    }
    fun row(label: String, icon: TIcon, enabled: Boolean = true, onTap: (() -> Unit)? = null) {
        val r = TRect(panel.x, y, panel.w, MENU_ROW_H)
        val c = r.intersect(viewport)
        if (c != null)
            l.control(c, label, Look.ListRow(icon, "", false, false, false, MEDIUM), enabled = enabled, onTap = {
                m.mainMenu = false
                onTap?.invoke()
            })
        y += MENU_ROW_H
    }

    header("FILE")
    row("Create New", TIcon.Spark) {
        m.dialog = TDialog("Create New Preset", "Start a new empty preset? The current preset stays saved.", "CREATE") {
            m.newPreset()
        }
    }
    row("Save as...", TIcon.Save) {
        m.keyboardPurpose = "saveas"
        m.keyboard = TKeyboard("Save Preset", m.preset.title, 40) { name ->
            m.keyboard = null
            m.pendingSaveName = name
            m.saveTargetOpen = true
        }
    }
    row("Edit Details", TIcon.Pencil) {
        m.keyboardPurpose = "rename"
        m.keyboard = TKeyboard("Edit Details", m.preset.title, 40) { name ->
            m.keyboard = null
            m.renamePreset(name)
        }
    }
    row("Copy Scene ${'A' + m.selectedScene}", TIcon.Copy) {
        m.sceneMenuCopy = true
        m.sceneMenuOpen = true
    }
    row("Swap Scene ${'A' + m.selectedScene}", TIcon.Swap) {
        /* v1.39.3: this row used to just RECALL scene+4 (label lied). It now
         * actually swaps the selected scene's snapshot with scene+4, same as
         * the Gig-view Swap tool. */
        val from = m.selectedScene
        val to = (from + 4) % 8
        val scenes = m.scenes.toMutableList()
        val tmp = scenes[from]
        scenes[from] = scenes[to]
        scenes[to] = tmp
        m.rig.loadPreset(m.preset.copy(scenes = scenes))
        m.rig.recallScene(from)
        m.showToast("Scene ${'A' + from} swapped with ${'A' + to}")
    }
    row("Mappings and MIDI Out", TIcon.Midi) { m.navigate(TScreen.MAPPINGS) }
    row("Add to favorites", TIcon.Star) { m.showToast("Added to favorites") }
    header("STAGE")
    row("Delete Preset", TIcon.TrashCross, enabled = m.presets.any { it.id == m.preset.id && !it.factory }) {
        val entry = m.presets.firstOrNull { it.id == m.preset.id } ?: return@row
        m.dialog = TDialog("Delete Preset", "Delete “${entry.title}”? This cannot be undone.", "DELETE", true) {
            m.deletePreset(entry.id)
        }
    }
    row("New Neural Capture", TIcon.Capture) {
        m.showToast("Captures run on the unit — load .nam models from the Amps category")
    }
    row("Modes Configuration", TIcon.Footswitch) {
        m.showToast("Modes: PRESET · SCENE · STOMP · HYBRID — cycle them from the header")
    }
    row("Tempo", TIcon.Metronome) { m.navigate(TScreen.TEMPO) }
    row("Settings", TIcon.Gear) { m.navigate(TScreen.SETTINGS) }
}

/* horizontal centering offset for the fixed-width overlay panels when the
   canvas is wider than the classic 800 (t = (T_WIDTH - 800) / 2) */
private fun cxOffset(): Int = (T_WIDTH - 800) / 2

/* ── confirm dialog (overlay.rs message_panel) ─────────────────────── */
fun buildDialog(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val d = m.dialog ?: return
    l.overlay()
    val lines = kotlin.math.ceil(d.body.length / 46.0).toInt().coerceAtLeast(1)
    val h = 150 + maxOf(lines * 26, 90)
    val panel = TRect(160 + cxOffset(), (T_HEIGHT - h) / 2, 480, h)
    l.push(panel, "", Look.Panel(p.panel, 8f))
    l.text(TRect(panel.x + 24, panel.y + 16, panel.w - 48, 30), d.title, LARGE_BOLD, p.text)
    l.paragraph(TRect(panel.x + 24, panel.y + 60, 432, h - 130), d.body, MEDIUM, p.muted, 4)
    l.button(TRect(panel.x + 24, panel.bottom - 68, 200, 48), "CANCEL", BtnStyle.Secondary) {
        m.dialog = null
    }
    l.button(TRect(panel.right - 224, panel.bottom - 68, 200, 48), d.confirmLabel,
        if (d.danger) BtnStyle.Danger else BtnStyle.Primary) {
        m.dialog = null
        d.onConfirm()
    }
}

/* ── keyboard (overlay.rs) ─────────────────────────────────────────── */
private val KB_LETTERS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
private val KB_DIGITS = listOf("1234567890", "-@#$%&()'", "!^_{}~.")
private val KB_SYMBOLS = listOf("+=*/\\|<>[]", ":;\",?`.'-", "@#\$%&()")

fun buildKeyboard(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val kb = m.keyboard ?: return
    l.overlay()
    // top sheet
    l.push(TRect(0, 0, T_WIDTH, 200), "", Look.Bar(p.background, 0f))
    l.text(TRect(24, 18, 600, 20), kb.title, BODY_BOLD, p.text)
    l.control(TRect(24, 44, T_WIDTH - 48, 60), "Field", Look.Bar(Color.Transparent, 0f)) {}
    l.push(TRect(24, 44, T_WIDTH - 48, 60), "", Look.Panel(p.surface, 10f))
    l.push(TRect(25, 45, T_WIDTH - 50, 58), "", Look.Panel(Color.Transparent, 10f, p.accent))
    l.text(TRect(40, 44, T_WIDTH - 80, 60), kb.text.ifEmpty { "Type a name" }, XLARGE_BOLD,
        if (kb.text.isEmpty()) p.faint else p.text)
    l.text(TRect(24, 112, 400, 20), "Characters left: ${kb.maxLength - kb.text.length}", BODY, p.muted)
    l.button(TRect(T_WIDTH - 184, 112, 160, 40), "CANCEL", BtnStyle.Secondary) { m.keyboard = null }
    // keys area
    l.push(TRect(0, 200, T_WIDTH, 280), "", Look.Bar(p.surface, 0f))
    val layer = when (kb.layer) { 0 -> KB_LETTERS; 1 -> KB_DIGITS; else -> KB_SYMBOLS }
    for ((rowIdx, keys) in layer.withIndex()) {
        val rowY = 210 + rowIdx * 66
        val keyW = 72
        val gap = 6
        val rowW = keys.length * (keyW + gap) - gap
        var x = ((T_WIDTH - rowW) / 2).coerceAtLeast(13)
        if (rowIdx == 2) x = 13 + 117
        for (ch in keys) {
            val rect = TRect(x, rowY, keyW, 60)
            l.control(rect, ch.toString(), Look.Bar(if (kb.shift > 0 && kb.layer == 0) p.panel else p.canvas, 6f)) {
                var c = ch
                if (kb.layer == 0 && kb.shift > 0) {
                    c = c.uppercaseChar()
                    if (kb.shift == 1) kb.shift = 0
                }
                if (kb.text.length < kb.maxLength) kb.text += c
            }
            l.text(rect, if (kb.shift > 0 && kb.layer == 0) ch.uppercase().toString() else ch.toString(),
                BODY, p.text, Align.Center)
            x += keyW + gap
        }
    }
    // row 2 specials: caps + backspace
    val rowY2 = 210 + 2 * 66
    l.control(TRect(13, rowY2, 111, 60), "Caps", Look.Bar(if (kb.shift > 0) p.accent else p.canvas, 6f)) {
        kb.shift = when (kb.shift) { 0 -> 1; 1 -> 2; else -> 0 }
    }
    l.push(TRect((13f + 43f).toInt(), rowY2 + 18, 24, 24), "", Look.Glyph(TIcon.Shift, 24, if (kb.shift > 0) p.onAccent else p.text))
    l.control(TRect(T_WIDTH - 124, rowY2, 111, 60), "Backspace", Look.Bar(p.canvas, 6f)) {
        if (kb.text.isNotEmpty()) kb.text = kb.text.dropLast(1)
    }
    l.push(TRect((T_WIDTH - 124f + 43f).toInt(), rowY2 + 18, 24, 24), "", Look.Glyph(TIcon.Backspace, 24, p.text))
    // bottom row
    val rowY3 = 210 + 3 * 66 - 6
    l.control(TRect(13, rowY3, 111, 60), "Layer", Look.Bar(p.canvas, 6f)) {
        kb.layer = (kb.layer + 1) % 3
    }
    l.text(TRect(13, rowY3, 111, 60), when (kb.layer) { 0 -> "123"; 1 -> "ABC"; else -> "#+=" },
        BODY, p.text, Align.Center)
    l.control(TRect(130, rowY3, T_WIDTH - 163 - 6 - 130, 60), "Space", Look.Bar(p.canvas, 6f)) {
        if (kb.text.length < kb.maxLength) kb.text += " "
    }
    l.text(TRect(130, rowY3, T_WIDTH - 163 - 6 - 130, 60), "space", BODY, p.muted, Align.Center)
    l.control(TRect(T_WIDTH - 163, rowY3, 150, 60), "Done", Look.Bar(p.accent, 6f)) {
        val text = kb.text
        m.keyboard = null
        kb.onDone(text)
    }
    l.text(TRect(T_WIDTH - 163, rowY3, 150, 60), "Done", BODY_BOLD, p.onAccent, Align.Center)
}

/* ── numeric keypad (numeric.rs) ───────────────────────────────────── */
fun buildNumeric(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val n = m.numeric ?: return
    l.overlay()
    l.control(TRect(8, 8, 98, 44), "Close", Look.IconButton(TIcon.Close, p.surface)) { m.numeric = null }
    l.control(CLOSE_BUTTON, "Ok", Look.IconButton(TIcon.Check, p.panel)) {
        val v = n.text.toFloatOrNull() ?: return@control
        if (v < n.min || v > n.max) return@control
        m.numeric = null
        n.onDone(v)
    }
    l.control(TRect(40 + cxOffset(), 79, 720, 60), "Field", Look.Bar(Color.Transparent, 0f)) {}
    l.push(TRect(40 + cxOffset(), 79, 720, 60), "", Look.Panel(p.surface, 10f, p.accent))
    l.text(TRect(56 + cxOffset(), 79, 688, 60), n.text, XLARGE_BOLD, p.text)
    l.text(TRect(0, 176, T_WIDTH, 18), "Values from ${TNumeric.format(n.min, n.decimals)} to ${TNumeric.format(n.max, n.decimals)} ${n.unit}",
        CAPTION, p.faint, Align.Center)

    val keyX = intArrayOf(224, 344, 464).map { it + cxOffset() }.toIntArray()
    val keyY = intArrayOf(215, 280, 344, 408)
    val value = n.text.toFloatOrNull() ?: 0f
    val negative = value < 0f
    fun key(x: Int, y: Int, label: String, accent: Boolean = false, markIcon: TIcon? = null,
            onTap: () -> Unit = {}) {
        val rect = TRect(x, y, 112, 56)
        l.control(rect, label, Look.Bar(if (accent) p.accent else p.panel, 6f), onTap = onTap)
        if (markIcon != null) l.push(TRect(rect.cx.toInt() - 12, rect.cy.toInt() - 12, 24, 24), "", Look.Glyph(markIcon, 24, if (accent) p.onAccent else p.text))
        else l.text(rect, label, MEDIUM_BOLD, if (accent) p.onAccent else p.text, Align.Center)
    }
    val digits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9")
    for ((i, d) in digits.withIndex()) {
        val x = keyX[i % 3]; val y = keyY[i / 3]
        key(x, y, d) { n.text += d }
    }
    // bottom row
    val signed = n.min < 0f
    val decimal = n.decimals > 0
    if (signed && decimal) {
        key(keyX[0] - 8, keyY[3], "-", accent = negative) {
            if (n.text.startsWith("-")) n.text = n.text.drop(1) else n.text = "-${n.text}"
        }
        key(keyX[0] + 56, keyY[3], ".") { n.text += "." }
    } else if (signed) {
        key(keyX[0], keyY[3], "-", accent = negative) {
            if (n.text.startsWith("-")) n.text = n.text.drop(1) else n.text = "-${n.text}"
        }
    } else if (decimal) {
        key(keyX[0], keyY[3], ".") { n.text += "." }
    } else {
        key(keyX[0], keyY[3], "0") { n.text += "0" }
    }
    key(keyX[1], keyY[3], "0") { n.text += "0" }
    key(keyX[2], keyY[3], "", markIcon = TIcon.Backspace) {
        if (n.text.isNotEmpty()) n.text = n.text.dropLast(1)
    }
}

/* ── scene editor draft (state.rs scene draft) ─────────────────────── */
fun buildSceneDraft(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val panel = TRect(80 + cxOffset(), 24, 640, 432)
    l.overlay()
    l.push(panel, "", Look.Panel(p.panel, 8f))
    l.text(TRect(panel.x + 24, panel.y + 16, 400, 30), "Edit Scene ${'A' + m.draftSceneIdx}", LARGE_BOLD, p.text)
    // 8 scene buttons
    for (i in 0 until 8) {
        val rect = TRect(panel.x + 20 + (i % 4) * 152, panel.y + 52 + (i / 4) * 52, 140, 44)
        val hue = SWATCHES[m.swatchIdx[i] % SWATCHES.size]
        l.control(rect, m.scenes[i].name, Look.Bar(if (i == m.draftSceneIdx) hue else hue.mix(p.canvas, 150), 8f)) {
            m.draftSceneIdx = i
            m.draftSceneName = m.scenes[i].name
            m.draftSceneSwatch = m.swatchIdx[i]
        }
        l.text(rect, m.scenes[i].name, BODY_BOLD, if (i == m.draftSceneIdx) p.onAccent else p.text, Align.Center)
    }
    // name field
    l.control(TRect(panel.x + 20, panel.y + 180, 600, 52), "Name", Look.Bar(Color.Transparent, 0f)) {
        m.keyboard = TKeyboard("Scene Name", m.draftSceneName, 20) { name ->
            m.keyboard = null
            m.draftSceneName = name
        }
    }
    l.push(TRect(panel.x + 20, panel.y + 180, 600, 52), "", Look.Panel(p.surface, 10f, p.accent))
    l.text(TRect(panel.x + 36, panel.y + 180, 568, 52), m.draftSceneName, LARGE, p.text)
    // swatches
    for (i in SWATCHES.indices) {
        val rect = TRect(panel.x + 20 + i * 54, panel.y + 268, 44, 44)
        l.control(rect, "", Look.Dot(SWATCHES[i], 22f)) { m.draftSceneSwatch = i }
        if (i == m.draftSceneSwatch) {
            l.push(rect.inset(-4, -4), "", Look.Panel(Color.Transparent, 26f, p.text))
        }
    }
    l.button(TRect(panel.x + 20, panel.bottom - 64, 180, 48), "CLOSE", BtnStyle.Secondary) {
        m.sceneDraft = false
    }
    l.button(TRect(panel.right - 200, panel.bottom - 64, 180, 48), "SAVE", BtnStyle.Primary) {
        m.commitSceneDraft()
    }
}

/* ── save-as target (preset_target.rs) ─────────────────────────────── */
fun buildSaveTarget(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.overlay()
    val panel = TRect(80 + cxOffset(), 24, 640, 432)
    l.push(panel, "", Look.Panel(p.panel, 8f))
    l.text(TRect(panel.x + 24, panel.y + 16, 500, 30), "Save “${m.pendingSaveName}” into", LARGE_BOLD, p.text)
    for (i in 0 until 32) {
        val bank = i / 8
        val letter = i % 8
        val rect = TRect(panel.x + 20 + letter * 74, panel.y + 60 + bank * 62, 70, 56)
        val entry = m.presets.getOrNull(i)
        val hue = SLOT_COLOURS[letter]
        l.control(rect, "", Look.Panel(if (entry != null) p.surface else p.canvas, 8f)) {
            m.saveTargetOpen = false
            m.saveToSlot(i, m.pendingSaveName)
        }
        l.push(TRect(rect.x + 6, rect.y + 4, 30, 22), "${bank + 1}${'A' + letter}",
            Look.Text(SMALL_BOLD, hue, Align.Left))
        if (entry != null) {
            l.paragraph(TRect(rect.x + 6, rect.y + 26, rect.w - 12, 28), entry.title, CAPTION, p.muted, 1)
        }
    }
    l.button(TRect(panel.x + 20, panel.bottom - 64, 180, 48), "CANCEL", BtnStyle.Secondary) {
        m.saveTargetOpen = false
    }
}

/* ── toast handled in stage; loading veil ──────────────────────────── */
fun buildLoadingVeil(m: TetradModel, l: TetradLayout) {
    l.veil(LOADING_VEIL, 179)
}
