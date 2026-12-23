package com.scriptura.metropulse.tuner.yin

/* YinConfig — search-range + threshold configuration for the YIN pitch
 * detector (tuner DSP spec).
 *
 * Detection range is fixed at 30 Hz – 500 Hz, which covers every supported
 * string and instrument:
 *   - Bass low E1 at 41.2 Hz needs maxLag >= 1070 at 44100 Hz
 *     (44100 / 41.2 = 1070.4). maxLag = sampleRate / 30 = 1470 at 44100 Hz,
 *     1600 at 48000 Hz — covers E1 with margin.
 *   - Uke high A4 at 440 Hz needs minLag <= 100
 *     (44100 / 440 = 100.2). minLag = sampleRate / 500 = 88 at 44100 Hz,
 *     96 at 48000 Hz — covers up to 500 Hz (above uke A4).
 *
 * The analysis window is 4096 samples and the difference function runs on
 * the half window W = window / 2 = 2048 terms, so for any lag the compared
 * segment is x[0..W-1] vs x[tau..W-1+tau] and W + maxLag <= window always
 * holds (maxLag is clamped to W; the clamp only engages for sample rates
 * above ~66 kHz, which the capture stack never negotiates).
 */
data class YinConfig(
    /** analysis window in samples (the ring buffer hands out exactly this) */
    val window: Int = DEFAULT_WINDOW,
    /** shortest searched period in samples (sampleRate / 500) */
    val minLag: Int,
    /** longest searched period in samples (sampleRate / 30, clamped to W) */
    val maxLag: Int,
    /** YIN absolute threshold on the cumulative mean normalized difference */
    val threshold: Double = ABS_THRESHOLD,
) {
    /** half window — number of terms in the difference function sum */
    val w: Int get() = window / 2

    companion object {
        const val DEFAULT_WINDOW = 4096
        const val ABS_THRESHOLD = 0.15
        const val MIN_FREQ_HZ = 30.0
        const val MAX_FREQ_HZ = 500.0

        /** Lag range derived from the ACTUAL device sample rate:
         *  minLag = sampleRate / 500, maxLag = sampleRate / 30 (rate
         *  independent — the detector re-derives lags from the rate passed
         *  to [YinDetector.detect], so a 48000 Hz stream detects correctly). */
        fun forSampleRate(sampleRate: Int, window: Int = DEFAULT_WINDOW): YinConfig {
            val w = window / 2
            val minLag = maxOf(2, (sampleRate / MAX_FREQ_HZ).toInt())
            val maxLag = minOf(w, (sampleRate / MIN_FREQ_HZ).toInt())
            return YinConfig(window = window, minLag = minLag, maxLag = maxLag)
        }
    }
}
