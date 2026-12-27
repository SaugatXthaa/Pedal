package com.scriptura.metropulse.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.scriptura.metropulse.core.ClickType
import com.scriptura.metropulse.audio.renderBeatIntervalPcm16
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/* Android metronome — a continuously-streamed AudioTrack. A writer thread
 * keeps a sample-domain timeline: silence until the next beat, then the
 * synthesized hit rendered at that exact position. Sample-accurate, no drift,
 * and independent of UI frame rate (which is what makes 144 Hz displays
 * smooth without touching audio timing).
 *
 * WHY THIS WAS RECREATED (v1.29.0): the old writer used BLOCKING
 * AudioTrack.write() and never recovered from a dead audio route. iOS has
 * restartForRouteChange() — Android had nothing. When the route changed
 * (earbuds plugged/unplugged, BT connect, focus steal, device quirk) the
 * blocking write() hung forever or the AudioTrack threw
 * IllegalStateException: the writer thread died SILENTLY (an uncaught
 * thread exception) or spun frozen on written<=0, the metronome kept its
 * OLD config, and every knob (time signature / sounds / volume / click /
 * BPM) appeared dead until stop+start. Exactly "iOS works, Android not".
 *
 * The writer now:
 *  • uses WRITE_NON_BLOCKING + an 8 ms spin, so it re-checks config / stop /
 *    generation every ~8 ms — a knob change is adopted within one chunk;
 *  • reads config fresh at every beat (sounds / volume / EQ / time
 *    signature / accent adopt on the very next hit, like iOS) and the BPM
 *    interval one beat after a change (the old code lagged TWO beats);
 *  • runs a head-stall watchdog: if the playback head stops advancing while
 *    playing (dead/suspended route), the track is rebuilt automatically —
 *    the metronome keeps going without any user action;
 *  • never lets an exception escape the thread (no more silent thread
 *    death), and start/preview/reference-tone wrap play()/write() so a
 *    torn-down route can never crash the app. */
actual class MetronomeEngine actual constructor() {

    private val _playing = MutableStateFlow(false)
    actual val playing: StateFlow<Boolean> = _playing

    private val _beat = MutableStateFlow(-1)
    actual val beat: StateFlow<Int> = _beat

    @Volatile private var config = MetronomeConfig()
    private var track: AudioTrack? = null
    @Volatile private var stopped = true
    /* the chord library's strum one-shot — single-flight so a re-strum on tap
     * replaces (cuts) the previous strum instead of stacking AudioTracks */
    @Volatile private var strumTrack: AudioTrack? = null
    /* the tuner's reference-string one-shot — same single-flight rule, plus
     * stopReferenceTone() so backgrounding the app silences the ring */
    @Volatile private var toneTrack: AudioTrack? = null
    @Volatile private var toneGen = 0
    private var writer: Thread? = null

    /* bumped on every update() while playing — the writer's ~8 ms spin sees
     * it within one chunk and the next beat spacing uses the fresh config */
    @Volatile private var generation = 0L

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private fun nowMs(): Long = android.os.SystemClock.elapsedRealtime()

    private fun buildTrack(bufferBytes: Int): AudioTrack =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(bufferBytes)
            .build()

    private fun minBufBytes(): Int = AudioTrack.getMinBufferSize(
        SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(8192)

    /* release the current track safely (callable from any thread) */
    private fun releaseTrack() {
        synchronized(this) {
            track?.let { try { it.pause(); it.flush(); it.release() } catch (_: Exception) {} }
            track = null
        }
    }

    private fun installTrack(t: AudioTrack) {
        synchronized(this) { track = t }
    }

    private fun currentTrack(): AudioTrack? = synchronized(this) { track }

    private fun headPosition(): Long =
        try { currentTrack()?.playbackHeadPosition?.toLong() ?: -1L } catch (_: Exception) { -1L }

    /* build + start a fresh AudioTrack; null/false on failure */
    private fun newRunningTrack(): AudioTrack? {
        val t = try { buildTrack(minBufBytes() * 2) } catch (_: Exception) { return null }
        val ok = try { t.play(); true } catch (_: Exception) { false }
        if (!ok) { try { t.release() } catch (_: Exception) {}; return null }
        return t
    }

    actual fun start(config: MetronomeConfig) {
        haltWriter()
        this.config = config
        val t = newRunningTrack() ?: run { _playing.value = false; return }
        installTrack(t)
        stopped = false
        _playing.value = true
        _beat.value = 0
        spawnWriter(beatIndexStart = 0, leadMs = 120)
    }

    private fun haltWriter() {
        stopped = true
        /* v1.39.3: this join runs on the UI thread when the user presses
         * play/stop — the writer reacts to `stopped` within one ~8 ms chunk
         * (all writes are NON-BLOCKING), so 250 ms is a generous worst case;
         * the old 600 ms join was a visible jank window on every tap. */
        writer?.let { w -> try { w.join(250) } catch (_: InterruptedException) {} }
        writer = null
        releaseTrack()
    }

    private fun spawnWriter(beatIndexStart: Int, leadMs: Long) {
        writer = thread(name = "metronome-writer") {
            try {
                var cursor = 0L            // absolute sample position written into the stream
                var beatIndex = beatIndexStart
                var nextBeat = leadMs * SAMPLE_RATE / 1000
                val writeBuf = ShortArray(2048)

                fun notifyBeat(inBar: Int) {
                    // the visual should land when the playback head reaches the sound:
                    // latency = samples written but not yet played
                    val played = headPosition()
                    val latencySamples = if (played >= 0) (cursor - played) else 0L
                    val delayMs = (latencySamples * 1000.0 / SAMPLE_RATE).toLong().coerceIn(0, 400)
                    scope.launch {
                        delay(delayMs)
                        if (!stopped) _beat.value = inBar
                    }
                }

                /* dead-route recovery: rebuild the AudioTrack from scratch and
                 * re-anchor the beat grid from NOW; keeps the bar position.
                 * Returns false when a new track cannot be started — the caller
                 * backs off and retries later instead of spinning. */
                fun rebuildAndReanchor(): Boolean {
                    releaseTrack()
                    val t = newRunningTrack() ?: return false
                    installTrack(t)
                    cursor = 0
                    nextBeat = 60L * SAMPLE_RATE / 1000
                    return true
                }

                var gen = generation
                var stallBackoffMs = 900L

                while (!stopped) {
                    gen = generation

                    /* v1.39.3 busy-spin fix: a FAILED rebuild leaves the track
                     * null — every later write bailed out via `?: break` and
                     * the loop fell straight through to re-render a full hit
                     * (synth + filters) with NO sleep, thousands of times per
                     * second. Back off and retry the rebuild with the same
                     * exponential backoff the watchdog uses. */
                    if (currentTrack() == null) {
                        if (!rebuildAndReanchor()) {
                            Thread.sleep(stallBackoffMs)
                            stallBackoffMs = (stallBackoffMs * 2).coerceAtMost(5000L)
                            continue
                        }
                    }

                    // silence up to the beat position — NON-BLOCKING writes so
                    // the loop reacts to stop / config changes within one ~8 ms
                    // chunk, and the head watchdog can see a frozen route
                    var lastHeadVal = headPosition()
                    var lastHeadAt = nowMs()
                    while (!stopped && cursor < nextBeat && generation == gen) {
                        val n = min(2048, (nextBeat - cursor).toInt())
                        java.util.Arrays.fill(writeBuf, 0, n, 0.toShort())
                        val written = try {
                            currentTrack()?.write(writeBuf, 0, n, AudioTrack.WRITE_NON_BLOCKING) ?: break
                        } catch (_: Exception) { break }
                        if (written <= 0) {
                            // buffer full (normal backpressure) or a dead route —
                            // watch the playback head either way
                            Thread.sleep(8)
                            val h = headPosition()
                            if (h != lastHeadVal) {
                                lastHeadVal = h; lastHeadAt = nowMs(); stallBackoffMs = 900L
                            } else if (nowMs() - lastHeadAt > stallBackoffMs) {
                                // playing but the head is frozen — the route died;
                                // self-heal exactly like iOS's route watcher
                                if (rebuildAndReanchor()) {
                                    lastHeadVal = headPosition()
                                    lastHeadAt = nowMs()
                                    stallBackoffMs = (stallBackoffMs * 2).coerceAtMost(5000L)
                                } else {
                                    lastHeadAt = nowMs()
                                    stallBackoffMs = (stallBackoffMs * 2).coerceAtMost(5000L)
                                }
                                break
                            }
                            continue
                        }
                        cursor += written
                        val h = headPosition()
                        if (h != lastHeadVal) {
                            lastHeadVal = h; lastHeadAt = nowMs(); stallBackoffMs = 900L
                        } else if (nowMs() - lastHeadAt > stallBackoffMs) {
                            if (rebuildAndReanchor()) {
                                lastHeadVal = headPosition()
                                lastHeadAt = nowMs()
                                stallBackoffMs = (stallBackoffMs * 2).coerceAtMost(5000L)
                            } else {
                                lastHeadAt = nowMs()
                                stallBackoffMs = (stallBackoffMs * 2).coerceAtMost(5000L)
                            }
                            break
                        }
                    }
                    if (stopped) break
                    if (generation != gen) continue   // knob changed mid-fill — re-read config from the top

                    // the hit, written at the exact beat position — rendered from
                    // the FRESH config (sounds / volume / EQ / accent / time sig).
                    // v1.58.0: ONE full beat-interval buffer (the click plus any
                    // subdivision sub-clicks inside it) — its length IS the beat
                    // spacing, so after the write the cursor sits exactly on
                    // nextBeat and the next silence fill passes straight through;
                    // subdivision == 1 keeps the byte-identical padded-click shape.
                    val inBar = beatIndex % config.beats
                    val accent = config.accentFirst && inBar == 0
                    val beatInterval = (60.0 / config.bpm * SAMPLE_RATE).toLong().coerceAtLeast(1)
                    val hit = renderBeatIntervalPcm16(config, accent, beatInterval)
                    var hitPos = 0
                    var beatPosted = false
                    var hitStallSince = 0L
                    while (!stopped && hitPos < hit.size) {
                        val n = min(2048, hit.size - hitPos)
                        val written = try {
                            currentTrack()?.write(hit, hitPos, n, AudioTrack.WRITE_NON_BLOCKING) ?: break
                        } catch (_: Exception) { break }
                        if (written <= 0) {
                            // dead route mid-hit: bail out after ~600 ms — the
                            // silence loop's watchdog rebuilds on the next beat
                            val now = nowMs()
                            if (hitStallSince == 0L) hitStallSince = now
                            if (now - hitStallSince > 600) break
                            Thread.sleep(8); continue
                        }
                        hitStallSince = 0
                        if (!beatPosted) { notifyBeat(inBar); beatPosted = true }
                        hitPos += written
                        cursor += written
                    }
                    beatIndex++
                    // BPM adopts from the next beat: a change during this beat
                    // bumped `generation`, and the outer loop re-reads the
                    // interval at the top of the next iteration
                    nextBeat += beatInterval
                }
            } catch (_: Throwable) {
                // the writer thread must NEVER die silently again
            }
        }.also { writer = it }
    }

    actual fun stop() {
        haltWriter()
        _playing.value = false
        _beat.value = -1
    }

    actual fun update(config: MetronomeConfig) {
        this.config = config
        // synchronous live adoption on Android: the writer's ~8 ms spin sees
        // the new generation, abandons the stale silence fill and renders
        // every subsequent hit / spacing from the fresh config (time
        // signature / sounds / volume / click / BPM) — no stop/start needed
        if (_playing.value && !stopped) generation++
    }

    actual fun preview(type: ClickType, config: MetronomeConfig) {
        val pcm = renderBeatPcm16(type, false, config.volume, config.eqOn, config.eq, config.stickF)
        val t = try {
            buildTrack(minBufBytes().coerceAtLeast(pcm.size * 2))
        } catch (_: Exception) { return }
        val ok = try { t.play(); true } catch (_: Exception) { false }
        if (!ok) { try { t.release() } catch (_: Exception) {}; return }
        try { t.write(pcm, 0, pcm.size) } catch (_: Exception) {}
        scope.launch {
            delay(500)
            try { t.release() } catch (_: Exception) {}
        }
    }

    actual fun playReferenceTone(freqHz: Double, timbre: String) {
        // a real plucked string (Karplus–Strong) in the instrument's own
        // timbre — exact pitch, natural decay (no more flat 1.8 s sine beep).
        // A new pluck REPLACES the previous one: rapid string taps never
        // stack overlapping AudioTracks (same rule as the chord strum) and
        // stopReferenceTone() can always silence exactly the current ring
        val gen = ++toneGen
        val prev = toneTrack
        toneTrack = null
        try { prev?.pause() } catch (_: Exception) {}
        try { prev?.release() } catch (_: Exception) {}
        /* v1.39.3: render OFF the UI thread — the Karplus–Strong render can
         * synthesize up to ~3.8 s of samples (plus first-use asset IO), which
         * on the main thread froze the tuner for hundreds of ms per pluck. */
        thread(name = "ref-tone-render") {
            val pcm = renderPluckPcm16(freqHz, timbre)
            if (gen != toneGen) return@thread   // superseded mid-render
            val t = try {
                buildTrack(minBufBytes().coerceAtLeast(pcm.size * 2))
            } catch (_: Exception) { return@thread }
            val ok = try { t.play(); true } catch (_: Exception) { false }
            if (!ok) { try { t.release() } catch (_: Exception) {}; return@thread }
            if (gen != toneGen) { try { t.release() } catch (_: Exception) {}; return@thread }
            toneTrack = t
            try { t.write(pcm, 0, pcm.size) } catch (_: Exception) {}
            scope.launch {
                val durS = pcm.size / SAMPLE_RATE.toDouble()
                delay((durS * 1000).toLong() + 200)
                // release only if this tone is still the current one
                if (gen == toneGen && toneTrack === t) {
                    toneTrack = null
                    try { t.release() } catch (_: Exception) {}
                }
            }
        }
    }

    actual fun stopReferenceTone() {
        // the tuner went to the background / closed — cut the ringing string
        // NOW instead of letting the Karplus–Strong decay play out
        toneGen++
        val t = toneTrack
        toneTrack = null
        try { t?.pause() } catch (_: Exception) {}
        try { t?.release() } catch (_: Exception) {}
    }

    actual fun playChordStrum(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        // a new strum replaces the previous one (same behaviour as the iOS
        // AVAudioPlayerNodeBufferInterrupts path) — rapid chord taps never
        // stack overlapping AudioTracks
        val prev = strumTrack
        strumTrack = null
        try { prev?.pause() } catch (_: Exception) {}
        try { prev?.release() } catch (_: Exception) {}
        val t = try {
            buildTrack(minBufBytes().coerceAtLeast(pcm.size * 2))
        } catch (_: Exception) { return }
        val ok = try { t.play(); true } catch (_: Exception) { false }
        if (!ok) { try { t.release() } catch (_: Exception) {}; return }
        strumTrack = t
        try { t.write(pcm, 0, pcm.size) } catch (_: Exception) {}
        scope.launch {
            val durS = pcm.size / SAMPLE_RATE.toDouble()
            delay((durS * 1000).toLong() + 200)
            // release only if this strum is still the current one
            if (strumTrack === t) {
                strumTrack = null
                try { t.release() } catch (_: Exception) {}
            }
        }
    }
}
