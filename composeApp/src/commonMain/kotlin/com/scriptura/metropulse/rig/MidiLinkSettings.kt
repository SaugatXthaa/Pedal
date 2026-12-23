/* MidiLinkSettings.kt — QC deviceSettingsMidiSettings, same-to-same:
   MIDI CHANNEL (OMNI / 1-16), CLOCK IN (24 PPQN → BPM sync), CLOCK OUT,
   MIDI THRU and IGNORE DUPLICATE PC — wired into the MIDI driver filter
   (MidiMessageFilter) so BOTH the Android (android.media.midi) and iOS
   (CoreMIDI) transports gate every voice message by the selected channel
   before it reaches the mapping engine or the native DSP. */
package com.scriptura.metropulse.rig

import com.scriptura.metropulse.core.epochMillis
import kotlin.concurrent.Volatile

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class MidiLinkState(
    val channel: Int = 1,          /* 0 = OMNI, 1..16 = gate to that channel */
    val clockIn: Boolean = false,  /* external 0xF8 ticks derive BPM */
    val clockOut: Boolean = true,  /* send 24 PPQN while transport rolls */
    val midiThru: Boolean = false, /* echo admitted bytes to the outputs */
    val ignoreDupPc: Boolean = false
)

object MidiLinkSettings {

    private val _state = MutableStateFlow(MidiLinkState())
    val state: StateFlow<MidiLinkState> = _state

    fun update(transform: (MidiLinkState) -> MidiLinkState) {
        _state.value = transform(_state.value)
    }

    fun setChannel(c: Int) = update { it.copy(channel = c.coerceIn(0, 16)) }
    fun setClockIn(on: Boolean) = update { it.copy(clockIn = on) }
    fun setClockOut(on: Boolean) = update { it.copy(clockOut = on) }
    fun setThru(on: Boolean) = update { it.copy(midiThru = on) }
    fun setIgnoreDupPc(on: Boolean) = update { it.copy(ignoreDupPc = on) }

    /* transport state feeds CLOCK OUT pumps (set by LiveRigManager wrappers) */
    @Volatile var transportRolling: Boolean = false; private set
    fun setTransportRolling(rolling: Boolean) { transportRolling = rolling }
}

/**
 * MidiMessageFilter — the driver-level gate. Feed EVERY parsed status/data
 * pair through [admit]; only admitted messages reach the app. System
 * real-time bytes (0xF8 clock / 0xFA start / 0xFB continue / 0xFC stop) are
 * clock-in gated and accumulate BPM; voice messages are channel gated with
 * optional duplicate-PC suppression inside 300 ms.
 */
object MidiMessageFilter {

    /** Fired whenever CLOCK IN derives a stable tempo (>= 8 tick gaps). */
    var onClockBpm: ((Int) -> Unit)? = null

    /** Platform thru sender — echoes admitted bytes to the MIDI outputs. */
    var thruSender: ((ByteArray) -> Unit)? = null

    private val tickTimes = ArrayList<Long>(32)
    private var lastPc = -1
    private var lastPcAt = 0L

    fun admit(status: Int, data1: Int, data2: Int): Boolean {
        val S = MidiLinkSettings.state.value
        /* system real-time family — no channel bits */
        if (status >= 0xF8) {
            if (!S.clockIn) return false
            when (status) {
                0xFA, 0xFB -> MidiLinkSettings.setTransportRolling(true)
                0xFC -> MidiLinkSettings.setTransportRolling(false)
                0xF8 -> {
                    val now = epochMillis()
                    tickTimes.add(now)
                    while (tickTimes.size > 24) tickTimes.removeAt(0)
                    if (tickTimes.size >= 12) {
                        var sum = 0.0; var n = 0
                        for (i in 1 until tickTimes.size) {
                            val gap = (tickTimes[i] - tickTimes[i - 1]).toDouble()
                            if (gap in 8.0..600.0) { sum += gap; n++ }
                        }
                        if (n > 0) {
                            val bpm = 60000.0 / ((sum / n) * 24.0)
                            if (bpm in 40.0..240.0) onClockBpm?.invoke(bpm.toInt())
                        }
                    }
                }
            }
            if (S.midiThru) thruSender?.invoke(byteArrayOf(status.toByte()))
            return false   /* clock bytes never reach the mapping engine */
        }
        /* voice messages — channel gate */
        if ((status and 0xF0) != 0xF0 && S.channel != 0 && (status and 0x0F) != S.channel - 1) return false
        if ((status and 0xF0) == 0xC0 && S.ignoreDupPc) {
            val now = epochMillis()
            if (data1 == lastPc && now - lastPcAt < 300) return false
            lastPc = data1; lastPcAt = now
        }
        if (S.midiThru) thruSender?.invoke(
            if ((status and 0xF0) == 0xC0 || (status and 0xF0) == 0xD0) byteArrayOf(status.toByte(), data1.toByte())
            else byteArrayOf(status.toByte(), data1.toByte(), data2.toByte())
        )
        return true
    }

    fun reset() { tickTimes.clear(); lastPc = -1; lastPcAt = 0 }
}
