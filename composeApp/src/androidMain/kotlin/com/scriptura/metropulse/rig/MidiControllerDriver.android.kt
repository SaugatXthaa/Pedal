/* MidiControllerDriver.android.kt — android.media.midi transport with
   USB hot-plug, decoding 0x80/0x90/0xB0/0xC0/0xE0 into parsed messages. */
package com.scriptura.metropulse.rig

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo as SysMidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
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
    private var deviceCallbackRegistered = false
    private var opened: MutableMap<String, MidiDevice> = mutableMapOf()
    private var outputs: MutableList<android.media.midi.MidiInputPort> = mutableListOf()
    private var receiver: android.media.midi.MidiReceiver? = null

    private val deviceListener = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: SysMidiDeviceInfo?) = rescan()
        override fun onDeviceRemoved(info: SysMidiDeviceInfo?) = rescan()
    }

    actual fun start(onMessage: (status: Int, data1: Int, data2: Int) -> Unit) {
        this.onMessage = onMessage
        /* QC MIDI THRU + CLOCK OUT echo: every admitted byte also goes to
           the connected device output ports */
        MidiMessageFilter.thruSender = { bytes ->
            outputs.forEach { runCatching { it.send(bytes, 0, bytes.size) } }
        }
        if (manager == null) return
        /* v1.39.3: start() is idempotent — a double register would deliver
           every plug event twice (TetradStage now re-arms drivers on entry). */
        if (!deviceCallbackRegistered) {
            manager.registerDeviceCallback(deviceListener, handler)
            deviceCallbackRegistered = true
        }
        rescan()
    }

    actual fun stop() {
        manager?.unregisterDeviceCallback(deviceListener)
        deviceCallbackRegistered = false
        opened.values.forEach { runCatching { it.close() } }
        opened.clear()
        outputs.forEach { runCatching { it.close() } }
        outputs.clear()
        MidiMessageFilter.thruSender = null
        onMessage = null
    }

    private fun rescan() {
        if (manager == null) return
        val list = manager.devices.filter { it.outputPortCount > 0 }.map {
            MidiDeviceInfo("${it.id}", it.properties.getString(SysMidiDeviceInfo.PROPERTY_NAME) ?: "MIDI",
            it.type == SysMidiDeviceInfo.TYPE_USB)
        }
        _devices.value = list
        /* v1.39.3: evict devices that disappeared — the add-only rescan kept
           stale MidiDevices open forever. Closing the device also invalidates
           its ports; sends into a closed port throw and are guarded by the
           thru path's runCatching. */
        val currentIds = list.map { it.id }.toSet()
        synchronized(opened) {
            opened.entries.removeAll { (id, dev) ->
                if (id in currentIds) return@removeAll false
                runCatching { dev.close() }
                true
            }
        }
        list.forEach { info ->
            if (opened.containsKey(info.id)) return@forEach
            manager.devices.firstOrNull { "${it.id}" == info.id }?.let { sysInfo ->
                manager.openDevice(sysInfo, object : MidiManager.OnDeviceOpenedListener {
                    override fun onDeviceOpened(device: android.media.midi.MidiDevice?) {
                        if (device == null) return
                        /* late callback after stop() — do not repopulate */
                        if (!deviceCallbackRegistered) { runCatching { device.close() }; return }
                        synchronized(opened) {
                            opened[info.id] = device
                            /* thru/clock-out send path (device input port) */
                            device.openInputPort(0)?.let { outputs.add(it) }
                        }
                        val out = device.openOutputPort(0) ?: return
                        val recv = object : android.media.midi.MidiReceiver() {
                            private val parser = MidiStreamParser { st, d1, d2 -> onMessage?.invoke(st, d1, d2) }
                            override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                                parser.feed(msg, offset, count.toInt())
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

/* MidiStreamParser now lives in commonMain (MidiStreamParser.kt) so the
   Android and iOS drivers share one running-status-safe parser that also
   applies the QC MIDI LINK filter (channel / clock / thru). */
