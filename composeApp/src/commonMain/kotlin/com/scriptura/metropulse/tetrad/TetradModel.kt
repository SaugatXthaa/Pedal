/* TetradModel.kt — the Tetrad touch-UI state machine and the bridge into the
   native rig engine (230-model catalog): navigation stack, QC scenes (real
   snapshots), chain edits, presets + factory bank, looper (reverse/half/undo),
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
        fun format(v: Float, decimals: Int): String = decString(v, decimals)
    }
}

data class PresetEntry(val id: String, val title: String, val factory: Boolean = false)

/* platform binding of the duplex engine into the USB hot-plug driver
   (top-level expect: expect-class member additions trip a Kotlin 2.0.21
   JVM backend bug) */
expect fun usbBindEngine(driver: UsbAudioDriver, bridge: RigEngineBridge, sampleRateHz: Int)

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

    /* scene swatch colours are UI state; the snapshots themselves are rig-native */
    var swatchIdx by mutableStateOf(listOf(0, 3, 2, 6, 8, 4, 9, 5))
    var sceneMenuOpen by mutableStateOf(false)
    var sceneMenuCopy by mutableStateOf(false)
    var sceneDraft by mutableStateOf(false)
    var draftSceneIdx by mutableStateOf(0)
    var draftSceneName by mutableStateOf("")
    var draftSceneSwatch by mutableStateOf(0)

    val scenes: List<RigScene> get() = preset.scenes
    val selectedScene: Int get() = preset.activeScene

    /* chain selection */
    var selectedSlot by mutableStateOf<Pair<Int, Int>?>(null)
    val editorOpen: Boolean get() = selectedSlot != null && screen == TScreen.GRID
    var editorTab by mutableStateOf(0)
    var focusedKnob by mutableStateOf(-1)
    var blockDrag by mutableStateOf<Pair<Pair<Int, Int>, Pair<Float, Float>>?>(null)
    var searchMode by mutableStateOf(false)

    /* picker */
    var pickerTarget by mutableStateOf<Pair<Int, Int>?>(null)
    var pickerReplace by mutableStateOf(false)
    var pickerCategory by mutableStateOf<RigCategoryGroup?>(null)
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

    /* scroll offsets (persist per list while the UI lives) */
    var pickerCatScroll by mutableStateOf(0f)
    var pickerModelScroll by mutableStateOf(0f)
    var pickerRailScroll by mutableStateOf(0f)
    var mainMenuScroll by mutableStateOf(0f)
    var presetsSidebarScroll by mutableStateOf(0f)
    var presetsListScroll by mutableStateOf(0f)
    var settingsMenuScroll by mutableStateOf(0f)
    /* v1.39.3: block-editor parameter card — 31 catalog modules (incl. the
     * .nam capture host) carry 12 params and the old fixed 2-row card could
     * only ever show 10, so their last knobs were invisible and untunable */
    var editorParamScroll by mutableStateOf(0f)

    /* io / settings / mappings */
    var ioTab by mutableStateOf(0)
    var settingsPage by mutableStateOf(0)
    var settingsGroup by mutableStateOf("Tetrad")
    var settingsPageName by mutableStateOf("")
    var mappingsTab by mutableStateOf(0)

    /* tempo */
    var beats by mutableStateOf(4)
    var clickVolume by mutableStateOf(0.85)
    var clickSound by mutableStateOf(0)
    var beatDots by mutableStateOf(-1)
    var metronomePlaying by mutableStateOf(false)
    val bpm: Int get() = preset.bpm

    /* tuner */
    var tunerRef by mutableStateOf(440f)
    var tunerMuted by mutableStateOf(false)
    var liveTuner by mutableStateOf(true)

    /* looper playback flags (reverse / half speed) */
    var loopReverse by mutableStateOf(false)
    var loopHalf by mutableStateOf(false)

    /* live meters */
    var peakL by mutableStateOf(-60f)
    var peakR by mutableStateOf(-60f)
    var pitchHz by mutableStateOf(-1f)
    var loopHead by mutableStateOf(0.0)
    val transport: StateFlow<LiveRigManager.Transport> = rig.transport
    val loopSeconds: StateFlow<Double> = rig.loopSeconds

    /* v1.39.2 — the whole stage layout reads the rig through
     * rig.preset.value, a StateFlow Compose does NOT observe. On a rig with
     * live meter jitter the 50 ms poll wrote changing peaks and the stage
     * recomposed as a side effect — but on a SILENT rig (guitar unplugged,
     * flat peaks) nothing invalidated composition, so knob drags, block
     * picks and bypass toggles changed the STATE while the SCREEN stayed
     * frozen: "the knobs don't work / nothing shows up". presetRev is a
     * Compose-observed revision bumped by the poll ONLY when the preset
     * object actually changed — instant (≤50 ms) repaints on real edits,
     * zero idle recomposition on a quiet rig (keeps 144 Hz cheap). */
    private var lastPresetRef: RigPreset? = null
    var presetRev by mutableStateOf(0)
        private set

    /* usb plug-and-play */
    var usbDeviceName by mutableStateOf("")
    var usbCount by mutableStateOf(0)
    private var lastUsbCount = 0

    val preset: RigPreset get() = rig.preset.value

    /* ── init ──────────────────────────────────────────────────────── */
    init {
        reloadPresets()
        restoreUiPrefs()
        usb.start()
        usbBindEngine(usb, engineBridge, 48000)
        usb.applyProfile(preset.instrument)
        runCatching {
            midiDriver.start { status, d1, d2 ->
                midiEngine.onMidi(status, d1, d2)
                if ((status and 0xF0) == 0xC0) onProgramChange(d1)
            }
        }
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

    fun moduleDef(moduleId: Int): CatalogModuleItem? = RigCatalog.byId(moduleId)

    fun selectSlot(lane: Int, col: Int) {
        selectedSlot = lane to col
        editorTab = 0
        focusedKnob = -1
        editorParamScroll = 0f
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
        rowMenu = null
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

    fun adjustParam(lane: Int, col: Int, spec: ParamSpec, pos: Float) {
        rig.setParam(lane, col, spec.key, spec.min + (spec.max - spec.min) * pos.coerceIn(0f, 1f))
        dirty = true
    }

    fun paramPos(lane: Int, col: Int, spec: ParamSpec): Float {
        val s = slotAt(lane, col) ?: return 0f
        val v = s.params[spec.key] ?: spec.def
        return if (spec.max > spec.min) ((v - spec.min) / (spec.max - spec.min)).coerceIn(0f, 1f) else 0f
    }

    fun paramValue(lane: Int, col: Int, spec: ParamSpec): Float {
        val s = slotAt(lane, col) ?: return spec.def
        return s.params[spec.key] ?: spec.def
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
        /* v1.39.3: resolve the preset object directly so its saved MIDI-learn
         * bindings (midiMap) are restored into the mapping engine — the old
         * path loaded the rig state but silently dropped every mapping. */
        val loaded = if (entry.factory) {
            FactoryPresets.all.firstOrNull { it.id == entry.id }
        } else repository.loadPreset(entry.id)
        val ok = if (loaded != null) { rig.loadPreset(loaded); true } else false
        if (ok) {
            midiEngine.restoreBindings(loaded?.midiMap ?: emptyMap())
            selectedSlot = null
            dirty = false
            showToast("Loaded ${entry.title}")
            if (screen != TScreen.GRID) screens = listOf(TScreen.GRID)
            usb.applyProfile(preset.instrument)
        } else showToast("Could not load preset")
    }

    fun newPreset() {
        val base = LiveRigManager.defaultPreset().copy(
            id = uniqueId(),
            title = "New Preset",
            lanes = List(4) { List(8) { null } },
            midiMap = emptyMap(),
        )
        rig.loadPreset(base)
        midiEngine.restoreBindings(emptyMap())
        repository.savePreset(base)
        selectedSlot = null
        dirty = false
        reloadPresets()
        showToast("Created New Preset")
    }

    fun saveAs(name: String, slotIndex: Int?) {
        val id = uniqueId()
        /* v1.39.3: persist the live MIDI-learn bindings with the preset */
        val p = preset.copy(id = id, title = name, midiMap = bindingsForPreset())
        repository.savePreset(p)
        rig.loadPreset(p)
        dirty = false
        reloadPresets()
        showToast("Saved $name")
    }

    /** Save-as target slot 0..31 (bank 1-4, letters A-H). Occupied slots are overwritten. */
    fun saveToSlot(slotIndex: Int, name: String) {
        val existing = presets.getOrNull(slotIndex)
        if (existing != null && !existing.factory) {
            val p = preset.copy(id = existing.id, title = name, midiMap = bindingsForPreset())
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

    /* ── scenes (QC snapshots) ─────────────────────────────────────── */
    fun selectScene(i: Int) {
        rig.recallScene(i)
        showToast("Scene ${'A' + i}: ${scenes[i].name}")
        dirty = true
    }

    fun openSceneDraft(i: Int) {
        draftSceneIdx = i
        draftSceneName = scenes[i].name
        draftSceneSwatch = swatchIdx[i]
        sceneDraft = true
    }

    fun commitSceneDraft() {
        // store the CURRENT chain state into the scene slot with the new name.
        // v1.39.3 bug-hunt fix: the old code called rig.recallScene(draftSceneIdx)
        // FIRST — that loaded the scene's OLD snapshot over the live chain,
        // destroying the user's current edits, and storeScene then wrote that
        // old content straight back (scene never changed + live chain lost).
        // storeScene() alone snapshots the live lanes into the slot and marks
        // it active — exactly what "SAVE" must do.
        rig.storeScene(draftSceneIdx)
        // rename: RigScene name is immutable in the snapshot API — rewrite via preset copy
        val scenes = preset.scenes.toMutableList()
        scenes[draftSceneIdx] = scenes[draftSceneIdx].copy(
            name = draftSceneName.trim().ifEmpty { "Scene ${'A' + draftSceneIdx}" }, stored = true
        )
        rig.loadPreset(preset.copy(scenes = scenes, activeScene = draftSceneIdx))
        val sw = swatchIdx.toMutableList()
        sw[draftSceneIdx] = draftSceneSwatch
        swatchIdx = sw
        sceneDraft = false
        saveUiPrefs()
        dirty = true
    }

    fun copySceneTo(from: Int, to: Int) {
        val src = scenes.getOrNull(from) ?: return
        val list = scenes.toMutableList()
        list[to] = src.copy(name = src.name)
        rig.loadPreset(preset.copy(scenes = list))
        dirty = true
        showToast("Scene ${'A' + from} copied into ${'A' + to}")
    }

    /* ── stage mode (QC header mode row) ───────────────────────────── */
    fun cycleStageMode() {
        val next = when (preset.stageMode) {
            RigStageMode.PRESET -> RigStageMode.SCENE
            RigStageMode.SCENE -> RigStageMode.STOMP
            RigStageMode.STOMP -> RigStageMode.PRESET
            RigStageMode.HYBRID -> RigStageMode.PRESET
        }
        rig.setStageMode(next)
        dirty = true
    }

    /* ── looper ────────────────────────────────────────────────────── */
    fun looperTap(action: Int) {
        // 0 duplicate 1 one-shot 2 half-speed 3 punch-in 4 overdub 5 play 6 reverse 7 undo
        when (action) {
            2 -> {
                loopHalf = !loopHalf
                engineBridge.looperSetPlayback(loopReverse, loopHalf)
                showToast(if (loopHalf) "Half Speed ON" else "Half Speed OFF")
            }
            /* v1.39.3: OVERDUB now behaves like every looper — toggles
             * PLAY↔OVERDUB and arms from REC. The old mapping sent a tap
             * while PLAYING straight to STOPPED. */
            4 -> rig.transportAction(
                when (transport.value) {
                    LiveRigManager.Transport.OVERDUB -> LiveRigManager.Transport.PLAY
                    LiveRigManager.Transport.PLAY -> LiveRigManager.Transport.OVERDUB
                    LiveRigManager.Transport.REC -> LiveRigManager.Transport.OVERDUB
                    LiveRigManager.Transport.STOPPED -> LiveRigManager.Transport.STOPPED
                }
            )
            5 -> rig.transportAction(
                if (transport.value == LiveRigManager.Transport.PLAY) LiveRigManager.Transport.STOPPED
                else LiveRigManager.Transport.PLAY
            )
            6 -> {
                loopReverse = !loopReverse
                engineBridge.looperSetPlayback(loopReverse, loopHalf)
                showToast(if (loopReverse) "Reverse ON" else "Reverse OFF")
            }
            7 -> {
                val undone = engineBridge.looperUndo(false)
                showToast(if (undone) "Looper: Undo" else "Nothing to undo")
            }
            /* 0/1/3 — the native engine exposes no duplicate/one-shot/punch-in
             * entry point; the tiles allocate the loop buffer and say so
             * honestly instead of pretending the action fired. */
            else -> {
                if (loopSeconds.value <= 0.5) rig.allocateLoop(60.0)
                showToast("Looper: ${listOf("Duplicate", "One Shot", "Half Speed", "Punch In", "Overdub", "Play", "Reverse", "Undo")[action]} — buffer armed")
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
        val clamped = v.coerceIn(20, 300)
        rig.setBpm(clamped)
        if (metronomePlaying) metronome?.update(metronomeConfig())
        saveUiPrefs()
    }

    fun tapTempo() {
        /* v1.39.3: delegate to the rig's 4-tap averaging tap tempo — the old
         * local single-interval estimate jumped the BPM wildly and skipped
         * the DIG_DELAY time-sync the engine-side implementation carries. */
        val bpm = rig.tapTempo() ?: return
        if (metronomePlaying) metronome?.update(metronomeConfig())
        saveUiPrefs()
    }
    private var lastTapMs = 0L

    /* ── tuner ─────────────────────────────────────────────────────── */
    fun changeTunerRef(v: Float) {
        tunerRef = v.coerceIn(430f, 450f)
    }

    /* ── MIDI learn bindings (MAPPINGS screen) ─────────────────────── */
    /* v1.39.3: the MAPPINGS screen read MidiMappingEngine.bindings/.learnArmed
     * StateFlows DIRECTLY during composition — Compose does not observe
     * StateFlow.value, so on a quiet rig (no meter jitter) the list and the
     * "Listening…" line never repainted. These Compose-observed mirrors are
     * refreshed by the stage poll (~20 Hz). */
    var midiBindings by mutableStateOf<Map<Int, MidiMappingEngine.Target>>(emptyMap())
        private set
    var midiLearn by mutableStateOf(false)
        private set

    /** Serialise the live MIDI-learn bindings into the preset's midiMap. */
    fun bindingsForPreset(): Map<String, MidiBinding> =
        midiBindings.entries.associate { (k, t) ->
            val key = if (k >= 128) "note-${k - 128}" else k.toString()
            key to when (t) {
                is MidiMappingEngine.Target.Knob -> MidiBinding("knob", t.lane, t.slot, t.param, "")
                is MidiMappingEngine.Target.Action -> MidiBinding("action", -1, -1, "", t.name)
            }
        }

    /** Live click-volume change: applies to the RUNNING metronome too and
     *  persists (the old Tempo knob only mutated state — the change reached
     *  the engine on the next start, and was lost on restart). */
    fun changeClickVolume(v: Double) {
        clickVolume = v.coerceIn(0.0, 1.0)
        if (metronomePlaying) metronome?.update(metronomeConfig())
        saveUiPrefs()
    }

    fun changeBeats(v: Int) {
        beats = v
        if (metronomePlaying) metronome?.update(metronomeConfig())
        saveUiPrefs()
    }

    fun cycleClickSound() {
        clickSound = (clickSound + 1) % ClickTypeCount
        if (metronomePlaying) metronome?.update(metronomeConfig())
        saveUiPrefs()
    }

    /* ── persistence (theme, swatches, click prefs) ────────────────── */
    private fun uiPrefsPath() = "${rigPresetsDir()}/.tetrad-ui.json"
    private val uiJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    @kotlinx.serialization.Serializable
    private data class UiPrefs(
        val sceneSwatches: List<Int> = emptyList(),
        val theme: String = "stock",
        val clickVolume: Double = 0.85,
        val clickSound: Int = 0,
        val beats: Int = 4,
    )

    private fun restoreUiPrefs() {
        val text = rigReadText(uiPrefsPath()) ?: return
        val prefs = runCatching { uiJson.decodeFromString<UiPrefs>(text) }.getOrNull() ?: return
        if (prefs.sceneSwatches.size == 8) swatchIdx = prefs.sceneSwatches
        themeId = prefs.theme
        palette = themeById(prefs.theme)
        clickVolume = prefs.clickVolume
        clickSound = prefs.clickSound
        beats = prefs.beats
    }

    fun saveUiPrefs() {
        val prefs = UiPrefs(
            sceneSwatches = swatchIdx,
            theme = themeId,
            clickVolume = clickVolume,
            clickSound = clickSound,
            beats = beats,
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
        loopReverse = rig.loopReverse.value
        loopHalf = rig.loopHalf.value
        /* v1.39.2: mirror rig preset changes into observed Compose state —
         * the layout builders read rig.preset.value directly (StateFlow, NOT
         * observed), so without this bump a knob drag / block pick / bypass
         * toggle on a silent rig never repainted the stage. */
        val p = rig.preset.value
        if (p !== lastPresetRef) {
            lastPresetRef = p
            presetRev++
        }
        if (metronomePlaying) beatDots = metronomeProvider()?.beat?.value ?: -1
        /* v1.39.3: refresh the Compose-observed MIDI-learn mirrors the
         * MAPPINGS screen reads (the StateFlows themselves are unobserved) */
        midiBindings = midiEngine.bindings.value
        midiLearn = midiEngine.learnArmed.value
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

/** QC stock block colour for a catalog module (fixed data hues). */
fun blockHue(item: CatalogModuleItem): Color = when (item.key) {
    "eq7", "eq5", "eq3" -> BlockHue.EQ
    "ir" -> BlockHue.CAB
    else -> when (item.category) {
        RigCategoryGroup.DRIVE -> BlockHue.DRIVE
        RigCategoryGroup.AMPLIFIERS -> BlockHue.AMP
        RigCategoryGroup.CABINETS -> BlockHue.CAB
        RigCategoryGroup.MODULATION -> BlockHue.MODULATION
        RigCategoryGroup.DELAY -> BlockHue.TIME
        RigCategoryGroup.REVERB -> BlockHue.TIME
        RigCategoryGroup.DYNAMICS_EQ -> BlockHue.DYNAMICS
        RigCategoryGroup.PITCH_SYNTH -> BlockHue.PITCH
        RigCategoryGroup.UTILITY -> BlockHue.NEUTRAL
    }
}

fun blockIcon(item: CatalogModuleItem): TIcon = when (item.category) {
    RigCategoryGroup.AMPLIFIERS -> TIcon.Amp
    RigCategoryGroup.CABINETS -> TIcon.Cab
    RigCategoryGroup.DRIVE -> TIcon.Drive
    RigCategoryGroup.MODULATION -> TIcon.Mod
    RigCategoryGroup.DELAY -> TIcon.Wave
    RigCategoryGroup.REVERB -> TIcon.Verb
    RigCategoryGroup.DYNAMICS_EQ -> TIcon.Dyn
    RigCategoryGroup.PITCH_SYNTH -> TIcon.PitchShift
    RigCategoryGroup.UTILITY -> TIcon.Pedal
}

fun categoryName(c: RigCategoryGroup): String = when (c) {
    RigCategoryGroup.AMPLIFIERS -> "Amps"
    RigCategoryGroup.CABINETS -> "Cabs & IR"
    RigCategoryGroup.DRIVE -> "Drive"
    RigCategoryGroup.MODULATION -> "Modulation"
    RigCategoryGroup.DELAY -> "Delay"
    RigCategoryGroup.REVERB -> "Reverb"
    RigCategoryGroup.DYNAMICS_EQ -> "Dynamics & EQ"
    RigCategoryGroup.PITCH_SYNTH -> "Pitch & Synth"
    RigCategoryGroup.UTILITY -> "Utility"
}

fun blockIconForCategory(c: RigCategoryGroup): TIcon = when (c) {
    RigCategoryGroup.AMPLIFIERS -> TIcon.Amp
    RigCategoryGroup.CABINETS -> TIcon.Cab
    RigCategoryGroup.DRIVE -> TIcon.Drive
    RigCategoryGroup.MODULATION -> TIcon.Mod
    RigCategoryGroup.DELAY -> TIcon.Wave
    RigCategoryGroup.REVERB -> TIcon.Verb
    RigCategoryGroup.DYNAMICS_EQ -> TIcon.Dyn
    RigCategoryGroup.PITCH_SYNTH -> TIcon.PitchShift
    RigCategoryGroup.UTILITY -> TIcon.Pedal
}

/* numeric formatting per unit family */
fun formatSpec(spec: ParamSpec, v: Float): String = when {
    spec.unit == "Hz" && v >= 1000 -> decString(v / 1000f, 1) + "k"
    spec.unit == "Hz" || spec.unit == "ms" -> kotlin.math.round(v).toInt().toString()
    v == v.toInt().toFloat() -> v.toInt().toString()
    else -> decString(v, 1)
}

/* ── multiplatform decimal formatting (java.util.String.format is JVM-only) ── */
private val POW10 = intArrayOf(1, 10, 100, 1000, 10000)

fun decString(v: Float, decimals: Int): String {
    if (decimals <= 0) return kotlin.math.round(v).toInt().toString()
    val p = POW10[decimals.coerceIn(1, 4)]
    val scaled = kotlin.math.round(v * p).toInt()
    val sign = if (scaled < 0) "-" else ""
    val a = kotlin.math.abs(scaled)
    val ip = a / p
    var frac = (a % p).toString()
    while (frac.length < decimals) frac = "0" + frac
    return sign + ip.toString() + "." + frac
}

fun signedString(v: Float, decimals: Int): String =
    (if (v >= 0f) "+" else "-") + decString(kotlin.math.abs(v), decimals)

fun mmss(seconds: Double): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return (total / 60).toString() + ":" + (total % 60).toString().padStart(2, '0')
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
