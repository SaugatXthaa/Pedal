/* UsbAudioDriver.kt — expect: USB class-compliant audio hot-plug + profile.
   Android actual: AudioDeviceCallback on AudioMonitor (added devices reopen
   the Oboe duplex pair; Unprocessed input preset for Hi-Z).
   iOS actual: AVAudioSessionRouteChangeNotification observer. */
package com.scriptura.metropulse.rig

import kotlinx.coroutines.flow.StateFlow

data class UsbAudioDevice(val id: String, val name: String, val maxInputChannels: Int)

expect class UsbAudioDriver {
    constructor()
    val devices: StateFlow<List<UsbAudioDevice>>
    /** Instrument input profiles: gain pad dB + HPF Hz per instrument. */
    fun applyProfile(instrument: RigInstrument)
    /** Bind the duplex engine so hot-plug events reopen the audio pair. */
    fun attachEngine(bridge: RigEngineBridge, sampleRateHz: Int)
    fun start()
    fun stop()
}
