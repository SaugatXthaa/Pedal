package com.scriptura.metropulse.tuner

import com.scriptura.metropulse.audio.AudioCapture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/* portable fixed-decimal formatting — String.format is unavailable in
 * commonMain on some Kotlin/Native toolchains */
private fun fx(v: Double, digits: Int): String {
    val factor = 10.0.pow(digits.toDouble())
    val r = kotlin.math.round(v * factor) / factor
    var s = "$r"
    if (digits > 0 && !s.contains('.')) s += "." + "0".repeat(digits)
    else if (digits > 0) {
        val frac = s.substringAfter('.', "")
        if (frac.length < digits) s += "0".repeat(digits - frac.length)
    }
    return s
}

/* Tuner brain — DSP CORE REBUILT on the tuner DSP spec engine (v1.30.0).
 *
 * The v1.29.0 controller already removed the pin→lock ladder, but its
 * detection core still ran the old conditioned pipeline: mic floats were
 * high-passed/low-passed + decimated to 22050 Hz and searched with a YIN
 * whose fast window (2048 @ 22050, maxLag 1024) could NOT see the period of
 * a true bass E1 (1070 samples @ 44100) — that is why the old code needed
 * the long-window fallback + the spectral subharmonic ladder to pull bass
 * readings down from aliased harmonics. This rebuild replaces that whole
 * stack with the spec'd engine:
 *
 *   AudioCapture (platform PCM16 source, spec AudioChunkSource)
 *     → RingBuffer (accumulates mic chunks, newest-4096 sliding window)
 *       → TunerEngine.process(window, sampleRate)
 *           · YIN Steps 1–7 on the RAW 4096-sample PCM16 window @ device rate
 *             (maxLag = rate/30 = 1470 @ 44100 — sees E1's true period, so
 *             no decimation, no fallback window, no subharmonic ladder)
 *           · matching against the active preset (min |cents| ≤ 50,
 *             manual-tap tie-break, calibration-scaled targets)
 *       → TuningResult per frame
 *
 * Everything the UI contract and the user validated in v1.29 stays:
 *   - mic chunks stream through the same acceptance gates (rms floor,
 *     confidence/clarity floor, ±300-cent range gate, harmonic-peak +
 *     string-profile checks for engine drones/speech) — now fed by
 *     TuningResult instead of the old pipeline's PitchResult;
 *   - ~25 ms detection cadence, first accepted frame moves the needle, snap
 *     smoothing (real moves snap, jitter EMA), PERFECT at |cents| ≤ 3
 *     immediately / ≤ 5 for 2 frames, ~300 ms hold after sound stops,
 *     4-consecutive-reject release;
 *   - TunerState + start/stop/resetForNewTargets + targetFreqs/manualIdx —
 *     TunerScreen (UI) is untouched.
 *
 * Latency win on top of v1.29: the iOS render tap no longer runs DSP inside
 * the audio callback (it only converts Float32→PCM16 and queues); the whole
 * analysis runs on Dispatchers.Default off the render thread.
 */

data class TunerState(
    val listening: Boolean = false,
    val detectedFreq: Double? = null,
    val cents: Int? = null,
    val targetIdx: Int? = null,
    val inTune: Boolean = false,
    val error: String? = null,
)

class TunerController(private val capture: AudioCapture) {

    private val _state = MutableStateFlow(TunerState())
    val state: StateFlow<TunerState> = _state

    /** target frequencies for the current tuning, index-aligned with the pegs */
    var targetFreqs: List<Double> = emptyList()
        set(value) {
            if (value == field) return
            field = value
            rebuildEngine()
        }

    /** locked string (peg tap) or null for AUTO */
    var manualIdx: Int? = null
        set(value) {
            if (value == field) return
            field = value
            engine?.manualStringIndex = value
        }

    /** confidence gate — plucked strings score ≥0.9; speech/crowd/rain lower */
    var confidenceMin: Double = CONFIDENCE_MIN

    // cadence knobs — the verification harness sets detectEveryMs to 0
    // to run offline
    internal var detectEveryMs: Long = 25
    internal var holdMs: Long = HOLD_MS
    /** verification hook — null in production */
    internal var trace: ((String) -> Unit)? = null

    /** the spec DSP engine; its preset mirrors the UI's target frequencies */
    private var engine: TunerEngine? = null
    private var builtForFreqs: List<Double> = emptyList()

    /** newest-4096 sliding window assembled from mic chunks (spec RingBuffer) */
    private val ring = RingBuffer(RingBuffer.DEFAULT_SIZE)

    /* ── the gate stage's analysis buffer (REGRESSION FIX, "listening forever") ──
     * hasHarmonicPeaks()/hasStringProfile() were TUNED on the v1.29 pipeline's
     * gate input: a 4096-sample window at the DECIMATED 22050 Hz rate —
     * 186 ms of audio, 5.4 Hz frequency resolution. The v1.30 DSP rebuild
     * started handing those same gates the RAW 4096-sample device window
     * (93 ms at 44.1/48 kHz, 11.7 Hz resolution) — and at that resolution the
     * gates' fixed ±22 Hz noise-floor probes land ~1.7 bins from the
     * NEIGHBOURING harmonic. The Goertzel leakage of the strong adjacent
     * harmonic then swamps the probed floor, peak/floor collapses below the
     * tuned ratios, and EVERY genuine pluck of the low-pitched instruments is
     * rejected as "engine drone" — verified frame-by-frame: bass 4-string
     * E1/A1/D2/G2, bass 5-string B0, guitar 7-string B1 and the low 12-string
     * courses produced "REJECT peaks/profile f=41.2" on EVERY frame while YIN
     * itself reported the pitch CORRECTLY. The user saw the gauge sit on
     * "Listening…" forever ("its just showing listening only its not working").
     * FIX: the gate stage runs on a rolling buffer holding the SAME 186 ms of
     * audio the thresholds were tuned on (rate-aware: 4096 @ 22050 = 186 ms →
     * rate·186/1000 samples), restoring the tuned 5.4 Hz resolution — real
     * strings pass again, drones/speech still fail. The fast 4096-sample YIN
     * path is untouched. */
    private var gateBuf = FloatArray(0)
    private var gateFill = 0
    private var gateRate = 0

    /* Dispatchers.Default (NOT IO — Dispatchers.IO is internal in the
     * coroutines Native artifact): the analysis loop wakes per mic chunk
     * (~23 ms) and occupies one Default pool thread for that span, the same
     * duty cycle the old render-thread pipeline had. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var analysisJob: Job? = null
    /* v1.39.3 zombie-loop fix: analysisLoop() contains NO suspension points
     * (capture.read is a blocking call), so analysisJob?.cancel() never
     * lands — and because stop() then start() re-set the SAME `running`
     * flag the old loop watched, a stop→start cycle left TWO loops draining
     * the shared ring buffer (doubled CPU + corrupted tuner windows). Every
     * start/stop now bumps a generation counter; the loop exits the moment
     * its generation is stale. */
    @Volatile private var analysisGeneration = 0

    @Volatile private var running = false

    private var smoothCents: Double? = null
    private var lastDetect = TimeSource.Monotonic.markNow()
    private var lastAccepted = TimeSource.Monotonic.markNow()
    private var hadFreq = false
    /** consecutive rejected frames — a reading survives short blips */
    private var rejectStreak = 0
    /** consecutive frames within ±5 cents — arms PERFECT after 2 (~50 ms) */
    private var inTuneStreak = 0

    /** gate derived from the selected tuning: min/max target ±300 cents.
     *  The old ±100-cent gate REJECTED the very notes a real user needs to
     *  tune: a guitar strung more than a semitone out (whole guitar flat, a
     *  dropped low E, a badly bent high E) read outside the span and every
     *  pluck was discarded — the gauge sat on "-- Hz" forever (user: "not
     *  tuning anything"). ±300 cents still excludes road/engines rumble
     *  (38 Hz bus drone vs the guitar6 floor 69 Hz) while accepting any
     *  near-string pitch. MANUAL mode (peg tapped) accepts the full
     *  detector range: the user chose the string, ANY pitch is measured
     *  against it — standard tuner behaviour for badly detuned strings. */
    private fun gateRange(): Pair<Double, Double> {
        val t = targetFreqs
        if (t.isEmpty()) return FREQ_MIN to FREQ_MAX
        if (manualIdx != null) return FREQ_MIN to FREQ_MAX
        val lo = t.min() * GATE_CENTS_SCALE
        val hi = t.max() / GATE_CENTS_SCALE
        return lo to hi
    }

    init {
        capture.onError = { msg ->
            _state.value = _state.value.copy(listening = false, error = msg)
        }
    }

    /* mirror the UI's target frequencies into the engine's live preset */
    private fun rebuildEngine() {
        val freqs = targetFreqs
        if (freqs.isEmpty()) return
        if (freqs == builtForFreqs) return
        builtForFreqs = freqs
        // note names from the exact ET frequencies the UI computed
        val strings = freqs.map { NoteMath.noteWithOctave(NoteMath.nearestMidi(it)) }
        val preset = TuningPreset(
            id = "live",
            name = "Live targets",
            instrument = inferInstrument(freqs),
            strings = strings,
        )
        val e = engine
        if (e == null) {
            engine = TunerEngine(preset)
        } else {
            e.preset = preset // mid-stream target switch — next window uses it
        }
        engine?.manualStringIndex = manualIdx
    }

    /* metadata only (matching runs on the actual string frequencies) */
    private fun inferInstrument(freqs: List<Double>): Instrument = when (freqs.size) {
        4 -> if (freqs.min() >= UKULELE_MIN_HZ) Instrument.UKULELE else Instrument.BASS_4
        7 -> Instrument.GUITAR_7
        else -> Instrument.GUITAR_6
    }

    fun start() {
        if (running) return
        val ok = capture.start { msg ->
            _state.value = _state.value.copy(listening = false, error = msg)
        }
        if (ok) {
            analysisGeneration++
            val gen = analysisGeneration
            running = true
            resetAnalysis()
            _state.value = _state.value.copy(listening = true, error = null)
            analysisJob?.cancel()
            analysisJob = scope.launch { analysisLoop(gen) }
        }
    }

    fun stop() {
        if (!running) return
        analysisGeneration++   // invalidate any loop still draining the ring
        running = false
        capture.stop()
        analysisJob?.cancel()
        analysisJob = null
        _state.value = _state.value.copy(
            listening = false, detectedFreq = null, cents = null, targetIdx = null, inTune = false,
        )
    }

    fun resetForNewTargets() {
        smoothCents = null
        inTuneStreak = 0
    }

    private fun resetAnalysis() {
        ring.reset()
        smoothCents = null
        hadFreq = false
        rejectStreak = 0
        inTuneStreak = 0
        gateFill = 0
        if (engine == null && targetFreqs.isNotEmpty()) rebuildEngine()
        if (engine == null) engine = TunerEngine(TuningPresets.DEFAULT)
    }

    /* Rolling gate buffer = the newest ~GATE_WINDOW_MS of audio, sized to
     * whole analysis windows so the shift-append never overruns. Consecutive
     * windows overlap, so appending by one window length dedupes naturally:
     * head half = the previous window, tail half = the current window — the
     * buffer always holds the newest `need` samples exactly once. */
    private fun gateBuffer(window: ShortArray, rate: Int): FloatArray {
        val want = maxOf(window.size, rate * GATE_WINDOW_MS / 1000)
        val need = maxOf(2, (want.toDouble() / window.size + 0.5).toInt()) * window.size
        if (gateBuf.size != need || gateRate != rate) {
            gateBuf = FloatArray(need)
            gateFill = 0
            gateRate = rate
        }
        if (gateFill == need) {
            gateBuf.copyInto(gateBuf, 0, window.size, need)
            gateFill = need - window.size
        }
        for (i in window.indices) gateBuf[gateFill + i] = window[i] / 32768f
        gateFill += window.size
        return gateBuf
    }

    /* THE ANALYSIS LOOP — the spec's usage pattern verbatim:
     * read chunks → ring.write → windows → engine.process → TuningResult
     * v1.39.3: bound to the generation that launched it (zombie-loop fix). */
    private suspend fun analysisLoop(gen: Int) {
        val chunk = ShortArray(CHUNK_SAMPLES)
        while (running && gen == analysisGeneration) {
            val n = capture.read(chunk)
            if (n < 0) break           // capture ended/failed
            if (n == 0) { kotlinx.coroutines.yield(); continue }
            val windows = ring.write(chunk, 0, n)
            repeat(windows) {
                if (!running || gen != analysisGeneration) return
                val window = ring.readWindow()
                val eng = engine ?: return@repeat
                val result = eng.process(window, capture.sampleRate)
                handle(result, window, capture.sampleRate)
            }
        }
    }

    private fun onFrameAccepted(result: TuningResult) {
        hadFreq = true
        rejectStreak = 0
        lastAccepted = TimeSource.Monotonic.markNow()
        val targets = targetFreqs
        if (targets.isEmpty()) return
        val freq = result.freq
        val idx = manualIdx?.takeIf { it < targets.size }
            ?: result.stringIndex.takeIf { it >= 0 && it < targets.size }
            ?: nearestString(freq, targets)
        val tf = targets.getOrNull(idx) ?: return
        val rawCents = centsBetween(freq, tf)
        // GUITARTUNA-CADENCE SMOOTHING: a real move (new pluck, a peg
        // turn) SNAPS — no ladder to re-arm; jitter gets a light
        // half-life-1-frame EMA. The needle follows the peg live.
        smoothCents = when {
            smoothCents == null -> rawCents
            abs(rawCents - smoothCents!!) > SNAP_CENTS -> rawCents
            else -> smoothCents!! * 0.5 + rawCents * 0.5
        }
        inTuneStreak = if (abs(rawCents) <= 5.0) inTuneStreak + 1 else 0
        publish(freq, idx)
    }

    private fun handle(result: TuningResult, window: ShortArray, rate: Int) {
        // detection cadence (harness sets 0 to run offline)
        if (detectEveryMs > 0 && lastDetect.elapsedNow().inWholeMilliseconds < detectEveryMs) return
        lastDetect = TimeSource.Monotonic.markNow()

        var acceptedFreq: Double? = null
        val tr = trace
        if (result.freq > 0.0 && result.rms > RMS_FLOOR && result.confidence >= confidenceMin) {
            val (gateLo, gateHi) = gateRange()
            if (result.freq in gateLo..gateHi) {
                // engine-drone rejection: in the bass band a genuine string
                // shows clear spectral peaks at 2f and 3f above the local
                // noise floor; a motor drone buried in rumble does not.
                // The probes run on the 186 ms rolling gate buffer (the
                // resolution the thresholds were tuned on) — see the
                // regression note at gateBuf.
                val f = result.freq
                val buf = gateBuffer(window, rate)
                if ((f >= HARMONIC_CHECK_HZ || hasHarmonicPeaks(buf, rate, f)) &&
                    hasStringProfile(buf, rate, f)
                ) acceptedFreq = f
                else tr?.invoke("REJECT peaks/profile f=${fx(f, 1)}")
            } else tr?.invoke("REJECT range f=${fx(result.freq, 1)} gate=$gateLo..$gateHi")
        } else if (result.freq > 0.0) {
            tr?.invoke("REJECT rms/confidence f=${fx(result.freq, 1)} rms=${fx(result.rms, 3)} cf=${fx(result.confidence, 2)}")
        } else tr?.invoke("REJECT null/silence")

        if (acceptedFreq != null) {
            onFrameAccepted(result.copy(freq = acceptedFreq))
        } else {
            // rejected or silent. A SINGLE bad frame (one clarity dip in a
            // ringing string, one AGC hiccup) is absorbed: the reading holds
            // for up to REJECT_RESET_STREAK consecutive bad frames before
            // the release below. Silence between plucks builds the streak
            // in ~4 frames (~130 ms), so the release-to-idle path is
            // barely delayed.
            rejectStreak++
            if (rejectStreak >= REJECT_RESET_STREAK) {
                rejectStreak = 0
                if (hadFreq && lastAccepted.elapsedNow().inWholeMilliseconds > holdMs) {
                    hadFreq = false
                    smoothCents = null
                    inTuneStreak = 0
                    _state.value = _state.value.copy(
                        inTune = false,
                        detectedFreq = null,
                        cents = null,
                        targetIdx = null,
                    )
                }
            }
        }
    }

    private fun publish(freq: Double, idx: Int) {
        val cents = smoothCents ?: return
        // PERFECT: |cents| ≤ 3 is confident enough to show immediately; the
        // ±5 band arms after 2 consecutive frames (~50 ms) — the old
        // streak>8 rule delayed the green state by ~300 ms
        val inTuneUi = inTuneStreak >= 2 || abs(cents) <= 3.0
        val centsUi = cents.roundToInt()
        val s = _state.value
        _state.value = s.copy(
            detectedFreq = freq,
            cents = if (s.cents == centsUi) s.cents else centsUi,
            targetIdx = idx,
            inTune = if (s.inTune == inTuneUi) s.inTune else inTuneUi,
        )
    }

    private fun nearestString(freq: Double, targets: List<Double>): Int {
        var closest = 0
        var minDiff = Double.MAX_VALUE
        targets.forEachIndexed { i, tf ->
            val diff = abs(centsBetween(freq, tf))
            if (diff < minDiff) { minDiff = diff; closest = i }
        }
        return closest
    }

    companion object {
        const val CHUNK_SAMPLES = 1024        // mic chunk → ring (≈23 ms @ 44100)
        const val CONFIDENCE_MIN = 0.42       // tuned on the verification corpus
        const val RMS_FLOOR = 0.01            // web parity (autoCorrelate gate)
        const val FREQ_MIN = 26.0             // just under B0 = 30.87 Hz
        const val FREQ_MAX = 1050.0           // fretted/harmonic headroom
        const val HOLD_MS = 300L              // keep last reading this long
        const val HARMONIC_CHECK_HZ = 55.0    // engine-drone region (E1/B0 strings)
        /** the gate stage's audio span in ms — the v1.29 tuning condition:
         *  4096 samples at the old pipeline's 22050 Hz analysis rate */
        const val GATE_WINDOW_MS = 186
        /** jitter above this many cents is a REAL move (new pluck / peg
         *  turn) — the needle snaps to it instead of easing */
        const val SNAP_CENTS = 8.0
        /** rejected frames tolerated before the reading is released (~130 ms) */
        const val REJECT_RESET_STREAK = 4
        /** 2^(-300/1200): ±300-cent margin around the selected tuning's span —
         *  wide enough to catch a guitar strung a third out of tune (the old
         *  ±100-cent gate discarded those plucks entirely), tight enough to
         *  keep road/engine rumble out */
        @Suppress("MemberVisibilityCanBePrivate")
        const val GATE_CENTS_SCALE = 0.8408964152537145
        /** 4-string tunings at or above this lowest target are ukulele */
        const val UKULELE_MIN_HZ = 260.0
    }
}
