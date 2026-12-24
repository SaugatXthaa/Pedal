/* RigKit.kt — one object that owns the whole pedalboard stack:
   native engine → live rig state → MIDI learn → preset repo → USB audio.

   WHY IT EXISTS
   The pedalboard screen (FullRigWorkbenchScreen) needs five collaborating
   objects, and the audio hardware must NEVER be touched before the screen
   is actually open (the App root's iOS rule — an eager AVAudioSession at
   startup killed sideloaded builds). RigKit is constructed INSIDE the
   pedals branch of the Guitar tab, so its constructor runs only when the
   user opens the pedals — and [ensureStarted] then brings the audio graph
   up exactly once.

   USB PLUG-AND-PLAY (user request: "just usb plug-in and play")
   [ensureStarted] registers the platform hot-plug observer:
   • Android — AudioDeviceCallback on AudioManager: the moment a class-
     compliant USB interface (or USB headset/accessory) appears, the native
     Oboe duplex pair is re-opened against it; unplug does the same.
   • iOS — AVAudioSessionRouteChangeNotification: any route change (USB
     interface plugged into the Camera Adapter, headphones, dock) re-arms
     the CoreAudio RemoteIO engine.
   So: open Pedals once, then plug/unplug freely — the rig follows the
   hardware without any further taps. With no USB device attached the
   engine still duplexes on the built-in mic/speaker, so the pedals are
   playable immediately. */

package com.scriptura.metropulse.rig

class RigKit {

    val engine: RigEngineBridge = RigEngineBridge()
    val rig: LiveRigManager = LiveRigManager(engine)
    val midi: MidiMappingEngine = MidiMappingEngine(rig)
    val repository: PresetRepository = PresetRepository(rig)
    val usb: UsbAudioDriver = UsbAudioDriver()

    private var started = false

    /** Idempotent — safe to call on every entry into the pedals screen.
     *  Builds the native engine (48 kHz / 256-frame block), pushes the
     *  stock 1A stage dual-rig into it, then attaches the USB hot-plug
     *  driver which immediately opens the duplex audio path. */
    fun ensureStarted() {
        if (started) return
        started = true
        engine.create(SAMPLE_RATE_HZ.toDouble(), MAX_FRAMES)
        /* the default preset's slots exist only as UI state until now —
           replay it into the fresh engine so the chain actually sounds */
        rig.loadPreset(rig.preset.value)
        rig.setLoopLevel(0.8f)
        usb.attachEngine(engine, SAMPLE_RATE_HZ)
        usb.start()
    }

    /** Pedals screen left composition — stop the audio graph and detach the
     *  hot-plug observer (the mic privacy dot must go dark, same policy as
     *  the tuner). A later re-entry just calls [ensureStarted] again. */
    fun stop() {
        if (!started) return
        started = false
        runCatching { usb.stop() }
        runCatching { engine.stopAudio() }
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 48000
        const val MAX_FRAMES = 256
    }
}
