/* RigEngineBridge.kt — commonMain abstraction over the native C ABI.
   expect-declared; Android actual = JNI (RigEngineJni), iOS actual = cinterop. */
package com.scriptura.metropulse.rig

expect class RigEngineBridge() {
    fun create(sampleRate: Double, maxFrames: Int)
    fun destroy()
    fun startAudio(sampleRate: Int, framesPerBurst: Int)
    fun stopAudio()
    fun assignSlot(lane: Int, slot: Int, moduleId: Int)
    fun clearSlot(lane: Int, slot: Int)
    fun setParam(lane: Int, slot: Int, paramIndex: Int, value: Float)
    fun setBypass(lane: Int, slot: Int, bypassed: Boolean)
    fun setPhase(lane: Int, slot: Int, phase: Boolean)   /* PHASE Ø polarity slot */
    fun setInstrument(instrument: RigInstrument)
    fun setRouting(mode: RigRoutingMode, bal12: Float, bal34: Float)
    fun setCrossover(hz: Float)
    fun loadNam(path: String, lane: Int, slot: Int)
    fun loadIr(path: String, lane: Int, slot: Int, lowCutHz: Float, highCutHz: Float)
    fun readPeaks(): Float
    fun readPeakR(): Float
    fun readPitch(): Float
    fun looperAllocate(seconds: Double)
    fun looperTransport(action: Int)
    fun loopHead(): Double
    fun looperClear()
    fun setLoopLevel(v: Float)
    fun setMasterVolume(v: Float)
    fun setStereoWidth(pct: Float)
    fun setRoomAir(pct: Float)
    fun looperExport(path: String, fmtId: Int, flacLevel: Int): Int
    fun exportPoll(job: Int): Int
    fun pushMidi(bytes: ByteArray)
    /* workstation: drum machine · output EQ · EXP matrix · looper playback */
    fun setDrum(style: Int, bpm: Float, level: Float)
    fun setOutputEq(gains10: FloatArray)
    fun setExpMap(pedal: Int, cc: Int, lane: Int, slot: Int, paramIndex: Int, lo: Float, hi: Float)
    fun looperSetPlayback(reverse: Boolean, halfSpeed: Boolean)
    fun looperUndo(redo: Boolean): Boolean
}
