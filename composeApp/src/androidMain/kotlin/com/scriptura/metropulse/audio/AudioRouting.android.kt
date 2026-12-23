package com.scriptura.metropulse.audio

/* Android audio routing — automatic. The platform moves AudioTrack /
 * AudioRecord / MediaPlayer streams to the active device (speaker,
 * wired headset, Bluetooth) on its own; AudioCapture additionally registers
 * an AudioDeviceCallback so a live tuner restarts when the input device
 * changes. */
actual fun audioPreparePlayback() {}
actual fun audioBeginRecording() {}
actual fun audioEndRecording() {}
