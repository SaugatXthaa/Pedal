package com.scriptura.metropulse.audio

import com.scriptura.metropulse.tuner.AudioChunkSource

/* AudioCapture — PCM16 mic capture for the tuner DSP engine (spec capture
 * interface, implemented per platform):
 *
 *   Android: AudioRecord, VOICE_RECOGNITION source (no AGC/noise-suppression
 *            colouring of plucked notes), 44100 Hz, MONO, PCM16, buffer
 *            minBufferSize × 4, dedicated reader thread pushing into an
 *            internal queue that read() drains.
 *   iOS:     AVAudioEngine tapping the input node — the render callback
 *            converts Float32 → PCM16 and pushes into an internal ring that
 *            read() drains, so the heavy YIN analysis runs OFF the render
 *            thread (on Dispatchers.Default in TunerController).
 *
 * CONSTRUCTION IS CHEAP BY DESIGN: the constructor allocates nothing native
 * (audio hardware is only touched from start()) — this preserves the app's
 * lazy-audio-init startup contract (an eager AVAudioEngine/AVAudioSession
 * at first frame is what killed sideloaded iOS builds before v1.13).
 *
 * Mic-permission UX and earphone/Bluetooth resilience are preserved from the
 * previous MicSource verbatim: the onError messages key the tuner screen's
 * contextual permission dialog (a message containing "settings" opens the
 * system settings page; otherwise the OS dialog is re-requested), and input
 * device/route changes transparently restart the capture bound to the NEW
 * device so the tuner keeps working when headphones come and go.
 */
expect class AudioCapture() : AudioChunkSource {
    val running: Boolean

    /** async failures (permission prompts, engine death, route churn) */
    var onError: ((String) -> Unit)?

    /** starts capture; false = permission denied / unavailable (onError was called) */
    fun start(onError: (String) -> Unit): Boolean

    override fun start()
    override fun stop()
    override fun read(buffer: ShortArray): Int
    override val sampleRate: Int
    override val channels: Int
}
