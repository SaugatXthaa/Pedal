/* MidiControllerDriver.ios.kt — CoreMIDI input port with device hot-plug.
   The MIDIReadBlock walks the variable-length MIDIPacketList manually
   (timeStamp 8B | length 2B | data…) and feeds the shared MidiStreamParser
   (commonMain), which applies the QC MIDI LINK filter (channel / clock /
   thru) before anything reaches the app. Thru + CLOCK OUT echo through a
   CoreMIDI output port. */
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
    private var outputPort: MIDIPortRef = 0u
    private var onMessage: ((Int, Int, Int) -> Unit)? = null

    actual fun start(onMessage: (status: Int, data1: Int, data2: Int) -> Unit) {
        this.onMessage = onMessage
        memScoped {
            val name = "ScripturaStage".cstr.ptr
            MIDIClientCreateWithBlock(name, client.alloc.ptr) { }
            /* platform thru sender for MidiMessageFilter (MIDI THRU + CLOCK OUT) */
            MidiMessageFilter.thruSender = { bytes ->
                if (outputPort != 0u && bytes.isNotEmpty()) {
                    memScoped {
                        val buf = allocArray<ByteVar>(512)
                        val lst = buf.reinterpret<MIDIPacketList>()
                        MIDIPacketListInit(lst)
                        /* first packet slot sits after numPackets u32 + align pad */
                        val firstPkt = (buf + 8).reinterpret<MIDIPacket>()
                        MIDIPacketListAdd(lst, 512u, firstPkt, 0.0, bytes.size.toUInt(), bytes.refTo(0))
                        for (i in 0 until MIDIGetNumberOfSources()) {
                            MIDISend(outputPort, MIDIGetSource(i), lst)
                        }
                    }
                }
            }
            MIDIOutputPortCreate(client, "out".cstr.ptr, outputPort.alloc.ptr)
            MIDIInputPortCreateWithBlock(client, "in".cstr.ptr, inputPort.alloc.ptr) { listPtr ->
                if (listPtr == null) return@MIDIInputPortCreateWithBlock
                walkPacketList(listPtr)
            }
            rescan()
        }
    }

    actual fun stop() {
        onMessage = null
        MidiMessageFilter.thruSender = null
        if (inputPort != 0u) MIDIPortDispose(inputPort)
        if (outputPort != 0u) MIDIPortDispose(outputPort)
        if (client != 0u) MIDIClientDispose(client)
        inputPort = 0u; outputPort = 0u; client = 0u
    }

    /* Variable-length MIDIPacketList walk without struct copy pitfalls:
       [numPackets u32][pad to 8][pkt: timeStamp f64 | length u16 | data…] */
    private fun walkPacketList(listPtr: COpaquePointer?) {
        val parser = MidiStreamParser { st, d1, d2 -> onMessage?.invoke(st, d1, d2) }
        try {
            val base = listPtr!!.reinterpret<ByteVar>()
            fun byte(off: Int): Int = base[off].toInt() and 0xFF
            val numPackets = byte(0) or (byte(1) shl 8) or (byte(2) shl 16) or (byte(3) shl 24)
            var off = 8
            repeat(numPackets.coerceAtMost(64)) {
                val len = byte(off + 8) or (byte(off + 9) shl 8)
                if (len <= 0) return
                val msg = ByteArray(len)
                for (i in 0 until len) msg[i] = base[off + 10 + i]
                parser.feed(msg, 0, len)
                off += 10 + len
            }
        } catch (_: Exception) {
            /* malformed packet list — drop it, never crash the audio path */
        }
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

    private fun midiName(ep: MIDIEndpointRef): String = memScoped {
        val buf = ByteArray(256)
        MIDIObjectGetStringProperty(ep, kMIDIPropertyName, buf.refTo(0).alloc.ptr)
        buf.takeWhile { it != 0.toByte() }.toByteArray().decodeToString().ifEmpty { "MIDI Source" }
    }
}
