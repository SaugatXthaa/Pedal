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
import com.scriptura.metropulse.tuner.AudioChunkSource
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.Volatile
import kotlin.concurrent.thread

/* Android AudioCapture — the spec's AudioChunkSource implementation.
 * AudioRecord (VOICE_RECOGNITION source, 44100 Hz, MONO, PCM16) with a
 * minBufferSize × 4 internal buffer, a dedicated reader thread that pushes
 * PCM16 chunks into a queue, and read() draining that queue on the tuner's
 * analysis thread. All the earphone/Bluetooth resilience and permission
 * messaging of the previous MicSource is carried over unchanged.
 *
 * VOICE_RECOGNITION (vs the previous MIC source) disables the platform's
 * automatic gain control / noise suppression on the input path on most
 * devices — a plucked string keeps its true level and harmonic structure,
 * which is exactly what a pitch detector needs (GuitarTuna does the same).
 * If a device refuses the VOICE_RECOGNITION source the constructor falls
 * back to MIC so the tuner never loses the microphone entirely. */
actual class AudioCapture actual constructor() : AudioChunkSource {

    actual override val sampleRate: Int get() = 44100
    actual override val channels: Int get() = 1

    actual var onError: ((String) -> Unit)? = null

    @Volatile private var record: AudioRecord? = null
    @Volatile private var reader: Thread? = null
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

    /* PCM16 chunk queue: reader thread → analysis thread */
    private val queue = LinkedBlockingQueue<ShortArray>(QUEUE_CHUNKS)
    /* single leftover slot so read() can reassemble a chunk bigger than the
     * consumer's buffer without re-queueing (single consumer only) */
    private var leftover: ShortArray? = null
    private var leftoverPos = 0

    actual val running: Boolean get() = !stopped && record != null

    actual fun start(onError: (String) -> Unit): Boolean = synchronized(lock) {
        startLocked(onError)
    }

    actual override fun start() {
        // interface entry point: failures surface through the onError hook
        val hook = onError
        startLocked(hook ?: { })
    }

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
        thread(name = "tuner-restart") {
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
    private fun startLocked(onError: (String) -> Unit): Boolean {
        if (running) return true
        val granted = ContextCompat.checkSelfPermission(
            AppContext.get(), android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            // deliberately WITHOUT the word "settings" — the tuner's hint keys
            // off that word to decide between re-asking the OS for the
            // permission (contextual dialog) and opening the system settings
            onError("Tap to allow the microphone access")
            return false
        }
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        var rec: AudioRecord? = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 4,
            )
        } catch (_: Exception) {
            null
        }
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            try { rec?.release() } catch (_: Exception) {}
            // VOICE_RECOGNITION refused on this device — plain MIC keeps the
            // tuner alive (AGC-coloured input is better than no input)
            rec = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 4,
                )
            } catch (_: Exception) {
                null
            }
        }
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            try { rec?.release() } catch (_: Exception) {}
            onError("Tap to enable the microphone")
            return false
        }
        record = rec
        stopped = false
        queue.clear()
        leftover = null
        leftoverPos = 0
        try { rec.startRecording() } catch (e: Exception) {
            try { rec.release() } catch (_: Exception) {}
            record = null
            stopped = true
            onError("Tap to enable the microphone")
            return false
        }
        registerDeviceCallback()

        // dedicated reader thread: AudioRecord.read returns 128–1024 sample
        // chunks — push each into the queue for the analysis thread
        reader = thread(name = "tuner-capture") {
            val pcm = ShortArray(READ_CHUNK)
            while (!stopped) {
                val n = try { rec.read(pcm, 0, READ_CHUNK) } catch (_: Exception) { break }
                if (n <= 0) continue
                queue.offer(pcm.copyOf(n))
            }
        }.also { reader = it }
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

    actual override fun stop() {
        synchronized(lock) { stopLocked() }
    }

    private fun stopLocked() {
        stopGeneration++
        stopped = true
        /* v1.39.3: the reader can be BLOCKED inside the native AudioRecord
         * read (dead mic route) — releasing the record under a live reader
         * is a native use-after-free (SIGSEGV). Give it 500 ms; if it is
         * still stuck, leave the AudioRecord unreleased rather than crash —
         * the reader loop exits on its next unblock and finalizes it. */
        reader?.let { try { it.join(500) } catch (_: InterruptedException) {} }
        val readerAlive = reader?.isAlive == true
        reader = null
        if (!readerAlive) {
            record?.let { try { it.stop(); it.release() } catch (_: Exception) {} }
            record = null
        }
        queue.clear()
        leftover = null
        leftoverPos = 0
        unregisterDeviceCallback()
    }

    /* Pull PCM16 samples for the analysis thread. Gathers queued chunks
     * until the buffer is full; waits up to READ_WAIT_MS for the first
     * samples. Returns -1 once capture has stopped AND nothing is left. */
    actual override fun read(buffer: ShortArray): Int {
        if (buffer.isEmpty()) return 0
        var filled = 0
        val deadline = System.currentTimeMillis() + READ_WAIT_MS
        while (filled < buffer.size) {
            val chunk = leftover
            if (chunk != null) {
                leftover = null
                val start = leftoverPos
                val n = minOf(chunk.size - start, buffer.size - filled)
                System.arraycopy(chunk, start, buffer, filled, n)
                if (start + n < chunk.size) {
                    leftover = chunk
                    leftoverPos = start + n
                } else {
                    leftoverPos = 0
                }
                filled += n
                continue
            }
            val next = try { queue.poll(10, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { null }
            if (next == null) {
                if (stopped && queue.isEmpty()) {
                    return if (filled == 0) -1 else filled
                }
                if (System.currentTimeMillis() > deadline) return filled
                continue
            }
            val n = minOf(next.size, buffer.size - filled)
            System.arraycopy(next, 0, buffer, filled, n)
            if (n < next.size) {
                leftover = next
                leftoverPos = n
            }
            filled += n
        }
        return filled
    }

    private companion object {
        const val SAMPLE_RATE = 44100
        const val READ_CHUNK = 1024
        const val QUEUE_CHUNKS = 32
        const val READ_WAIT_MS = 250L
    }
}
