/* UsbAudioDriver.android.kt — USB class-compliant hot-plug via AudioDeviceCallback.
   Reopens the Oboe duplex pair when an interface appears/disappears and applies
   instrument input profiles (pad dB + HPF Hz). */
package com.scriptura.metropulse.rig

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object AppContextHolder {
    internal lateinit var appContext: Context
    fun init(context: Context) { appContext = context.applicationContext }
    /** Application context — throws when MetroApp.onCreate has not run yet
     *  (which never happens for any Activity/service touch path). */
    fun get(): Context = appContext
}

actual class UsbAudioDriver actual constructor() {
    private val audioManager = AppContextHolder.get().getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var engineBridge: RigEngineBridge? = null
    private var sampleRate = 48000

    private val _devices = MutableStateFlow<List<UsbAudioDevice>>(emptyList())
    actual val devices: StateFlow<List<UsbAudioDevice>> = _devices

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = rescan()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = rescan()
    }

    actual fun start() {
        audioManager.registerAudioDeviceCallback(callback, null)
        rescan()
    }

    actual fun stop() {
        audioManager.unregisterAudioDeviceCallback(callback)
        engineBridge?.stopAudio()
    }

    actual fun attachEngine(bridge: RigEngineBridge, sampleRateHz: Int) {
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
        _devices.value = usb
        /* reopen the native duplex pair for the freshest route */
        engineBridge?.stopAudio()
        engineBridge?.startAudio(sampleRate, 128)
    }
}
