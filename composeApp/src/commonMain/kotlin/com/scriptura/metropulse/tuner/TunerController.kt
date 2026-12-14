package com.scriptura.metropulse.tuner

import com.scriptura.metropulse.audio.MicSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/* Tuner brain — RECREATED for GuitarTuna-cadence response (v1.29.0).
 *
 * WHY: the old engine hid the needle behind a pin→lock ladder (3 stable
 * frames to pin + 6 more frames to lock ≈ 300-330 ms of dead time before
 * the needle moved at all), smoothed with a 0.7/0.3 EMA on top, and
 * re-armed the whole ladder after EVERY peg turn that moved the pitch
 * >25 cents (i.e. every twist of the peg froze the gauge for another
 * ~300 ms). A sustained-sound release also imposed an 800 ms cooldown
 * during which even genuine plucks were dropped. The user experienced
 * exactly that: "response too slow, tune up/down shows too slow, not
 * tuning as it should" — and iOS felt the same because the ladder was
 * common code. The gates (which keep bus/engines/speech out) stay; the
 * LATENCY does not:
 *
 *   - mic chunks are filtered + decimated by PitchPipeline and kept in a
 *     rolling 4096-sample window (~186 ms at 22050 Hz — bass B0 = 30.87 Hz
 *     needs 5+ periods), YIN runs on the newest 2048 (~93 ms, fast
 *     response) with the 4096 window as the bass fallback and the
 *     subharmonic ladder for aliased bass fundamentals (unchanged);
 *   - every ~25 ms a frame is ACCEPTED only when it passes every gate:
 *       1. rms > 0.01        (silence floor, web parity)
 *       2. clarity ≥ 0.42    (plucked strings 0.9+, noise lower)
 *       3. freq inside the tuning's gate (±300 cents; MANUAL peg mode
 *          accepts the full detector range)
 *       4. harmonic peaks + string-like spectral profile (rejects engine
 *          drones and vowel formants)
 *   - the FIRST accepted frame moves the needle. No pin, no lock, no
 *     streak-to-arm: smoothing snaps on a real move (>SNAP_CENTS = new
 *     pluck or a peg turn) and applies a half-life-1-frame EMA on jitter,
 *     so the needle rides the peg in real time (GuitarTuna feel) while
 *     crowd jitter still averages out;
 *   - PERFECT lights when |cents| ≤ 3 immediately or ≤ 5 for 2 consecutive
 *     frames (~50 ms) instead of the old 9-frame (~300 ms) streak;
 *   - when sound stops the gauge holds ~300 ms, then relaxes to idle;
 *     a transient bad frame (one clarity dip) is absorbed — only 4
 *     consecutive rejects end the reading.
 *
 * UI state is published through a StateFlow at the detection cadence
 * (~40 Hz); the gauge redraws only its draw phase, so this is cheap. */

data class TunerState(
    val listening: Boolean = false,
    val detectedFreq: Double? = null,
    val cents: Int? = null,
    val targetIdx: Int? = null,
    val inTune: Boolean = false,
    val error: String? = null,
)

class TunerController(private val mic: MicSource) {

    private val _state = MutableStateFlow(TunerState())
    val state: StateFlow<TunerState> = _state

    /** target frequencies for the current tuning, index-aligned with the pegs */
    var targetFreqs: List<Double> = emptyList()
    /** locked string (peg tap) or null for AUTO */
    var manualIdx: Int? = null

    /** clarity gate — plucked strings score ≥0.9; speech/crowd/rain score lower */
    var clarityMin: Double = CLARITY_MIN

    // cadence knobs — the JVM verification harness sets detectEveryMs to 0
    // to run offline
    internal var detectEveryMs: Long = 25
    internal var holdMs: Long = HOLD_MS
    /** verification hook — null in production */
    internal var trace: ((String) -> Unit)? = null

    // analysis window (decimated samples)
    private var window = FloatArray(WINDOW_DEC)
    private var windowFill = 0

    private var pipeline: PitchPipeline? = null
    private var pipelineRate = 0

    private var smoothCents: Double? = null
    private var lastDetect = TimeSource.Monotonic.markNow()
    private var lastAccepted = TimeSource.Monotonic.markNow()
    private var hadFreq = false
    private var running = false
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
        mic.onFrame = { frame, rate -> onMicFrame(frame, rate) }
    }

    fun start() {
        if (running) return
        val ok = mic.start { msg ->
            _state.value = _state.value.copy(listening = false, error = msg)
        }
        if (ok) {
            running = true
            resetAnalysis()
            _state.value = _state.value.copy(listening = true, error = null)
        }
    }

    fun stop() {
        if (!running) return
        running = false
        mic.stop()
        _state.value = _state.value.copy(
            listening = false, detectedFreq = null, cents = null, targetIdx = null, inTune = false,
        )
    }

    fun resetForNewTargets() {
        smoothCents = null
        inTuneStreak = 0
    }

    private fun resetAnalysis() {
        pipeline = null
        pipelineRate = 0
        windowFill = 0
        smoothCents = null
        hadFreq = false
        rejectStreak = 0
        inTuneStreak = 0
    }

    private fun onMicFrame(frame: FloatArray, rate: Int) {
        if (rate <= 0 || frame.isEmpty()) return
        // (re)create the conditioning pipeline when the session/rate changes
        if (pipeline == null || pipelineRate != rate) {
            pipeline = PitchPipeline(rate)
            pipelineRate = rate
            windowFill = 0
        }
        val dec = pipeline!!.process(frame)
        appendWindow(dec)
        if (windowFill < FAST_WINDOW) return

        if (lastDetect.elapsedNow().inWholeMilliseconds < detectEveryMs) return
        lastDetect = TimeSource.Monotonic.markNow()

        val result = detect()
        val now = TimeSource.Monotonic.markNow()

        var acceptedFreq: Double? = null
        val tr = trace
        if (result != null && result.rms > RMS_FLOOR && result.clarity >= clarityMin) {
            val (gateLo, gateHi) = gateRange()
            if (result.freq in gateLo..gateHi) {
                // engine-drone rejection: in the bass band a genuine string
                // shows clear spectral peaks at 2f and 3f above the local
                // noise floor; a motor drone buried in rumble does not
                val f = result.freq
                val buf = if (windowFill >= WINDOW_DEC) window
                          else window.copyOfRange(0, windowFill)
                if ((f >= HARMONIC_CHECK_HZ || hasHarmonicPeaks(buf, pipelineRate / 2, f)) &&
                    hasStringProfile(buf, pipelineRate / 2, f)
                ) acceptedFreq = f
                else tr?.invoke("REJECT peaks/profile f=${fx(f, 1)}")
            } else tr?.invoke("REJECT range f=${fx(result.freq, 1)} gate=$gateLo..$gateHi")
        } else if (result != null) {
            tr?.invoke("REJECT rms/clarity f=${fx(result.freq, 1)} rms=${fx(result.rms, 3)} cl=${fx(result.clarity, 2)}")
        } else tr?.invoke("REJECT null/silence")

        if (acceptedFreq != null) {
            hadFreq = true
            rejectStreak = 0
            lastAccepted = now
            val targets = targetFreqs
            if (targets.isEmpty()) return
            val idx = manualIdx?.takeIf { it < targets.size } ?: nearestString(acceptedFreq, targets)
            val tf = targets.getOrNull(idx) ?: return
            val rawCents = centsBetween(acceptedFreq, tf)
            // GUITARTUNA-CADENCE SMOOTHING: a real move (new pluck, a peg
            // turn) SNAPS — no ladder to re-arm; jitter gets a light
            // half-life-1-frame EMA. The needle follows the peg live.
            smoothCents = when {
                smoothCents == null -> rawCents
                abs(rawCents - smoothCents!!) > SNAP_CENTS -> rawCents
                else -> smoothCents!! * 0.5 + rawCents * 0.5
            }
            inTuneStreak = if (abs(rawCents) <= 5.0) inTuneStreak + 1 else 0
            publish(acceptedFreq, idx)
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

    /* Fast YIN on the newest 2048 samples; when that is weak or silent in the
     * bass band, the full 4096 window (5+ periods of B0) is searched too.
     * Finally the spectral subharmonic ladder pulls bass readings down from
     * aliased harmonics (E1 H2 = 82.4 Hz → E1 = 41.2 Hz, B0 H2 = 61.7 Hz →
     * B0 = 30.87 Hz ...) onto the true fundamental. */
    private fun detect(): PitchResult? {
        val rate = pipelineRate / 2
        val fast = window.copyOfRange(maxOf(0, windowFill - FAST_WINDOW), windowFill)
        var res = yinDetect(fast, rate, fMinHz = 30.0, fMaxHz = 1000.0)
        if (windowFill >= WINDOW_DEC && (res == null || res.freq < 64.0)) {
            val longRes = yinDetect(window, rate, fMinHz = 26.0, fMaxHz = 62.0)
            if (longRes != null && (res == null || longRes.clarity > res.clarity + 0.03)) {
                res = longRes
            }
        }
        res ?: return null
        val full = if (windowFill >= WINDOW_DEC) window
                   else window.copyOfRange(0, windowFill)
        var freq = res.freq
        var shifts = 0
        while (shifts < 3) {
            val probe = freq / 2.0
            if (probe < 24.0) break
            // a true aliased harmonic always sits BELOW its own fundamental
            // in energy (H1 > H2 > H3 ...): the sub-octave probe must both
            // stand clear of the local noise floor AND carry more energy
            // than the candidate itself, otherwise it is just noise
            if (harmonicPeakRatio(full, rate, probe) >= SUBHARMONIC_PEAK_RATIO &&
                goertzelPower(full, rate, probe) > goertzelPower(full, rate, freq)
            ) {
                freq = probe
                shifts++
            } else break
        }
        return if (freq < res.freq * 0.99) res.copy(freq = freq) else res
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

    private fun appendWindow(chunk: FloatArray) {
        val n = chunk.size
        if (n >= WINDOW_DEC) {
            chunk.copyInto(window, 0, n - WINDOW_DEC, n)
            windowFill = WINDOW_DEC
            return
        }
        val keep = WINDOW_DEC - n
        if (windowFill >= WINDOW_DEC) {
            // full: drop the oldest n samples, append the chunk
            window.copyInto(window, 0, n, WINDOW_DEC)
        } else if (windowFill > keep) {
            // partially filled but over capacity: keep the newest `keep`
            window.copyInto(window, 0, windowFill - keep, windowFill)
            windowFill = keep
        }
        chunk.copyInto(window, minOf(windowFill, keep), 0, n)
        windowFill = minOf(WINDOW_DEC, windowFill + n)
    }

    companion object {
        const val WINDOW_DEC = 4096          // ~186 ms at 22050 Hz (bass band)
        const val FAST_WINDOW = 2048         // ~93 ms fast window (≥60 Hz)
        const val CLARITY_MIN = 0.42         // tuned on the verification corpus
        const val RMS_FLOOR = 0.01           // web parity (autoCorrelate gate)
        const val FREQ_MIN = 26.0            // just under B0 = 30.87 Hz
        const val FREQ_MAX = 1050.0          // fretted/harmonic headroom
        const val HOLD_MS = 300L             // keep last reading this long
        const val HARMONIC_CHECK_HZ = 55.0   // engine-drone region (E1/B0 strings)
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
    }
}
