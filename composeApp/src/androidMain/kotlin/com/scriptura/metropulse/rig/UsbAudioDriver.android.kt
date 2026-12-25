/* UsbAudioDriver.android.kt — USB class-compliant hot-plug via AudioDeviceCallback.
   Reopens the Oboe duplex pair when an interface appears/disappears and applies
   instrument input profiles (pad dB + HPF Hz).

   v1.39.3 bug-hunt fixes (the "freezing + audio drops" cluster):
   • rescan() used to stopAudio()+startAudio() on the MAIN thread for EVERY
     audio-device event — wired headsets and Bluetooth included — even when
     the USB device list had not changed. Opening the duplex route blocks for
     hundreds of ms with a BT headset attached (route search), so every BT
     connection froze the pedal UI and yanked the stream out from under the
     tuner. The restart now runs on a background thread, ONLY when the USB
     device set actually changed, and is serialised (no concurrent
     nativeStop/nativeStart racing the stage's own bring-up).
   • start() is idempotent (double register = duplicate callbacks) and
     stop() can be called without a prior start(). */
package com.scriptura.metropulse.rig

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean

object AppContextHolder {
    internal lateinit var appContext: Context
    fun init(context: Context) { appContext = context.applicationContext }
    fun get(): Context = appContext
}

actual class UsbAudioDriver actual constructor() {
    private val audioManager = AppContextHolder.get().getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var engineBridge: RigEngineBridge? = null
    private var sampleRate = 48000

    private val _devices = MutableStateFlow<List<UsbAudioDevice>>(emptyList())
    actual val devices: StateFlow<List<UsbAudioDevice>> = _devices

    private val registered = AtomicBoolean(false)
    private val restarting = AtomicBoolean(false)
    private var lastUsbSignature: String = ""

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = rescan()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = rescan()
    }

    actual fun start() {
        if (registered.compareAndSet(false, true)) {
            audioManager.registerAudioDeviceCallback(callback, null)
        }
        rescan()
    }

    actual fun stop() {
        if (registered.compareAndSet(true, false)) {
            audioManager.unregisterAudioDeviceCallback(callback)
        }
        engineBridge?.stopAudio()
    }

    fun attachEngine(bridge: RigEngineBridge, sampleRateHz: Int) {
        engineBridge = bridge
        sampleRate = sampleRateHz
    }

    actual fun applyProfile(instrument: RigInstrument) {
        /* pad + HPF live inside the native input conditioner (rig_set_instrument);
           USB interfaces additionally honour Unprocessed capture (set in Oboe). */
        engineBridge?.setInstrument(instrument)
    }

    private fun rescan() {
        val usb = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            .map { UsbAudioDevice("usb-${it.id}", it.productName?.toString() ?: "USB Interface", it.channelCounts.size) }
        val previous = _devices.value
        _devices.value = usb

        /* v1.39.3: only reopen the duplex pair when the USB set ACTUALLY
           changed — wired-headset / BT plug events share this callback and
           used to kill live pedal audio for nothing. */
        val signature = usb.joinToString("|") { it.id }
        if (previous.isNotEmpty() || usb.isNotEmpty()) {
            if (signature == lastUsbSignature) return
        }
        lastUsbSignature = signature

        /* reopen OFF the main thread (route open blocks for hundreds of ms
           with BT devices attached) and serialise concurrent restarts */
        if (!restarting.compareAndSet(false, true)) return
        Thread({
            try {
                val bridge = engineBridge ?: return@Thread
                bridge.stopAudio()
                bridge.startAudio(sampleRate, 128)
            } catch (_: Exception) {
            } finally {
                restarting.set(false)
            }
        }, "usb-duplex-restart").start()
    }
}
