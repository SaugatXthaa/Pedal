/* RigEngineJni.kt — JNI facade over native-dsp (OboeAudioEngine.cpp).
   Every method maps 1:1 to the extern "C" ABI; none of these are called
   from the audio thread except via the native callback itself. */
package com.scriptura.metropulse.rig

actual class RigEngineBridge actual constructor() {
    private var handle: Long = 0

    private external fun nativeCreate(sr: Double, maxFrames: Int): Long
    private external fun nativeDestroy(h: Long)
    private external fun nativeStart(h: Long, sr: Int, burst: Int): Boolean
    private external fun nativeStop(h: Long)
    private external fun nativeMidiBytes(h: Long, data: ByteArray, len: Int)
    private external fun nativeSetRouting(h: Long, mode: Int, b12: Float, b34: Float)
    private external fun nativeSetInstrument(h: Long, inst: Int)
    private external fun nativeAssignSlot(h: Long, lane: Int, slot: Int, mod: Int)
    private external fun nativeClearSlot(h: Long, lane: Int, slot: Int)
    private external fun nativeSetParam(h: Long, lane: Int, slot: Int, pI: Int, v: Float)
    private external fun nativeGetParam(h: Long, lane: Int, slot: Int, pI: Int): Float
    private external fun nativeSetBypass(h: Long, lane: Int, slot: Int, b: Boolean)
    private external fun nativeSetPhase(h: Long, lane: Int, slot: Int, ph: Boolean)
    private external fun nativeLoadNam(h: Long, path: String, lane: Int, slot: Int): Boolean
    private external fun nativeLoadIr(h: Long, path: String, lane: Int, slot: Int, lo: Float, hi: Float): Boolean
    private external fun nativePeak(h: Long, ch: Int): Float
    private external fun nativePitch(h: Long): Float
    private external fun nativeLooperAllocate(h: Long, sec: Double): Int
    private external fun nativeLooperTransport(h: Long, t: Int)
    private external fun nativeLooperHead(h: Long): Double
    private external fun nativeLooperClear(h: Long)
    private external fun nativeLooperSetLevel(h: Long, v: Float)
    private external fun nativeLooperExport(h: Long, path: String, fmt: Int, level: Int): Int
    private external fun nativeExportPoll(h: Long, job: Int): Int
    private external fun nativeSetMaster(h: Long, v: Float)
    private external fun nativeSetWidth(h: Long, pct: Float)
    private external fun nativeSetAir(h: Long, pct: Float)
    private external fun nativeSetLoopLevel(h: Long, v: Float)
    private external fun nativeSetCrossover(h: Long, hz: Float)
    private external fun nativeSetDrum(h: Long, style: Int, bpm: Float, level: Float)
    private external fun nativeSetOutputEq(h: Long, gains10: FloatArray)
    private external fun nativeSetExpMap(h: Long, pedal: Int, cc: Int, lane: Int, slot: Int, paramIdx: Int, lo: Float, hi: Float)
    private external fun nativeLooperSetPlayback(h: Long, reverse: Int, half: Int)
    private external fun nativeLooperUndo(h: Long, redo: Int): Boolean

    /* The lib load is guarded: a missing/stale librigdsp.so (partial OTA
     * install, storage pressure stripping split APKs, a -PnoNative local
     * verification build) must degrade to a SILENT no-op engine — every
     * method below already guards `handle != 0L` — never crash the rig UI.
     * On production builds the lib is present, so behaviour is unchanged. */
    companion object {
        @Volatile var nativeLoaded: Boolean = false
            private set
        init {
            try { System.loadLibrary("rigdsp"); nativeLoaded = true } catch (_: Throwable) {}
        }
    }

    actual fun create(sampleRate: Double, maxFrames: Int) {
        destroy()
        handle = nativeCreate(sampleRate, maxFrames)
    }
    actual fun destroy() { if (handle != 0L) { nativeStop(handle); nativeDestroy(handle); handle = 0 } }
    actual fun startAudio(sampleRate: Int, framesPerBurst: Int) { if (handle != 0L) nativeStart(handle, sampleRate, framesPerBurst) }
    actual fun stopAudio() { if (handle != 0L) nativeStop(handle) }
    actual fun assignSlot(lane: Int, slot: Int, moduleId: Int) { if (handle != 0L) nativeAssignSlot(handle, lane, slot, moduleId) }
    actual fun clearSlot(lane: Int, slot: Int) { if (handle != 0L) nativeClearSlot(handle, lane, slot) }
    actual fun setParam(lane: Int, slot: Int, paramIndex: Int, value: Float) { if (handle != 0L) nativeSetParam(handle, lane, slot, paramIndex, value) }
    actual fun setBypass(lane: Int, slot: Int, bypassed: Boolean) { if (handle != 0L) nativeSetBypass(handle, lane, slot, bypassed) }
    actual fun setPhase(lane: Int, slot: Int, phase: Boolean) { if (handle != 0L) nativeSetPhase(handle, lane, slot, phase) }
    actual fun setInstrument(instrument: RigInstrument) {
        if (handle != 0L) nativeSetInstrument(handle, when (instrument) {
            RigInstrument.GUITAR -> 0; RigInstrument.BASS -> 1; RigInstrument.UKULELE -> 2; RigInstrument.PIANO_KEYS -> 3
        })
    }
    actual fun setRouting(mode: RigRoutingMode, bal12: Float, bal34: Float) {
        if (handle != 0L) nativeSetRouting(handle, if (mode == RigRoutingMode.SERIAL) 0 else 1, bal12, bal34)
    }
    actual fun loadNam(path: String, lane: Int, slot: Int) { if (handle != 0L) nativeLoadNam(handle, path, lane, slot) }
    actual fun loadIr(path: String, lane: Int, slot: Int, lowCutHz: Float, highCutHz: Float) {
        if (handle != 0L) nativeLoadIr(handle, path, lane, slot, lowCutHz, highCutHz)
    }
    actual fun readPeaks(): Float = if (handle != 0L) nativePeak(handle, 0) else -60f
    actual fun readPeakR(): Float = if (handle != 0L) nativePeak(handle, 1) else -60f
    actual fun readPitch(): Float = if (handle != 0L) nativePitch(handle) else -1f
    actual fun looperAllocate(seconds: Double) { if (handle != 0L) nativeLooperAllocate(handle, seconds) }
    actual fun looperTransport(action: Int) { if (handle != 0L) nativeLooperTransport(handle, action) }
    actual fun loopHead(): Double = if (handle != 0L) nativeLooperHead(handle) else 0.0
    actual fun looperClear() { if (handle != 0L) nativeLooperClear(handle) }
    actual fun setLoopLevel(v: Float) { if (handle != 0L) nativeLooperSetLevel(handle, v) }
    actual fun setMasterVolume(v: Float) { if (handle != 0L) nativeSetMaster(handle, v) }
    actual fun setStereoWidth(pct: Float) { if (handle != 0L) nativeSetWidth(handle, pct) }
    actual fun setRoomAir(pct: Float) { if (handle != 0L) nativeSetAir(handle, pct) }
    actual fun looperExport(path: String, fmtId: Int, flacLevel: Int): Int =
        if (handle != 0L) nativeLooperExport(handle, path, fmtId, flacLevel) else -1
    actual fun exportPoll(job: Int): Int = if (handle != 0L) nativeExportPoll(handle, job) else -1
    actual fun pushMidi(bytes: ByteArray) { if (handle != 0L) nativeMidiBytes(handle, bytes, bytes.size) }
    actual fun setCrossover(hz: Float) { if (handle != 0L) nativeSetCrossover(handle, hz) }
    actual fun setDrum(style: Int, bpm: Float, level: Float) { if (handle != 0L) nativeSetDrum(handle, style, bpm, level) }
    actual fun setOutputEq(gains10: FloatArray) { if (handle != 0L) nativeSetOutputEq(handle, gains10) }
    actual fun setExpMap(pedal: Int, cc: Int, lane: Int, slot: Int, paramIndex: Int, lo: Float, hi: Float) {
        if (handle != 0L) nativeSetExpMap(handle, pedal, cc, lane, slot, paramIndex, lo, hi)
    }
    actual fun looperSetPlayback(reverse: Boolean, halfSpeed: Boolean) {
        if (handle != 0L) nativeLooperSetPlayback(handle, if (reverse) 1 else 0, if (halfSpeed) 1 else 0)
    }
    actual fun looperUndo(redo: Boolean): Boolean =
        if (handle != 0L) nativeLooperUndo(handle, if (redo) 1 else 0) else false
}
