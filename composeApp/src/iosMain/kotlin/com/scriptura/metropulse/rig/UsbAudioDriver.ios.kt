/* UsbAudioDriver.ios.kt — AVAudioSession route observer; the CoreAudio engine
   in native-dsp/ios/CoreAudioEngine.mm owns RemoteIO, this driver reacts to
   interface changes and applies instrument profiles. */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNotificationName
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRouteChangeNotification

data class IosRouteInfo(val name: String) { val asDevice get() = UsbAudioDevice("route", name, 2) }

actual class UsbAudioDriver actual constructor() {
    private val _devices = MutableStateFlow<List<UsbAudioDevice>>(emptyList())
    actual val devices: StateFlow<List<UsbAudioDevice>> = _devices
    private var observer: Any? = null
    private var engineBridge: RigEngineBridge? = null

    actual fun start() {
        observer = NSNotificationCenter.defaultCenter.addObserverForName(
            AVAudioSessionRouteChangeNotification as NSNotificationName, null, null
        ) { _ -> rescan() }
        rescan()
    }

    actual fun stop() {
        observer?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        observer = null
        engineBridge?.stopAudio()
    }

    actual fun attachEngine(bridge: RigEngineBridge, sampleRateHz: Int) {
        engineBridge = bridge
    }

    actual fun applyProfile(instrument: RigInstrument) = engineBridge?.setInstrument(instrument)

    private fun rescan() {
        val session = AVAudioSession.sharedInstance()
        val inputs = session.currentRoute.inputs
        val name = if (inputs.size > 0) inputs.first().portName ?: "Input" else "Built-in Mic"
        _devices.value = listOf(IosRouteInfo(name).asDevice)
        /* RemoteIO re-opens transparently; reapply the running engine route */
        engineBridge?.startAudio((session.sampleRate).toInt(), 64)
    }
}
