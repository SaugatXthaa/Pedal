/* LiveRigManager.kt — single source of truth for the running rig.
   Bridges the Compose UI (any thread) to the native engine:
   • every UI edit writes serialisable state AND pushes the delta to C++
   • engine handles are platform-native (JNI on Android, cinterop on iOS)
   • no locks on the audio path — only atomic slot assignment.
   Workstation: 8 scenes (A-H) with full-lane snapshots, 4 stage modes,
   drum machine (9 styles, 40-240 BPM), 10-band master output EQ and the
   EXP1/2 expression-pedal matrix. */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class LiveRigManager(private val engineBridge: RigEngineBridge) {

    private val _preset = MutableStateFlow(defaultPreset())
    val preset: StateFlow<RigPreset> = _preset

    private val _selectedSlot = MutableStateFlow<Pair<Int, Int>?>(null)
    val selectedSlot: StateFlow<Pair<Int, Int>?> = _selectedSlot

    private val _peaks = MutableStateFlow(Pair(-60f, -60f))
    val peaks: StateFlow<Pair<Float, Float>> = _peaks

    private val _pitchHz = MutableStateFlow(-1f)
    val pitchHz: StateFlow<Float> = _pitchHz

    private val _loopSeconds = MutableStateFlow(60.0)
    val loopSeconds: StateFlow<Double> = _loopSeconds

    private val _transport = MutableStateFlow(Transport.STOPPED)
    val transport: StateFlow<Transport> = _transport

    private val _headSeconds = MutableStateFlow(0.0)
    val headSeconds: StateFlow<Double> = _headSeconds

    private val _loopReverse = MutableStateFlow(false)
    val loopReverse: StateFlow<Boolean> = _loopReverse

    private val _loopHalf = MutableStateFlow(false)
    val loopHalf: StateFlow<Boolean> = _loopHalf

    enum class Transport { STOPPED, REC, PLAY, OVERDUB }

    fun selectSlot(lane: Int?, index: Int?) {
        _selectedSlot.value = if (lane == null || index == null) null else lane to index
    }

    fun assignModule(lane: Int, index: Int, moduleId: Int, asset: String? = null) {
        val p = _preset.value
        /* start every fresh module from its CATALOG defaults (in catalog
           units) so a newly-dropped pedal/amp is audible immediately */
        val defaults = RigCatalog.defaultParams(moduleId)
        val lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot ->
                if (l == lane && s == index) RigSlot(lane, index, moduleId, bypassed = false, params = defaults, asset = asset) else slot
            }
        }
        _preset.value = p.copy(lanes = lanes)
        engineBridge.assignSlot(lane, index, moduleId)
        defaults.forEach { (k, v) ->
            val pIdx = RigCatalog.byId(moduleId)?.params?.firstOrNull { it.key == k }?.index ?: -1
            if (pIdx >= 0) engineBridge.setParam(lane, index, pIdx, v)
        }
        if (asset != null && (moduleId == RigModules.NAM || moduleId == RigModules.NAM_AMP || RigCatalog.byId(moduleId)?.arch == "NAM")) engineBridge.loadNam(asset, lane, index)
        if (asset != null && (moduleId == RigModules.IR_CUSTOM || RigCatalog.byId(moduleId)?.arch == "IR")) engineBridge.loadIr(asset, lane, index, 80f, 12000f)
    }

    fun clearSlot(lane: Int, index: Int) {
        val p = _preset.value
        _preset.value = p.copy(lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot -> if (l == lane && s == index) null else slot }
        })
        engineBridge.clearSlot(lane, index)
        if (_selectedSlot.value == lane to index) _selectedSlot.value = null
    }

    fun setParam(lane: Int, index: Int, key: String, value: Float) {
        val p = _preset.value
        _preset.value = p.copy(lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot ->
                if (l == lane && s == index && slot != null)
                    slot.copy(params = slot.params + (key to value)) else slot
            }
        })
        val slot = _preset.value.lanes[lane][index] ?: return
        val def = RigCatalog.byId(slot.moduleId) ?: return
        val pIdx = def.params.firstOrNull { it.key == key }?.index ?: -1
        if (pIdx >= 0) engineBridge.setParam(lane, index, pIdx, value)
    }

    fun setBypassed(lane: Int, index: Int, bypassed: Boolean) {
        val p = _preset.value
        _preset.value = p.copy(lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot -> if (l == lane && s == index && slot != null) slot.copy(bypassed = bypassed) else slot }
        })
        engineBridge.setBypass(lane, index, bypassed)
    }

    /* PHASE Ø — native-engine polarity slot (persisted in the slot params
       map as "phase", pushed to rig_set_phase on load and on toggle). */
    fun setPhase(lane: Int, index: Int, phase: Boolean) {
        val p = _preset.value
        _preset.value = p.copy(lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot ->
                if (l == lane && s == index && slot != null)
                    slot.copy(params = slot.params + ("phase" to (if (phase) 1f else 0f)))
                else slot
            }
        })
        engineBridge.setPhase(lane, index, phase)
    }

    fun moveSlot(fromLane: Int, fromSlot: Int, toLane: Int, toSlot: Int) {
        val p = _preset.value
        val moved = p.lanes[fromLane][fromSlot] ?: return
        val swapped = p.lanes[toLane][toSlot]
        val lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, _ ->
                when {
                    l == fromLane && s == fromSlot -> swapped
                    l == toLane && s == toSlot -> moved
                    else -> p.lanes[l][s]
                }
            }
        }
        _preset.value = p.copy(lanes = lanes)
        /* re-push the FULL state of both slots — the old code only pushed
           moduleId, so params/bypass/NAM assets were silently reset */
        fun pushSlot(slot: RigSlot?, lane: Int, idx: Int) {
            if (slot == null) { engineBridge.clearSlot(lane, idx); return }
            engineBridge.assignSlot(lane, idx, slot.moduleId)
            val def = RigCatalog.byId(slot.moduleId)
            slot.params.forEach { (k, v) ->
                val pIdx = def?.params?.firstOrNull { it.key == k }?.index ?: -1
                if (pIdx >= 0) engineBridge.setParam(lane, idx, pIdx, v)
            }
            engineBridge.setBypass(lane, idx, slot.bypassed)
            slot.asset?.let {
                if (slot.moduleId == RigModules.NAM) engineBridge.loadNam(it, lane, idx)
                if (slot.moduleId == RigModules.IR_CUSTOM) engineBridge.loadIr(it, lane, idx, 80f, 12000f)
            }
        }
        pushSlot(moved, toLane, toSlot)
        pushSlot(swapped, fromLane, fromSlot)
        if (_selectedSlot.value == fromLane to fromSlot) _selectedSlot.value = toLane to toSlot
    }

    /* ── routing (4 modes) + crossover split ─────────────────────────── */
    fun setRouting(mode: RigRoutingMode) {
        val p = _preset.value
        _preset.value = p.copy(mode = mode)
        engineBridge.setRouting(mode, p.splitBalances[0], p.splitBalances[1])
        if (mode == RigRoutingMode.CROSSOVER) engineBridge.setCrossover(p.crossoverHz)
    }

    fun setSplitBalance(pair: Int, value: Float) {
        val p = _preset.value
        val bals = p.splitBalances.toMutableList().also { it[pair] = value }
        _preset.value = p.copy(splitBalances = bals)
        engineBridge.setRouting(p.mode, bals[0], bals[1])
    }

    fun setCrossoverHz(hz: Float) {
        _preset.value = _preset.value.copy(crossoverHz = hz.coerceIn(80f, 500f))
        engineBridge.setCrossover(hz)
    }

    fun setInstrument(inst: RigInstrument) {
        _preset.value = _preset.value.copy(instrument = inst)
        engineBridge.setInstrument(inst)
    }

    fun setMasterVolume(v: Float) { engineBridge.setMasterVolume(v); _preset.value = _preset.value.copy(masterVolume = v) }
    fun setStereoWidth(pct: Float) { engineBridge.setStereoWidth(pct); _preset.value = _preset.value.copy(stereoWidth = pct) }
    fun setRoomAir(pct: Float) { engineBridge.setRoomAir(pct); _preset.value = _preset.value.copy(roomAir = pct) }
    fun setLoopLevel(v: Float) = engineBridge.setLoopLevel(v)

    /* ── workstation: scenes A-H · stage modes · drum · EQ · EXP ─────── */
    /* <1 ms scene recall: the full lane snapshot is pushed through the
       same atomic slot-assignment path the engine already uses. */
    fun recallScene(index: Int) {
        val p = _preset.value
        if (index !in p.scenes.indices) return
        val scene = p.scenes[index]
        val updated = if (scene.stored) p.copy(
            mode = scene.mode,
            splitBalances = scene.splitBalances,
            lanes = scene.lanes,
            activeScene = index
        ) else p.copy(activeScene = index)
        _preset.value = updated
        if (scene.stored) loadPreset(updated)   /* pushes all slots + routing */
    }

    fun storeScene(index: Int) {
        val p = _preset.value
        val scenes = p.scenes.toMutableList().also {
            it[index] = RigScene(
                name = ('A' + index).toString(),
                mode = p.mode,
                splitBalances = p.splitBalances,
                lanes = p.lanes.map { row -> row.map { s -> s?.copy() } },
                stored = true
            )
        }
        _preset.value = p.copy(scenes = scenes, activeScene = index)
    }

    fun setStageMode(mode: RigStageMode) {
        _preset.value = _preset.value.copy(stageMode = mode)
    }

    fun setBpm(bpm: Int) {
        val p = _preset.value
        _preset.value = p.copy(bpm = bpm.coerceIn(40, 240))
        engineBridge.setDrum(p.drumStyle, _preset.value.bpm.toFloat(), p.drumLevel)
    }

    fun setDrum(style: Int, level: Float? = null) {
        val p = _preset.value
        val lvl = level ?: p.drumLevel
        _preset.value = p.copy(drumStyle = style, drumLevel = lvl)
        engineBridge.setDrum(style, p.bpm.toFloat(), lvl)
    }

    fun setOutputEqBand(band: Int, gain: Float) {
        val p = _preset.value
        val eq = p.outputEq.toMutableList().also { it[band] = gain.coerceIn(-15f, 15f) }
        _preset.value = p.copy(outputEq = eq)
        engineBridge.setOutputEq(eq.toFloatArray())
    }

    fun updateExpBinding(pedal: Int, binding: ExpBinding) {
        val p = _preset.value
        _preset.value = if (pedal == 0) p.copy(exp1 = binding) else p.copy(exp2 = binding)
        val def = if (binding.lane >= 0 && binding.slot >= 0)
            RigCatalog.byId(_preset.value.lanes[binding.lane][binding.slot]?.moduleId ?: 0) else null
        val pIdx = def?.params?.firstOrNull { it.key == binding.param }?.index ?: -1
        engineBridge.setExpMap(pedal, binding.cc, binding.lane, binding.slot,
            if (pIdx >= 0) pIdx else binding.paramIndex, binding.lo, binding.hi)
    }

    /* ── looper: transport + undo/redo + reverse + half-speed ────────── */
    fun allocateLoop(seconds: Double) {
        _loopSeconds.value = seconds
        engineBridge.looperAllocate(seconds)
    }
    fun transportAction(t: Transport) {
        _transport.value = t
        engineBridge.looperTransport(
            when (t) {
                Transport.STOPPED -> 0
                Transport.REC -> 1
                Transport.PLAY -> 2
                Transport.OVERDUB -> 3
            }
        )
    }
    fun clearLoop() { engineBridge.looperClear(); _transport.value = Transport.STOPPED; _headSeconds.value = 0.0 }
    fun setLoopPlayback(reverse: Boolean, halfSpeed: Boolean) {
        _loopReverse.value = reverse; _loopHalf.value = halfSpeed
        engineBridge.looperSetPlayback(reverse, halfSpeed)
    }
    fun loopUndo(redo: Boolean): Boolean = engineBridge.looperUndo(redo)

    /* ── tap tempo: last 4 taps → quarter-note ms pushed to DIG_DELAY slots ── */
    private val tapMarks = ArrayDeque<TimeMark>()
    fun tapTempo(): Double? {
        val now = TimeSource.Monotonic.markNow()
        val last = tapMarks.lastOrNull()
        tapMarks.addLast(now)
        while (tapMarks.size > 4) tapMarks.removeFirst()
        if (tapMarks.size >= 2 && last != null) {
            val gaps = tapMarks.zipWithNext { a, b -> (b.elapsedNow() - a.elapsedNow()).inWholeMilliseconds }.filter { it in 200..2000 }
            if (gaps.isEmpty()) return null
            val bpm = 60000.0 / gaps.average()
            setBpm(bpm.toInt().coerceIn(40, 240))
            val ms = (60000.0 / bpm).coerceIn(80.0, 1200.0).toFloat()
            /* sync every Digital Delay slot's TIME to the tapped quarter note */
            val p = _preset.value
            p.lanes.forEachIndexed { l, row -> row.forEachIndexed { s, slot ->
                if (slot != null && slot.moduleId == RigModules.DIG_DELAY)
                    setParam(l, s, "time", ms)
            } }
            return bpm
        }
        return null
    }

    /* UI polling (driven from a withFrameNanos loop) */
    fun pollMeters() {
        _peaks.value = engineBridge.readPeaks() to engineBridge.readPeakR()
        _pitchHz.value = engineBridge.readPitch()
        if (_transport.value != Transport.STOPPED) _headSeconds.value = engineBridge.loopHead()
    }

    fun exportLoop(path: String, fmt: LoopFormat, flacLevel: Int = 5): Int =
        engineBridge.looperExport(path, when (fmt) {
            LoopFormat.FLAC24 -> 0
            LoopFormat.FLAC16 -> 1
            LoopFormat.WAV24 -> 2
        }, flacLevel)

    fun pollExport(job: Int): Int = engineBridge.exportPoll(job)

    fun loadPreset(p: RigPreset) {
        _preset.value = p
        engineBridge.setInstrument(p.instrument)
        engineBridge.setRouting(p.mode, p.splitBalances[0], p.splitBalances[1])
        if (p.mode == RigRoutingMode.CROSSOVER) engineBridge.setCrossover(p.crossoverHz)
        engineBridge.setMasterVolume(p.masterVolume)
        engineBridge.setStereoWidth(p.stereoWidth)
        engineBridge.setRoomAir(p.roomAir)
        engineBridge.setOutputEq(p.outputEq.toFloatArray())
        engineBridge.setDrum(p.drumStyle, p.bpm.toFloat(), p.drumLevel)
        p.lanes.forEachIndexed { l, row -> row.forEachIndexed { s, slot ->
            when (slot) {
                null -> engineBridge.clearSlot(l, s)
                else -> {
                    engineBridge.assignSlot(l, s, slot.moduleId)
                    val def = RigCatalog.byId(slot.moduleId)
                    slot.params.forEach { (k, v) ->
                        val pIdx = def?.params?.firstOrNull { it.key == k }?.index ?: -1
                        if (pIdx >= 0) engineBridge.setParam(l, s, pIdx, v)
                    }
                    engineBridge.setBypass(l, s, slot.bypassed)
                    engineBridge.setPhase(l, s, (slot.params["phase"] ?: 0f) != 0f)
                }
            }
        } }
        _selectedSlot.value = null
    }

    fun loadFactoryPreset(index: Int): Boolean {
        if (index !in FactoryPresets.all.indices) return false
        loadPreset(FactoryPresets.all[index])
        return true
    }

    companion object {
        fun defaultPreset(): RigPreset = RigPreset(
            id = "1A",
            title = "1A • STAGE DUAL-RIG (.NAM)",
            instrument = RigInstrument.GUITAR,
            mode = RigRoutingMode.PARALLEL,
            lanes = listOf(
                listOf(
                    RigSlot(0, 0, RigModules.GATE, params = mapOf("thresh" to -52f, "release" to 90f, "depth" to 80f)),
                    RigSlot(0, 1, RigModules.TS808, params = mapOf("gain" to 52f, "tone" to 55f, "level" to 70f)),
                    RigSlot(0, 2, RigModules.NAM, asset = "models/custom_amp.nam"),
                    RigSlot(0, 3, RigModules.CAB412V30),
                    null, null, null, null
                ),
                listOf(
                    RigSlot(1, 0, RigModules.EQ7),
                    RigSlot(1, 1, RigModules.BBD_ECHO, params = mapOf("time" to 380f, "repeats" to 35f, "mix" to 55f)),
                    null, null, null, null, null, null
                ),
                listOf(RigSlot(2, 0, RigModules.SPRING63), null, null, null, null, null, null, null),
                listOf(null, null, null, null, null, null, null, null)
            )
        )
    }
}
