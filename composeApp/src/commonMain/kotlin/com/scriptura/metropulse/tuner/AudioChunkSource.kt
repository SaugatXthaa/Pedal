package com.scriptura.metropulse.tuner

/* AudioChunkSource — the platform-agnostic capture interface the tuner DSP
 * engine consumes (spec interface, exact shape).
 *
 * Platform implementations push PCM16 mono samples into an internal buffer
 * from their native capture thread (Android AudioRecord reader thread, iOS
 * AVAudioEngine render tap) and hand them out here on demand:
 *   - read() copies up to buffer.size samples into `buffer` and returns how
 *     many were read; it may block briefly while audio accumulates.
 *   - -1 signals capture ended/failed (consumer loop exits).
 *
 * The Android implementation is AudioRecord (VOICE_RECOGNITION source,
 * 44100 Hz, mono, PCM16, minBufferSize × 4, dedicated read thread); the iOS
 * implementation is AVAudioEngine tapping the input node (hardware rate,
 * mono, Float32 → PCM16 conversion before the samples enter the queue).
 */
interface AudioChunkSource {
    /** actual device capture rate (e.g. 44100 or 48000) */
    val sampleRate: Int

    /** always 1 (mono) */
    val channels: Int

    /** samples read into `buffer` (may be less than buffer.size), -1 = error */
    fun read(buffer: ShortArray): Int

    fun start()
    fun stop()
}
