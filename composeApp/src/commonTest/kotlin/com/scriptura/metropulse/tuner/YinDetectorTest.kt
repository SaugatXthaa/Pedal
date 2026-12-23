package com.scriptura.metropulse.tuner

import com.scriptura.metropulse.tuner.yin.YinConfig
import com.scriptura.metropulse.tuner.yin.YinDetector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/* YinDetectorTest — spec acceptance tests 1–6 (signal level) plus the
 * strict-threshold behavior. Sines are generated at 80% full scale so the
 * RMS (≈0.57) is far above the silence floor. */
class YinDetectorTest {

    private fun sine(freqHz: Double, sampleRate: Int, samples: Int = 4096, amp: Double = 0.8): ShortArray {
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val v = amp * sin(2.0 * PI * freqHz * i / sampleRate)
            out[i] = (v * 32767.0).toInt().toShort()
        }
        return out
    }

    private val detector = YinDetector(YinConfig.forSampleRate(44100))

    @Test
    fun t1_pureSineE2_82_41Hz_detectsE2_withinOneCent() {
        val d = detector.detect(sine(82.41, 44100), 44100)!!
        assertTrue(abs(NoteMath.centsBetween(d.freq, 82.41)) < 1.0,
            "E2 |cents| < 1, got ${NoteMath.centsBetween(d.freq, 82.41)}")
        assertTrue(d.confidence >= 0.85, "confidence ${d.confidence} should be 0.85+ on a pure tone")
    }

    @Test
    fun t2_pureSineE1_41_20Hz_bassLowE_withinOneCent() {
        val d = detector.detect(sine(41.20, 44100), 44100)!!
        assertTrue(abs(NoteMath.centsBetween(d.freq, 41.20)) < 1.0,
            "E1 |cents| < 1 (maxLag 1470 sees the 1070-sample period), got ${NoteMath.centsBetween(d.freq, 41.20)}")
    }

    @Test
    fun t3_pureSine440Hz_ukeA4_withinOneCent() {
        val d = detector.detect(sine(440.0, 44100), 44100)!!
        assertTrue(abs(NoteMath.centsBetween(d.freq, 440.0)) < 1.0,
            "A4 |cents| < 1 (minLag 88 covers 440 Hz), got ${NoteMath.centsBetween(d.freq, 440.0)}")
    }

    @Test
    fun t4_slightDetuneOnE2_82_82Hz_about_8_6_cents() {
        val d = detector.detect(sine(82.82, 44100), 44100)!!
        val expected = NoteMath.centsBetween(82.82, 82.41) // 1200·log2(82.82/82.41) ≈ 8.6 cents
        assertTrue(abs(NoteMath.centsBetween(d.freq, 82.41) - expected) <= 1.0,
            "measured ${NoteMath.centsBetween(d.freq, 82.41)} should match the expected $expected detune")
    }

    @Test
    fun t5_digitalSilence_returnsNoDetection() {
        assertNull(detector.detect(ShortArray(4096), 44100), "all-zero window → no detection")
    }

    @Test
    fun t6_48000Hz_stream_detectsRateIndependently() {
        val d = YinDetector(YinConfig.forSampleRate(48000)).detect(sine(110.0, 48000), 48000)!!
        assertTrue(abs(NoteMath.centsBetween(d.freq, 110.0)) < 1.0,
            "A2 at 48000 Hz |cents| < 1 (minLag 96, maxLag 1600), got ${NoteMath.centsBetween(d.freq, 110.0)}")
    }

    @Test
    fun t7_noiseBelowThreshold_returnsNoDetection() {
        // deterministic pseudo-noise: no periodic valley dips below 0.15
        val noise = ShortArray(4096) { i ->
            val x = sin(12.9898 * i) * 43758.5453
            val frac = x - kotlin.math.floor(x)
            ((frac * 2.0 - 1.0) * 8000.0).toInt().toShort()
        }
        assertNull(detector.detect(noise, 44100), "white noise → no detection (strict absolute threshold)")
    }
}
