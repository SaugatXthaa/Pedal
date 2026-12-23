/* RigEngineBridge.ios.kt — cinterop-backed bridge over librigdsp
   (RigEngineCABI.def + CoreAudioEngine.mm, built by native-dsp/ios). */
package com.scriptura.metropulse.rig

import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class)
actual class RigEngineBridge actual constructor() {
    private var handle: kotlinx.cinterop.COpaquePointer? = null

    actual fun create(sampleRate: Double, maxFrames: Int) {
        destroy()
        handle = com.scriptura.metropulse.rig.rig.rig_create(sampleRate, maxFrames)
    }
    actual fun destroy() {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_destroy(it) }
        handle = null
    }
    actual fun startAudio(sampleRate: Int, framesPerBurst: Int) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_ios_start(it, sampleRate.toDouble()) }
    }
    actual fun stopAudio() { handle?.let { com.scriptura.metropulse.rig.rig.rig_ios_stop(it) } }
    actual fun assignSlot(lane: Int, slot: Int, moduleId: Int) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_assign_slot(it, lane, slot, moduleId) }
    }
    actual fun clearSlot(lane: Int, slot: Int) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_clear_slot(it, lane, slot) }
    }
    actual fun setParam(lane: Int, slot: Int, paramIndex: Int, value: Float) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_param(it, lane, slot, paramIndex, value) }
    }
    actual fun setBypass(lane: Int, slot: Int, bypassed: Boolean) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_bypass(it, lane, slot, if (bypassed) 1 else 0) }
    }
    actual fun setPhase(lane: Int, slot: Int, phase: Boolean) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_phase(it, lane, slot, if (phase) 1 else 0) }
    }
    actual fun setInstrument(instrument: RigInstrument) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_instrument(it, when (instrument) {
            RigInstrument.GUITAR -> 0; RigInstrument.BASS -> 1; RigInstrument.UKULELE -> 2; RigInstrument.PIANO_KEYS -> 3
        }) }
    }
    actual fun setRouting(mode: RigRoutingMode, bal12: Float, bal34: Float) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_routing(it, if (mode == RigRoutingMode.SERIAL) 0 else 1, bal12, bal34) }
    }
    actual fun loadNam(path: String, lane: Int, slot: Int) {
        handle?.let { h ->
            kotlinx.cinterop.memScoped {
                com.scriptura.metropulse.rig.rig.rig_load_nam_model(h, path, lane, slot)
            }
        }
    }
    actual fun loadIr(path: String, lane: Int, slot: Int, lowCutHz: Float, highCutHz: Float) {
        handle?.let { h ->
            kotlinx.cinterop.memScoped {
                com.scriptura.metropulse.rig.rig.rig_load_ir(h, path, lane, slot, lowCutHz, highCutHz)
            }
        }
    }
    actual fun readPeaks(): Float = handle?.let { com.scriptura.metropulse.rig.rig.rig_peak_dbfs(it, 0) } ?: -60f
    actual fun readPeakR(): Float = handle?.let { com.scriptura.metropulse.rig.rig.rig_peak_dbfs(it, 1) } ?: -60f
    actual fun readPitch(): Float = handle?.let { com.scriptura.metropulse.rig.rig.rig_detected_pitch_hz(it) } ?: -1f
    actual fun looperAllocate(seconds: Double) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_allocate(it, seconds) }
    }
    actual fun looperTransport(action: Int) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_transport(it, action) }
    }
    actual fun loopHead(): Double = handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_head_seconds(it) } ?: 0.0
    actual fun looperClear() { handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_clear(it) } }
    actual fun setLoopLevel(v: Float) { handle?.let { com.scriptura.metropulse.rig.rig.rig_set_loop_level(it, v) } }
    actual fun setMasterVolume(v: Float) { handle?.let { com.scriptura.metropulse.rig.rig.rig_set_master_volume(it, v) } }
    actual fun setStereoWidth(pct: Float) { handle?.let { com.scriptura.metropulse.rig.rig.rig_set_stereo_width(it, pct) } }
    actual fun setRoomAir(pct: Float) { handle?.let { com.scriptura.metropulse.rig.rig.rig_set_room_air(it, pct) } }
    actual fun looperExport(path: String, fmtId: Int, flacLevel: Int): Int =
        handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_export(it, path, fmtId, flacLevel) } ?: -1
    actual fun exportPoll(job: Int): Int =
        handle?.let { com.scriptura.metropulse.rig.rig.rig_export_poll(it, job) } ?: -1
    actual fun pushMidi(bytes: ByteArray) {
        handle?.let { h -> kotlinx.cinterop.pin(bytes) { p ->
            com.scriptura.metropulse.rig.rig.rig_midi_in(h, p.addressOf(0), bytes.size)
        } }
    }
    /* ── workstation: crossover / drums / output EQ / EXP matrix / looper ── */
    actual fun setCrossover(hz: Float) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_crossover(it, hz) }
    }
    actual fun setDrum(style: Int, bpm: Float, level: Float) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_drum(it, style, bpm, level) }
    }
    actual fun setOutputEq(gains10: FloatArray) {
        handle?.let { h -> kotlinx.cinterop.pin(gains10) { p ->
            com.scriptura.metropulse.rig.rig.rig_set_output_eq(h, p.addressOf(0))
        } }
    }
    actual fun setExpMap(pedal: Int, cc: Int, lane: Int, slot: Int, paramIndex: Int, lo: Float, hi: Float) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_set_exp_map(it, pedal, cc, lane, slot, paramIndex, lo, hi) }
    }
    actual fun looperSetPlayback(reverse: Boolean, halfSpeed: Boolean) {
        handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_set_playback(it, if (reverse) 1 else 0, if (halfSpeed) 1 else 0) }
    }
    actual fun looperUndo(redo: Boolean): Boolean =
        handle?.let { com.scriptura.metropulse.rig.rig.rig_looper_undo(it, if (redo) 1 else 0) != 0 } ?: false
}
