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
    fun setInstrument(instrument: RigInstrument)
    fun setRouting(mode: RigRoutingMode, bal12: Float, bal34: Float)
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
}
