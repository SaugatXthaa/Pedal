/* RigEngineBridge.ios.kt — cinterop-backed bridge over librigdsp
   (RigEngineCABI.def + CoreAudioEngine.mm, built by native-dsp/ios).
   The cinterop lives in the `...rig.c` package (distinct from the app's own
   rig models, which share names like RigInstrument with the C enums). */
package com.scriptura.metropulse.rig

import com.scriptura.metropulse.rig.c.RigInstrument as CInstrument
import com.scriptura.metropulse.rig.c.RigLoopFormat as CLoopFormat
import com.scriptura.metropulse.rig.c.RigRoutingMode as CRoutingMode
import com.scriptura.metropulse.rig.c.RigTransportState as CTransportState
import com.scriptura.metropulse.rig.c.rig_assign_slot
import com.scriptura.metropulse.rig.c.rig_clear_slot
import com.scriptura.metropulse.rig.c.rig_create
import com.scriptura.metropulse.rig.c.rig_destroy
import com.scriptura.metropulse.rig.c.rig_detected_pitch_hz
import com.scriptura.metropulse.rig.c.rig_export_poll
import com.scriptura.metropulse.rig.c.rig_ios_start
import com.scriptura.metropulse.rig.c.rig_ios_stop
import com.scriptura.metropulse.rig.c.rig_load_ir
import com.scriptura.metropulse.rig.c.rig_load_nam_model
import com.scriptura.metropulse.rig.c.rig_looper_allocate
import com.scriptura.metropulse.rig.c.rig_looper_clear
import com.scriptura.metropulse.rig.c.rig_looper_export
import com.scriptura.metropulse.rig.c.rig_looper_head_seconds
import com.scriptura.metropulse.rig.c.rig_looper_set_level
import com.scriptura.metropulse.rig.c.rig_looper_set_playback
import com.scriptura.metropulse.rig.c.rig_looper_transport
import com.scriptura.metropulse.rig.c.rig_looper_undo
import com.scriptura.metropulse.rig.c.rig_midi_in
import com.scriptura.metropulse.rig.c.rig_peak_dbfs
import com.scriptura.metropulse.rig.c.rig_set_air
import com.scriptura.metropulse.rig.c.rig_set_bypass
import com.scriptura.metropulse.rig.c.rig_set_crossover
import com.scriptura.metropulse.rig.c.rig_set_drum
import com.scriptura.metropulse.rig.c.rig_set_exp_map
import com.scriptura.metropulse.rig.c.rig_set_instrument
import com.scriptura.metropulse.rig.c.rig_set_loop_level
import com.scriptura.metropulse.rig.c.rig_set_master_volume
import com.scriptura.metropulse.rig.c.rig_set_output_eq
import com.scriptura.metropulse.rig.c.rig_set_param
import com.scriptura.metropulse.rig.c.rig_set_phase
import com.scriptura.metropulse.rig.c.rig_set_routing
import com.scriptura.metropulse.rig.c.rig_set_stereo_width
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.pin

@OptIn(ExperimentalForeignApi::class)
actual class RigEngineBridge actual constructor() {
    private var handle: kotlinx.cinterop.COpaquePointer? = null

    actual fun create(sampleRate: Double, maxFrames: Int) {
        destroy()
        handle = rig_create(sampleRate, maxFrames)
    }
    actual fun destroy() {
        handle?.let { rig_destroy(it) }
        handle = null
    }
    actual fun startAudio(sampleRate: Int, framesPerBurst: Int) {
        handle?.let { rig_ios_start(it, sampleRate.toDouble()) }
    }
    actual fun stopAudio() { handle?.let { rig_ios_stop(it) } }
    actual fun assignSlot(lane: Int, slot: Int, moduleId: Int) {
        handle?.let { rig_assign_slot(it, lane, slot, moduleId) }
    }
    actual fun clearSlot(lane: Int, slot: Int) {
        handle?.let { rig_clear_slot(it, lane, slot) }
    }
    actual fun setParam(lane: Int, slot: Int, paramIndex: Int, value: Float) {
        handle?.let { rig_set_param(it, lane, slot, paramIndex, value) }
    }
    actual fun setBypass(lane: Int, slot: Int, bypassed: Boolean) {
        handle?.let { rig_set_bypass(it, lane, slot, if (bypassed) 1 else 0) }
    }
    actual fun setPhase(lane: Int, slot: Int, phase: Boolean) {
        handle?.let { rig_set_phase(it, lane, slot, if (phase) 1 else 0) }
    }
    actual fun setInstrument(instrument: RigInstrument) {
        handle?.let {
            rig_set_instrument(it, when (instrument) {
                RigInstrument.GUITAR -> CInstrument.RIG_INST_GUITAR
                RigInstrument.BASS -> CInstrument.RIG_INST_BASS
                RigInstrument.UKULELE -> CInstrument.RIG_INST_UKULELE
                RigInstrument.PIANO_KEYS -> CInstrument.RIG_INST_PIANO_KEYS
            })
        }
    }
    actual fun setRouting(mode: RigRoutingMode, bal12: Float, bal34: Float) {
        handle?.let {
            rig_set_routing(
                it,
                if (mode == RigRoutingMode.SERIAL) CRoutingMode.RIG_ROUTING_SERIAL
                else CRoutingMode.RIG_ROUTING_PARALLEL,
                bal12, bal34,
            )
        }
    }
    actual fun loadNam(path: String, lane: Int, slot: Int) {
        handle?.let { rig_load_nam_model(it, path, lane, slot) }
    }
    actual fun loadIr(path: String, lane: Int, slot: Int, lowCutHz: Float, highCutHz: Float) {
        handle?.let { rig_load_ir(it, path, lane, slot, lowCutHz, highCutHz) }
    }
    actual fun readPeaks(): Float = handle?.let { rig_peak_dbfs(it, 0) } ?: -60f
    actual fun readPeakR(): Float = handle?.let { rig_peak_dbfs(it, 1) } ?: -60f
    actual fun readPitch(): Float = handle?.let { rig_detected_pitch_hz(it) } ?: -1f
    actual fun looperAllocate(seconds: Double) {
        handle?.let { rig_looper_allocate(it, seconds) }
    }
    actual fun looperTransport(action: Int) {
        handle?.let { rig_looper_transport(it, CTransportState.byValue(action.toUInt())) }
    }
    actual fun loopHead(): Double = handle?.let { rig_looper_head_seconds(it) } ?: 0.0
    actual fun looperClear() { handle?.let { rig_looper_clear(it) } }
    actual fun setLoopLevel(v: Float) { handle?.let { rig_looper_set_level(it, v) } }
    actual fun setMasterVolume(v: Float) { handle?.let { rig_set_master_volume(it, v) } }
    actual fun setStereoWidth(pct: Float) { handle?.let { rig_set_stereo_width(it, pct) } }
    actual fun setRoomAir(pct: Float) { handle?.let { rig_set_room_air(it, pct) } }
    actual fun looperExport(path: String, fmtId: Int, flacLevel: Int): Int =
        handle?.let {
            rig_looper_export(
                it, path,
                if (fmtId == 2) CLoopFormat.RIG_LOOP_WAV24
                else if (fmtId == 1) CLoopFormat.RIG_LOOP_FLAC16
                else CLoopFormat.RIG_LOOP_FLAC24,
                flacLevel,
            )
        } ?: -1
    actual fun exportPoll(job: Int): Int =
        handle?.let { rig_export_poll(it, job) } ?: -1
    actual fun pushMidi(bytes: ByteArray) {
        handle?.let { h -> bytes.pin { p -> rig_midi_in(h, p.addressOf(0), bytes.size) } }
    }
    /* ── workstation: crossover / drums / output EQ / EXP matrix / looper ── */
    actual fun setCrossover(hz: Float) {
        handle?.let { rig_set_crossover(it, hz) }
    }
    actual fun setDrum(style: Int, bpm: Float, level: Float) {
        handle?.let { rig_set_drum(it, style, bpm, level) }
    }
    actual fun setOutputEq(gains10: FloatArray) {
        handle?.let { h -> gains10.pin { p -> rig_set_output_eq(h, p.addressOf(0)) } }
    }
    actual fun setExpMap(pedal: Int, cc: Int, lane: Int, slot: Int, paramIndex: Int, lo: Float, hi: Float) {
        handle?.let { rig_set_exp_map(it, pedal, cc, lane, slot, paramIndex, lo, hi) }
    }
    actual fun looperSetPlayback(reverse: Boolean, halfSpeed: Boolean) {
        handle?.let { rig_looper_set_playback(it, if (reverse) 1 else 0, if (halfSpeed) 1 else 0) }
    }
    actual fun looperUndo(redo: Boolean): Boolean =
        handle?.let { rig_looper_undo(it, if (redo) 1 else 0) != 0 } ?: false
}
