/* MidiControllerDriver.ios.kt — CoreMIDI input port with device hot-plug.
   The MIDIReadBlock walks the variable-length MIDIPacketList manually
   (numPackets u32 | pad | timeStamp u64 | length u16 | data…) and feeds the
   shared MidiStreamParser (commonMain), which applies the QC MIDI LINK
   filter (channel / clock / thru) before anything reaches the app.
   THRU + CLOCK OUT echo through a CoreMIDI output port.
   Binding notes (iPhoneOS 18 SDK): refs are UInt (MIDIClientRef/MIDIPortRef/
   MIDIEndpointRef = UInt32), but item COUNTS and MIDITimeStamp are
   NSUInteger/UInt64 (ULong); port names are real CFStrings — no implicit
   Kotlin String bridging for C APIs. */
package com.scriptura.metropulse.rig

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.refTo
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.CFStringGetLength
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFStringRefVar
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreMIDI.MIDIClientCreateWithBlock
import platform.CoreMIDI.MIDIClientDispose
import platform.CoreMIDI.MIDIClientRef
import platform.CoreMIDI.MIDIClientRefVar
import platform.CoreMIDI.MIDIEndpointRef
import platform.CoreMIDI.MIDIGetNumberOfSources
import platform.CoreMIDI.MIDIGetSource
import platform.CoreMIDI.MIDIInputPortCreateWithBlock
import platform.CoreMIDI.MIDIObjectGetStringProperty
import platform.CoreMIDI.MIDIOutputPortCreate
import platform.CoreMIDI.MIDIPacketList
import platform.CoreMIDI.MIDIPacketListAdd
import platform.CoreMIDI.MIDIPacketListInit
import platform.CoreMIDI.MIDIPortConnectSource
import platform.CoreMIDI.MIDIPortDispose
import platform.CoreMIDI.MIDIPortRef
import platform.CoreMIDI.MIDIPortRefVar
import platform.CoreMIDI.MIDISend
import platform.CoreMIDI.kMIDIPropertyName

@OptIn(ExperimentalForeignApi::class)
actual class MidiControllerDriver actual constructor() {
    private val _devices = MutableStateFlow<List<MidiDeviceInfo>>(emptyList())
    actual val devices: StateFlow<List<MidiDeviceInfo>> = _devices

    private var client: MIDIClientRef = 0u
    private var inputPort: MIDIPortRef = 0u
    private var outputPort: MIDIPortRef = 0u
    private var onMessage: ((Int, Int, Int) -> Unit)? = null

    /* C APIs take a real CFString — no implicit Kotlin String bridge there */
    private fun cfString(s: String): CFStringRef? =
        CFStringCreateWithCString(null, s, kCFStringEncodingUTF8)

    actual fun start(onMessage: (status: Int, data1: Int, data2: Int) -> Unit) {
        this.onMessage = onMessage
        memScoped {
            val clientRef = alloc<MIDIClientRefVar>()
            MIDIClientCreateWithBlock(cfString("ScripturaStage"), clientRef.ptr) { _ -> }
            client = clientRef.value

            /* platform thru sender for MidiMessageFilter (MIDI THRU + CLOCK OUT) */
            MidiMessageFilter.thruSender = { bytes ->
                if (outputPort != 0u && bytes.isNotEmpty()) {
                    memScoped {
                        val lst = allocArray<ByteVar>(512).reinterpret<MIDIPacketList>()
                        /* first packet slot handled by MIDIPacketListInit itself
                         * (numPackets u32 + alignment pad, same as the manual walk) */
                        val firstPkt = MIDIPacketListInit(lst)
                        MIDIPacketListAdd(
                            lst, 512uL, firstPkt, 0uL,
                            bytes.size.toULong(), bytes.asUByteArray().refTo(0),
                        )
                        for (i in 0 until MIDIGetNumberOfSources().toInt()) {
                            MIDISend(outputPort, MIDIGetSource(i.toULong()), lst)
                        }
                    }
                }
            }

            val outRef = alloc<MIDIPortRefVar>()
            MIDIOutputPortCreate(client, cfString("out"), outRef.ptr)
            outputPort = outRef.value

            val inRef = alloc<MIDIPortRefVar>()
            /* queue-less 4-arg block binding: (client, name, outPort, readBlock) */
            MIDIInputPortCreateWithBlock(client, cfString("in"), inRef.ptr) { pkt, _ ->
                walkPacketList(pkt)
            }
            inputPort = inRef.value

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
       [numPackets u32][pad to 8][pkt: timeStamp u64 | length u16 | data…] */
    private fun walkPacketList(listPtr: CPointer<MIDIPacketList>?) {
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
        val n = MIDIGetNumberOfSources().toInt()
        val list = (0 until n).map { i ->
            val ep = MIDIGetSource(i.toULong())
            MidiDeviceInfo("$i", midiName(ep), true)
        }
        _devices.value = list
        (0 until n).forEach { i ->
            val ep = MIDIGetSource(i.toULong())
            MIDIPortConnectSource(inputPort, ep, null)
        }
    }

    private fun midiName(ep: MIDIEndpointRef): String = memScoped {
        val strRef = alloc<CFStringRefVar>()
        MIDIObjectGetStringProperty(ep, kMIDIPropertyName, strRef.ptr)
        val cf = strRef.value
        val name = if (cf != null) {
            val cap = CFStringGetLength(cf) * 4L + 1L
            val buf = allocArray<ByteVar>(cap.toInt())
            if (CFStringGetCString(cf, buf, cap, kCFStringEncodingUTF8)) buf.toKString() else ""
        } else ""
        name.ifBlank { "MIDI Source" }
    }
}
