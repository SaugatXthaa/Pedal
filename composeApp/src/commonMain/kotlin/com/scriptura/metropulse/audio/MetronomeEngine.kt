package com.scriptura.metropulse.audio

import com.scriptura.metropulse.core.ClickType
import com.scriptura.metropulse.core.EqValues
import kotlinx.coroutines.flow.StateFlow

data class MetronomeConfig(
    val bpm: Int = 100,
    val beats: Int = 4,
    val type: ClickType = ClickType.STICK,
    val volume: Double = 0.85,
    val eqOn: Boolean = true,
    val eq: EqValues = EqValues(),
    val stickF: Double = 2300.0,
    val accentFirst: Boolean = true,
    /* v1.58.0 — click subdivisions inside every beat: 1 = quarters only,
     * 2 = eighth notes, 3 = triplets, 4 = sixteenth notes. The sub-clicks
     * are the SAME voice at a reduced level (accent still only on beat 1),
     * rendered by [renderBeatIntervalPcm16] so BOTH platform schedulers
     * just write one ready-made beat-interval buffer and stay untouched
     * beyond a single render call. */
    val subdivision: Int = 1,
)

/* Platform metronome engine. Implementations schedule the common synth
 * buffers sample-accurately (AudioTrack streaming on Android, a queued
 * AVAudioPlayerNode on iOS) and publish the current beat so the UI dots and
 * dial glow pulse exactly with the sound. Runs to 144 Hz displays because the
 * UI is driven by Compose frames, not by the audio timing. */
expect class MetronomeEngine() {
    val playing: StateFlow<Boolean>
    /** index of the current beat inside the bar (0-based), -1 when idle */
    val beat: StateFlow<Int>
    fun start(config: MetronomeConfig)
    fun stop()
    /** live update of bpm / sounds / EQ while playing */
    fun update(config: MetronomeConfig)
    /** one-shot preview of a click sound (does not start the loop) */
    fun preview(type: ClickType, config: MetronomeConfig)
    /** tuning reference tone — a REAL plucked string (Karplus–Strong) in the
     *  instrument's own timbre ("guitar" | "guitar7" | "guitar12" | "bass" |
     *  "uke"), at the note's exact frequency, with natural decay */
    fun playReferenceTone(freqHz: Double, timbre: String = "guitar")
    /** stop the ringing reference string immediately — the tuner calls this
     *  when the app goes to the background / the screen closes so the string
     *  sound never keeps playing without the tuner in front (user request) */
    fun stopReferenceTone()
    /** chord strum — one already-mixed PCM buffer (ChordSound.renderStrumPcm16)
     *  played as a single one-shot; a new strum replaces the previous one */
    fun playChordStrum(pcm: ShortArray)
}
