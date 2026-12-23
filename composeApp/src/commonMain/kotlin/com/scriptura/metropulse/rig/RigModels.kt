/* RigModels.kt — serialisable Full Rig state (presets + .rigpack payloads).
   Module ids and the 205-model catalog live in DefaultModuleCatalog.kt
   (GENERATED — shared with native-dsp/RigCatalogTable.h and catalog.js). */
package com.scriptura.metropulse.rig

import kotlinx.serialization.Serializable

/* ── categories & palette (spec tokens) live in DefaultModuleCatalog.kt ── */

/* ── serialisable rig state ───────────────────────────────────────── */
enum class RigInstrument(val label: String) { GUITAR("GUITAR"), BASS("BASS"), UKULELE("UKULELE"), PIANO_KEYS("PIANO-KEYS") }

/* Quad Cortex / GP-200 routing family — 4 modes, mirrored 1:1 by the
   C++ engine (RigRoutingMode) and the web preview. */
enum class RigRoutingMode(val label: String) {
    SERIAL("SERIAL CASCADE"),
    PARALLEL("DUAL PARALLEL"),
    CROSSOVER("CROSSOVER SPLIT"),
    WETDRY("WET-DRY-WET")
}

enum class RigStageMode(val label: String) {
    SCENE("SCENE"), STOMP("STOMP"), PRESET("PRESET"), HYBRID("HYBRID")
}

enum class LoopFormat(val label: String) { FLAC24("FLAC 24-BIT"), FLAC16("FLAC 16-BIT"), WAV24("WAV 24-BIT") }

/* ── EXP1/2 expression pedal matrix binding ───────────────────────── */
@Serializable
data class ExpBinding(
    val cc: Int = 0,                /* MIDI CC that drives the pedal */
    val lane: Int = -1, val slot: Int = -1,
    val param: String = "",         /* catalog param key */
    val paramIndex: Int = -1,
    val lo: Float = 0f, val hi: Float = 1f
)

@Serializable
data class RigSlot(
    val lane: Int,
    val index: Int,
    val moduleId: Int,
    val bypassed: Boolean = false,
    val params: Map<String, Float> = emptyMap(),
    /* asset path inside a rigpack (models folder .nam, irs folder .wav) — optional */
    val asset: String? = null
)

@Serializable
data class MidiBinding(val kind: String, val lane: Int = -1, val slot: Int = -1,
                       val param: String = "", val action: String = "")

/* one SCENE snapshot (A..H): full lane state + routing + balances */
@Serializable
data class RigScene(
    val name: String = "A",
    val mode: RigRoutingMode = RigRoutingMode.SERIAL,
    val splitBalances: List<Float> = listOf(0.5f, 0.5f),
    val lanes: List<List<RigSlot?>> = List(4) { List(8) { null } },
    val stored: Boolean = false
)

@Serializable
data class RigPreset(
    val id: String,
    val title: String,
    val instrument: RigInstrument,
    val mode: RigRoutingMode,
    val splitBalances: List<Float> = listOf(0.5f, 0.5f),
    val crossoverHz: Float = 250f,
    val lanes: List<List<RigSlot?>> = List(4) { List(8) { null } },
    val midiMap: Map<String, MidiBinding> = emptyMap(),
    val masterVolume: Float = 0.85f,
    val stereoWidth: Float = 100f,
    val roomAir: Float = 20f,
    /* workstation state */
    val stageMode: RigStageMode = RigStageMode.SCENE,
    val scenes: List<RigScene> = List(8) { RigScene(name = ('A' + it).toString()) },
    val activeScene: Int = 0,
    val bpm: Int = 120,
    val drumStyle: Int = -1,        /* -1 off, 0..8 = ROCK..REGGAE */
    val drumLevel: Float = 0.6f,
    val outputEq: List<Float> = List(10) { 0f },   /* 31 Hz..16 kHz, dB */
    val exp1: ExpBinding = ExpBinding(cc = 80),
    val exp2: ExpBinding = ExpBinding(cc = 81)
)

@Serializable
data class RigPack(
    val format: String = "rigpack",
    val version: Int = 2,
    val generator: String = "Scriptura Stage (KMP/CMP + native-dsp)",
    val preset: RigPreset,
    val assets: List<String> = emptyList()
)
