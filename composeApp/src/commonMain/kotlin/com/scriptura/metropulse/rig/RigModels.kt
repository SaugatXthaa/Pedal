/* RigModels.kt — serialisable Full Rig state (presets + .rigpack payloads).
   Module ids mirror native-dsp/include/RigModules.h exactly. */
package com.scriptura.metropulse.rig

import kotlinx.serialization.Serializable

/* ── module catalog ids (C ABI parity) ────────────────────────────── */
object RigModules {
    const val NONE = 0
    const val GATE = 1; const val COMP = 2
    const val TS808 = 3; const val KLON = 4; const val RODENT = 5; const val FUZZ = 6
    const val DARKGLASS = 7; const val METAL = 8
    const val TWIN65 = 9; const val TOPBOOST30 = 10; const val PLEXI59 = 11
    const val DUALRECT = 12; const val I6505 = 13; const val BASS810HEAD = 14
    const val WOODWORK = 15; const val KEYS = 16; const val NAM = 17
    const val CAB412V30 = 18; const val CAB212JEN = 19; const val CAB810 = 20
    const val ACBODY = 21; const val IR_CUSTOM = 22; const val EQ7 = 23
    const val CHORUS = 24; const val PHASER4 = 25; const val FLANGER = 26
    const val TREMOLO = 27; const val ROTARY = 28
    const val BBD_ECHO = 29; const val DIG_DELAY = 30
    const val POLY_SHIFT = 31; const val SUB_OCT = 32; const val WAH = 33
    const val SPRING63 = 34; const val HALL_SHIMMER = 35
    const val VOLPED = 36
}

/* ── categories & palette (spec tokens) ───────────────────────────── */
enum class RigCategory(val badge: String, val colorHex: Long) {
    DYNAMICS("DYN",  0xFF38BDF8),
    OVERDRIVE("OD",  0xFFFB923C),
    AMP("AMP/NAM",   0xFFF43F5E),
    CAB_EQ("CAB/EQ", 0xFF3B82F6),
    MODULATION("MOD",0xFF10B981),
    DELAY("DLY",     0xFF14B8A6),
    PITCH("PITCH",   0xFFA855F7),
    REVERB("VERB",   0xFFA855F7),
    UTILITY("UTIL",  0xFF94A3B8)
}

@Serializable
data class RigModuleDef(
    val id: Int,
    val name: String,
    val badge: String,
    val category: RigCategory,
    /* [key, label, min, max, default] rows shown in the config drawer */
    val params: List<List<Float>> = emptyList(),
    val paramKeys: List<String> = emptyList()
)

object RigCatalog {
    val all: List<RigModuleDef> = listOf(
        RigModuleDef(RigModules.GATE, "Smart Noise Gate", "GATE", RigCategory.DYNAMICS,
            listOf(listOf(-80f, -20f, -52f)), listOf("thresh", "release", "depth")),
        RigModuleDef(RigModules.COMP, "Opto Compressor", "LA-2A", RigCategory.DYNAMICS,
            listOf(listOf(0f, 100f, 35f), listOf(1.5f, 10f, 3f), listOf(0f, 12f, 3f)),
            listOf("gainRed", "ratio", "makeup")),
        RigModuleDef(RigModules.TS808, "TS-808 Screamer", "808", RigCategory.OVERDRIVE,
            listOf(listOf(0f, 100f, 52f), listOf(0f, 100f, 55f), listOf(0f, 100f, 70f)),
            listOf("drive", "tone", "level")),
        RigModuleDef(RigModules.KLON, "Centaur OD", "KLON", RigCategory.OVERDRIVE),
        RigModuleDef(RigModules.RODENT, "RAT Distortion", "RODENT", RigCategory.OVERDRIVE),
        RigModuleDef(RigModules.FUZZ, "Fuzz Face", "FUZZ", RigCategory.OVERDRIVE),
        RigModuleDef(RigModules.DARKGLASS, "Darkglass Bass Drive", "DG", RigCategory.OVERDRIVE),
        RigModuleDef(RigModules.METAL, "Metal Preamp", "MTL", RigCategory.OVERDRIVE),
        RigModuleDef(RigModules.TWIN65, "65 Blackface Twin", "TWIN", RigCategory.AMP),
        RigModuleDef(RigModules.TOPBOOST30, "Top-Boost 30", "TB30", RigCategory.AMP),
        RigModuleDef(RigModules.PLEXI59, "1959 Plexi", "PLX", RigCategory.AMP),
        RigModuleDef(RigModules.DUALRECT, "Dual Rectifier", "RC5", RigCategory.AMP),
        RigModuleDef(RigModules.I6505, "6505 Lead", "6505", RigCategory.AMP),
        RigModuleDef(RigModules.BASS810HEAD, "Bass 8x10 Head", "8x10", RigCategory.AMP),
        RigModuleDef(RigModules.WOODWORK, "Acoustic Woodwork Pre", "WOOD", RigCategory.AMP),
        RigModuleDef(RigModules.KEYS, "Piano Keys Preamp", "KEYS", RigCategory.AMP),
        RigModuleDef(RigModules.NAM, "Neural Amp Model (.nam)", "NAM", RigCategory.AMP,
            listOf(listOf(-12f, 12f, 0f), listOf(-12f, 12f, 0f), listOf(0f, 100f, 50f)),
            listOf("inputTrim", "outputTrim", "character")),
        RigModuleDef(RigModules.CAB412V30, "4x12 V30 + SM57", "4x12", RigCategory.CAB_EQ),
        RigModuleDef(RigModules.CAB212JEN, "2x12 Jensen Blend", "JEN", RigCategory.CAB_EQ),
        RigModuleDef(RigModules.CAB810, "8x10 Bass Cab", "8x10", RigCategory.CAB_EQ),
        RigModuleDef(RigModules.ACBODY, "Acoustic Body IR", "ACB", RigCategory.CAB_EQ),
        RigModuleDef(RigModules.IR_CUSTOM, "Custom WAV IR Loader", "IR", RigCategory.CAB_EQ,
            listOf(listOf(20f, 500f, 80f), listOf(2000f, 20000f, 12000f), listOf(0f, 100f, 100f)),
            listOf("lowCut", "highCut", "mix")),
        RigModuleDef(RigModules.EQ7, "7-Band Graphic EQ", "EQ7", RigCategory.CAB_EQ),
        RigModuleDef(RigModules.CHORUS, "Analog Chorus", "CHO", RigCategory.MODULATION),
        RigModuleDef(RigModules.PHASER4, "4-Stage Phaser", "PHZ", RigCategory.MODULATION),
        RigModuleDef(RigModules.FLANGER, "Jet Flanger", "FLG", RigCategory.MODULATION),
        RigModuleDef(RigModules.TREMOLO, "Harmonic Tremolo", "TRM", RigCategory.MODULATION),
        RigModuleDef(RigModules.ROTARY, "Leslie Rotary", "ROT", RigCategory.MODULATION),
        RigModuleDef(RigModules.BBD_ECHO, "BBD Analog Echo", "BBD", RigCategory.DELAY,
            listOf(listOf(80f, 900f, 420f), listOf(0f, 100f, 42f), listOf(0f, 100f, 45f)),
            listOf("time", "repeats", "tone")),
        RigModuleDef(RigModules.DIG_DELAY, "Digital Delay + Tap", "DDLY", RigCategory.DELAY,
            listOf(listOf(80f, 1200f, 500f), listOf(0f, 100f, 38f), listOf(0f, 100f, 55f)),
            listOf("time", "repeats", "pingpong")),
        RigModuleDef(RigModules.POLY_SHIFT, "Poly Shifter ±12", "POLY", RigCategory.PITCH),
        RigModuleDef(RigModules.SUB_OCT, "Sub-Octaver", "SUB", RigCategory.PITCH),
        RigModuleDef(RigModules.WAH, "Envelope Wah", "WAH", RigCategory.PITCH),
        RigModuleDef(RigModules.SPRING63, "63 Spring Reverb", "SPR", RigCategory.REVERB),
        RigModuleDef(RigModules.HALL_SHIMMER, "Hall Shimmer Verb", "HALL", RigCategory.REVERB),
        RigModuleDef(RigModules.VOLPED, "Volume Pedal", "VOL", RigCategory.UTILITY,
            listOf(listOf(0f, 100f, 100f)), listOf("level"))
    )
    fun byId(id: Int): RigModuleDef? = all.firstOrNull { it.id == id }
    fun byCategory(c: RigCategory) = all.filter { it.category == c }
}

/* ── serialisable rig state ───────────────────────────────────────── */
enum class RigInstrument(val label: String) { GUITAR("GUITAR"), BASS("BASS"), UKULELE("UKULELE"), PIANO_KEYS("PIANO-KEYS") }
enum class RigRoutingMode { SERIAL, PARALLEL }
enum class LoopFormat(val label: String) { FLAC24("FLAC 24-BIT"), FLAC16("FLAC 16-BIT"), WAV24("WAV 24-BIT") }

@Serializable
data class RigSlot(
    val lane: Int,
    val index: Int,
    val moduleId: Int,
    val bypassed: Boolean = false,
    val params: Map<String, Float> = emptyMap(),
    /* asset path inside a .rigpack (models folder .nam, irs folder .wav) —
       optional. NOTE: never write glob slashes-star here — Kotlin block
       comments NEST, so a "slash-star" inside a comment swallows the file. */
    val asset: String? = null
)

@Serializable
data class MidiBinding(val kind: String, val lane: Int = -1, val slot: Int = -1,
                       val param: String = "", val action: String = "")

@Serializable
data class RigPreset(
    val id: String,
    val title: String,
    val instrument: RigInstrument,
    val mode: RigRoutingMode,
    val splitBalances: List<Float> = listOf(0.5f, 0.5f),
    val lanes: List<List<RigSlot?>> = List(4) { List(8) { null } },
    val midiMap: Map<String, MidiBinding> = emptyMap(),
    val masterVolume: Float = 0.85f,
    val stereoWidth: Float = 100f,
    val roomAir: Float = 20f
)

@Serializable
data class RigPack(
    val format: String = "rigpack",
    val version: Int = 1,
    val generator: String = "Scriptura Stage (KMP/CMP + native-dsp)",
    val preset: RigPreset,
    val assets: List<String> = emptyList()
)
