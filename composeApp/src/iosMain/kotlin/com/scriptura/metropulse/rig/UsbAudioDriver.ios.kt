/* UsbAudioDriver.ios.kt — AVAudioSession route observer; the CoreAudio engine
   in native-dsp/ios/CoreAudioEngine.mm owns RemoteIO, this driver reacts to
   interface changes and applies instrument profiles. */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNotificationName

data class IosRouteInfo(val name: String) { val asDevice get() = UsbAudioDevice("route", name, 2) }

actual class UsbAudioDriver actual constructor() {
    private val _devices = MutableStateFlow<List<UsbAudioDevice>>(emptyList())
    actual val devices: StateFlow<List<UsbAudioDevice>> = _devices
    private var observer: Any? = null
    private var engineBridge: RigEngineBridge? = null

    actual fun start() {
        /* AVAudioSessionRouteChangeNotification is an extern NSString* global
         * (exposed as String) — bridge it to NSNotificationName for the
         * addObserverForName call. */
        val routeChange: NSNotificationName =
            AVAudioSessionRouteChangeNotification as NSNotificationName
        observer = NSNotificationCenter.defaultCenter.addObserverForName(
            routeChange, null, null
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

    actual fun applyProfile(instrument: RigInstrument) {
        engineBridge?.setInstrument(instrument)
    }

    private fun rescan() {
        /* NOTE: AVAudioSession route introspection (currentRoute/portName/
         * sampleRate) is not exposed by the K/N AVFAudio facade this build
         * compiles against, so the label is a constant and the rate comes
         * from the native engine (CoreAudioEngine.mm re-reads the REAL
         * session sample rate itself before opening RemoteIO). */
        _devices.value = listOf(IosRouteInfo("Built-in Mic / Interface").asDevice)
        /* RemoteIO re-opens transparently; reapply the running engine route */
        engineBridge?.startAudio(48000, 64)
    }
}
