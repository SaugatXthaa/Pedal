package com.scriptura.metropulse.audio

/* Streams the chapter audio (Audio Bible) from bible.helloao.org.
 * Android → MediaPlayer, iOS → AVPlayer. */

interface AudioStreamPlayer {
    /** Prepares and starts playing [url] from the beginning. */
    fun play(url: String)

    fun pause()

    fun resume()

    fun stop()

    /** 0.75 … 2.0 playback rate (no-op if unsupported). */
    fun setSpeed(rate: Float)

    fun seekTo(seconds: Float)

    /** Returns (positionSeconds, durationSeconds); duration ≤ 0 when unknown. */
    fun position(): Pair<Float, Float>

    val playing: Boolean
}

/** Platform factory: MediaPlayer on Android, AVPlayer on iOS. */
expect fun createAudioStreamPlayer(): AudioStreamPlayer
