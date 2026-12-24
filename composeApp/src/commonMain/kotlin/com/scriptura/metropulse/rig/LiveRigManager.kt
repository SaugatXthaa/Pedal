/* LiveRigManager.kt — single source of truth for the running rig.
   Bridges the Compose UI (any thread) to the native engine:
   • every UI edit writes serialisable state AND pushes the delta to C++
   • engine handles are platform-native (JNI on Android, cinterop on iOS)
   • no locks on the audio path — only atomic slot assignment. */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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

    enum class Transport { STOPPED, REC, PLAY, OVERDUB }

    fun selectSlot(lane: Int?, index: Int?) {
        _selectedSlot.value = if (lane == null || index == null) null else lane to index
    }

    fun assignModule(lane: Int, index: Int, moduleId: Int, asset: String? = null) {
        val p = _preset.value
        val lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot -> if (l == lane && s == index) RigSlot(lane, index, moduleId, bypassed = false, asset = asset) else slot }
        }
        _preset.value = p.copy(lanes = lanes)
        engineBridge.assignSlot(lane, index, moduleId)
        if (asset != null && moduleId == RigModules.NAM) engineBridge.loadNam(asset, lane, index)
        if (asset != null && moduleId == RigModules.IR_CUSTOM) engineBridge.loadIr(asset, lane, index, 80f, 12000f)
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
        val pIdx = def.paramKeys.indexOf(key)
        if (pIdx >= 0) engineBridge.setParam(lane, index, pIdx, value)
    }

    fun setBypassed(lane: Int, index: Int, bypassed: Boolean) {
        val p = _preset.value
        _preset.value = p.copy(lanes = p.lanes.mapIndexed { l, row ->
            row.mapIndexed { s, slot -> if (l == lane && s == index && slot != null) slot.copy(bypassed = bypassed) else slot }
        })
        engineBridge.setBypass(lane, index, bypassed)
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
        engineBridge.assignSlot(toLane, toSlot, moved.moduleId)
        swapped?.let { engineBridge.assignSlot(fromLane, fromSlot, it.moduleId) }
            ?: engineBridge.clearSlot(fromLane, fromSlot)
        if (_selectedSlot.value == fromLane to fromSlot) _selectedSlot.value = toLane to toSlot
    }

    fun setRouting(mode: RigRoutingMode) {
        val p = _preset.value
        _preset.value = p.copy(mode = mode)
        engineBridge.setRouting(mode, p.splitBalances[0], p.splitBalances[1])
    }

    fun setSplitBalance(pair: Int, value: Float) {
        val p = _preset.value
        val bals = p.splitBalances.toMutableList().also { it[pair] = value }
        _preset.value = p.copy(splitBalances = bals)
        engineBridge.setRouting(p.mode, bals[0], bals[1])
    }

    fun setInstrument(inst: RigInstrument) {
        _preset.value = _preset.value.copy(instrument = inst)
        engineBridge.setInstrument(inst)
    }

    fun setMasterVolume(v: Float) { engineBridge.setMasterVolume(v); _preset.value = _preset.value.copy(masterVolume = v) }
    fun setStereoWidth(pct: Float) { engineBridge.setStereoWidth(pct); _preset.value = _preset.value.copy(stereoWidth = pct) }
    fun setRoomAir(pct: Float) { engineBridge.setRoomAir(pct); _preset.value = _preset.value.copy(roomAir = pct) }
    fun setLoopLevel(v: Float) = engineBridge.setLoopLevel(v)

    fun loadPreset(p: RigPreset) {
        _preset.value = p
        engineBridge.setInstrument(p.instrument)
        engineBridge.setRouting(p.mode, p.splitBalances[0], p.splitBalances[1])
        engineBridge.setMasterVolume(p.masterVolume)
        engineBridge.setStereoWidth(p.stereoWidth)
        engineBridge.setRoomAir(p.roomAir)
        p.lanes.forEachIndexed { l, row -> row.forEachIndexed { s, slot ->
            when (slot) {
                null -> engineBridge.clearSlot(l, s)
                else -> {
                    engineBridge.assignSlot(l, s, slot.moduleId)
                    val def = RigCatalog.byId(slot.moduleId)
                    slot.params.forEach { (k, v) ->
                        val pIdx = def?.paramKeys?.indexOf(k) ?: -1
                        if (pIdx >= 0) engineBridge.setParam(l, s, pIdx, v)
                    }
                    engineBridge.setBypass(l, s, slot.bypassed)
                }
            }
        } }
        _selectedSlot.value = null
    }

    /* ── looper ─────────────────────────────────────────────────────── */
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

    companion object {
        fun defaultPreset(): RigPreset = RigPreset(
            id = "1A",
            title = "1A • STAGE DUAL-RIG (.NAM)",
            instrument = RigInstrument.GUITAR,
            mode = RigRoutingMode.PARALLEL,
            lanes = listOf(
                listOf(
                    RigSlot(0, 0, RigModules.GATE, params = mapOf("thresh" to -52f, "release" to 0.09f, "depth" to 0.8f)),
                    RigSlot(0, 1, RigModules.TS808, params = mapOf("drive" to 52f, "tone" to 55f, "level" to 70f)),
                    RigSlot(0, 2, RigModules.NAM, asset = "models/custom_amp.nam"),
                    RigSlot(0, 3, RigModules.CAB412V30),
                    null, null, null, null
                ),
                listOf(
                    RigSlot(1, 0, RigModules.EQ7),
                    RigSlot(1, 1, RigModules.BBD_ECHO, params = mapOf("time" to 380f, "repeats" to 35f)),
                    null, null, null, null, null, null
                ),
                listOf(RigSlot(2, 0, RigModules.SPRING63), null, null, null, null, null, null, null),
                listOf(null, null, null, null, null, null, null, null)
            )
        )
    }
}
