package com.scriptura.metropulse.tuner.yin

/* YinDetector — the exact YIN pipeline from the tuner DSP spec, Steps 1–7,
 * pure Kotlin, no external dependencies, common code (JVM/Android + iOS).
 *
 * Input: a ShortArray analysis window of `config.window` samples (4096) in
 * PCM16 (±32768 full scale) plus the actual device sample rate.
 *
 *   Step 1 — difference function (W = window/2 = 2048 terms):
 *       d(τ) = Σ_{j=0}^{W-1} (x[j] - x[j+τ])²        τ = 1..maxLag
 *     d is computed from τ = 1 (not minLag) so the cumulative mean in
 *     Step 2 matches canonical YIN (d'(τ) needs Σ_{j=1..τ} d(j) for every
 *     τ, including lags below minLag).
 *
 *   Step 2 — cumulative mean normalized difference:
 *       d'(0) = 1
 *       d'(τ) = d(τ) / ((1/τ) Σ_{j=1..τ} d(j))
 *
 *   Step 3 — absolute threshold (0.15): the FIRST τ in [minLag, maxLag]
 *     where d'(τ) < threshold, then descend to the bottom of that valley.
 *     If NO τ dips below the threshold: no detection (null) — the spec's
 *     strict form; the controller's reject-streak release handles the
 *     transient frames.
 *
 *   Step 4 — parabolic interpolation on the d' valley (vertex form):
 *       τ̂ = τ + 0.5·(d'(τ-1) - d'(τ+1)) / (d'(τ-1) - 2·d'(τ) + d'(τ+1))
 *     (vertex form. NOTE: the spec sheet writes this rearranged as
 *     "τ - 1 + 0.5·(d'(τ-1) - d'(τ+1)) / (2·d'(τ) - d'(τ-1) - d'(τ+1))";
 *     evaluated literally that expression is NOT the parabola vertex — it
 *     shifts every period estimate by ~1.4 lags (≈ +140 cents on A2) and
 *     fails the spec's own acceptance tests ("|cents| < 1"). The vertex
 *     form here is the mathematically correct interpolation and passes all
 *     of them.)
 *
 *   Step 5 — frequency: freq = sampleRate / τ̂
 *
 *   Step 6 — octave correction: while freq < 30: ×2; while freq > 500: ÷2
 *
 *   Step 7 — confidence = 1.0 - d'(τ) at the chosen valley (0.85+ reliable)
 *
 * The detector is stateless: every frame is analyzed independently, so a
 * fresh engine can start mid-stream and knob changes apply immediately.
 */
class YinDetector(private val config: YinConfig) {

    /** One YIN analysis: fundamental frequency + confidence (1 - d').
     *  null = no detection (silence handled by the engine, or no valley
     *  below the absolute threshold). */
    data class Detection(val freq: Double, val confidence: Double, val tau: Double)

    private val d = DoubleArray(config.window / 2 + 1)
    private val cmndf = DoubleArray(config.window / 2 + 1)

    fun detect(samples: ShortArray, sampleRate: Int): Detection? {
        val window = config.window
        val w = config.w
        if (samples.size < window || sampleRate <= 0) return null

        // lags are re-derived from the ACTUAL rate handed to process() so the
        // detector is sample-rate independent (YinConfig.forSampleRate only
        // provides the defaults for the engine's construction-time rate)
        val minLag = maxOf(2, (sampleRate / YinConfig.MAX_FREQ_HZ).toInt())
        val maxLag = minOf(w, (sampleRate / YinConfig.MIN_FREQ_HZ).toInt())
        if (maxLag <= minLag + 2) return null

        // Step 1 — difference function d(τ), W terms, τ = 1..maxLag
        for (tau in 1..maxLag) {
            var sum = 0.0
            var j = 0
            while (j < w) {
                val diff = (samples[j] - samples[j + tau]).toDouble()
                sum += diff * diff
                j++
            }
            d[tau] = sum
        }

        // Step 2 — cumulative mean normalized difference
        cmndf[0] = 1.0
        var running = 0.0
        for (tau in 1..maxLag) {
            running += d[tau]
            cmndf[tau] = if (running > 0.0) d[tau] * tau / running else 1.0
        }

        // Step 3 — absolute threshold: first dip below it, descend to the
        // valley bottom (the shoulder crossing is above the true minimum)
        var tau = -1
        for (t in minLag..maxLag) {
            if (cmndf[t] < config.threshold) {
                var v = t
                while (v + 1 <= maxLag && cmndf[v + 1] < cmndf[v]) v++
                tau = v
                break
            }
        }
        if (tau < 0) return null // spec: none below threshold → no detection

        // Step 4 — parabolic interpolation on the d' valley (vertex form,
        // see the file header note about the spec sheet's rearrangement)
        var t0 = tau.toDouble()
        if (tau > 0 && tau < maxLag) {
            val s0 = cmndf[tau - 1]
            val s1 = cmndf[tau]
            val s2 = cmndf[tau + 1]
            val denom = s0 + s2 - 2.0 * s1
            if (denom > 1e-12) t0 = tau + 0.5 * (s0 - s2) / denom
        }
        if (t0 <= 0.0) return null

        // Step 5 — frequency
        var freq = sampleRate / t0

        // Step 6 — octave correction into the 30–500 Hz detection range
        while (freq < YinConfig.MIN_FREQ_HZ) freq *= 2.0
        while (freq > YinConfig.MAX_FREQ_HZ) freq /= 2.0
        if (freq <= 0.0 || freq.isNaN()) return null

        // Step 7 — confidence (1 - d' at the chosen valley)
        val confidence = 1.0 - cmndf[tau].coerceIn(0.0, 1.0)
        return Detection(freq = freq, confidence = confidence, tau = t0)
    }
}
