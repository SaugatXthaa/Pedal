package com.scriptura.metropulse.audio

import com.scriptura.metropulse.audio.renderBeatIntervalPcm16
import com.scriptura.metropulse.core.ClickType
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPCMFormatFloat32
import platform.AVFAudio.AVAudioPlayerNode
import platform.AVFAudio.AVAudioPlayerNodeBufferInterrupts
import platform.Foundation.NSError
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/* iOS metronome — AVAudioEngine + a queued AVAudioPlayerNode. A wall-clock
 * corrected coroutine renders the common synth hits into PCM buffers and
 * schedules them ~60 ms ahead of each beat boundary (the AVAudioPlayerNode
 * Interrupts option cuts only silence), so timing tracks the audio clock and
 * stays completely decoupled from the UI frame rate (60/120/144 Hz alike). */
@OptIn(ExperimentalForeignApi::class)
actual class MetronomeEngine actual constructor() {

    private val _playing = MutableStateFlow(false)
    actual val playing: StateFlow<Boolean> = _playing

    private val _beat = MutableStateFlow(-1)
    actual val beat: StateFlow<Int> = _beat

    @Volatile private var config = MetronomeConfig()
    @Volatile private var stopped = true
    private var job: Job? = null
    @Volatile private var routeWatcherRegistered = false
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /* Construction must not touch iOS audio hardware: the engine object is
     * created lazily on first use (inside start()/preview()/playReferenceTone
     * via ensureRunning). App() only builds a MetronomeEngine when the Guitar
     * / Metronome screen opens, and even that constructor now allocates
     * nothing native — so app launch never touches AVAudioSession. */
    private val engine: AVAudioEngine by lazy { AVAudioEngine() }
    private val player: AVAudioPlayerNode by lazy { AVAudioPlayerNode() }

    /* The audio graph is wired on first use, NOT at construction: attach/
     * connect plus the AVAudioFormat here used to run ObjC calls that can
     * raise NSExceptions (uncatchable from Kotlin) at app launch — killing
     * the app the moment the IPA opens. */
    private var format: AVAudioFormat? = null
    private var graphReady = false

    private fun ensureGraph(): Boolean {
        if (graphReady) return true
        val fmt = format ?: AVAudioFormat(
            commonFormat = AVAudioPCMFormatFloat32,
            sampleRate = SAMPLE_RATE.toDouble(),
            channels = 1u,
            interleaved = false,
        ) ?: return false
        format = fmt
        return try {
            engine.attachNode(player)
            engine.connect(player, engine.mainMixerNode, fmt)
            graphReady = true
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun pcmToBuffer(pcm: ShortArray): AVAudioPCMBuffer? {
        val fmt = format ?: return null
        val frames = pcm.size
        if (frames <= 0) return null
        val buf = AVAudioPCMBuffer(fmt, frames.toUInt()) ?: return null
        buf.frameLength = frames.toUInt()
        val channels = buf.floatChannelData ?: return null
        val samples = channels[0] ?: return null
        for (i in 0 until frames) samples[i] = pcm[i] / 32768f
        return buf
    }

    private fun activateSession() {
        // shared session manager: playback category with Bluetooth routes
        // allowed, activated on demand, NEVER deactivated mid-usage
        audioPreparePlayback()
    }

    private fun startEngine(): Boolean = memScoped {
        val err = alloc<ObjCObjectVar<NSError?>>()
        engine.startAndReturnError(err.ptr)
    }

    private fun ensureRunning(): Boolean {
        if (!ensureGraph()) return false
        activateSession()
        if (!engine.running && !startEngine()) return false
        if (!player.playing) player.play()
        if (!routeWatcherRegistered) {
            routeWatcherRegistered = IosAudioSession.onRouteChanged { restartForRouteChange() }
        }
        return true
    }

    /* Route changed (EarPods plugged/unplugged, BT connect/disconnect):
     * iOS stops the engine; restart it so the metronome keeps playing on
     * the new route. The scheduler coroutine is untouched — queued beats
     * simply resume once the engine runs again. */
    fun restartForRouteChange() {
        if (!graphReady || !_playing.value) return
        try { engine.stop() } catch (_: Exception) {}
        if (!startEngine()) return
        if (!player.playing) player.play()
    }

    actual fun start(config: MetronomeConfig) {
        stop()
        this.config = config
        if (!ensureRunning()) {
            _playing.value = false
            return
        }
        stopped = false
        _playing.value = true
        _beat.value = 0

        job = scope.launch { runScheduler() }
    }

    private suspend fun CoroutineScope.runScheduler() {
        val clock = TimeSource.Monotonic
        val lead = 60.milliseconds
        var boundary = clock.markNow() + (60_000.0 / config.bpm).milliseconds
        var beatIndex = 0

        // the first hit sounds immediately
        scheduleBeat(config, beatIndex, 0)
        beatIndex++

        while (isActive) {
            val wait = (boundary - lead) - clock.markNow()
            if (wait > Duration.ZERO) delay(wait)
            if (stopped) break

            val cfg = config
            val inBar = beatIndex % cfg.beats
            if (scheduleBeat(cfg, beatIndex, inBar)) {
                // visual lands when the buffer actually starts sounding
                scope.launch {
                    delay(lead)
                    if (!stopped) _beat.value = inBar
                }
            } else {
                delay(20)
            }
            beatIndex++
            boundary += (60_000.0 / cfg.bpm).milliseconds
        }
    }

    private fun scheduleBeat(cfg: MetronomeConfig, index: Int, inBar: Int): Boolean {
        val intervalSamples = ((60_000.0 / cfg.bpm) * SAMPLE_RATE / 1000.0).toLong().coerceAtLeast(1L)
        val accent = cfg.accentFirst && inBar == 0
        // v1.58.0: ONE full beat-interval buffer — the click plus any
        // subdivision sub-clicks inside it, already padded to the exact
        // beat length so back-to-back scheduling self-paces as before
        // (subdivision == 1 renders the identical padded-click buffer).
        val pcm = renderBeatIntervalPcm16(cfg, accent, intervalSamples)
        val buf = pcmToBuffer(pcm) ?: return false
        return try {
            player.scheduleBuffer(
                buf,
                atTime = null,
                options = AVAudioPlayerNodeBufferInterrupts,
                completionHandler = null,
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    actual fun stop() {
        stopped = true
        job?.cancel()
        job = null
        /* only touch the native graph when it was actually wired up — a
         * stop() before any start() must not construct AVAudioEngine */
        if (graphReady) {
            try { player.stop() } catch (_: Exception) {}
            try { engine.stop() } catch (_: Exception) {}
        }
        _playing.value = false
        _beat.value = -1
    }

    actual fun update(config: MetronomeConfig) {
        this.config = config
    }

    actual fun preview(type: ClickType, config: MetronomeConfig) {
        // ensureRunning() wires the audio graph (and creates the format) first —
        // pcmToBuffer needs that format, so it must run after ensureRunning.
        if (!ensureRunning()) return
        val buf = pcmToBuffer(
            renderBeatPcm16(type, false, config.volume, config.eqOn, config.eq, config.stickF),
        ) ?: return
        try {
            player.scheduleBuffer(
                buf,
                atTime = null,
                options = AVAudioPlayerNodeBufferInterrupts,
                completionHandler = null,
            )
        } catch (_: Exception) {}
    }

    actual fun playReferenceTone(freqHz: Double, timbre: String) {
        // a real plucked string (Karplus–Strong) in the instrument's own
        // timbre — exact pitch, natural decay (no more flat 1.8 s sine beep)
        val pcm = renderPluckPcm16(freqHz, timbre)
        if (!ensureRunning()) return
        val buf = pcmToBuffer(pcm) ?: return
        try {
            player.scheduleBuffer(
                buf,
                atTime = null,
                options = AVAudioPlayerNodeBufferInterrupts,
                completionHandler = null,
            )
        } catch (_: Exception) {}
    }

    actual fun stopReferenceTone() {
        // the tuner went to the background / closed — cut the ringing string
        // NOW instead of letting the Karplus–Strong decay play out. Only stop
        // the shared player node while the metronome loop is NOT running:
        // when it is, the next scheduled click buffer (INTERRUPTS) replaces
        // the tone within one beat, so there is nothing safe to interrupt.
        if (graphReady && !_playing.value) {
            try { player.stop() } catch (_: Exception) {}
        }
    }

    actual fun playChordStrum(pcm: ShortArray) {
        // the whole strum arrives as one mixed buffer — scheduled as a single
        // one-shot; INTERRUPTS means a re-strum on tap cleanly replaces the
        // previous chord (exactly the chord library's rapid-tap behaviour)
        if (pcm.isEmpty()) return
        if (!ensureRunning()) return
        val buf = pcmToBuffer(pcm) ?: return
        try {
            player.scheduleBuffer(
                buf,
                atTime = null,
                options = AVAudioPlayerNodeBufferInterrupts,
                completionHandler = null,
            )
        } catch (_: Exception) {}
    }
}
