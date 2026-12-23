/* TetradModel.kt — the Tetrad touch-UI state machine and the bridge into the
   native rig engine: navigation stack, scenes, chain edits, presets, looper,
   tuner, tempo, MIDI/USB plug-and-play. All UI reads run through Compose
   snapshot state; every edit writes through to LiveRigManager / native DSP. */
package com.scriptura.metropulse.tetrad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.scriptura.metropulse.audio.MetronomeConfig
import com.scriptura.metropulse.audio.MetronomeEngine
import com.scriptura.metropulse.core.ClickType
import com.scriptura.metropulse.rig.*
import kotlinx.coroutines.flow.StateFlow

/* ── screens ───────────────────────────────────────────────────────── */
enum class TScreen { GRID, GIG, PRESETS, PICKER, SETTINGS, IO, TUNER, LOOPER, TEMPO, MAPPINGS, EXPRESSION }

/* ── scenes ────────────────────────────────────────────────────────── */
data class TScene(val name: String, val swatch: Int)

/* ── dialogs ───────────────────────────────────────────────────────── */
data class TDialog(
    val title: String,
    val body: String,
    val confirmLabel: String = "CONFIRM",
    val danger: Boolean = false,
    val onConfirm: () -> Unit = {},
)
class TKeyboard(
    val title: String,
    initial: String,
    val maxLength: Int = 40,
    val onDone: (String) -> Unit,
) {
    var text: String by mutableStateOf(initial)
    var layer by mutableStateOf(0)      // 0 letters, 1 digits, 2 symbols
    var shift by mutableStateOf(0)      // 0 off, 1 once, 2 locked
}
class TNumeric(
    val title: String,
    val min: Float, val max: Float,
    val decimals: Int, val unit: String,
    initial: Float,
    val onDone: (Float) -> Unit,
) {
    var text: String by mutableStateOf(format(initial, decimals))
    companion object {
        fun format(v: Float, decimals: Int): String =
            if (decimals == 0) v.toInt().toString() else String.format("%.${decimals}f", v)
    }
}

data class PresetEntry(val id: String, val title: String)

/* ── the model ─────────────────────────────────────────────────────── */
class TetradModel(
    val rig: LiveRigManager,
    val engineBridge: RigEngineBridge,
    val repository: PresetRepository,
    val midiEngine: MidiMappingEngine,
    private val usb: UsbAudioDriver,
    private val midiDriver: MidiControllerDriver,
    private val metronomeProvider: () -> MetronomeEngine?,
) {
    /** Created on first access only (audio hardware must never init at app start). */
    val metronome: MetronomeEngine? get() = metronomeProvider()
    /* navigation */
    var screens by mutableStateOf(listOf(TScreen.GRID)); private set
    val screen: TScreen get() = screens.last()

    /* theme */
    var palette by mutableStateOf(TetradPalette.STOCK)
    var themeId by mutableStateOf("stock")

    /* scenes */
    var scenes by mutableStateOf(
        listOf(
            TScene("Intro", 0), TScene("Verse", 3), TScene("Chorus", 2), TScene("Lead", 6),
            TScene("Bridge", 8), TScene("Clean", 4), TScene("Drive", 9), TScene("Outro", 5),
        )
    )
    var selectedScene by mutableStateOf(1)
    var sceneMenuOpen by mutableStateOf(false)
    var sceneDraft by mutableStateOf(false)
    var draftSceneIdx by mutableStateOf(0)
    var draftSceneName by mutableStateOf("")
    var draftSceneSwatch by mutableStateOf(0)

    /* chain selection */
    var selectedSlot by mutableStateOf<Pair<Int, Int>?>(null)
    val editorOpen: Boolean get() = selectedSlot != null && screen == TScreen.GRID
    var editorTab by mutableStateOf(0)
    var focusedKnob by mutableStateOf(-1)
    var gigMode by mutableStateOf(1)          // 0 preset, 1 scene, 2 stomp
    var blockDrag by mutableStateOf<Pair<Pair<Int, Int>, Pair<Float, Float>>?>(null)
    var searchMode by mutableStateOf(false)

    /* picker */
    var pickerTarget by mutableStateOf<Pair<Int, Int>?>(null)
    var pickerReplace by mutableStateOf(false)
    var pickerCategory by mutableStateOf<RigCategory?>(null)
    var pickerQuery by mutableStateOf("")

    /* presets */
    var presets by mutableStateOf(listOf<PresetEntry>())
    var presetBank by mutableStateOf(0)
    var saveTargetOpen by mutableStateOf(false)
    var saveTargetSlot by mutableStateOf<Int?>(null)
    var dirty by mutableStateOf(false)

    /* overlays */
    var mainMenu by mutableStateOf(false)
    var rowMenu by mutableStateOf<Pair<Int, Any>?>(null) // (preset index, PresetEntry | caption)
    var dialog by mutableStateOf<TDialog?>(null)
    var keyboard by mutableStateOf<TKeyboard?>(null)
    var keyboardPurpose by mutableStateOf("name")
    var numeric by mutableStateOf<TNumeric?>(null)
    var toast by mutableStateOf("" to 0L)
    var dropZoneActive by mutableStateOf(false)
    var pendingSaveName by mutableStateOf("")
    var sceneMenuCopy by mutableStateOf(false)

    /* scroll offsets (persist per list while the UI lives) */
    var pickerCatScroll by mutableStateOf(0f)
    var pickerModelScroll by mutableStateOf(0f)
    var presetsSidebarScroll by mutableStateOf(0f)
    var presetsListScroll by mutableStateOf(0f)
    var settingsMenuScroll by mutableStateOf(0f)

    /* io / settings / mappings */
    var ioTab by mutableStateOf(0)
    var settingsPage by mutableStateOf(0)
    var settingsGroup by mutableStateOf("Tetrad")
    var settingsPageName by mutableStateOf("")
    var mappingsTab by mutableStateOf(0)

    /* tempo */
    var bpm by mutableStateOf(100)
    var beats by mutableStateOf(4)
    var clickVolume by mutableStateOf(0.85)
    var clickSound by mutableStateOf(0)
    var beatDots by mutableStateOf(-1)   // current beat from engine (-1 idle)
    var metronomePlaying by mutableStateOf(false)

    /* tuner */
    var tunerRef by mutableStateOf(440f)
    var tunerMuted by mutableStateOf(false)
    var liveTuner by mutableStateOf(true)

    /* live meters */
    var peakL by mutableStateOf(-60f)
    var peakR by mutableStateOf(-60f)
    var pitchHz by mutableStateOf(-1f)
    var loopHead by mutableStateOf(0.0)
    val transport: StateFlow<LiveRigManager.Transport> = rig.transport
    val loopSeconds: StateFlow<Double> = rig.loopSeconds

    /* usb plug-and-play */
    var usbDeviceName by mutableStateOf("")       // "" = built-in mic/input
    var usbCount by mutableStateOf(0)
    private var lastUsbCount = 0

    val preset: RigPreset get() = rig.preset.value

    /* ── init ──────────────────────────────────────────────────────── */
    init {
        reloadPresets()
        restoreUiPrefs()
        usb.start()
        usb.applyProfile(preset.instrument)
        runCatching {
            midiDriver.start { status, d1, d2 ->
                midiEngine.onMidi(status, d1, d2)
                if ((status and 0xF0) == 0xC0) onProgramChange(d1)
            }
        }
        watchUsb()
    }

    private fun watchUsb() {
        // polled from TetradStage ticker: usbCount is read there each 50 ms
    }

    /** Called by the stage ticker; raises a toast the moment a USB interface
     *  appears or disappears (plug-and-play). */
    fun pollUsb() {
        val devices = usb.devices.value
        usbCount = devices.size
        usbDeviceName = devices.firstOrNull()?.name ?: ""
        if (usbCount != lastUsbCount) {
            if (usbCount > lastUsbCount) showToast("USB audio: ${usbDeviceName.ifEmpty { "interface" }} connected")
            else if (usbCount < lastUsbCount) showToast("USB audio disconnected — using built-in input")
            lastUsbCount = usbCount
            usb.applyProfile(preset.instrument)
        }
    }

    fun onProgramChange(pc: Int) {
        val list = presets
        if (list.isEmpty()) return
        val idx = pc % list.size
        loadPreset(list[idx])
    }

    fun onProgramChangeRaw(pc: Int) = onProgramChange(pc)

    /* ── navigation ────────────────────────────────────────────────── */
    fun navigate(s: TScreen) {
        mainMenu = false; rowMenu = null
        screens = when (s) {
            TScreen.GRID -> listOf(TScreen.GRID)
            TScreen.GIG -> listOf(TScreen.GRID, TScreen.GIG)
            TScreen.PRESETS -> listOf(TScreen.GRID, TScreen.PRESETS)
            else -> if (screens.contains(s)) screens.take(screens.indexOf(s) + 1) else screens + s
        }
    }

    fun pop() {
        if (screens.size > 1) screens = screens.dropLast(1) else screens = listOf(TScreen.GRID)
    }

    fun back(): Boolean {
        keyboard?.let { keyboard = null; return true }
        numeric?.let { numeric = null; return true }
        dialog?.let { dialog = null; return true }
        if (mainMenu) { mainMenu = false; return true }
        if (rowMenu != null) { rowMenu = null; return true }
        if (sceneDraft) { sceneDraft = false; return true }
        if (sceneMenuOpen) { sceneMenuOpen = false; return true }
        if (saveTargetOpen) { saveTargetOpen = false; return true }
        if (pickerTarget != null) { closePicker(); return true }
        if (selectedSlot != null) { selectedSlot = null; return true }
        pop(); return screens.size > 1
    }

    /* ── toast ─────────────────────────────────────────────────────── */
    fun showToast(msg: String) {
        toast = msg to nowMs()
    }

    fun toastActive(now: Long): String? {
        val (text, at) = toast
        return if (text.isNotEmpty() && now - at < 2500) text else null
    }

    /* ── chain edits ───────────────────────────────────────────────── */
    fun slotAt(lane: Int, col: Int): RigSlot? = preset.lanes.getOrNull(lane)?.getOrNull(col)

    fun selectSlot(lane: Int, col: Int) {
        selectedSlot = lane to col
        editorTab = 0
        focusedKnob = -1
        rig.selectSlot(lane, col)
    }

    fun selectSlotOrPicker(lane: Int, col: Int) {
        val s = slotAt(lane, col)
        if (s == null) {
            openPicker(lane, col, replace = false)
        } else {
            selectSlot(lane, col)
        }
    }

    fun closeEditor() {
        selectedSlot = null
        rig.selectSlot(null, null)
    }

    fun toggleBypass(lane: Int, col: Int) {
        val s = slotAt(lane, col) ?: return
        rig.setBypassed(lane, col, !s.bypassed)
        dirty = true
    }

    fun removeBlock(lane: Int, col: Int) {
        rig.clearSlot(lane, col)
        if (selectedSlot == lane to col) selectedSlot = null
        dirty = true
    }

    fun moveBlock(fromLane: Int, fromCol: Int, toLane: Int, toCol: Int) {
        if (fromLane == toLane && fromCol == toCol) return
        rig.moveSlot(fromLane, fromCol, toLane, toCol)
        dirty = true
    }

    fun adjustParam(lane: Int, col: Int, key: String, pos: Float) {
        val def = RigCatalog.byId(slotAt(lane, col)?.moduleId ?: return) ?: return
        val idx = def.paramKeys.indexOf(key)
        val range = def.params.getOrNull(idx) ?: return
        val (min, max) = range[0] to range[1]
        rig.setParam(lane, col, key, min + (max - min) * pos.coerceIn(0f, 1f))
        dirty = true
    }

    fun paramPos(lane: Int, col: Int, key: String): Float {
        val s = slotAt(lane, col) ?: return 0f
        val def = RigCatalog.byId(s.moduleId) ?: return 0f
        val idx = def.paramKeys.indexOf(key)
        val range = def.params.getOrNull(idx) ?: return 0f
        val v = s.params[key] ?: range[2]
        val (min, max) = range[0] to range[1]
        return if (max > min) ((v - min) / (max - min)).coerceIn(0f, 1f) else 0f
    }

    fun paramValue(lane: Int, col: Int, key: String): Float {
        val s = slotAt(lane, col) ?: return 0f
        val def = RigCatalog.byId(s.moduleId) ?: return 0f
        val idx = def.paramKeys.indexOf(key)
        val range = def.params.getOrNull(idx) ?: return 0f
        return s.params[key] ?: range[2]
    }

    /* ── picker ────────────────────────────────────────────────────── */
    fun openPicker(lane: Int, col: Int, replace: Boolean) {
        pickerTarget = lane to col
        pickerReplace = replace
        pickerCategory = null
        pickerQuery = ""
    }

    fun closePicker() {
        pickerTarget = null
        pickerReplace = false
    }

    fun pickModule(moduleId: Int) {
        val (lane, col) = pickerTarget ?: return
        val asset = preset.lanes.getOrNull(lane)?.getOrNull(col)?.asset
        rig.assignModule(lane, col, moduleId, asset)
        if (pickerReplace && selectedSlot == null) selectSlot(lane, col)
        dirty = true
        closePicker()
        showToast("${RigCatalog.byId(moduleId)?.name ?: "Block"} added")
    }

    /* ── presets ───────────────────────────────────────────────────── */
    fun reloadPresets() {
        val ids = repository.listPresetIds()
        presets = ids.map { id -> PresetEntry(id, repository.loadPreset(id)?.title ?: id) }
    }

    fun loadPreset(entry: PresetEntry) {
        if (repository.loadIntoLive(entry.id)) {
            selectedSlot = null
            dirty = false
            showToast("Loaded ${entry.title}")
            if (screen != TScreen.GRID) screens = listOf(TScreen.GRID)
            usb.applyProfile(preset.instrument)
        } else showToast("Could not load preset")
    }

    fun newPreset() {
        val base = preset.copy(
            id = uniqueId(),
            title = "New Preset",
            lanes = List(4) { List(8) { null } },
            midiMap = emptyMap(),
        )
        rig.loadPreset(base)
        repository.savePreset(base)
        selectedSlot = null
        dirty = false
        reloadPresets()
        showToast("Created New Preset")
    }

    fun saveAs(name: String, slotIndex: Int?) {
        val id = uniqueId()
        val p = preset.copy(id = id, title = name)
        repository.savePreset(p)
        rig.loadPreset(p)
        dirty = false
        reloadPresets()
        showToast("Saved $name")
    }

    /** Save-as target slot 0..31 (bank 1-4, letters A-H). Occupied slots are overwritten. */
    fun saveToSlot(slotIndex: Int, name: String) {
        val existing = presets.getOrNull(slotIndex)
        if (existing != null) {
            val p = preset.copy(id = existing.id, title = name)
            repository.savePreset(p)
            rig.loadPreset(p)
            dirty = false
            reloadPresets()
            showToast("Saved into $name — replaced ${existing.title}")
        } else {
            saveAs(name, slotIndex)
        }
    }

    fun deletePreset(id: String) {
        val path = "${rigPresetsDir()}/$id.json"
        rigDeleteFile(path)
        reloadPresets()
        showToast("Preset deleted")
    }

    fun renamePreset(name: String) {
        val p = preset.copy(title = name)
        rig.loadPreset(p)
        repository.savePreset(p)
        dirty = false
        reloadPresets()
        showToast("Renamed")
    }

    /* ── scenes ────────────────────────────────────────────────────── */
    fun selectScene(i: Int) {
        selectedScene = i
        showToast("Scene ${'A' + i}: ${scenes[i].name}")
    }

    fun openSceneDraft(i: Int) {
        draftSceneIdx = i
        draftSceneName = scenes[i].name
        draftSceneSwatch = scenes[i].swatch
        sceneDraft = true
    }

    fun commitSceneDraft() {
        val s = scenes.toMutableList()
        s[draftSceneIdx] = TScene(draftSceneName.trim().ifEmpty { "Scene ${'A' + draftSceneIdx}" }, draftSceneSwatch)
        scenes = s
        sceneDraft = false
        saveUiPrefs()
    }

    fun copySceneTo(from: Int, to: Int) {
        // copy = select target (names/colors stay per-scene)
        selectedScene = to
        showToast("Scene ${'A' + to} selected")
    }

    /* ── looper ────────────────────────────────────────────────────── */
    fun looperTap(action: Int) {
        // 0 duplicate 1 one-shot 2 half-speed 3 punch-in 4 overdub 5 play 6 reverse 7 undo
        when (action) {
            4 -> rig.transportAction(
                if (transport.value == LiveRigManager.Transport.REC) LiveRigManager.Transport.OVERDUB
                else LiveRigManager.Transport.STOPPED
            )
            5 -> rig.transportAction(
                if (transport.value == LiveRigManager.Transport.PLAY) LiveRigManager.Transport.STOPPED
                else LiveRigManager.Transport.PLAY
            )
            7 -> showToast("Looper: Undo")
            else -> {
                if (loopSeconds.value <= 0.5) rig.allocateLoop(60.0)
                showToast("Looper: ${listOf("Duplicate", "One Shot", "Half Speed", "Punch In", "Overdub", "Play", "Reverse", "Undo")[action]}")
            }
        }
        dirty = true
    }

    fun looperRecord() {
        if (loopSeconds.value <= 0.5) rig.allocateLoop(60.0)
        rig.transportAction(
            if (transport.value == LiveRigManager.Transport.REC) LiveRigManager.Transport.PLAY
            else LiveRigManager.Transport.REC
        )
    }

    /* ── tempo ─────────────────────────────────────────────────────── */
    fun metronomeConfig() = MetronomeConfig(
        bpm = bpm, beats = beats, volume = clickVolume,
        type = ClickType.entries[clickSound % ClickType.entries.size],
    )

    fun toggleMetronome() {
        val m = metronome ?: return
        if (metronomePlaying) {
            m.stop(); metronomePlaying = false; beatDots = -1
        } else {
            m.start(metronomeConfig()); metronomePlaying = true
        }
    }

    fun changeBpm(v: Int) {
        bpm = v.coerceIn(20, 300)
        if (metronomePlaying) metronome?.update(metronomeConfig())
        saveUiPrefs()
    }

    fun tapTempo() {
        val now = nowMs()
        val last = lastTapMs
        lastTapMs = now
        if (last > 0 && now - last < 2500) {
            val interval = (now - last).toFloat()
            val newBpm = (60000f / interval).toInt().coerceIn(20, 300)
            changeBpm(newBpm)
        }
    }
    private var lastTapMs = 0L

    /* ── tuner ─────────────────────────────────────────────────────── */
    fun changeTunerRef(v: Float) {
        tunerRef = v.coerceIn(430f, 450f)
    }

    /* ── persistence (scenes, theme, tempo prefs) ──────────────────── */
    private fun uiPrefsPath() = "${rigPresetsDir()}/.tetrad-ui.json"
    private val uiJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    @kotlinx.serialization.Serializable
    private data class UiPrefs(
        val scenes: List<List<Int>> = emptyList(),   // name codepoints? keep simple: name index refs
        val sceneNames: List<String> = emptyList(),
        val sceneSwatches: List<Int> = emptyList(),
        val theme: String = "stock",
        val bpm: Int = 100,
    )

    private fun restoreUiPrefs() {
        val text = rigReadText(uiPrefsPath()) ?: return
        val prefs = runCatching { uiJson.decodeFromString<UiPrefs>(text) }.getOrNull() ?: return
        if (prefs.sceneNames.size == 8 && prefs.sceneSwatches.size == 8) {
            scenes = (0 until 8).map { TScene(prefs.sceneNames[it], prefs.sceneSwatches[it]) }
        }
        themeId = prefs.theme
        palette = themeById(prefs.theme)
        bpm = prefs.bpm
    }

    fun saveUiPrefs() {
        val prefs = UiPrefs(
            sceneNames = scenes.map { it.name },
            sceneSwatches = scenes.map { it.swatch },
            theme = themeId,
            bpm = bpm,
        )
        rigWriteText(uiPrefsPath(), uiJson.encodeToString(UiPrefs.serializer(), prefs))
    }

    fun setTheme(id: String) {
        themeId = id
        palette = themeById(id)
        saveUiPrefs()
    }

    /* ── meters poll (stage ticker) ────────────────────────────────── */
    fun pollMeters() {
        rig.pollMeters()
        val (l, r) = rig.peaks.value
        peakL = l; peakR = r
        pitchHz = rig.pitchHz.value
        loopHead = rig.headSeconds.value
        if (metronomePlaying) beatDots = metronomeProvider()?.beat?.value ?: -1
        pollUsb()
    }

    fun shutdown() {
        if (metronomePlaying) metronome?.stop()
        midiDriver.stop()
        usb.stop()
        engineBridge.stopAudio()
    }
}

/* ── helpers ───────────────────────────────────────────────────────── */
fun themeById(id: String): TetradPalette = when (id) {
    "stage-contrast" -> TetradPalette.STAGE_CONTRAST
    "slate" -> TetradPalette.SLATE
    "ember" -> TetradPalette.EMBER
    else -> TetradPalette.STOCK
}

/** Monotonic clock for toast windows / tap tempo. */
private val bootMark = kotlin.time.TimeSource.Monotonic.markNow()
fun nowMs(): Long = bootMark.elapsedNow().inWholeMilliseconds

fun uniqueId(): String =
    "preset-" + kotlin.random.Random.nextInt(0x100000, 0xFFFFFFF).toString(16) +
        "-" + nowMs().toString(16)

/** Category hue for a rig module (QC stock block colours). */
fun blockHue(moduleId: Int, category: RigCategory): Color = when (moduleId) {
    RigModules.EQ7 -> BlockHue.EQ
    RigModules.IR_CUSTOM -> BlockHue.CAB
    else -> when (category) {
        RigCategory.DYNAMICS -> BlockHue.DYNAMICS
        RigCategory.OVERDRIVE -> BlockHue.DRIVE
        RigCategory.AMP -> BlockHue.AMP
        RigCategory.CAB_EQ -> BlockHue.CAB
        RigCategory.MODULATION -> BlockHue.MODULATION
        RigCategory.DELAY -> BlockHue.TIME
        RigCategory.PITCH -> BlockHue.PITCH
        RigCategory.REVERB -> BlockHue.TIME
        RigCategory.UTILITY -> BlockHue.NEUTRAL
    }
}

fun blockIcon(moduleId: Int, category: RigCategory): TIcon = when (moduleId) {
    RigModules.GATE, RigModules.COMP -> TIcon.Dyn
    RigModules.WAH -> TIcon.Drive
    RigModules.CAB412V30, RigModules.CAB212JEN, RigModules.CAB810, RigModules.ACBODY, RigModules.IR_CUSTOM -> TIcon.Cab
    RigModules.EQ7 -> TIcon.EqBars
    RigModules.NAM, RigModules.TWIN65, RigModules.TOPBOOST30, RigModules.PLEXI59,
    RigModules.DUALRECT, RigModules.I6505, RigModules.BASS810HEAD,
    RigModules.WOODWORK, RigModules.KEYS -> TIcon.Amp
    RigModules.CHORUS, RigModules.PHASER4, RigModules.FLANGER, RigModules.TREMOLO, RigModules.ROTARY -> TIcon.Mod
    RigModules.BBD_ECHO, RigModules.DIG_DELAY -> TIcon.Wave
    RigModules.POLY_SHIFT, RigModules.SUB_OCT -> TIcon.PitchShift
    RigModules.SPRING63, RigModules.HALL_SHIMMER -> TIcon.Verb
    RigModules.VOLPED -> TIcon.Pedal
    else -> when (category) {
        RigCategory.OVERDRIVE -> TIcon.Drive
        RigCategory.DYNAMICS -> TIcon.Dyn
        RigCategory.AMP -> TIcon.Amp
        RigCategory.CAB_EQ -> TIcon.Cab
        RigCategory.MODULATION -> TIcon.Mod
        RigCategory.DELAY -> TIcon.Wave
        RigCategory.PITCH -> TIcon.PitchShift
        RigCategory.REVERB -> TIcon.Verb
        RigCategory.UTILITY -> TIcon.Pedal
    }
}

private val PARAM_LABELS = mapOf(
    "thresh" to "THRESH", "release" to "RELEASE", "depth" to "DEPTH",
    "gainRed" to "GAIN RED", "ratio" to "RATIO", "makeup" to "MAKEUP",
    "drive" to "DRIVE", "tone" to "TONE", "level" to "LEVEL",
    "inputTrim" to "INPUT TRIM", "outputTrim" to "OUTPUT TRIM", "character" to "CHARACTER",
    "lowCut" to "LOW CUT", "highCut" to "HIGH CUT", "mix" to "MIX",
    "time" to "TIME", "repeats" to "REPEATS", "pingpong" to "PING PONG",
)

private val PARAM_UNITS = mapOf(
    "thresh" to "dB", "release" to "ms", "depth" to "%",
    "gainRed" to "dB", "ratio" to ":1", "makeup" to "dB",
    "inputTrim" to "dB", "outputTrim" to "dB", "character" to "%",
    "lowCut" to "Hz", "highCut" to "Hz", "mix" to "%",
    "time" to "ms", "repeats" to "%", "pingpong" to "%", "level" to "%",
)

fun paramLabel(key: String): String = PARAM_LABELS[key] ?: key.uppercase()
fun paramUnit(key: String): String = PARAM_UNITS[key] ?: ""

fun formatParam(key: String, v: Float): String {
    return when (key) {
        "time", "release", "lowCut", "highCut" -> if (v >= 1000) String.format("%.1fk", v / 1000f) else v.toInt().toString()
        "ratio" -> String.format("%.1f", v)
        else -> if (v == v.toInt().toFloat()) v.toInt().toString() else String.format("%.1f", v)
    }
}

/* tuner note math */
fun noteFor(freq: Float, ref: Float): Pair<String, Float>? {
    if (freq <= 0f) return null
    val names = listOf("C", "C#/Db", "D", "D#/Eb", "E", "F", "F#/Gb", "G", "G#/Ab", "A", "A#/Bb", "B")
    val midi = 69.0 + 12.0 * kotlin.math.log2(freq / ref.toDouble())
    val rounded = kotlin.math.round(midi).toInt()
    val cents = ((midi - rounded) * 100).toFloat()
    val name = names[((rounded % 12) + 12) % 12]
    return name to cents
}

/** Stomp-mode footswitch letters: blocks in chain order get A..H. */
fun stompAssignments(preset: RigPreset): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>()
    for (lane in 0 until 4) for (col in 0 until 8) {
        if (out.size >= 8) break
        if (preset.lanes[lane][col] != null) out.add(lane to col)
    }
    return out
}
