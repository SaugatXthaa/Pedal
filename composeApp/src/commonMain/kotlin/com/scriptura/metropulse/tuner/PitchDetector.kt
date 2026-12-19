package com.scriptura.metropulse.tuner

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/* Pitch detection for the tuner — upgraded from the web's naive autocorrelation
 * (pitchDetect.js) to a conditioned YIN pipeline that locks onto plucked string
 * fundamentals and rejects non-instrument sound: bus/engine rumble, crowd
 * chatter, speech, wind and rain.
 *
 * Pipeline (per ~93 ms window):
 *   1. DC removal                     — kills pops and offset drift
 *   2. 2nd-order high-pass @ 25 Hz    — below the lowest supported string
 *                                       (bass 5-string B0 = 30.87 Hz keeps its
 *                                       fundamental); engine rumble under 25 Hz
 *                                       and DC drift are removed
 *   3. 4th-order low-pass @ 2200 Hz   — kills rain hiss and broadband noise
 *                                       energy above the useful harmonic range
 *   4. 2:1 decimation                 — 22050 Hz analysis rate (enough for the
 *                                       0–1 kHz fundamental band), 4x cheaper
 *   5. YIN (CMNDF + absolute threshold + parabolic interpolation)
 *      → frequency + clarity (aperiodicity). Clarity ~0.97+ on a plucked
 *        string, well below it on speech/crowd/rain — the controller gates on
 *        it, so noise never moves the needle.
 *
 * The gates are verified against a generated corpus (Karplus-Strong plucks of
 * every supported string mixed with bus/crowd/wind/rain/speech at 0 and -5 dB
 * SNR); see scripts/verify_tuner.py for the harness. */

/** Standard RBJ biquad with persistent state — filters run continuously
 *  across mic frames so there is no click at chunk boundaries. */
class Biquad private constructor(
    private var b0: Double, private var b1: Double, private var b2: Double,
    private var a1: Double, private var a2: Double,
) {
    private var x1 = 0.0; private var x2 = 0.0
    private var y1 = 0.0; private var y2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x
        y2 = y1; y1 = y
        return y
    }

    fun reset() { x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0 }

    companion object {
        private const val SQRT2 = 1.4142135623730951
        /** Butterworth high-pass. */
        fun highPass(cutoffHz: Double, sampleRate: Double): Biquad {
            val w = 2.0 * PI * cutoffHz / sampleRate
            val cw = cos(w); val sw = sin(w)
            val alpha = sw / (2.0 * SQRT2)
            val a0 = 1.0 + alpha
            return Biquad(
                ((1.0 + cw) / 2.0) / a0, (-(1.0 + cw)) / a0, ((1.0 + cw) / 2.0) / a0,
                (-2.0 * cw) / a0, (1.0 - alpha) / a0,
            )
        }
        /** Butterworth low-pass. */
        fun lowPass(cutoffHz: Double, sampleRate: Double): Biquad {
            val w = 2.0 * PI * cutoffHz / sampleRate
            val cw = cos(w); val sw = sin(w)
            val alpha = sw / (2.0 * SQRT2)
            val a0 = 1.0 + alpha
            return Biquad(
                ((1.0 - cw) / 2.0) / a0, (1.0 - cw) / a0, ((1.0 - cw) / 2.0) / a0,
                (-2.0 * cw) / a0, (1.0 - alpha) / a0,
            )
        }
    }
}

/** Result of one YIN analysis. `clarity` is 1 - CMNDF at the chosen period:
 *  ~0.9-1.0 for a plucked string, low for speech/noise. */
data class PitchResult(val freq: Double, val clarity: Double, val rms: Double)

/** Streaming conditioning stage: DC block + HPF + 2x LPF + decimate by 2.
 *  One instance per tuner session; state persists across frames. */
class PitchPipeline(originalSampleRate: Int) {

    val decimatedRate: Int = originalSampleRate / 2

    private var dcPrevIn = 0.0; private var dcPrevOut = 0.0
    private var hp: Biquad = Biquad.highPass(HIGHPASS_HZ, originalSampleRate.toDouble())
    private val lp1: Biquad = Biquad.lowPass(LOWPASS_HZ, originalSampleRate.toDouble())
    private val lp2: Biquad = Biquad.lowPass(LOWPASS_HZ, originalSampleRate.toDouble())
    private var phase = 0

    fun process(frame: FloatArray): FloatArray {
        val out = FloatArray((frame.size + 1) / 2)
        var o = 0
        for (i in frame.indices) {
            val x0 = frame[i].toDouble()
            // DC blocker (leaky integrator)
            val dc = x0 - dcPrevIn + 0.995 * dcPrevOut
            dcPrevIn = x0
            dcPrevOut = dc
            var y = hp.process(dc)
            y = lp2.process(lp1.process(y))
            if (phase == 0 && o < out.size) { out[o] = y.toFloat(); o++ }
            phase = (phase + 1) % 2
        }
        return out
    }

    fun reset() { hp.reset(); lp1.reset(); lp2.reset(); dcPrevOut = 0.0; phase = 0 }

    companion object {
        const val HIGHPASS_HZ = 25.0
        const val LOWPASS_HZ = 2200.0
    }
}

/**
 * YIN pitch detection (de Cheveigné & Kawahara 2002) with parabolic
 * interpolation. Search window [fMinHz, fMaxHz] covers every supported open
 * string (bass 5-string B0 = 30.87 Hz up to 1 kHz for fretted/harmonic play).
 *
 * @param buf analysis buffer (already conditioned/decimated)
 * @return PitchResult, or null when the buffer is silent or too short.
 */
fun yinDetect(
    buf: FloatArray,
    sampleRate: Int,
    fMinHz: Double = 28.0,
    fMaxHz: Double = 1000.0,
    yinThreshold: Double = YIN_THRESHOLD,
): PitchResult? {
    val size = buf.size
    if (size < 64) return null

    var rms = 0.0
    for (i in 0 until size) { val v = buf[i].toDouble(); rms += v * v }
    rms = sqrt(rms / size)
    if (rms < 0.006) return null // silence / far-field

    val tauMin = max(2, (sampleRate / fMaxHz).toInt())
    val tauMax = min(size / 2, (sampleRate / fMinHz).toInt())
    if (tauMax <= tauMin + 2) return null

    // squared difference function. d[1..tauMin) is computed too so the CMNDF
    // normalization below matches canonical YIN (mean over 1..τ) — the
    // restricted variant skews the valley parabolas on high strings.
    val d = DoubleArray(tauMax + 1)
    for (tau in 1..tauMax) {
        var sum = 0.0
        for (i in 0 until size - tau) {
            val diff = buf[i].toDouble() - buf[i + tau].toDouble()
            sum += diff * diff
        }
        d[tau] = sum
    }

    // cumulative mean normalized difference (CMNDF), canonical form:
    // d'(0)=1, d'(τ)=d(τ) / ((1/τ)·Σ_{j=1..τ} d(j))
    val cmndf = DoubleArray(tauMax + 1)
    cmndf[0] = 1.0
    var running = 0.0
    for (tau in 1..tauMax) {
        running += d[tau]
        cmndf[tau] = if (running > 0.0) d[tau] * tau / running else 1.0
    }

    // absolute threshold: first dip below it, then descend to the local min
    var tau = -1
    var tauBest = tauMin
    var best = cmndf[tauMin]
    for (t in tauMin..tauMax) {
        if (cmndf[t] < best) { best = cmndf[t]; tauBest = t }
        if (tau < 0 && cmndf[t] < yinThreshold) {
            // descend into the valley
            var v = t
            while (v + 1 <= tauMax && cmndf[v + 1] < cmndf[v]) v++
            tau = v
            break
        }
    }
    if (tau < 0) tau = tauBest // weak periodicity — caller gates on clarity

    // subharmonic guard: noise can make a MULTIPLE of the true period dip
    // deeper than the fundamental valley (e.g. 3τ0 under rain noise), which
    // reads as a note 2-3 octaves flat. Prefer the shortest period whose
    // valley quality is within SUBHARMONIC_SLACK of the chosen one.
    for (k in 2..4) {
        val t2 = tau / k
        if (t2 >= tauMin && cmndf[t2] <= cmndf[tau] + SUBHARMONIC_SLACK) {
            tau = t2
        }
    }

    // parabolic refinement on the CMNDF valley (interpolating on the raw
    // difference function biases sharp by ~15 cents on short-period/high
    // strings because the decaying string makes d(tau) asymmetric)
    var t0 = tau.toDouble()
    if (tau > 1 && tau < tauMax) {
        val s0 = cmndf[tau - 1]; val s1 = cmndf[tau]; val s2 = cmndf[tau + 1]
        val denom = s0 + s2 - 2.0 * s1
        if (abs(denom) > 1e-12) t0 = tau - (s2 - s0) / (2.0 * denom)
    }

    val freq = sampleRate / t0
    if (freq < fMinHz || freq > fMaxHz) return null
    val clarity = 1.0 - cmndf[tau]
    return PitchResult(freq, clarity, rms)
}

const val YIN_THRESHOLD = 0.15
const val SUBHARMONIC_SLACK = 0.10

fun centsBetween(freq: Double, target: Double): Double = 1200.0 * log2(freq / target)

/** Goertzel power of `buf` at `freq` — used for the harmonic-support check
 *  that separates plucked strings (rich harmonic series) from engine drone
 *  (energy concentrated at the fundamental only). */
fun goertzelPower(buf: FloatArray, sampleRate: Int, freq: Double): Double {
    val n = buf.size
    if (n < 16 || freq <= 0.0 || freq >= sampleRate / 2) return 0.0
    val k = 2.0 * PI * freq / sampleRate
    val coeff = 2.0 * cos(k)
    var s1 = 0.0; var s2 = 0.0
    for (i in 0 until n) {
        val s0 = buf[i].toDouble() + coeff * s1 - s2
        s2 = s1; s1 = s0
    }
    return s1 * s1 + s2 * s2 - coeff * s1 * s2
}

/** Peak-to-local-floor ratio at `probeHz`: the harmonic at probeHz must rise
 *  CLEARLY above the noise floor measured ±`floorOffHz` around it, otherwise
 *  the "harmonic" is just broadband noise leaking into the analysis band.
 *  A real string shows H2/H3 as spectral peaks (ratio ≥ ~2); engine rumble
 *  buried in noise scores ~1. */
fun harmonicPeakRatio(buf: FloatArray, sampleRate: Int, probeHz: Double, floorOffHz: Double = 22.0): Double {
    val peak = goertzelPower(buf, sampleRate, probeHz)
    val lo = goertzelPower(buf, sampleRate, (probeHz - floorOffHz).coerceAtLeast(20.0))
    val hi = goertzelPower(buf, sampleRate, probeHz + floorOffHz)
    val floor = max(lo, hi).coerceAtLeast(1e-12)
    return peak / floor
}

/** Engine-drone rejection for low candidates: a plucked string must show a
 *  clear spectral peak at 2f, 3f (and for very low candidates 4f) ABOVE the
 *  local noise floor. Returns false when the candidate's "harmonics" are
 *  indistinguishable from noise. */
fun hasHarmonicPeaks(buf: FloatArray, sampleRate: Int, freq: Double): Boolean {
    val r2 = harmonicPeakRatio(buf, sampleRate, freq * 2)
    val r3 = harmonicPeakRatio(buf, sampleRate, freq * 3)
    if (freq < 45.0) {
        // very low candidates: require the whole harmonic stack 2f..5f —
        // broadband rumble cannot fake five simultaneous spectral peaks
        for (k in 4..5) {
            val rk = harmonicPeakRatio(buf, sampleRate, freq * k)
            if (rk < PEAK_RATIO_3F) return false
        }
        return r2 >= PEAK_RATIO_2F && r3 >= PEAK_RATIO_3F
    }
    return r2 >= PEAK_RATIO_2F && r3 >= PEAK_RATIO_3F
}

/** Harmonic-profile test: a plucked string's harmonic envelope is SINGLE-
 *  PEAKED — it rises to its loudest harmonic and falls away monotonically
 *  (guitars peak at H1, basses and nylon ukuleles peak at H2–H4 because the
 *  phone mic rolls the fundamental off). A speech vowel carries FORMANTS —
 *  several local maxima along the harmonic envelope. Reject only the
 *  multi-peak shape (≥2 interior local maxima with a 25% power margin so
 *  noise wiggles and plateau steps never count).
 *
 *  REGRESSION NOTE (the "listening forever" fix, part 2): the previous rule
 *  rejected the envelope when it rose more than 1.7x TWICE — which is exactly
 *  what a real bass pluck (weak fundamental, harmonics rising to H3/H4) and
 *  a real nylon ukulele (harmonics rising to H3) look like, so every genuine
 *  bass / 7-string-low-B / ukulele pluck was rejected even after the gate
 *  window was restored. Rise-counting cannot separate those strings from
 *  vowels; shape-counting can: strings are single-peaked, vowels wiggle. */
fun hasStringProfile(buf: FloatArray, sampleRate: Int, freq: Double): Boolean {
    val amps = DoubleArray(6)
    for (k in 1..6) amps[k - 1] = goertzelPower(buf, sampleRate, freq * k)
    if (amps[0] <= 1e-9) return false
    var peaks = 0
    for (k in 1 until 5) {
        if (amps[k] > amps[k - 1] * 1.25 && amps[k] > amps[k + 1] * 1.25) peaks++
    }
    if (peaks > 1) return false
    // a vowel's formants re-boost the FAR harmonics: the envelope's maximum
    // sits at H5/H6, several times above the fundamental's power — a plucked
    // string never looks like that (guitars peak at H1, basses and nylon
    // ukuleles at H2–H4). 2.89 = the old 1.7x rise squared, so the guard is
    // exactly as strict as the old bump rule was for this shape.
    val maxIdx = amps.withIndex().maxByOrNull { it.value }?.index ?: 0
    if (maxIdx >= 4 && amps[maxIdx] > amps[0] * 2.89) return false
    return true
}


const val PEAK_RATIO_2F = 2.2
const val PEAK_RATIO_3F = 1.6
/** minimum peak/floor ratio for the spectral subharmonic ladder */
const val SUBHARMONIC_PEAK_RATIO = 3.0
