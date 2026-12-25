/* TetradScreens2.kt — Tuner, Looper, Tempo, Presets browser, Settings, I/O and
   Mappings screens, ported from tetrad-ui screens/tools.rs, presets.rs, settings.rs,
   io.rs, mappings.rs. Virtual canvas 800×480. */
package com.scriptura.metropulse.tetrad

import androidx.compose.ui.graphics.Color
import com.scriptura.metropulse.rig.RigCatalog
import com.scriptura.metropulse.rig.RigCategoryGroup
import com.scriptura.metropulse.rig.rigPresetsDir
import kotlin.math.abs
import kotlin.math.log2

/* shared page header: page title left, optional close ✓ at CLOSE_BUTTON.
   CLOSE stays anchored to the RIGHT edge of the (widened) canvas. */
val CLOSE_X get() = RX(106)
val CLOSE_BUTTON get() = TRect(CLOSE_X, 8, 98, 44)

fun pageHeader(m: TetradModel, l: TetradLayout, title: String, close: Boolean = true) {
    val p = m.palette
    l.text(TRect(16, 14, 400, 30), title, MEDIUM, p.text)
    if (close) {
        l.control(CLOSE_BUTTON, "Close", Look.IconButton(TIcon.Check, p.panel)) { m.pop() }
    }
}

/* ── Tuner ─────────────────────────────────────────────────────────── */
fun buildTuner(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(PAGE_GREY, 0f))
    pageHeader(m, l, "Tuner")

    val note = noteFor(m.pitchHz, m.tunerRef)
    val cents = note?.second ?: 0f
    val inTune = note != null && abs(cents) < 2f

    /* v1.39.1: the detection line / ball / labels were hard-coded around
       x=400 of the classic 800 canvas — on a widened stage the scale sat
       left of centre. Everything now derives from the canvas centre. */
    val cx = T_WIDTH / 2
    l.text(TRect(25, 76, 100, 30), "-50", LARGE, p.muted)
    l.text(TRect(RX(125), 76, 100, 30), "+50", LARGE, p.muted, Align.Right)
    // detection line
    l.push(TRect(26, 188, T_WIDTH - 52, 2), "", Look.Bar(p.text, 0f))
    l.push(TRect(cx - 41, 189 - 41, 82, 82), "", Look.Dot(p.text, 41f))
    l.push(TRect(cx - 39, 189 - 39, 78, 78), "", Look.Dot(p.canvas, 39f))
    // ball
    if (note != null) {
        val bx = ((cents + 50f) / 100f * (T_WIDTH - 64)) + 32f
        l.push(TRect(bx.toInt() - 30, 189 - 30, 60, 60), "",
            Look.Dot(if (inTune) TUNER_IN else p.danger, 30f))
    }
    // cents + chevrons
    l.text(TRect(cx - 150, 66, 300, 50), if (note == null) "" else signedString(cents, 1),
        TetradFont(40, androidx.compose.ui.text.font.FontWeight.Normal), if (inTune) p.accent else p.text, Align.Center)
    val chevColor = if (note == null) p.muted else if (inTune) p.accent else (if (cents > 0) p.danger else p.muted)
    l.text(TRect(cx - 205, 62, 30, 50), ">", TetradFont(40, androidx.compose.ui.text.font.FontWeight.Normal), chevColor, Align.Center)
    l.text(TRect(cx + 173, 62, 30, 50), "<", TetradFont(40, androidx.compose.ui.text.font.FontWeight.Normal),
        if (note == null) p.muted else if (inTune) p.accent else (if (cents < 0) p.danger else p.muted), Align.Center)
    // note names
    l.text(TRect(25, 270, 250, 50), prevNote(note?.first), TetradFont(32, androidx.compose.ui.text.font.FontWeight.Normal), p.muted, Align.Left)
    l.text(TRect(RX(275), 270, 250, 50), nextNote(note?.first), TetradFont(32, androidx.compose.ui.text.font.FontWeight.Normal), p.muted, Align.Right)
    l.text(TRect(cx - 150, 255, 300, 90), note?.first?.split("/")?.first() ?: "-",
        TetradFont(70, androidx.compose.ui.text.font.FontWeight.Normal),
        if (note == null) p.faint else p.text, Align.Center)
    l.text(TRect(cx - 150, 345, 300, 26), if (note != null && m.pitchHz > 0) decString(m.pitchHz, 1) + " Hz" else "",
        BODY, p.muted, Align.Center)

    // settings panel — full width, 5 columns stretch across it
    val panel = TRect(8, 366, T_WIDTH - 16, 107)
    val colW = panel.w / 5
    l.push(panel, "", Look.Panel(CARD_GREY, 8f))
    for (c in 1 until 5) l.push(TRect(panel.x + c * colW - 1, panel.y + 15, 1, 78), "", Look.Bar(p.divider, 0f))
    // FREQ knob
    val freqCell = TRect(panel.x, panel.y, colW, 107)
    l.control(freqCell, "FREQ", Look.Knob("FREQ", decString(m.tunerRef, 1), "Hz",
        p.accent, (m.tunerRef - 430f) / 20f, true, false, false, false),
        onDrag = { dx, dy -> m.changeTunerRef(m.tunerRef + (dx - dy) * 0.05f) }, dragLock = true)
    // INPUT dropdown (informational: shows active audio input)
    val inputCell = TRect(panel.x + colW, panel.y, colW, 107)
    l.text(TRect(inputCell.x + 10, inputCell.y + 6, 137, 28), "INPUT", BODY, p.text)
    l.control(TRect(inputCell.x + 10, inputCell.y + 36, 137, 37), "Input", Look.Bar(Color.Transparent, 0f)) {
        m.showToast(if (m.usbDeviceName.isEmpty()) "Built-in microphone" else m.usbDeviceName)
    }
    l.push(TRect(inputCell.x + 10, inputCell.y + 36, 137, 37), "",
        Look.DropdownField(if (m.usbDeviceName.isEmpty()) "BUILT-IN" else "USB", compact = true))
    // MUTE toggle
    val muteCell = TRect(panel.x + 2 * colW, panel.y, colW, 107)
    l.control(muteCell, "MUTED", Look.Knob("MUTED", "", null, p.danger, if (m.tunerMuted) 1f else 0f,
        false, false, false, false, switchCell = true),
        onTap = { m.tunerMuted = !m.tunerMuted })
    // LIVE TUNER switch
    val liveCell = TRect(panel.x + 3 * colW, panel.y, colW, 107)
    l.text(TRect(liveCell.x + 10, liveCell.y + 6, 137, 28), "LIVE TUNER", BODY, p.text)
    l.control(TRect(liveCell.x + 16, liveCell.cy.toInt() - 23, 100, 46), "Live", Look.Bar(Color.Transparent, 0f)) {
        m.liveTuner = !m.liveTuner
    }
    drawMiniSwitch(l, TRect(liveCell.x + 16, liveCell.cy.toInt() - 23, 22, 46), m.liveTuner, p)
    l.text(TRect(liveCell.x + 50, liveCell.cy.toInt() - 23, 90, 24), "Yes", BODY, if (m.liveTuner) p.text else p.faint)
    l.text(TRect(liveCell.x + 50, liveCell.cy.toInt() + 1, 90, 24), "No", BODY, if (m.liveTuner) p.faint else p.text)
}

private fun drawMiniSwitch(l: TetradLayout, track: TRect, on: Boolean, p: TetradPalette) {
    l.push(track, "", Look.Panel(p.canvas, 11f))
    l.push(TRect(track.x, track.y + (if (on) 0 else 24), track.w, 22), "",
        Look.Dot(if (on) p.accent else p.faint, 11f))
}

private val NOTE_ORDER = listOf("C", "C#/Db", "D", "D#/Eb", "E", "F", "F#/Gb", "G", "G#/Ab", "A", "A#/Bb", "B")
private fun prevNote(n: String?): String {
    val i = n?.let { NOTE_ORDER.indexOf(it) } ?: return "-"
    return NOTE_ORDER[(i + 11) % 12]
}
private fun nextNote(n: String?): String {
    val i = n?.let { NOTE_ORDER.indexOf(it) } ?: return "-"
    return NOTE_ORDER[(i + 1) % 12]
}

/* ── Looper ────────────────────────────────────────────────────────── */
fun buildLooper(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.background, 0f))

    l.control(TRect(8, 8, 44, 44), "Menu", Look.IconButton(TIcon.More, p.surface)) {
        m.rowMenu = 0 to "Looper"
    }
    l.text(TRect(60, 8, 280, 20), "LOOPER", BODY, p.muted)
    l.text(TRect(60, 28, 280, 24), "Looper X", LARGE, p.danger)
    l.control(TRect(410, 8, 126, 44), "Params", Look.Button(BtnStyle.Secondary, TIcon.Knob)) {
        m.showToast("Looper params live in the chain — add the Looper block to edit")
    }
    // scene stepper
    // looper header stepper — right-anchored group
    val stepX = RX(256)
    l.push(TRect(stepX, 8, 132, 44), "", Look.Panel(TAB_IDLE, 8f))
    l.control(TRect(stepX + 4, 8, 40, 44), "Prev", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene((m.selectedScene + 7) % 8)
    }
    l.push(TRect((stepX + 12f).toInt(), (24f).toInt(), 16, 16), "", Look.Glyph(TIcon.StepBack, 16, p.text))
    l.push(TRect(stepX + 54, 18, 24, 24), "", Look.Panel(p.warning, 5f))
    l.text(TRect(stepX + 54, 18, 24, 24), "${'A' + m.selectedScene}", MEDIUM_BOLD, p.onAccent, Align.Center)
    l.control(TRect(stepX + 92, 8, 40, 44), "Next", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene((m.selectedScene + 1) % 8)
    }
    l.push(TRect((stepX + 100f).toInt(), (24f).toInt(), 16, 16), "", Look.Glyph(TIcon.StepForward, 16, p.text))
    l.push(TRect(RX(116), 14, 1, 32), "", Look.Bar(p.muted, 0f))
    l.control(CLOSE_BUTTON, "Close", Look.IconButton(TIcon.Check, p.panel)) { m.pop() }

    // panel
    l.push(TRect(8, 60, T_WIDTH - 16, 208), "", Look.Panel(p.panel, 8f))
    l.push(TRect(8, 168, T_WIDTH - 16, 100), "", Look.Panel(p.surface, 8f))
    val transport = m.transport.value
    val stateLine = when (transport) {
        LiveRigTransport.STOPPED -> "USE ● TO START RECORDING"
        LiveRigTransport.REC -> "RECORDING"
        LiveRigTransport.PLAY -> "PLAYING"
        LiveRigTransport.OVERDUB -> "OVERDUBBING"
    }
    val stateColor = when (transport) {
        LiveRigTransport.STOPPED -> p.muted
        LiveRigTransport.REC -> p.danger
        LiveRigTransport.PLAY -> p.accent
        LiveRigTransport.OVERDUB -> p.warning
    }
    if (transport == LiveRigTransport.STOPPED) {
        l.push(TRect(16, 66, 20, 20), "", Look.Dot(p.danger, 10f))
        l.text(TRect(44, 62, 500, 26), "TO START RECORDING", BODY, p.muted)
    } else {
        l.text(TRect(16, 62, 500, 26), stateLine, BODY, stateColor)
    }
    val available = m.loopSeconds.value
    l.text(TRect(RX(224), 62, 216, 26), "AVAILABLE " + mmss(available),
        BODY, p.muted, Align.Right)
    l.text(TRect(16, 101, 500, 26), "USE ^ TO CLOSE THE LOOPER VIEW", BODY, p.muted)
    val head = m.loopHead
    l.text(TRect(RX(224), 192, 216, 28), "LOOP " + mmss(head),
        MEDIUM_BOLD, stateColor, Align.Right)
    if (available > 0.5 && transport != LiveRigTransport.STOPPED) {
        l.control(TRect(24, 232, T_WIDTH - 48, 14), "Loop", Look.Progress((head / available).toFloat().coerceIn(0f, 1f), p.warning)) {}
    }

    // 4×2 action tiles — stretch across the full (widened) canvas
    val titles = listOf("DUPLICATE", "ONE SHOT", "HALF SPEED", "PUNCH IN", "OVERDUB", "PLAY", "REVERSE", "UNDO")
    val letters = "ABCDEFGH"
    val tileW = (T_WIDTH - 16 - 3 * 8) / 4
    for (i in 0 until 8) {
        val tx = 8 + (i % 4) * (tileW + 8)
        val ty = 276 + (i / 4) * 102
        val tile = TRect(tx, ty, tileW, 94)
        val active = when (i) {
            2 -> m.loopHalf
            4 -> transport == LiveRigTransport.OVERDUB
            5 -> transport == LiveRigTransport.PLAY || transport == LiveRigTransport.OVERDUB
            6 -> m.loopReverse
            else -> false
        }
        val hue = if (i == 0 || i == 3) p.danger else p.text
        val markText = if (i == 2) "1/2" else null
        val markIcon = when (i) {
            0 -> TIcon.Copy; 1 -> TIcon.Refresh; 3 -> TIcon.Pedal
            4 -> TIcon.Record; 5 -> if (transport == LiveRigTransport.STOPPED) TIcon.Play else TIcon.Stop
            6 -> TIcon.Back; else -> TIcon.Undo
        }
        val title = when (i) {
            5 -> if (transport == LiveRigTransport.STOPPED) "PLAY" else "PLAYING"
            7 -> "UNDO"
            else -> titles[i]
        }
        l.control(tile, title, Look.ActionTile(letters[i], title, markIcon, markText, hue, active, false)) {
            m.looperTap(i)
        }
    }
}

/* transport enum mirror (LiveRigManager.Transport) — direct alias for readability */
typealias LiveRigTransport = com.scriptura.metropulse.rig.LiveRigManager.Transport
val LiveRigTransport_STOPPED = LiveRigTransport.STOPPED

/* ── Tempo ─────────────────────────────────────────────────────────── */
fun buildTempo(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.canvas, 0f))
    pageHeader(m, l, "Tempo")
    // tempo header stepper — right-anchored group
    val stepX = RX(256)
    l.push(TRect(stepX, 8, 132, 44), "", Look.Panel(TAB_IDLE, 8f))
    l.control(TRect(stepX + 4, 8, 40, 44), "Prev", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene((m.selectedScene + 7) % 8)
    }
    l.push(TRect((stepX + 12f).toInt(), (24f).toInt(), 16, 16), "", Look.Glyph(TIcon.StepBack, 16, p.text))
    l.push(TRect(stepX + 54, 18, 24, 24), "", Look.Panel(p.warning, 5f))
    l.text(TRect(stepX + 54, 18, 24, 24), "${'A' + m.selectedScene}", MEDIUM_BOLD, p.onAccent, Align.Center)
    l.control(TRect(stepX + 92, 8, 40, 44), "Next", Look.Bar(Color.Transparent, 0f)) {
        m.selectScene((m.selectedScene + 1) % 8)
    }
    l.push(TRect((stepX + 100f).toInt(), (24f).toInt(), 16, 16), "", Look.Glyph(TIcon.StepForward, 16, p.text))
    l.push(TRect(RX(116), 14, 1, 32), "", Look.Bar(p.muted, 0f))

    /* v1.39.1: BPM readout + beat dots derive from the canvas centre instead
       of the classic fixed x=400 (they sat left-of-centre on wide stages) */
    val cx = T_WIDTH / 2
    l.control(TRect(cx - 160, 38, 320, 88), "BPM", Look.Bar(Color.Transparent, 0f)) {
        m.toggleMetronome()
    }
    l.text(TRect(cx - 160, 38, 320, 88), m.bpm.toString(),
        TetradFont(96, androidx.compose.ui.text.font.FontWeight.Normal),
        if (m.metronomePlaying) p.danger else p.accent, Align.Center)
    l.text(TRect(cx - 200, 128, 400, 26), "BPM = QUARTERS", BODY,
        if (m.metronomePlaying) p.danger else p.muted, Align.Center)

    // beat dots
    val spacing = minOf(640f / m.beats, 128f)
    val firstX = cx - spacing * (m.beats - 1) / 2f
    for (b in 0 until m.beats) {
        val x = firstX + b * spacing
        val lit = m.metronomePlaying && m.beatDots == b
        l.push(TRect(x.toInt() - 12, 201 - 12, 24, 24), "",
            Look.Dot(if (lit) p.text else p.section, 12f))
    }

    // settings panel 2×5 — columns stretch across the full width
    val panel = TRect(8, 257, T_WIDTH - 16, 216)
    val colW = panel.w / 5
    l.push(panel, "", Look.Panel(CARD_GREY, 8f))
    for (c in 1 until 5) l.push(TRect(panel.x + c * colW - 1, panel.y + 14, 1, 78), "", Look.Bar(p.divider, 0f))
    l.push(TRect(panel.x, panel.y + 107, panel.w, 2), "", Look.Bar(p.divider, 0f))
    for (c in 1 until 5) l.push(TRect(panel.x + c * colW - 1, panel.y + 121, 1, 78), "", Look.Bar(p.divider, 0f))

    // row 1: BPM knob, MODE, TEMPO LED, VOLUME, MUTE
    l.control(TRect(panel.x, panel.y, colW, 107), "TEMPO BPM", Look.Knob("TEMPO BPM",
        m.bpm.toString(), null, p.accent, (m.bpm - 40f) / 200f, false, false, false, false),
        onDrag = { dx, dy -> m.changeBpm(m.bpm + ((dx - dy) / 3f).toInt()) }, dragLock = true)
    val modeCell = TRect(panel.x + colW, panel.y, colW, 107)
    l.text(TRect(modeCell.x + 10, modeCell.y + 6, 137, 28), "MODE", BODY, p.text)
    l.push(TRect(modeCell.x + 16, modeCell.y + 44, 22, 46), "", Look.Panel(p.canvas, 11f))
    l.push(TRect(modeCell.x + 16, modeCell.y + 44, 22, 22), "", Look.Dot(p.accent, 11f))
    l.text(TRect(modeCell.x + 50, modeCell.y + 42, 100, 26), "Global", BODY, p.text)
    l.text(TRect(modeCell.x + 50, modeCell.y + 66, 100, 26), "Preset", BODY, p.faint)
    val ledCell = TRect(panel.x + 2 * colW, panel.y, colW, 107)
    l.text(TRect(ledCell.x + 10, ledCell.y + 6, 137, 28), "TEMPO LED", BODY, p.text)
    l.push(TRect(ledCell.x + 10, ledCell.y + 52, 137, 20), "", Look.Bar(p.canvas, 10f))
    l.push(TRect(ledCell.x + 10, ledCell.y + 52, 64, 20), "", Look.Bar(p.accent, 10f))
    l.control(TRect(panel.x + 3 * colW, panel.y, colW, 107), "VOLUME", Look.Knob("VOLUME",
        (m.clickVolume * 100).toInt().toString(), "%", p.accent, m.clickVolume.toFloat(),
        false, false, false, false),
        /* v1.39.3: routes through the model — applies to the RUNNING click
           and persists (the old knob mutated state only) */
        onDrag = { dx, dy -> m.changeClickVolume(m.clickVolume + (dx - dy) / 160.0) }, dragLock = true)
    val muteCell = TRect(panel.x + 4 * colW, panel.y, colW, 107)
    l.control(muteCell, "MUTE", Look.Knob("MUTE", "", null, p.danger, 0f, false, false, false, false, switchCell = true),
        onTap = { m.toggleMetronome() })

    // row 2: T/SIGNATURE, SOUND
    val tsCell = TRect(panel.x, panel.y + 109, colW, 107)
    l.text(TRect(tsCell.x + 10, tsCell.y + 6, 137, 28), "T/SIGNATURE", BODY, p.text)
    l.control(TRect(tsCell.x + 10, tsCell.bottom - 48, 137, 36), "Beats", Look.Bar(Color.Transparent, 0f)) {
        /* v1.39.3: persists + updates the running metronome via the model */
        m.changeBeats(if (m.beats >= 12) 2 else m.beats + 1)
    }
    l.push(TRect(tsCell.x + 10, tsCell.bottom - 48, 137, 36), "", Look.DropdownField("${m.beats}/4"))
    val soundCell = TRect(panel.x + colW, panel.y + 109, colW, 107)
    l.text(TRect(soundCell.x + 10, soundCell.y + 6, 137, 28), "SOUND", BODY, p.text)
    l.control(TRect(soundCell.x + 10, soundCell.bottom - 48, 137, 36), "Sound", Look.Bar(Color.Transparent, 0f)) {
        /* v1.39.3: persists + updates the running metronome via the model */
        m.cycleClickSound()
    }
    l.push(TRect(soundCell.x + 10, soundCell.bottom - 48, 137, 36), "",
        Look.DropdownField(clickTypeName(m.clickSound)))
}

const val ClickTypeCount = 3
fun clickTypeName(i: Int): String = when (i) { 0 -> "STICK"; 1 -> "RIM"; else -> "COWBELL" }

/* ── Presets browser ───────────────────────────────────────────────── */
private const val PRESET_ROW = 51
private const val BANK_SIZE = 52

fun buildPresets(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.background, 0f))

    // header: dropdown + sort/search + done
    l.control(TRect(8, 8, 256, 44), "Source", Look.Bar(p.panel, 8f)) {}
    l.push(TRect(24, 20, 24, 24), "", Look.Glyph(TIcon.Grid, 24, p.text))
    l.text(TRect(62, 8, 170, 44), "Presets", BODY, p.text)
    l.push(TRect(236, 20, 24, 24), "", Look.Glyph(TIcon.Down, 24, p.text))
    l.control(TRect(272, 8, 66, 44), "Sort", Look.IconButton(TIcon.Forward, p.surface)) {
        m.presets = m.presets.sortedBy { it.title }
        m.showToast("Sorted A-Z")
    }
    l.control(TRect(346, 8, 66, 44), "Filter", Look.IconButton(TIcon.Swap, p.surface)) {
        m.presets = m.presets.sortedByDescending { it.title }
        m.showToast("Sorted Z-A")
    }
    l.control(TRect(420, 8, 66, 44), "Search", Look.IconButton(TIcon.Search, p.surface)) {
        m.keyboard = TKeyboard("Search Presets", "", 40) { q ->
            m.keyboard = null
            m.presets = m.repository.let { repo ->
                repo.listPresetIds().mapNotNull { id ->
                    repo.loadPreset(id)?.let { if (it.title.contains(q, true) || q.isEmpty()) PresetEntry(id, it.title) else null }
                }
            }
        }
    }
    l.push(TRect(RX(115), 16, 1, 28), "", Look.Bar(p.divider, 0f))
    l.control(CLOSE_BUTTON, "Done", Look.IconButton(TIcon.Check, p.panel)) {
        m.navigate(TScreen.GRID)
    }

    // sidebar — v1.39.1: 4 fixed rows + divider + one row PER BANK overflowed
    // the 412-px panel already with the default 32-slot grid (514 px of
    // content); the bottom bank rows were cut off screen. The sidebar and the
    // bank grid now both scroll.
    val sidebar = TRect(8, 60, 256, 412)
    l.push(sidebar, "", Look.Bar(p.surface, 0f))
    val rows = listOf<Triple<String, TIcon, (() -> Unit)?>>(
        Triple("Downloads", TIcon.Download) { m.showToast("Offline build — downloads arrive with cloud") },
        Triple("Cloud Presets", TIcon.Cloud) { m.showToast("Offline build — sign in on the unit for cloud") },
        Triple("My Presets", TIcon.Folder) { null },
        Triple("Factory", TIcon.Star) { null },
    )
    val bankCountSidebar = ((m.presets.size + 7) / 8).coerceAtLeast(1)
    val sidebarContentH = rows.size * 60 + 34 + bankCountSidebar * 60
    l.scrollers.add(TScroller(sidebar) { dy ->
        m.presetsSidebarScroll = (m.presetsSidebarScroll + dy)
            .coerceIn(0f, (sidebarContentH - sidebar.h).toFloat().coerceAtLeast(0f))
    })
    sidebarRows(m, l, p, sidebar, rows, sidebar.y - m.presetsSidebarScroll.toInt())

    // bank grid (page numbers) — scrollable for the same reason
    val banks = TRect(272, 60, 112, 412)
    val bankCount = ((m.presets.size + 7) / 8).coerceAtLeast(1)
    val banksContentH = 8 + ((bankCount + 1) / 2) * 60 + 8
    l.scrollers.add(TScroller(banks) { dy ->
        m.presetsListScroll = (m.presetsListScroll + dy)
            .coerceIn(0f, (banksContentH - banks.h).toFloat().coerceAtLeast(0f))
    })
    for (b in 0 until bankCount) {
        val bx = banks.x + (b % 2) * 60
        val by = banks.y + 8 + (b / 2) * 60 - m.presetsListScroll.toInt()
        val rect = TRect(bx, by, BANK_SIZE, BANK_SIZE)
        val c = rect.intersect(banks)
        if (c == null) continue
        val current = b == m.presetBank
        l.control(c, "${b + 1}", Look.Bar(if (current) Color.Transparent else p.panel, 8f)) {
            m.presetBank = b
        }
        l.text(c, "${b + 1}", if (current) TetradFont(20, androidx.compose.ui.text.font.FontWeight.Normal) else BODY,
            if (current) p.accent else p.text, Align.Center)
    }

    // preset list — stretches to the right edge of the widened canvas
    val list = TRect(393, 60, T_WIDTH - 8 - 393, 412)
    val startIdx = m.presetBank * 8
    val page = m.presets.drop(startIdx).take(8)
    if (page.isEmpty()) {
        l.text(list, "Empty Folder", BODY, p.faint, Align.Center)
    }
    var ly = list.y
    for ((i, entry) in page.withIndex()) {
        val globalIdx = startIdx + i
        val row = TRect(list.x, ly, list.w, PRESET_ROW)
        val current = entry.id == m.preset.id
        l.control(row, entry.title, Look.ListRow(null, "", current, true, true, BODY)) {
            m.loadPreset(entry)
        }
        l.text(TRect(row.x + 16, row.cy.toInt() - 10, 48, 20), "${globalIdx / 8 + 1}${'A' + globalIdx % 8}",
            BODY, if (current) p.accent else SLOT_COLOURS[globalIdx % 8])
        l.control(TRect(row.right - 48, row.y, 48, PRESET_ROW), "Row menu", Look.Bar(Color.Transparent, 0f)) {
            m.rowMenu = globalIdx to entry
        }
        ly += PRESET_ROW
    }
}

private fun sidebarRows(m: TetradModel, l: TetradLayout, p: TetradPalette,
                        sidebar: TRect, rows: List<Triple<String, TIcon, (() -> Unit)?>>, startY: Int) {
    var y = startY
    for ((label, iconT, action) in rows) {
        val row = TRect(sidebar.x, y, sidebar.w, 60)
        val c = row.intersect(sidebar)
        if (c != null)
            l.control(c, label, Look.ListRow(iconT, "", false, false, false, BODY)) { action?.invoke() }
        y += 60
    }
    // setlist-style folders: banks
    val divider = TRect(sidebar.x, y, sidebar.w, 34)
    val dc = divider.intersect(sidebar)
    if (dc != null) l.push(dc, "", Look.Bar(p.divider, 0f))
    y += 34
    val bankCount = ((m.presets.size + 7) / 8).coerceAtLeast(1)
    for (b in 0 until bankCount) {
        val row = TRect(sidebar.x, y, sidebar.w, 60)
        val c = row.intersect(sidebar)
        if (c != null) {
            val selected = b == m.presetBank
            l.control(c, "Bank ${b + 1}", Look.ListRow(TIcon.Folder, "", selected, false, false, BODY)) {
                m.presetBank = b
            }
            // numbered folder badge
            l.push(TRect(sidebar.x + 16, row.cy.toInt() - 9, 24, 18), "", Look.Panel(p.panel, 2f))
            l.text(TRect(sidebar.x + 16, row.cy.toInt() - 9, 24, 18), "${b + 1}", CAPTION, p.canvas, Align.Center)
        }
        y += 60
    }
}

/* ── row-menu dispatcher (v1.39.1): one layout-level entry point for every
   ⋮ button. The editor-panel ⋮ ("0 to def.name") and the Looper ⋮
   ("0 to "Looper"") set a String caption that NOTHING used to render —
   the buttons looked dead ("features … not working"). Now a caption menu
   renders; PresetEntry values keep the presets browser menu. */
fun buildRowMenu(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    val (idx, entryAny) = m.rowMenu ?: return
    if (idx == -2) return // settings group dropdown — rendered by buildSettings
    when (entryAny) {
        is PresetEntry -> buildPresetRowMenu(m, l, p)
        is String -> buildCaptionRowMenu(m, l, p, entryAny)
    }
}

private fun buildCaptionRowMenu(m: TetradModel, l: TetradLayout, p: TetradPalette, caption: String) {
    val rows: List<Pair<String, (() -> Unit) ?>> = when (m.screen) {
        TScreen.LOOPER -> listOf(
            "Looper params" to { m.showToast("Add the Looper block in the Grid") },
            "Close" to null,
        )
        TScreen.GRID -> if (m.editorOpen) {
            val (lane, col) = m.selectedSlot!!
            listOf(
                "Change Model…" to { m.openPicker(lane, col, true) },
                (if (m.slotAt(lane, col)?.bypassed == true) "Engage" else "Bypass") to { m.toggleBypass(lane, col) },
                "Remove Block" to { m.removeBlock(lane, col) },
                "Close" to null,
            )
        } else {
            listOf("Close" to null)
        }
        else -> listOf("Close" to null)
    }
    val h = 48 + rows.size * 52 + 12
    val menu = TRect(RX(254), 16, 230, h)
    l.popover(menu) { m.rowMenu = null }   // v1.39.3: tap-outside closes
    l.push(menu, "", Look.Panel(p.canvas, 8f))
    l.text(TRect(menu.x + 16, menu.y + 12, menu.w - 32, 26), caption, MEDIUM_BOLD, p.text)
    var y = menu.y + 48
    for ((label, action) in rows) {
        val r = TRect(menu.x, y, menu.w, 52)
        l.control(r, label, Look.ListRow(null, "", false, false, false, BODY), onTap = {
            m.rowMenu = null
            action?.invoke()
        })
        y += 52
    }
}

private fun buildPresetRowMenu(m: TetradModel, l: TetradLayout, p: TetradPalette) {
    /* right-anchored so the widened canvas keeps it flush with the header ✓ */
    val menu = TRect(RX(294), 16, 270, 420)
    l.popover(menu) { m.rowMenu = null }   // v1.39.3: tap-outside closes
    l.push(menu, "", Look.Panel(p.canvas, 8f))
    val (idx, entryAny) = m.rowMenu!!
    val entry = entryAny as PresetEntry
    var y = menu.y + 8
    fun row(label: String, enabled: Boolean = true, onTap: (() -> Unit)? = null) {
        val r = TRect(menu.x, y, menu.w, 52)
        l.control(r, label, Look.ListRow(null, "", false, false, false, BODY), enabled = enabled, onTap = {
            m.rowMenu = null
            onTap?.invoke()
        })
        y += 52
    }
    if (idx >= 0) {
        row("Load") { m.loadPreset(entry) }
        row("Edit Name") {
            m.keyboard = TKeyboard("Edit Name", entry.title, 40) { name ->
                m.keyboard = null
                m.repository.loadPreset(entry.id)?.let { m.repository.savePreset(it.copy(title = name)) }
                m.reloadPresets()
            }
        }
        row("Delete Preset", enabled = entry.id != m.preset.id && !entry.factory) {
            m.dialog = TDialog("Delete Preset", "Delete “${entry.title}”? This cannot be undone.", "DELETE", true) {
                m.deletePreset(entry.id)
            }
        }
    } else {
        row("Looper params") { m.showToast("Add the Looper block in the Grid") }
        row("Close") {}
    }
}

/* ── Settings ──────────────────────────────────────────────────────── */
val SETTINGS_GROUPS = listOf(
    "Account", "System", "Device", "Support", "Tetrad"
)

val SETTINGS_PAGES: Map<String, List<Pair<String, TIcon>>> = mapOf(
    "Account" to listOf(
        "My Account" to TIcon.Device,
        "Backups" to TIcon.Archive,
    ),
    "System" to listOf(
        "Connection" to TIcon.Wifi,
        "CorOS Updates" to TIcon.Sync,
        "Brightness" to TIcon.Brightness,
        "Power Functions" to TIcon.Power,
        "Master Volume Knob" to TIcon.Knob,
        "Device Storage" to TIcon.Storage,
        "Factory Reset" to TIcon.Factory,
    ),
    "Device" to listOf(
        "Global Bypass" to TIcon.Power,
        "Latency Compensation" to TIcon.Timer,
        "MIDI" to TIcon.Midi,
        "MIDI Pedals" to TIcon.Pedal,
    ),
    "Support" to listOf(
        "About and Contact" to TIcon.Info,
        "Device Information" to TIcon.Display,
        "Support File" to TIcon.Archive,
        "3rd Party Licenses" to TIcon.Info,
    ),
    "Tetrad" to listOf(
        "Tetrad Updates" to TIcon.Sync,
        "Appearance" to TIcon.Palette,
        "Remote" to TIcon.Display,
        "Bluetooth" to TIcon.Bluetooth,
        "Boot Selector" to TIcon.Power,
    ),
)

/* v1.39.1: settings menu rows use a 56-px pitch so the 7-row System group
   fits the 411-px panel; the constant remains for reference. */
private const val SETTINGS_ROW = 56

fun buildSettings(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.background, 0f))
    val group = m.settingsGroup
    val page = m.settingsPageName

    if (page.isEmpty()) {
        // group dropdown + menu list
        l.control(TRect(8, 10, 256, 43), "Group", Look.Bar(p.panel, 8f)) {
            m.rowMenu = -2 to group
        }
        l.push(TRect(16, 21, 24, 24), "", Look.Glyph(groupIcon(group), 24, p.text))
        l.text(TRect(62, 10, 170, 43), group, BODY, p.text)
        l.push(TRect(233, 25, 14, 8), "", Look.Glyph(TIcon.Down, 14, p.text))
        val menu = TRect(8, 60, 256, 411)
        var y = menu.y
        /* v1.39.1: rows compacted 60→56 — the System group stacks 7 rows and
           the old 60-px pitch pushed the last row past the panel (7×60=420) */
        for ((label, iconT) in SETTINGS_PAGES[group] ?: emptyList()) {
            val row = TRect(menu.x, y, menu.w, SETTINGS_ROW)
            l.control(row, label, Look.ListRow(iconT, "", page == label, true, false, BODY)) {
                m.settingsPageName = label
            }
            y += SETTINGS_ROW
        }
        // pane: show the selected page inline (right side) when picked
        l.push(TRect(272, 60, 520, 411), "", Look.Bar(p.surface, 0f))
        l.text(TRect(288, 72, 488, 30), "Settings", LARGE, p.text)
        l.text(TRect(288, 108, 488, 26), "Select a page from the menu.", BODY, p.muted)
        if (m.rowMenu?.first == -2) buildGroupMenu(m, l, p)
    } else {
        l.control(TRect(8, 8, 98, 44), "Back", Look.IconButton(TIcon.Back, p.surface)) {
            m.settingsPageName = ""
        }
        l.text(TRect(122, 18, 500, 28), page, MEDIUM, p.text)
        buildSettingsPage(m, l, p, page)
    }
}

private fun groupIcon(g: String): TIcon = when (g) {
    "Account" -> TIcon.Device
    "System" -> TIcon.Gear
    "Device" -> TIcon.Chip
    "Support" -> TIcon.Info
    else -> TIcon.Spark
}

private fun buildGroupMenu(m: TetradModel, l: TetradLayout, p: TetradPalette) {
    val menu = TRect(8, 8, 256, 60 * SETTINGS_GROUPS.size + 8)
    l.popover(menu) { m.rowMenu = null }   // v1.39.3: tap-outside closes
    l.push(menu, "", Look.Panel(p.canvas, 8f))
    var y = menu.y + 4
    for (g in SETTINGS_GROUPS) {
        val row = TRect(menu.x, y, menu.w, 60)
        l.control(row, g, Look.ListRow(groupIcon(g), "", g == m.settingsGroup, false, false, BODY)) {
            m.settingsGroup = g
            m.rowMenu = null
        }
        y += 60
    }
}

private fun buildSettingsPage(m: TetradModel, l: TetradLayout, p: TetradPalette, page: String) {
    val pane = TRect(8, 60, T_WIDTH - 16, 411)
    when (page) {
        "Appearance" -> buildAppearance(m, l, p, pane)
        "Master Volume Knob" -> {
            l.push(pane.inset(0, 12), "", Look.Panel(p.panel, 8f))
            l.text(TRect(pane.x + 16, pane.y + 24, 400, 30), "Master Volume", LARGE, p.text)
            l.control(TRect(pane.x + 16, pane.y + 70, 240, 107), "Volume",
                Look.Knob("MASTER", (m.preset.masterVolume * 100).toInt().toString(), "%",
                    p.accent, m.preset.masterVolume, false, false, false, false),
                onDrag = { dx, dy ->
                    m.rig.setMasterVolume((m.preset.masterVolume + (dx - dy) / 160f).coerceIn(0f, 1f))
                }, dragLock = true)
            l.text(TRect(pane.x + 16, pane.y + 200, 700, 60),
                "Sets the stage output level for the native DSP engine. USB audio interfaces honour this level.",
                BODY, p.muted)
        }
        "Device Information" -> {
            l.push(pane.inset(0, 12), "", Look.Panel(p.panel, 8f))
            var y = pane.y + 24
            val info = listOf(
                "Name" to "Scriptura Stage",
                "Model" to if (m.usbDeviceName.isEmpty()) "Built-in audio" else m.usbDeviceName,
                "UI" to "Tetrad (Quad Cortex stock look)",
                "Engine" to "native-dsp (C++17)",
                "Modules" to "${RigCatalog.all.size}",
                "Presets" to "${m.presets.size}",
            )
            for ((k, v) in info) {
                l.text(TRect(pane.x + 24, y, 300, 26), k, BODY, p.muted)
                l.text(TRect(pane.x + 24, y, pane.w - 48, 26), v, BODY, p.text, Align.Right)
                y += 40
            }
        }
        "About and Contact", "Support File", "3rd Party Licenses", "Backups", "My Account",
        "Connection", "CorOS Updates", "Brightness", "Power Functions", "Device Storage",
        "Factory Reset", "Global Bypass", "Latency Compensation", "MIDI", "MIDI Pedals",
        "Tetrad Updates", "Remote", "Bluetooth", "Boot Selector" -> {
            l.push(pane.inset(0, 12), "", Look.Panel(p.panel, 8f))
            l.text(TRect(pane.x + 16, pane.y + 24, pane.w - 32, 30), page, LARGE, p.text)
            val body = when (page) {
                "Connection" -> "Wi-Fi provisioning is not available offline. USB plug-and-play audio is active — connect a class-compliant interface and it is selected automatically."
                "MIDI" -> "DIN and USB MIDI are routed through the MIDI driver filter. Use Mappings to assign CCs and program changes."
                "MIDI Pedals" -> "Set the pedal per MIDI channel in Mappings and MIDI Out."
                "Latency Compensation" -> "The native engine runs at a 128-frame burst. Compensation is applied per chain automatically."
                "Global Bypass" -> "Toggle bypass for every block from the Grid header in stomp mode."
                "CorOS Updates", "Tetrad Updates" -> "Updates arrive through the store build. This offline build runs the bundled engine."
                "Bluetooth" -> "BLE MIDI pairing is experimental in this build."
                "Remote" -> "The desktop Remote is replaced by this touch UI. Everything is on-device."
                "Boot Selector" -> "The stage UI launches directly — no boot menu is needed."
                "Factory Reset" -> "Presets live in app storage. Delete them from the Presets browser."
                "3rd Party Licenses" -> "IBM Plex Sans (OFL), Compose Multiplatform (Apache-2.0), Tetrad UI reference (GPL-3.0)."
                "My Account" -> "No account is required — everything runs offline on the device."
                else -> "This page has no adjustable settings in the offline stage build."
            }
            l.paragraph(TRect(pane.x + 16, pane.y + 64, pane.w - 32, 200), body, BODY, p.muted, 8)
        }
    }
}

private fun buildAppearance(m: TetradModel, l: TetradLayout, p: TetradPalette, pane: TRect) {
    l.push(pane.inset(0, 12), "", Look.Panel(p.panel, 8f))
    l.text(TRect(pane.x + 16, pane.y + 20, 400, 30), "Appearance", LARGE, p.text)
    val themes = listOf(
        "stock" to "Stock", "stage-contrast" to "Stage High Contrast",
        "slate" to "Slate", "ember" to "Ember",
    )
    var y = pane.y + 70
    for ((id, name) in themes) {
        val pal = themeById(id)
        val row = TRect(pane.x + 16, y, pane.w - 32, 60)
        val selected = m.themeId == id
        l.control(row, name, Look.ListRow(null, "", selected, true, false, BODY)) {
            m.setTheme(id)
        }
        // swatches
        var sx = row.right - 190
        for (c in listOf(pal.accent, pal.action, pal.warning, pal.panel, pal.background)) {
            l.push(TRect(sx, row.cy.toInt() - 10, 20, 20), "", Look.Dot(c, 10f))
            sx += 26
        }
        y += 60
    }
}

/* ── I/O ───────────────────────────────────────────────────────────── */
val IO_TABS = listOf("Input 1", "Input 2", "OUT 1/2", "OUT 3/4", "SEND 1/2", "RET 1/2", "Headphones", "USB", "EXP", "MIDI")

fun buildIo(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(PAGE_GREY, 0f))
    l.control(TRect(8, 8, 98, 44), "Back", Look.IconButton(TIcon.Back, p.surface)) { m.pop() }
    l.text(TRect(122, 8, 200, 20), "I/O SETTINGS", CAPTION, p.muted)
    l.text(TRect(122, 28, 200, 26), IO_TABS[m.ioTab.coerceIn(0, IO_TABS.size - 1)], MEDIUM, p.accent)

    // tabs — v1.39.1: the old single row started at x=336 and `break`ed past
    // x=660, so only ~4 of the 10 tabs ever appeared (the rest were invisible
    // AND untappable — "options not showing"). Tabs now own a dedicated
    // full-width row and every one of them fits.
    var tx = 8
    for ((i, tab) in IO_TABS.withIndex()) {
        val w = (estimateTextWidth(tab, 14) + 18).toInt().coerceAtLeast(52)
        val rect = TRect(tx, 56, w, 44)
        val selected = i == m.ioTab
        l.control(rect, tab, Look.Button(if (selected) BtnStyle.TabSelected else BtnStyle.TabIdle, null, SMALL_BOLD)) {
            m.ioTab = i
        }
        tx += w + 2
    }

    // jack panel (jacks shift +48 to clear the new tab row)
    val jackPanel = TRect(8, 108, T_WIDTH - 16, 184)
    l.push(jackPanel, "", Look.Panel(p.canvas, 8f))
    drawJack(l, 43, 159, JackKind.Usb, "USB", p, m.usbDeviceName.isNotEmpty())
    drawJack(l, 298, 173, JackKind.Xlr, "OUT 2/R", p, false)
    drawJack(l, 370, 173, JackKind.Xlr, "OUT 1/L", p, false)
    drawJack(l, 490, 163, JackKind.Jack, "OUT 4/R", p, false)
    drawJack(l, 490, 223, JackKind.Jack, "OUT 3/L", p, false)
    drawJack(l, 612, 163, JackKind.Jack, "SEND 2", p, false)
    drawJack(l, 612, 223, JackKind.Jack, "SEND 1", p, false)
    drawJack(l, 674, 192, JackKind.Combo, "INPUT 2", p, false)
    drawJack(l, 744, 192, JackKind.Combo, "INPUT 1", p, true)
    drawJack(l, 160, 163, JackKind.Din, "MIDI OUT", p, false)
    drawJack(l, 224, 163, JackKind.Din, "MIDI IN", p, false)
    drawJack(l, 102, 223, JackKind.Jack, "EXP 1", p, false)
    drawJack(l, 430, 163, JackKind.Jack, "PHONES", p, false)

    // parameter card: meters for the active input (compact 172-px card — the
    // old second divider row held no content)
    val card = TRect(8, 300, T_WIDTH - 16, 172)
    val colW = card.w / 5
    l.push(card, "", Look.Panel(CARD_GREY, 8f))
    for (c in 1 until 5) l.push(TRect(card.x + c * colW - 1, card.y + 15, 1, 78), "", Look.Bar(Color(0xFF1C261C), 0f))

    // meter cell (level from native engine peaks)
    val meterCell = TRect(card.x, card.y, colW, 107)
    l.text(TRect(meterCell.x + 10, meterCell.y + 6, 137, 28), "IN 1/L", BODY, p.text)
    val dbL = m.peakL
    l.text(TRect(meterCell.x + 10, meterCell.y + 40, 137, 26),
        if (dbL > -60f) decString(dbL, 1) else "-60.0", BODY, p.text)
    l.text(TRect(meterCell.x + 10, meterCell.y + 40, 137, 26), "dB", CAPTION, p.muted, Align.Right)
    l.control(TRect(meterCell.x + 8, meterCell.bottom - 28, 141, 16), "Meter",
        Look.Meter(((dbL + 60f) / 60f).coerceIn(0f, 1f), true)) {}

    val meterCell2 = TRect(card.x + colW, card.y, colW, 107)
    l.text(TRect(meterCell2.x + 10, meterCell2.y + 6, 137, 28), "OUT 1/L", BODY, p.text)
    val dbR = m.peakR
    l.text(TRect(meterCell2.x + 10, meterCell2.y + 40, 137, 26),
        if (dbR > -60f) decString(dbR, 1) else "-60.0", BODY, p.text)
    l.control(TRect(meterCell2.x + 8, meterCell2.bottom - 28, 141, 16), "Meter2",
        Look.Meter(((dbR + 60f) / 60f).coerceIn(0f, 1f), true)) {}

    // usb status cell (v1.39.1: stretch with colW — the old fixed 157 pitch
    // overlapped the OUT meter cell whenever the canvas widened past 800)
    val usbCell = TRect(card.x + 2 * colW, card.y, colW, 107)
    l.text(TRect(usbCell.x + 10, usbCell.y + 6, 137, 28), "USB", BODY, p.text)
    l.push(TRect(usbCell.x + 10, usbCell.y + 36, 137, 44),
        if (m.usbDeviceName.isEmpty()) "Built-in input" else m.usbDeviceName,
        Look.Paragraph(BODY, if (m.usbDeviceName.isEmpty()) p.muted else p.accent, 2))

    // info cell
    val infoCell = TRect(card.x + 3 * colW, card.y, colW, 107)
    l.text(TRect(infoCell.x + 10, infoCell.y + 6, 137, 28), "PLUG AND PLAY", BODY, p.text)
    l.paragraph(TRect(infoCell.x + 10, infoCell.y + 36, 137, 60),
        "Connect a class-compliant USB interface — it is selected automatically.",
        CAPTION, p.muted, 4)
}

private fun DrawScopeUnused() {}

enum class JackKind { Usb, Xlr, Jack, Combo, Din }

private fun drawJack(l: TetradLayout, cx: Int, cy: Int, kind: JackKind, label: String,
                     p: TetradPalette, active: Boolean) {
    val r = when (kind) { JackKind.Xlr, JackKind.Combo -> 32; JackKind.Usb -> 21; else -> 22 }
    l.push(TRect(cx - r, cy - r, 2 * r, 2 * r), "", Look.Dot(p.canvas, r.toFloat()))
    when (kind) {
        JackKind.Xlr -> {
            l.push(TRect(cx - 29, cy - 29, 58, 58), "", Look.Dot(if (active) p.accentFill else p.background, 29f))
            l.push(TRect(cx - 20, cy - 20, 40, 40), "", Look.Dot(p.canvas, 20f))
            l.push(TRect(cx - 17, cy - 17, 34, 34), "", Look.Dot(if (active) p.accent else p.panel, 17f))
            l.push(TRect(cx - 7 - 3, cy - 4 - 3, 6, 6), "", Look.Dot(p.canvas, 3f))
            l.push(TRect(cx + 7 - 3, cy - 4 - 3, 6, 6), "", Look.Dot(p.canvas, 3f))
            l.push(TRect(cx - 3, cy + 7 - 3, 6, 6), "", Look.Dot(p.canvas, 3f))
        }
        JackKind.Combo -> {
            l.push(TRect(cx - 21, cy - 21, 42, 42), "", Look.Dot(if (active) p.accent else p.background, 21f))
            l.push(TRect(cx - 9, cy - 9, 18, 18), "", Look.Dot(p.canvas, 9f))
        }
        JackKind.Usb -> {
            l.push(TRect(cx - 18, cy - 18, 36, 36), "", Look.Panel(if (active) p.accent else p.background, 3f))
            l.push(TRect(cx - 14, cy - 14, 28, 28), "", Look.Panel(p.canvas, 3f))
            l.push(TRect(cx - 7, cy - 3, 14, 7), "", Look.Panel(if (active) p.accent else p.panel, 1f))
        }
        JackKind.Din -> {
            l.push(TRect(cx - 19, cy - 19, 38, 38), "", Look.Dot(p.panel, 19f))
            l.push(TRect(cx - 14, cy - 14, 28, 28), "", Look.Dot(p.canvas, 14f))
            for (dx in intArrayOf(-6, 0, 6)) l.push(TRect(cx + dx - 2, cy - 6, 4, 4), "", Look.Dot(p.panel, 2f))
        }
        JackKind.Jack -> {
            l.push(TRect(cx - 21, cy - 21, 42, 42), "", Look.HexNut(if (active) p.accent else p.background))
            l.push(TRect(cx - 13, cy - 13, 26, 26), "", Look.Dot(p.canvas, 13f))
            l.push(TRect(cx - 8, cy - 8, 16, 16), "", Look.Dot(if (active) p.accent else p.panel, 8f))
        }
    }
    l.text(TRect(cx - 40, if (cy < 130) cy - r - 30 else cy + r + 8, 80, 20), label, CAPTION,
        if (active) p.text else p.muted, Align.Center)
}

/* ── Mappings ──────────────────────────────────────────────────────── */
fun buildMappings(m: TetradModel, l: TetradLayout) {
    val p = m.palette
    l.push(TRect(0, 0, T_WIDTH, T_HEIGHT), "", Look.Bar(p.background, 0f))
    l.control(TRect(8, 8, 98, 44), "Back", Look.IconButton(TIcon.Back, p.surface)) { m.pop() }
    l.text(TRect(122, 18, 400, 28), "Mappings and MIDI Out", MEDIUM, p.text)
    /* v1.39.1: right-anchored tabs + Add — the old fixed x=546/680 tabs put
       GLOBAL's right edge 8 px past the 800 canvas and the x=620 Add button
       overlapped both tabs. Now: THIS PRESET, GLOBAL, Add — evenly spaced
       from the right edge, nothing clipped, nothing overlapping. */
    l.control(TRect(RX(338), 8, 128, 44), "THIS PRESET",
        Look.Button(if (m.mappingsTab == 0) BtnStyle.TabSelected else BtnStyle.TabIdle, null, SMALL_BOLD)) {
        m.mappingsTab = 0
    }
    l.control(TRect(RX(206), 8, 128, 44), "GLOBAL",
        Look.Button(if (m.mappingsTab == 1) BtnStyle.TabSelected else BtnStyle.TabIdle, null, SMALL_BOLD)) {
        m.mappingsTab = 1
    }
    l.control(TRect(RX(74), 8, 66, 44), "Add", Look.IconButton(TIcon.Plus, p.surface)) {
        m.midiEngine.toggleLearn()
        m.showToast(if (m.midiEngine.learnArmed.value) "Move a control, then send a CC" else "MIDI learn cancelled")
    }
    /* v1.39.3: read the Compose-observed mirrors (TetradModel.midiBindings /
       .midiLearn) — the raw StateFlows are NOT observed by Compose, so the
       list and the Listening line never repainted on a quiet rig */
    val bindings = m.midiBindings
    val learnArmed = m.midiLearn
    val list = TRect(8, 88, T_WIDTH - 16, 384)
    if (bindings.isEmpty()) {
        l.text(list, "No mappings yet — press ADD and move a knob or send a CC.", BODY, p.faint, Align.Center)
        return
    }
    var y = list.y
    val entries = bindings.entries.sortedBy { it.key }
    for ((key, target) in entries) {
        if (y > list.bottom - 64) break
        val row = TRect(list.x, y, list.w, 64)
        val label = when (target) {
            is com.scriptura.metropulse.rig.MidiMappingEngine.Target.Knob -> "Knob — ${target.param.uppercase()} (lane ${target.lane + 1}, slot ${target.slot + 1})"
            is com.scriptura.metropulse.rig.MidiMappingEngine.Target.Action -> "Action — ${target.name}"
        }
        val keyLabel = if (key >= 128) "Note ${key - 128}" else "CC $key"
        l.push(row, "", Look.Bar(p.panel, 8f))
        l.push(TRect(row.x + 12, row.cy.toInt() - 20, 40, 40), "", Look.Glyph(TIcon.Midi, 32, p.text))
        l.text(TRect(row.x + 64, row.y + 8, 300, 26), keyLabel, MEDIUM, p.text)
        l.text(TRect(row.x + 64, row.y + 34, 500, 22), label, CAPTION, p.muted)
        l.control(TRect(row.right - 48, row.y, 48, 64), "Remove", Look.Bar(Color.Transparent, 0f)) {
            m.midiEngine.removeBinding(key)
        }
        l.push(TRect(row.right - 48 + 12, row.cy.toInt() - 12, 24, 24), "", Look.Glyph(TIcon.Trash, 24, p.faint))
        y += 72
    }
    if (learnArmed) {
        l.text(TRect(16, 56, 600, 22), "Listening… send a MIDI CC to map it.", BODY, p.accent)
    }
}

/* type alias into the engine's Target hierarchy */
typealias MidiMappingEngineTarget = com.scriptura.metropulse.rig.MidiMappingEngine.Target
