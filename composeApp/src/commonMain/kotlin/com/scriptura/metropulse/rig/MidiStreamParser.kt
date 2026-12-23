/* MidiStreamParser.kt — incremental USB-MIDI/BLE byte stream parser
   (running status safe), shared by the Android and iOS MIDI driver
   actuals. Every parsed triple passes through MidiMessageFilter first,
   so the QC MIDI LINK settings (channel / clock / thru / duplicate-PC)
   gate the driver output on BOTH platforms. */
package com.scriptura.metropulse.rig

class MidiStreamParser(private val onParsed: (Int, Int, Int) -> Unit) {
    private var status = 0
    private var need = 0
    private val d = IntArray(2)
    private var got = 0

    fun feed(bytes: ByteArray, offset: Int = 0, count: Int = bytes.size) {
        for (iI in offset until offset + count) {
            val b = bytes[iI].toInt() and 0xFF
            if (b >= 0x80) { /* status byte — system real-time can interleave */
                if (b >= 0xF8) {
                    /* real-time bytes ride inside running status without
                       clearing it — filter immediately */
                    MidiMessageFilter.admit(b, 0, 0)
                    continue
                }
                status = b; got = 0
                need = when (status and 0xF0) {
                    0xC0, 0xD0 -> 1
                    0x80, 0x90, 0xA0, 0xB0, 0xE0 -> 2
                    else -> 0
                }
            } else if (status != 0 && need > 0) {
                d[got++] = b
                if (got == need) {
                    if (MidiMessageFilter.admit(status, d[0], if (need == 2) d[1] else 0)) {
                        onParsed(status, d[0], if (need == 2) d[1] else 0)
                    }
                    got = 0
                }
            }
        }
    }
}
