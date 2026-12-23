package com.scriptura.metropulse.tuner

/* TuningResult — one analysis frame's outcome (spec data class, exact fields).
 *
 *  freq         detected fundamental in Hz, 0.0 when nothing was detected
 *               (silence or no YIN valley below the absolute threshold)
 *  midi         nearest MIDI number of the DETECTED pitch, 0 when freq == 0
 *  note         detected pitch as a note name ("E2", "A4", …), "" when freq == 0
 *  cents        -50..+50, detected pitch relative to the MATCHED string
 *               target (0 when no string matched)
 *  targetNote   matched preset string's note name, "" when no match
 *  targetFreq   matched preset string's target frequency (calibration-scaled),
 *               0.0 when no match
 *  stringIndex  0-based index into the preset's strings (low→high), -1 when
 *               no string matched (min |cents| > 50)
 *  confidence   1 - d'(τ) from YIN — 0.85+ is a reliable reading
 *  rms          normalized RMS of the window (silence detection: < 0.002)
 */
data class TuningResult(
    val freq: Double,
    val midi: Int,
    val note: String,
    val cents: Int,
    val targetNote: String,
    val targetFreq: Double,
    val stringIndex: Int,
    val confidence: Double,
    val rms: Double,
) {
    /** the shared "nothing detected" result */
    companion object {
        val SILENT = TuningResult(
            freq = 0.0, midi = 0, note = "", cents = 0,
            targetNote = "", targetFreq = 0.0, stringIndex = -1,
            confidence = 0.0, rms = 0.0,
        )
    }
}
