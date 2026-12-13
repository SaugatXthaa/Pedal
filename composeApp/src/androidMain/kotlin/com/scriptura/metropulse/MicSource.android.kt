package com.scriptura.metropulse.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.scriptura.metropulse.AppContext
import kotlin.concurrent.thread

/* Android mic source — AudioRecord streaming mono PCM, delivered as float
 * frames on a background thread (drives the tuner's pitch detector).
 *
 * Earphone resilience: when the input device changes (EarPods plugged,
 * BT headset connected/removed) the system may reroute or stop the
 * capture stream, which used to kill the tuner silently. An
 * AudioDeviceCallback detects input-device changes while the tuner is
 * live and transparently restarts the AudioRecord so it binds to the
 * NEW device (e.g. the wired headset mic) — the tuner keeps working
 * when headphones come and go. The first (registration echo) callback
 * is swallowed to avoid a pointless restart on every start(). */
actual class MicSource actual constructor() {

    actual var onFrame: ((FloatArray, Int) -> Unit)? = null

    @Volatile private var record: AudioRecord? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var stopped = true
    @Volatile private var restarting = false
    @Volatile private var swallowFirstCallback = false
    /* bumped on every stop() — lets the device-change restart detect that
     * the tuner was closed while it was waiting, so it never resurrects a
     * mic the user just turned off */
    @Volatile private var stopGeneration = 0
    /* serializes start/stop/restart: a UI-thread stop can never interleave
     * with the restart's stop+start pair */
    private val lock = Any()
    private var deviceCallback: AudioDeviceCallback? = null

    actual val running: Boolean get() = !stopped && record != null

    private fun inputDeviceChanged(devices: Array<out AudioDeviceInfo>?) {
        if (swallowFirstCallback) { swallowFirstCallback = false; return }
        // only INPUT devices (mic-bearing headsets, BT, built-in) matter
        val touchesInput = devices?.any { d -> runCatching { d.isSource }.getOrDefault(false) } == true
        if (!touchesInput) return
        restartForDeviceChange()
    }

    /* transparently rebind the capture stream to the new input device */
    private fun restartForDeviceChange() {
        if (stopped || restarting) return
        restarting = true
        val gen = stopGeneration
        thread(name = "mic-restart") {
            try { Thread.sleep(250) } catch (_: InterruptedException) {}
            try {
                synchronized(lock) {
                    // the tuner may have been closed while we waited — never
                    // resurrect a mic the user just turned off
                    if (gen == stopGeneration && !stopped) {
                        stopLocked()
                        startLocked { /* silent restart */ }
                    }
                }
            } catch (_: Exception) {
            } finally {
                restarting = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    actual fun start(onError: (String) -> Unit): Boolean = synchronized(lock) {
        startLocked(onError)
    }

    @SuppressLint("MissingPermission")
    private fun startLocked(onError: (String) -> Unit): Boolean {
        if (running) return true
        val granted = ContextCompat.checkSelfPermission(
            AppContext.get(), android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            // deliberately WITHOUT the word "settings" — the tuner's hint keys
            // off that word to decide between re-asking the OS for the
            // permission (contextual dialog, added after users who denied the
            // launch prompt were stranded with a dead tuner) and opening the
            // system settings page
            onError("Tap to allow the microphone access")
            return false
        }
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
            )
        } catch (e: Exception) {
            onError("Tap to enable the microphone")
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            onError("Tap to enable the microphone")
            return false
        }
        record = rec
        stopped = false
        try { rec.startRecording() } catch (e: Exception) {
            rec.release(); record = null; stopped = true
            onError("Tap to enable the microphone")
            return false
        }
        registerDeviceCallback()

        worker = thread(name = "mic-reader") {
            val chunk = 1024
            val pcm = ShortArray(chunk)
            val floats = FloatArray(chunk)
            val cb = onFrame
            while (!stopped) {
                val n = try { rec.read(pcm, 0, chunk) } catch (_: Exception) { break }
                if (n <= 0) { continue }
                for (i in 0 until n) floats[i] = pcm[i] / 32768f
                try { cb?.invoke(floats.copyOf(n), SAMPLE_RATE) } catch (_: Exception) {}
            }
        }.also { worker = it }
        return true
    }

    private fun registerDeviceCallback() {
        if (deviceCallback != null) return
        try {
            val am = AppContext.get().getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    inputDeviceChanged(addedDevices)
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    inputDeviceChanged(removedDevices)
                }
            }
            // the system immediately replays the CURRENT device list on
            // registration — swallow that first echo
            swallowFirstCallback = true
            am?.registerAudioDeviceCallback(cb, null)
            deviceCallback = cb
        } catch (_: Exception) {
            swallowFirstCallback = false
            deviceCallback = null
        }
    }

    private fun unregisterDeviceCallback() {
        try {
            val am = AppContext.get().getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            deviceCallback?.let { am?.unregisterAudioDeviceCallback(it) }
        } catch (_: Exception) {}
        deviceCallback = null
    }

    actual fun stop() {
        synchronized(lock) { stopLocked() }
    }

    private fun stopLocked() {
        stopGeneration++
        stopped = true
        worker?.let { try { it.join(150) } catch (_: InterruptedException) {} }
        worker = null
        record?.let { try { it.stop(); it.release() } catch (_: Exception) {} }
        record = null
        unregisterDeviceCallback()
    }

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
