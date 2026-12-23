/* TetradPlatform.ios.kt — iOS-side Tetrad bridge helpers (CoreAudio route
   changes re-open the RemoteIO pair transparently; binding only stores the
   engine so the driver can apply instrument profiles and restart audio). */
package com.scriptura.metropulse.tetrad

import com.scriptura.metropulse.rig.RigEngineBridge
import com.scriptura.metropulse.rig.UsbAudioDriver

actual fun usbBindEngine(driver: UsbAudioDriver, bridge: RigEngineBridge, sampleRateHz: Int) {
    driver.attachEngine(bridge, sampleRateHz)
}
