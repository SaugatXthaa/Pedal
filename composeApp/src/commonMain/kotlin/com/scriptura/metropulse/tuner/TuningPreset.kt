package com.scriptura.metropulse.tuner

/* TuningPreset — one tuning: the note name of every string, low → high.
 * The engine derives each string's target frequency through NoteMath.midiToFreq
 * scaled by the active calibration. All 22 spec presets live in TuningPresets. */
data class TuningPreset(
    val id: String,
    val name: String,
    val instrument: Instrument,
    val strings: List<String>, // note names, low→high
)

/* The 22 tuning presets from the spec — exactly the listed strings, in the
 * listed order (low→high). Nothing invented, nothing dropped. */
object TuningPresets {

    // GUITAR_6 (10)
    val G6_STD = TuningPreset("g6_std", "Standard", Instrument.GUITAR_6, listOf("E2", "A2", "D3", "G3", "B3", "E4"))
    val G6_DROP_D = TuningPreset("g6_dropd", "Drop D", Instrument.GUITAR_6, listOf("D2", "A2", "D3", "G3", "B3", "E4"))
    val G6_HALF = TuningPreset("g6_half", "Half-step", Instrument.GUITAR_6, listOf("Eb2", "Ab2", "Db3", "Gb3", "Bb3", "Eb4"))
    val G6_FULL = TuningPreset("g6_full", "Full-step", Instrument.GUITAR_6, listOf("D2", "G2", "C3", "F3", "A3", "D4"))
    val G6_DADGAD = TuningPreset("g6_dadgad", "DADGAD", Instrument.GUITAR_6, listOf("D2", "A2", "D3", "G3", "A3", "D4"))
    val G6_OPEN_G = TuningPreset("g6_openg", "Open G", Instrument.GUITAR_6, listOf("D2", "G2", "D3", "G3", "B3", "D4"))
    val G6_OPEN_D = TuningPreset("g6_opend", "Open D", Instrument.GUITAR_6, listOf("D2", "A2", "D3", "F#3", "A3", "D4"))
    val G6_OPEN_E = TuningPreset("g6_opene", "Open E", Instrument.GUITAR_6, listOf("E2", "B2", "E3", "G#3", "B3", "E4"))
    val G6_OPEN_A = TuningPreset("g6_opena", "Open A", Instrument.GUITAR_6, listOf("A2", "E3", "A3", "C#4", "E4", "A4"))
    val G6_OPEN_C = TuningPreset("g6_openc", "Open C", Instrument.GUITAR_6, listOf("C2", "G2", "C3", "E3", "G3", "C4"))

    // GUITAR_7 (4)
    val G7_STD = TuningPreset("g7_std", "Standard", Instrument.GUITAR_7, listOf("B1", "E2", "A2", "D3", "G3", "B3", "E4"))
    val G7_DROP_A = TuningPreset("g7_dropa", "Drop A", Instrument.GUITAR_7, listOf("A1", "E2", "A2", "D3", "G3", "B3", "E4"))
    val G7_DROP_B = TuningPreset("g7_dropb", "Drop B", Instrument.GUITAR_7, listOf("B1", "E2", "A2", "D3", "G3", "B3", "E4"))
    val G7_HALF = TuningPreset("g7_half", "Half-step", Instrument.GUITAR_7, listOf("Bb1", "Eb2", "Ab2", "Db3", "Gb3", "Bb3", "Eb4"))

    // GUITAR_12 (1)
    val G12_STD = TuningPreset("g12_std", "Standard", Instrument.GUITAR_12, listOf("E2", "A2", "D3", "G3", "B3", "E4"))

    // BASS_4 (4)
    val B4_STD = TuningPreset("b4_std", "Standard", Instrument.BASS_4, listOf("E1", "A1", "D2", "G2"))
    val B4_HALF = TuningPreset("b4_half", "Half-step", Instrument.BASS_4, listOf("Eb1", "Ab1", "Db2", "Gb2"))
    val B4_DROP_D = TuningPreset("b4_dropd", "Drop D", Instrument.BASS_4, listOf("D1", "A1", "D2", "G2"))
    val B4_F = TuningPreset("b4_f", "F tuning", Instrument.BASS_4, listOf("F1", "B1", "Eb2", "A2"))

    // UKULELE (3)
    val UKE_STD = TuningPreset("uke_std", "Standard", Instrument.UKULELE, listOf("G4", "C4", "E4", "A4"))
    val UKE_BARI = TuningPreset("uke_bari", "Baritone", Instrument.UKULELE, listOf("D3", "G3", "B3", "E4"))
    val UKE_LOW_G = TuningPreset("uke_lowg", "Low-G", Instrument.UKULELE, listOf("G3", "C4", "E4", "A4"))

    /** all 22 presets */
    val ALL: List<TuningPreset> = listOf(
        G6_STD, G6_DROP_D, G6_HALF, G6_FULL, G6_DADGAD, G6_OPEN_G, G6_OPEN_D, G6_OPEN_E, G6_OPEN_A, G6_OPEN_C,
        G7_STD, G7_DROP_A, G7_DROP_B, G7_HALF,
        G12_STD,
        B4_STD, B4_HALF, B4_DROP_D, B4_F,
        UKE_STD, UKE_BARI, UKE_LOW_G,
    )

    /** every preset of one instrument, in declaration order */
    fun forInstrument(instrument: Instrument): List<TuningPreset> = ALL.filter { it.instrument == instrument }

    fun byId(id: String): TuningPreset? = ALL.firstOrNull { it.id == id }

    /** guitar 6-string standard — the engine's construction default */
    val DEFAULT: TuningPreset = G6_STD
}
