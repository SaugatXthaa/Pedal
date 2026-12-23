/* TetradPlatform.android.kt — android-side Tetrad bridge helpers.
   The USB driver's engine binding is an Android-only capability (the driver
   reopens the Oboe duplex pair on hot-plug), exposed as a top-level expect/actual
   function because expect-class member additions trip a Kotlin 2.0.21 JVM backend
   bug (ExternalPackageParentPatcherLowering). */
package com.scriptura.metropulse.tetrad

import com.scriptura.metropulse.rig.RigEngineBridge
import com.scriptura.metropulse.rig.UsbAudioDriver

actual fun usbBindEngine(driver: UsbAudioDriver, bridge: RigEngineBridge, sampleRateHz: Int) {
    driver.attachEngine(bridge, sampleRateHz)
}
