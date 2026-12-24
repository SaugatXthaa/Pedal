package com.scriptura.metropulse.audio

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSURL

/* iOS Audio Bible player — AVPlayer streaming from HTTPS.
 * Note: several AVPlayer instance methods surface in Kotlin/Native cinterop
 * as extension functions, so the module symbols are wildcard-imported. */
@OptIn(ExperimentalForeignApi::class)
class IosAudioStreamPlayer : AudioStreamPlayer {

    private val player = AVPlayer()
    private var currentUrl: String? = null
    private var speed = 1.0f

    override var playing: Boolean = false
        private set

    override fun play(url: String) {
        // shared session: playback category + Bluetooth routes, activated on
        // demand — fixes songs being silent / dropping BT after the tuner
        audioPreparePlayback()
        if (url == currentUrl) {
            resume()
            return
        }
        currentUrl = url
        // http(s) URLs stream; anything else is a CACHED LOCAL FILE (the
        // download-then-play offline path — MediaPlayer/AVPlayer read it
        // straight from the app's cache directory)
        val nsUrl = if (url.startsWith("http")) {
            NSURL.URLWithString(url)
        } else {
            NSURL.fileURLWithPath(url)
        } ?: return
        val item = AVPlayerItem.playerItemWithURL(nsUrl)
        player.replaceCurrentItemWithPlayerItem(item)
        player.play()
        player.rate = speed
        playing = true
    }

    override fun pause() {
        player.pause()
        playing = false
    }

    override fun resume() {
        audioPreparePlayback()
        player.play()
        player.rate = speed
        playing = true
    }

    override fun stop() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        currentUrl = null
        playing = false
    }

    override fun setSpeed(rate: Float) {
        speed = rate
        if (playing) player.rate = rate
    }

    override fun seekTo(seconds: Float) {
        player.seekToTime(CMTimeMake((seconds * 600).toLong(), 600))
    }

    override fun position(): Pair<Float, Float> {
        val pos = player.currentTime().useContents { value.toDouble() / timescale.toDouble() }
        val dur = player.currentItem?.duration?.useContents {
            if (value >= 0) value.toDouble() / timescale.toDouble() else -1.0
        } ?: -1.0
        return pos.toFloat() to dur.toFloat()
    }
}

/* Platform factory: AVPlayer on iOS. */
actual fun createAudioStreamPlayer(): AudioStreamPlayer = IosAudioStreamPlayer()
