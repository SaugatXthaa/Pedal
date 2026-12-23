package com.scriptura.metropulse.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build

/* Android Audio Bible player — MediaPlayer streaming straight from HTTPS. */
class AndroidAudioStreamPlayer : AudioStreamPlayer {
    private var player: MediaPlayer? = null
    private var currentUrl: String? = null
    private var prepared = false
    private var wantPlay = false
    private var speed = 1f

    override var playing: Boolean = false
        private set

    private fun build(url: String): MediaPlayer = MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        setDataSource(url)
        setOnPreparedListener { mp ->
            prepared = true
            applySpeed()
            if (wantPlay) {
                mp.start()
                playing = true
            }
        }
        setOnCompletionListener {
            playing = false
        }
        setOnErrorListener { _, _, _ -> playing = false; true }
        prepareAsync()
    }

    private fun applySpeed() {
        val mp = player ?: return
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                val params = mp.playbackParams
                params.speed = speed
                mp.playbackParams = params
            } catch (_: Exception) {
            }
        }
    }

    override fun play(url: String) {
        if (url == currentUrl && player != null) {
            resume()
            return
        }
        stop()
        currentUrl = url
        prepared = false
        wantPlay = true
        player = build(url)
    }

    override fun pause() {
        wantPlay = false
        player?.takeIf { prepared }?.let {
            if (it.isPlaying) it.pause()
            playing = false
        }
    }

    override fun resume() {
        wantPlay = true
        player?.takeIf { prepared }?.let {
            applySpeed()
            it.start()
            playing = true
        }
    }

    override fun stop() {
        wantPlay = false
        playing = false
        prepared = false
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        player = null
        currentUrl = null
    }

    override fun setSpeed(rate: Float) {
        speed = rate
        applySpeed()
    }

    override fun seekTo(seconds: Float) {
        player?.takeIf { prepared }?.seekTo((seconds * 1000).toInt())
    }

    override fun position(): Pair<Float, Float> {
        val mp = player ?: return 0f to -1f
        if (!prepared) return 0f to -1f
        return try {
            (mp.currentPosition / 1000f) to (mp.duration / 1000f)
        } catch (_: Exception) {
            0f to -1f
        }
    }
}

/* Platform factory: MediaPlayer on Android. */
actual fun createAudioStreamPlayer(): AudioStreamPlayer = AndroidAudioStreamPlayer()
