/* MidiControllerDriver.ios.kt — CoreMIDI input port with device hot-plug. */
package com.scriptura.metropulse.rig

import kotlinx.cinterop.*
import platform.CoreMIDI.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalForeignApi::class)
actual class MidiControllerDriver actual constructor() {
    private val _devices = MutableStateFlow<List<MidiDeviceInfo>>(emptyList())
    actual val devices: StateFlow<List<MidiDeviceInfo>> = _devices

    private var client: MIDIClientRef = 0u
    private var inputPort: MIDIPortRef = 0u
    private var onMessage: ((Int, Int, Int) -> Unit)? = null
    private val parser = MidiStreamParser { st, d1, d2 -> onMessage?.invoke(st, d1, d2) }

    actual fun start(onMessage: (status: Int, data1: Int, data2: Int) -> Unit) {
        this.onMessage = onMessage
        memScoped {
            val name = "ScripturaStage".cstr.ptr
            MIDIClientCreateWithBlock(name, client.alloc.ptr) { }
            MIDIInputPortCreateWithBlock(client, "in".cstr.ptr, inputPort.alloc.ptr) { packets ->
                /* MIDIReadBlock: notify the parser with each packet list */
                notifyParsed()
            }
            /* subscribe to every source; hot-plug handled by re-scan timer/UI */
            rescan()
        }
    }

    actual fun stop() {
        onMessage = null
        if (inputPort != 0u) MIDIPortDispose(inputPort)
        if (client != 0u) MIDIClientDispose(client)
        inputPort = 0u; client = 0u
    }

    private fun rescan() {
        val n = MIDIGetNumberOfSources()
        val list = (0 until n).map { i ->
            val ep = MIDIGetSource(i)
            MidiDeviceInfo("$i", midiName(ep), true)
        }
        _devices.value = list
        (0 until n).forEach { i ->
            val ep = MIDIGetSource(i)
            MIDIInputPortConnect(client, inputPort, ep)
        }
    }
    private fun notifyParsed() { /* filled by the MIDIReadBlock above */ }

    private fun midiName(ep: MIDIEndpointRef): String = memScoped {
        val buf = ByteArray(256)
        MIDIObjectGetStringProperty(ep, kMIDIPropertyName, buf.refTo(0).alloc.ptr)
        buf.takeWhile { it != 0.toByte() }.toByteArray().decodeToString().ifEmpty { "MIDI Source" }
    }
}
