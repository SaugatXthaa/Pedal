package com.scriptura.metropulse.audio

/* Cross-platform audio-session routing hooks.
 *
 * Why this exists: the tuner (mic recording) and the songs/metronome
 * (playback) historically configured the shared audio session
 * independently. On iOS that meant the session could sit in
 * play-and-record with a live mic after the tuner screen closed, which
 * blocks Bluetooth A2DP output (songs go silent / BT drops) and stale
 * routes keep the tuner dead after earphones are plugged in.
 *
 * The contract (see AudioRouting.ios.kt for the iOS implementation):
 *   - audioBeginRecording() / audioEndRecording() bracket every mic
 *     session; a reference counter keeps play-and-record active exactly
 *     while a recorder is alive and returns to plain playback after.
 *   - audioPreparePlayback() ensures a playback-friendly, Bluetooth-
 *     enabled category before any AVPlayer / engine output starts.
 *   - The session is NEVER deactivated in the middle of app usage —
 *     deactivating is what drops Bluetooth links.
 *   - Route changes (earphones plugged/unplugged, BT connect) are
 *     broadcast so live audio chains can restart on the new route.
 *
 * Android: no-ops — AudioTrack / AudioRecord / MediaPlayer follow the
 * system's automatic routing (wired headsets, BT, speaker); the Android
 * AudioCapture registers its own AudioDeviceCallback to survive route
 * changes. */
expect fun audioPreparePlayback()
expect fun audioBeginRecording()
expect fun audioEndRecording()
