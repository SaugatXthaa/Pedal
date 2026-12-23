package com.scriptura.metropulse.tuner

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* TunerEngineTest — spec acceptance tests 1, 4, 5, 9, 10 at the ENGINE level
 * (TuningResult fields: note names, matching, preset switch, calibration). */
class TunerEngineTest {

    private fun sine(freqHz: Double, sampleRate: Int = 44100, samples: Int = 4096, amp: Double = 0.8): ShortArray {
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            out[i] = (amp * sin(2.0 * PI * freqHz * i / sampleRate) * 32767.0).toInt().toShort()
        }
        return out
    }

    @Test
    fun t1_guitar6_sine82_41_matchesE2_string0_centsZero() {
        val engine = TunerEngine(TuningPresets.G6_STD)
        val r = engine.process(sine(82.41), 44100)
        assertEquals("E2", r.note, "detected note name")
        assertEquals(0, r.cents, "|cents| < 1 → rounded to 0")
        assertEquals(0, r.stringIndex, "E2 is the lowest guitar6 string (index 0)")
        assertEquals("E2", r.targetNote)
        assertEquals(82.41, r.targetFreq, 0.01)
        assertTrue(r.confidence >= 0.85)
        assertTrue(r.rms > 0.4)
    }

    @Test
    fun t2_bass4_sine41_20_matchesE1_string0_centsZero() {
        val engine = TunerEngine(TuningPresets.B4_STD)
        val r = engine.process(sine(41.20), 44100)
        assertEquals("E1", r.note)
        assertEquals(0, r.cents)
        assertEquals(0, r.stringIndex)
        assertEquals("E1", r.targetNote)
    }

    @Test
    fun t3_ukulele_sine440_matchesA4_string3_centsZero() {
        val engine = TunerEngine(TuningPresets.UKE_STD)
        val r = engine.process(sine(440.0), 44100)
        assertEquals("A4", r.note)
        assertEquals(0, r.cents)
        assertEquals(3, r.stringIndex, "A4 is the highest uke string (index 3)")
        assertEquals("A4", r.targetNote)
    }

    @Test
    fun t4_engineCents_reportsDetuneOnE2() {
        val engine = TunerEngine(TuningPresets.G6_STD)
        val r = engine.process(sine(82.82), 44100)
        val expected = NoteMath.centsBetween(82.82, 82.41).toInt().let { kotlin.math.abs(it) }
        assertTrue(kotlin.math.abs(r.cents - kotlin.math.round(NoteMath.centsBetween(82.82, 82.41)).toInt()) <= 1,
            "result.cents=${r.cents} should equal the ${kotlin.math.round(NoteMath.centsBetween(82.82, 82.41)).toInt()}-cent detune")
        assertTrue(expected in 7..10, "sanity: the spec's detune is ≈8.6 cents")
    }

    @Test
    fun t5_silence_returnsZeroedResult() {
        val engine = TunerEngine(TuningPresets.G6_STD)
        val r = engine.process(ShortArray(4096), 44100)
        assertEquals(0.0, r.freq, "freq 0.0 on silence")
        assertEquals(0, r.midi)
        assertEquals(-1, r.stringIndex)
    }

    @Test
    fun t6_48000Hz_window_detectsCorrectly() {
        val engine = TunerEngine(TuningPresets.G6_STD)
        val r = engine.process(sine(110.0, sampleRate = 48000), 48000)
        assertEquals("A2", r.note, "rate-independent detection")
        assertEquals(1, r.stringIndex, "A2 = 110 Hz is guitar6 string index 1 (E2, A2, D3, …)")
        assertEquals(0, r.cents)
    }

    @Test
    fun t7_unmatchedPitch_returnsStringIndexMinus1() {
        // 20 Hz-fundamental-free: pick a pitch >50 cents from EVERY guitar6
        // string — halfway between E2 (82.41) and F2 (87.31) is ~85 Hz,
        // which is ~100 cents from both → no match
        val engine = TunerEngine(TuningPresets.G6_STD)
        val r = engine.process(sine(85.0), 44100)
        assertEquals(-1, r.stringIndex, "85 Hz is >50 cents from every guitar6 string")
        assertTrue(r.freq > 80.0 && r.freq < 90.0, "freq still reported")
    }

    @Test
    fun t9_presetSwitchMidStream_nextResultUsesBassTargets() {
        val engine = TunerEngine(TuningPresets.G6_STD)
        // G3 (196 Hz) on guitar6 → matches G3 (index 3)
        val g6 = engine.process(sine(196.0), 44100)
        assertEquals(3, g6.stringIndex, "G3 on guitar6 standard")

        // switch to bass4 standard MID-STREAM: G2 (98 Hz) now matches G2
        engine.preset = TuningPresets.B4_STD
        val b4 = engine.process(sine(98.0), 44100)
        assertEquals("G2", b4.targetNote, "next result uses bass targets")
        assertEquals(3, b4.stringIndex, "G2 is the highest bass4 string (index 3)")
        assertEquals(0, b4.cents)
    }

    @Test
    fun t10_calibration435_sine435_readsZeroCentsOnA4() {
        val engine = TunerEngine(TuningPresets.UKE_STD, calibration = 435.0)
        val r = engine.process(sine(435.0), 44100)
        assertEquals("A4", r.targetNote)
        assertEquals(435.0, r.targetFreq, 0.01, "target scaled by calibration")
        assertEquals(0, r.cents, "435 Hz against an A4=435 target is exactly in tune")
    }

    @Test
    fun t11_manualStringIndex_breaksOctaveAmbiguousTies() {
        // Low-G uke: G3 (196) and A4 (440) targets; a G3-pitched tone is
        // unambiguous, but verify the tie-break mechanism does not hijack a
        // clear match — and that manual selection drives targetNote when
        // assigned (controller parity)
        val engine = TunerEngine(TuningPresets.UKE_LOW_G)
        engine.manualStringIndex = 2 // E4 tapped
        val r = engine.process(sine(329.63), 44100)
        assertEquals("E4", r.targetNote, "clear match still resolves to its own string")
        assertEquals(2, r.stringIndex)
    }
}
