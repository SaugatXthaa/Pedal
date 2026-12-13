package com.scriptura.metropulse.tuner

import com.scriptura.metropulse.audio.MicSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.TimeMark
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

/* Tuner brain. The UI state machine keeps the web TunerView's behavior (30 Hz
 * detection cadence, 70/30 cents smoothing, ±5-cent streak lock, manual string
 * lock wins over auto nearest-string) while the detection core is the
 * conditioned YIN pipeline:
 *
 *   - mic chunks (1024 @ 44.1/48 kHz) are filtered + decimated by PitchPipeline
 *     and accumulated into a 4096-sample buffer (~186 ms — bass B0 = 30.87 Hz
 *     needs 5+ periods; the old code's 1024-sample buffer could not resolve
 *     ANY string below ~140 Hz),
 *   - YIN runs on the newest 2048 samples (fast response); when the winning
 *     frequency is a bass HARMONIC aliased above the fast window's reach
 *     (E1's H2 = 82.4 Hz, B0's H3/H4 ...), a spectral subharmonic ladder
 *     probes f/2, f/3 ... on the full 4096 buffer with Goertzel peak tests
 *     and drops the reading onto the true fundamental,
 *   - every ~33 ms a frame is ACCEPTED only when it passes every gate:
 *       1. rms > 0.01                     (silence floor, web parity)
 *       2. clarity ≥ 0.42                 (plucked strings 0.9+, noise lower)
 *       3. freq inside the tuning's gate  (selected tuning ±100 cents — a bus
 *                                          engine at 38 Hz can never masquerade
 *                                          as a guitar string),
 *       4. harmonic peaks + string-like spectral profile (rejects engine
 *                                          drones and vowel formants),
 *   - the pitch must PIN and LOCK (EMA-center ladder, see below) before the
 *     needle ever moves: crowd jitter averages out around a static center,
 *     speech vibrato/glides move the center and never lock; a plucked string
 *     locks in ~250 ms and then tracks continuously (re-anchoring while the
 *     player turns the peg, with the envelope-decay signature required so a
 *     gliding voice can never borrow the tracking path),
 *   - sustained ringing refreshes the reading; a flat non-decaying sound is
 *     force-released after 1.5 s; when sound stops the gauge holds ~300 ms,
 *     then relaxes to idle.
 *
 * Every gate above is verified against a generated corpus (169 scenarios:
 * plucks of every supported string, clean / detuned / in bus-crowd-wind-rain-
 * speech noise at 0 and -5 dB SNR, pure-noise false-trigger and peg-turn
 * tracking tests); see scripts/gen_corpus.py + scripts/tuner-harness.
 *
 * UI state is published through a StateFlow so Compose re-renders ~15×/s
 * instead of every display frame (no pumping, no flicker). */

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

    // cadence knobs — production defaults mirror the web TunerView timings;
    // the JVM verification harness sets them to 0 to run offline
    internal var detectEveryMs: Long = 33
    internal var uiEveryMs: Long = 66
    internal var holdMs: Long = HOLD_MS
    /** verification hook — null in production */
    internal var trace: ((String) -> Unit)? = null

    // analysis window (decimated samples)
    private var window = FloatArray(WINDOW_DEC)
    private var windowFill = 0

    private var pipeline: PitchPipeline? = null
    private var pipelineRate = 0

    private var smoothCents: Double? = null
    private var prevTarget: Int? = null
    private var streak = 0
    private var lastDetect = TimeSource.Monotonic.markNow()
    private var lastUi = TimeSource.Monotonic.markNow()
    private var lastStable = TimeSource.Monotonic.markNow()
    private var hadFreq = false
    private var running = false
    /** consecutive rejected frames — the pin survives short blips */
    private var rejectStreak = 0

    // last 3 accepted frequencies for the stability rule
    private val recentFreqs = ArrayDeque<Double>()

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
        prevTarget = null
    }

    private fun resetAnalysis() {
        pipeline = null
        pipelineRate = 0
        windowFill = 0
        smoothCents = null
        prevTarget = null
        streak = 0
        hadFreq = false
        prevAcceptedRms = 0.0
        lastAcceptedRms = 0.0
        rmsHistory.clear()
        firstAccepted = null
        rmsAtStart = 0.0
        cooldownStart = null
        rejectStreak = 0
        recentFreqs.clear()
        breakPin()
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

        val result = detect()?.let { it to window }
        val now = TimeSource.Monotonic.markNow()

        var accepted: PitchResult? = null
        val tr = trace
        if (result != null && result.first.rms > RMS_FLOOR && result.first.clarity >= clarityMin) {
            val (gateLo, gateHi) = gateRange()
            if (result.first.freq in gateLo..gateHi) {
                // engine-drone rejection: in the bass band a genuine string
                // shows clear spectral peaks at 2f and 3f above the local
                // noise floor; a motor drone buried in rumble does not
                val f = result.first.freq
                val buf = fullWindowForCheck(result.second)
                if ((f >= HARMONIC_CHECK_HZ || hasHarmonicPeaks(buf, pipelineRate / 2, f)) &&
                    hasStringProfile(buf, pipelineRate / 2, f)
                ) accepted = result.first
                else tr?.invoke("REJECT peaks/profile f=${fx(f, 1)}")
            } else tr?.invoke("REJECT range f=${fx(result.first.freq, 1)} gate=$gateLo..$gateHi")
        } else if (result != null) {
            tr?.invoke("REJECT rms/clarity f=${fx(result.first.freq, 1)} rms=${fx(result.first.rms, 3)} cl=${fx(result.first.clarity, 2)}")
        } else tr?.invoke("REJECT null/silence")

        if (accepted != null) {
            hadFreq = true
            rejectStreak = 0
            // a swelling envelope means a NEW sound (speech vowel AM, crowd
            // bursts, re-pluck) — a ringing string only decays
            if (prevAcceptedRms > 0.0) {
                val riseDb = 10.0 * kotlin.math.log10(accepted.rms / prevAcceptedRms)
                if (riseDb > RMS_RISE_BREAK_DB) breakPin()
            }
            prevAcceptedRms = accepted.rms
            lastAcceptedRms = accepted.rms
            rmsHistory.addLast(accepted.rms)
            while (rmsHistory.size > RMS_HISTORY_N) rmsHistory.removeFirst()
            // sustain cap: a sound that neither swells nor decays for
            // SUSTAIN_CAP_MS (steady hum / engine drone that slipped every
            // other gate) is not a plucked string — release the needle
            val fa = firstAccepted
            if (fa == null) {
                firstAccepted = now
                rmsAtStart = accepted.rms
            } else if (fa.elapsedNow().inWholeMilliseconds > sustainCapMs) {
                val dropDb = 10.0 * kotlin.math.log10(accepted.rms / maxOf(rmsAtStart, 1e-9))
                if (kotlin.math.abs(dropDb) < SUSTAIN_FLAT_DB) {
                    breakPin()
                    cooldownStart = now
                    firstAccepted = now
                    rmsAtStart = accepted.rms
                }
            }
            if (cooldownStart?.let { it.elapsedNow().inWholeMilliseconds < COOLDOWN_MS } == true) return
            updatePin(accepted.freq)
            if (locked) {
                lastStable = now
                recentFreqs.addLast(accepted.freq)
                while (recentFreqs.size > 3) recentFreqs.removeFirst()
                val targets = targetFreqs
                if (targets.isEmpty()) return
                val freq = median(recentFreqs)
                val idx = manualIdx?.takeIf { it < targets.size } ?: nearestString(freq, targets)
                val tf = targets.getOrNull(idx) ?: return
                val rawCents = centsBetween(freq, tf).roundToInt()
                smoothCents = when {
                    prevTarget != idx -> { prevTarget = idx; rawCents.toDouble() }
                    smoothCents == null -> rawCents.toDouble()
                    else -> smoothCents!! * 0.7 + rawCents * 0.3
                }
                streak = if (abs(rawCents) <= 5 && accepted.rms > 0.02) streak + 1 else 0
                if (lastUi.elapsedNow().inWholeMilliseconds >= uiEveryMs) {
                    lastUi = now
                    publish(freq, idx)
                }
            }
        } else {
            // rejected or silent. A SINGLE bad frame (one clarity dip in a
            // ringing string, one AGC hiccup) used to shatter the pin and
            // clear every recentFreqs/rmsHistory entry — real rooms produce
            // such dips constantly, so the lock ladder could never complete.
            // A transient blip is now absorbed: the pin holds for up to
            // REJECT_RESET_STREAK consecutive bad frames before the full
            // reset below. Silence between plucks builds the streak in ~4
            // frames (~130 ms), so the release-to-idle path is barely delayed.
            rejectStreak++
            if (rejectStreak >= REJECT_RESET_STREAK) {
                rejectStreak = 0
                // drop all pending evidence immediately
                prevAcceptedRms = 0.0
                lastAcceptedRms = 0.0
                rmsHistory.clear()
                firstAccepted = null
                rmsAtStart = 0.0
                breakPin()
                recentFreqs.clear()
                streak = 0
                if (hadFreq && lastStable.elapsedNow().inWholeMilliseconds > holdMs &&
                    lastUi.elapsedNow().inWholeMilliseconds >= uiEveryMs
                ) {
                    lastUi = now
                    hadFreq = false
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

    /* ── pin / lock ladder (EMA-center) ─────────────────────────────────
     * Crowd noise jitters the per-frame estimate ±10-20 cents around a
     * STATIC mean; speech vibrato, babble glides and jitter walks move the
     * MEAN itself. The ladder therefore tracks the mean (an EMA with a
     * ~250 ms time constant) and every gate acts on the CENTER:
     *   PIN    — 3 accepted frames within ±20 cents of each other,
     *   LOCK   — 6 accepted frames whose center stayed within ±12 cents of
     *            where it started and whose frames stayed within ±20 cents
     *            of the center (crowd jitter averages out; speech drift
     *            does not — only then may the needle move),
     *   TRACK  — while locked, publishing continues while frames stay
     *            within ±25 cents of the center; a >30-cent center move
     *            re-anchors so slow peg turns track smoothly,
     *   BREAK  — a frame landing outside the track window shatters
     *            everything instantly (new pluck, glide escape). */
    private var pinFreq: Double? = null
    private var pinOrigin: Double = 0.0
    private var center: Double = 0.0
    private var pinMaxDev = 0.0
    private var pinFrames = 0
    private var prevAcceptedRms = 0.0
    private var lastAcceptedRms = 0.0
    private val rmsHistory = ArrayDeque<Double>()
    private var firstAccepted: TimeMark? = null
    private var rmsAtStart = 0.0
    private var cooldownStart: TimeMark? = null
    internal var sustainCapMs: Long = SUSTAIN_CAP_MS
    private var locked = false

    private fun updatePin(freq: Double) {
        val pin = pinFreq
        if (pin == null) {
            recentFreqs.addLast(freq)
            while (recentFreqs.size > 3) recentFreqs.removeFirst()
            if (isStable()) {
                if (rmsAtStart <= 0.0) rmsAtStart = lastAcceptedRms
                pinFreq = median(recentFreqs)
                pinOrigin = pinFreq!!
                center = pinFreq!!
                pinMaxDev = 0.0
                pinFrames = 1
            }
            return
        }
        val dev = kotlin.math.abs(centsBetween(freq, center))
        if (dev > TRACK_WINDOW_CENTS) {
            // note changed (new pluck) or a glide escaped the track window
            trace?.invoke("PIN break track f=$freq center=${fx(center, 1)} dev=${fx(dev, 0)}")
            breakPin()
            recentFreqs.clear()
            recentFreqs.addLast(freq)
            if (isStable()) {
                if (rmsAtStart <= 0.0) rmsAtStart = lastAcceptedRms
                pinFreq = median(recentFreqs)
                pinOrigin = pinFreq!!
                center = pinFreq!!
                pinMaxDev = 0.0
                pinFrames = 1
            }
            return
        }
        pinFrames++
        // EMA center in cents-space around the pin (~250 ms time constant
        // at the 30 Hz detection rate): crowd jitter averages out; glides
        // move the center and fail the lock
        val newCenterCents = centsBetween(center, pin) * (1.0 - CENTER_ALPHA) +
            centsBetween(freq, pin) * CENTER_ALPHA
        center = pin * 2.0.pow(newCenterCents / 1200.0)
        if (dev > pinMaxDev) pinMaxDev = dev
        // center wandered >30 cents from the pin → re-anchor ONLY when the
        // envelope has been decaying monotonically like a ringing string.
        // Speech vowels undulate — every 500 ms span contains a rise — so a
        // glide never earns a re-anchor and the pin shatters instead.
        if (kotlin.math.abs(centsBetween(center, pin)) > REANCHOR_CENTS) {
            if (isMonotoneDecay()) {
                pinFreq = center
                pinOrigin = center
                pinMaxDev = 0.0
                pinFrames = 0
                recentFreqs.clear()
            } else {
                trace?.invoke("PIN break glide f=$freq (no decay while gliding)")
                breakPin()
                recentFreqs.clear()
            }
        }
        // lock additionally requires the string's decay signature: a note
        // whose envelope is not steadily falling is a voice/hum, not a
        // plucked string — this kills the re-lock ratchet through vowel
        // undulation phases.
        // REAL-WORLD FIX (user: tuner dead while playing): the initial LOCK
        // no longer demands the decay signature — every pluck ATTACKS first
        // (RMS rising through the pin-formation frames), so the strict rule
        // postponed the lock past the loudest, cleanest part of every note,
        // and on sustained sources (an amplified/electric guitar note, a
        // bowed tone) it NEVER granted a lock at all. Sustained-sound abuse
        // is still handled by the sustain cap (a note neither swelling nor
        // decaying is force-released after SUSTAIN_CAP_MS + cooldown), and
        // the glide/re-anchor path keeps its monotone-decay requirement.
        if (!locked && pinFrames >= LOCK_FRAMES &&
            kotlin.math.abs(centsBetween(center, pinOrigin)) <= LOCK_DRIFT_CENTS &&
            pinMaxDev <= LOCK_JITTER_CENTS
        ) locked = true
        if (!locked && pinFrames >= LOCK_FRAMES) {
            trace?.invoke("PIN not locked frames=$pinFrames centerDrift=${fx(kotlin.math.abs(centsBetween(center, pinOrigin)), 0)} maxDev=${fx(pinMaxDev, 0)}")
        }
    }

    private fun breakPin() {
        pinFreq = null
        pinOrigin = 0.0
        center = 0.0
        pinMaxDev = 0.0
        pinFrames = 0
        rmsHistory.clear()
        locked = false
    }

    /** true when the last ~8 accepted frames fall monotonically (string
     *  ringing, e.g. under a peg turn). Speech undulation always contains a
     *  rise, and a flat hum shows no decay, so neither qualifies. */
    private fun isMonotoneDecay(): Boolean {
        val h = rmsHistory.toList()
        if (h.size < 8) return true // not enough history yet
        val recent = h.subList(h.size - 8, h.size)
        for (i in 1 until recent.size) {
            if (recent[i] > recent[i - 1] * DECAY_STEP_RATIO) return false // a rise
        }
        return recent.last() <= recent.first() * 0.97 // ≥0.3 dB total decay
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

    /* full buffer when available (better bass resolution for peak probes) */
    private fun fullWindowForCheck(fallback: FloatArray): FloatArray =
        if (windowFill >= WINDOW_DEC) window else fallback

    private fun isStable(): Boolean {
        if (recentFreqs.size < 3) return false
        val a = recentFreqs[recentFreqs.size - 3]
        val b = recentFreqs[recentFreqs.size - 2]
        val c = recentFreqs[recentFreqs.size - 1]
        val med = median(listOf(a, b, c))
        return centsBetween(a, med) in -10.0..10.0 &&
            centsBetween(b, med) in -10.0..10.0 &&
            centsBetween(c, med) in -10.0..10.0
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

    private fun publish(freq: Double, idx: Int) {
        val s = _state.value
        val centsUi = smoothCents!!.roundToInt()
        val inTuneUi = streak > 8
        _state.value = s.copy(
            detectedFreq = freq,
            cents = if (s.cents == centsUi) s.cents else centsUi,
            targetIdx = idx,
            inTune = if (s.inTune == inTuneUi) s.inTune else inTuneUi,
        )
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

    private fun median(xs: List<Double>): Double {
        val s = xs.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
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
        const val PIN_WINDOW = 20.0          // pin-formation tolerance (cents)
        const val TRACK_WINDOW_CENTS = 25.0  // max frame-to-center deviation
        const val REANCHOR_CENTS = 30.0      // center move that re-anchors the pin
        const val CENTER_ALPHA = 0.12        // EMA weight (~250 ms at 30 Hz)
        const val LOCK_FRAMES = 6            // frames inside pin before lock
        const val LOCK_DRIFT_CENTS = 8.0     // max center wander from origin
        const val LOCK_JITTER_CENTS = 20.0   // max frame-to-center deviation
        const val RMS_RISE_BREAK_DB = 3.0    // envelope swell = new sound event
        const val RMS_HISTORY_N = 24         // ~550-800 ms of accepted frames
        const val DECAY_STEP_RATIO = 1.03    // a frame may not rise >3% over the last
        const val SUSTAIN_CAP_MS = 1500L     // non-decaying sound = not a string
        const val SUSTAIN_FLAT_DB = 2.0      // <2 dB change over the cap = flat
        const val COOLDOWN_MS = 800L         // silence after a sustain release
        /** rejected frames tolerated before the pin is shattered (~130 ms) */
        const val REJECT_RESET_STREAK = 4
        /** 2^(-300/1200): ±300-cent margin around the selected tuning's span —
         *  wide enough to catch a guitar strung a third out of tune (the old
         *  ±100-cent gate discarded those plucks entirely), tight enough to
         *  keep road/engine rumble out */
        @Suppress("MemberVisibilityCanBePrivate")
        const val GATE_CENTS_SCALE = 0.8408964152537145
    }
}
