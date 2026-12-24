/* MidiControllerDriver.android.kt — android.media.midi transport with
   USB hot-plug, decoding 0x80/0x90/0xB0/0xC0/0xE0 into parsed messages. */
package com.scriptura.metropulse.rig

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo as AndroidMidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

actual class MidiControllerDriver actual constructor() {
    private val appContext: Context = AppContextHolder.get()
    private val manager = appContext.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val handler = Handler(Looper.getMainLooper())

    private val _devices = MutableStateFlow<List<MidiDeviceInfo>>(emptyList())
    actual val devices: StateFlow<List<MidiDeviceInfo>> = _devices

    private var onMessage: ((Int, Int, Int) -> Unit)? = null
    private var opened: MutableMap<String, MidiDevice> = mutableMapOf()
    private var receiver: android.media.midi.MidiReceiver? = null

    /* android.media.midi hot-plug — the REAL API is MidiManager.DeviceCallback
       (registerDeviceCallback / unregisterDeviceCallback, API 23+). The SDK
       MidiDeviceInfo is aliased so the shared com.scriptura MidiDeviceInfo
       stays the driver's public device type. */
    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: AndroidMidiDeviceInfo?) = rescan()
        override fun onDeviceRemoved(info: AndroidMidiDeviceInfo?) = rescan()
    }

    actual fun start(onMessage: (status: Int, data1: Int, data2: Int) -> Unit) {
        this.onMessage = onMessage
        if (manager == null) return
        manager.registerDeviceCallback(deviceCallback, handler)
        rescan()
    }

    actual fun stop() {
        manager?.unregisterDeviceCallback(deviceCallback)
        opened.values.forEach { runCatching { it.close() } }
        opened.clear()
        onMessage = null
    }

    private fun rescan() {
        val mgr = manager ?: return
        val list = mgr.devices.filter { it.outputPortCount > 0 }.map {
            MidiDeviceInfo("${it.id}", it.properties.getString(AndroidMidiDeviceInfo.PROPERTY_NAME) ?: "MIDI",
                it.type == AndroidMidiDeviceInfo.TYPE_USB)
        }
        _devices.value = list
        list.forEach { info ->
            if (opened.containsKey(info.id)) return@forEach
            mgr.devices.firstOrNull { "${it.id}" == info.id }?.let { sysInfo ->
                /* OnDeviceOpenedListener is an INTERFACE (no constructor parens)
                   and its callback method is onDeviceOpened */
                mgr.openDevice(sysInfo, object : MidiManager.OnDeviceOpenedListener {
                    override fun onDeviceOpened(device: MidiDevice?) {
                        val dev = device ?: return
                        opened[info.id] = dev
                        /* MidiDevice opens its output port — getOutputPort does
                           not exist in the SDK; openOutputPort(0) does */
                        val out: MidiOutputPort = dev.openOutputPort(0) ?: return
                        val recv = object : MidiReceiver() {
                            private val parser = MidiStreamParser { st, d1, d2 -> onMessage?.invoke(st, d1, d2) }
                            override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                                parser.feed(msg, offset, count)
                            }
                        }
                        receiver = recv
                        out.connect(recv)
                    }
                }, handler)
            }
        }
    }
}

/* incremental USB-MIDI/BLE byte stream parser (running status safe) */
class MidiStreamParser(private val onParsed: (Int, Int, Int) -> Unit) {
    private var status = 0
    private var need = 0
    private val d = IntArray(2)
    private var got = 0

    fun feed(bytes: ByteArray, offset: Int = 0, count: Int = bytes.size) {
        for (iI in offset until offset + count) {
            val b = bytes[iI].toInt() and 0xFF
            if (b >= 0x80) { /* status byte */
                status = b; got = 0
                need = when (status and 0xF0) {
                    0xC0, 0xD0 -> 1
                    0x80, 0x90, 0xA0, 0xB0, 0xE0 -> 2
                    else -> 0
                }
            } else if (status != 0 && need > 0) {
                d[got++] = b
                if (got == need) {
                    onParsed(status, d[0], if (need == 2) d[1] else 0)
                    got = 0
                }
            }
        }
    }
}
