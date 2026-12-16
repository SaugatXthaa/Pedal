package com.scriptura.metropulse.tuner

/* Instrument — the five instruments the tuner DSP engine supports, with the
 * open-string frequency span from the spec table. The span is metadata for
 * preset selection/UI; the YIN detection range itself is fixed 30–500 Hz
 * (see YinConfig), which covers every string of every instrument here.
 *
 * NOTE: ukulele's declared span starts at G4 = 392 Hz per the spec table,
 * but the standard tuning's C4 = 261.63 Hz string sits below it — detection
 * and matching still cover it because matching runs against the preset's
 * actual string frequencies, not this span.
 */
enum class Instrument(
    val lowestHz: Double,
    val highestHz: Double,
) {
    GUITAR_6(82.4, 329.6),
    GUITAR_7(61.7, 329.6),
    GUITAR_12(82.4, 329.6),
    BASS_4(41.2, 98.0),
    UKULELE(392.0, 440.0),
}
