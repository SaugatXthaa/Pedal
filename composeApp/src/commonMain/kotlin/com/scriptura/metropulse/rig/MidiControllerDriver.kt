/* MidiControllerDriver.kt — expect: USB/BT MIDI transport.
   Android actual: android.media.midi.MidiManager (device hot-plug via
   MidiManager.DeviceListener), parses 0x80/0x90/0xB0/0xC0/0xE0.
   iOS actual: CoreMIDI (MIDIClientCreateWithBlock + MIDIInputPort). */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.StateFlow

data class MidiDeviceInfo(val id: String, val name: String, val usb: Boolean)

expect class MidiControllerDriver {
    constructor()
    val devices: StateFlow<List<MidiDeviceInfo>>
    fun start(onMessage: (status: Int, data1: Int, data2: Int) -> Unit)
    fun stop()
}
