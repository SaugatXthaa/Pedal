package com.scriptura.metropulse.audio

import com.scriptura.metropulse.core.ClickType
import com.scriptura.metropulse.core.EqValues
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/* Common PCM synthesis — the same five MetroPulse click sounds and the same
 * 3-band EQ chain as the web app (lowshelf 320 → peaking 1200 → highshelf 4200),
 * rendered to Int16 PCM. Platform engines (AudioTrack / AVAudioPlayerNode)
 * schedule these buffers sample-accurately. */

const val SAMPLE_RATE = 44100

/* RBJ biquad; gain in dB */
internal class Biquad(fs: Double, f0: Double, gainDb: Double, q: Double, kind: Int /*0 shelfLow,1 peak,2 shelfHigh,3 bandpass*/) {
    private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0
    private var a0 = 1.0; private var a1 = 0.0; private var a2 = 0.0
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

    init {
        val w0 = 2.0 * PI * f0 / fs
        val cw = kotlin.math.cos(w0)
        val sw = sin(w0)
        val A = 10.0.pow(gainDb / 40.0)
        when (kind) {
            0 -> { // lowshelf, S = 1
                val alpha = sw / 2.0 * sqrt(2.0)
                val sq = 2.0 * sqrt(A) * alpha
                b0 = A * ((A + 1) + (A - 1) * cw + sq)
                b1 = -2.0 * A * ((A - 1) + (A + 1) * cw)
                b2 = A * ((A + 1) + (A - 1) * cw - sq)
                a0 = (A + 1) - (A - 1) * cw + sq
                a1 = 2.0 * ((A - 1) - (A + 1) * cw)
                a2 = (A + 1) - (A - 1) * cw - sq
            }
            1 -> { // peaking
                val alpha = sw / (2.0 * q)
                b0 = 1.0 + alpha * A
                b1 = -2.0 * cw
                b2 = 1.0 - alpha * A
                a0 = 1.0 + alpha / A
                a1 = -2.0 * cw
                a2 = 1.0 - alpha / A
            }
            2 -> { // highshelf, S = 1
                val alpha = sw / 2.0 * sqrt(2.0)
                val sq = 2.0 * sqrt(A) * alpha
                b0 = A * ((A + 1) - (A - 1) * cw + sq)
                b1 = 2.0 * A * ((A - 1) - (A + 1) * cw)
                b2 = A * ((A + 1) + (A - 1) * cw - sq)
                a0 = (A + 1) + (A - 1) * cw + sq
                a1 = -2.0 * ((A - 1) + (A + 1) * cw)
                a2 = (A + 1) + (A - 1) * cw - sq
            }
            4 -> { // lowpass (RBJ, WebAudio BiquadFilter 'lowpass' shape)
                val alpha = sw / (2.0 * q)
                b0 = (1.0 - cw) / 2.0
                b1 = 1.0 - cw
                b2 = (1.0 - cw) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cw
                a2 = 1.0 - alpha
            }
            5 -> { // highpass (RBJ, WebAudio BiquadFilter 'highpass' shape)
                val alpha = sw / (2.0 * q)
                b0 = (1.0 + cw) / 2.0
                b1 = -(1.0 + cw)
                b2 = (1.0 + cw) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cw
                a2 = 1.0 - alpha
            }
            else -> { // bandpass, constant 0 dB peak gain
                val alpha = sw / (2.0 * q)
                b0 = alpha
                b1 = 0.0
                b2 = -alpha
                a0 = 1.0 + alpha
                a1 = -2.0 * cw
                a2 = 1.0 - alpha
            }
        }
        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0
    }

    fun process(input: FloatArray): FloatArray {
        val out = FloatArray(input.size)
        for (i in input.indices) {
            val x = input[i].toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            out[i] = y.toFloat()
        }
        return out
    }
}

private fun envelope(total: Int, attackS: Double, decayS: Double, peak: Double): FloatArray {
    val env = FloatArray(total)
    val attackN = (attackS * SAMPLE_RATE).toInt().coerceAtLeast(1)
    val decayN = (decayS * SAMPLE_RATE).toDouble()
    for (i in 0 until total) {
        val v = if (i < attackN) peak * i / attackN
        else peak * (0.0001 / peak).pow(min(1.0, (i - attackN) / decayN))
        env[i] = v.toFloat()
    }
    return env
}

/* One hit as floating PCM (pre-EQ). */
fun renderHitRaw(type: ClickType, accent: Boolean, pitchMul: Double, stickF: Double, masterVolume: Double): FloatArray {
    val s = type
    val accentF = if (s == ClickType.DRUM) 1.18 else 1.32
    val vol = masterVolume * (if (accent) 1.5 else 1.0) * s.g
    val dur = s.d + 0.08
    val total = (dur * SAMPLE_RATE).toInt()
    if (s == ClickType.STICK) {
        // band-passed noise burst, pitch set by the little stick slider
        val noise = FloatArray(total) { (Random.nextDouble() * 2 - 1).toFloat() }
        val bp = Biquad(SAMPLE_RATE.toDouble(), (stickF * pitchMul * (if (accent) 1.25 else 1.0)).coerceIn(400.0, 6000.0), 0.0, 1.4, 3)
        val filtered = bp.process(noise)
        val env = envelope(total, 0.001, 0.05, vol)
        for (i in 0 until total) filtered[i] *= env[i]
        return filtered
    }
    val out = FloatArray(total)
    val f0 = s.f * pitchMul * (if (accent) accentF else 1.0)
    var phase = 0.0
    val env = envelope(total, 0.002, s.d + 0.03, vol)
    for (i in 0 until total) {
        val t = i / SAMPLE_RATE.toDouble()
        val f = when (s) {
            ClickType.PING -> f0 * 1.18 * exp(-ln(1.18) * min(1.0, t / 0.09))
            ClickType.BLOCK -> f0 * 1.22 * exp(kotlin.math.ln(0.72 / 1.22) * min(1.0, t / 0.05))
            ClickType.DRUM -> f0 * exp(kotlin.math.ln(0.55) * min(1.0, t / 0.11))
            else -> f0
        }
        phase += 2.0 * PI * f / SAMPLE_RATE
        val v = if (s == ClickType.CLICK) {
            if ((phase % (2.0 * PI)) < PI) 1.0 else -1.0   // square
        } else sin(phase)
        out[i] = (v * env[i]).toFloat()
    }
    return out
}

/* Full render: hit → 3-band EQ chain → Int16 PCM. */
fun renderBeatPcm16(
    type: ClickType,
    accent: Boolean,
    volume: Double,
    eqOn: Boolean,
    eq: EqValues,
    stickF: Double,
): ShortArray {
    val pitchMul = if (eqOn) 2.0.pow(eq.pitch / 12.0) else 1.0
    var samples = renderHitRaw(type, accent, pitchMul, stickF, volume)
    if (eqOn) {
        samples = Biquad(SAMPLE_RATE.toDouble(), 320.0, eq.low, 1.0, 0).process(samples)
        samples = Biquad(SAMPLE_RATE.toDouble(), 1200.0, eq.mid, 1.0, 1).process(samples)
        samples = Biquad(SAMPLE_RATE.toDouble(), 4200.0, eq.high, 1.0, 2).process(samples)
    }
    val pcm = ShortArray(samples.size)
    for (i in samples.indices) {
        var v = samples[i]
        if (v > 1f) v = 1f else if (v < -1f) v = -1f
        pcm[i] = (v * 32767f).toInt().toShort()
    }
    return pcm
}

/* v1.58.0 — ONE beat interval as a single PCM buffer: the (accented) down
 * click at offset 0 and, when [MetronomeConfig.subdivision] > 1, the softer
 * sub-clicks at each 1/2 · 1/3 · 1/4 division inside the beat. Both platform
 * schedulers (AudioTrack streaming, AVAudioPlayerNode queueing) previously
 * rendered just the bare click and relied on their own silence fill to pace
 * the loop; they now write this ready-made interval buffer instead — the
 * pacing math (buffer length == beat interval) stays byte-identical for
 * subdivision == 1, so the default click sounds EXACTLY as before and the
 * sub-clicks simply ride inside the buffer the platforms already schedule. */
fun renderBeatIntervalPcm16(
    config: MetronomeConfig,
    accent: Boolean,
    intervalSamples: Long,
): ShortArray {
    val n = intervalSamples.toInt().coerceAtLeast(1)
    val main = renderBeatPcm16(config.type, accent, config.volume, config.eqOn, config.eq, config.stickF)
    val subs = config.subdivision.coerceIn(1, 4)
    if (subs == 1) {
        // plain click, padded to the full beat — the pre-v1.58 shape
        if (main.size >= n) return main.copyOf(n)
        val out = ShortArray(n)
        main.copyInto(out)
        return out
    }
    val mix = DoubleArray(n)
    for (i in main.indices) {
        if (i >= n) break
        mix[i] += main[i] / 32767.0
    }
    // sub-clicks: the same voice, un-accented, at ~55% level (musical
    // convention — the "and"s sit under the numbers), re-rendered per
    // division so the EQ/gain chain matches the main click's voice
    for (k in 1 until subs) {
        val off = (n.toDouble() * k / subs).toInt().coerceIn(0, n - 1)
        val sub = renderBeatPcm16(config.type, false, config.volume * 0.55, config.eqOn, config.eq, config.stickF)
        for (i in sub.indices) {
            val idx = off + i
            if (idx >= n) break
            mix[idx] += sub[i] / 32767.0
        }
    }
    val out = ShortArray(n)
    for (i in out.indices) {
        val v = mix[i].coerceIn(-1.0, 1.0)
        out[i] = (v * 32767.0).toInt().toShort()
    }
    return out
}

/* ── reference tones: real plucked-string synthesis (Karplus–Strong) ──────
 * The tuner's reference tone used to be a flat 1.8 s sine — the SAME beep
 * for every instrument, and it rang at constant loudness the whole time
 * (the "too much of suspension" complaint). Now every note is a physically
 * modelled plucked string at the note's EXACT frequency:
 *   • a noise burst shaped by the pick softness excites a fractional-delay
 *     loop tuned to the note (linear interpolation → pitch is exact);
 *   • the loop's damping is derived from the instrument's target ring-out
 *     time (T60) with the natural pitch scaling — low strings ring longer
 *     than high ones, every note DECAYS like a real string (no suspension);
 *   • a body resonance shelf + presence shelf colour the tone per family:
 *     steel guitar (bright pick, ~2 s ring), bass (soft round attack, deep
 *     body, longest ring), ukulele (bright nylon bite, short ring) and the
 *     12-string (lighter gauge strings, quickest steel ring).
 * Each note therefore sounds different from the next — richer and louder-
 * decaying down low, brighter and shorter up high — and guitar vs bass vs
 * ukulele are unmistakably different timbres. */

internal class PluckTimbre(
    val t60Base: Double,     // ring-out target (s) at the 220 Hz pivot note
    val pickSoftness: Int,   // excitation smoothing width (1 = bright pick)
    val bodyFreq: Double,    // body-resonance low-shelf centre
    val bodyGainDb: Double,  // body low-shelf gain
    val presenceDb: Double,  // high-shelf brightness (3.2 kHz)
    val level: Double,       // output level
    val durationCap: Double, // hard buffer cap (s)
)

private val PLUCK_TIMBRES: Map<String, PluckTimbre> = mapOf(
    // steel-string acoustic guitar — bright pick, warm wooden body
    "guitar" to PluckTimbre(t60Base = 1.9, pickSoftness = 2, bodyFreq = 110.0, bodyGainDb = 3.0, presenceDb = 1.5, level = 0.85, durationCap = 3.2),
    // 7-string — the same steel family, slightly darker for the low B string
    "guitar7" to PluckTimbre(t60Base = 2.0, pickSoftness = 2, bodyFreq = 95.0, bodyGainDb = 3.5, presenceDb = 1.0, level = 0.85, durationCap = 3.4),
    // 12-string — lighter-gauge strings: a touch brighter, quicker ring
    "guitar12" to PluckTimbre(t60Base = 1.5, pickSoftness = 2, bodyFreq = 120.0, bodyGainDb = 2.5, presenceDb = 1.5, level = 0.78, durationCap = 2.6),
    // bass — soft thumb attack, deep round body, longest sustain
    "bass" to PluckTimbre(t60Base = 2.6, pickSoftness = 4, bodyFreq = 80.0, bodyGainDb = 5.0, presenceDb = -1.0, level = 0.9, durationCap = 3.8),
    // ukulele — nylon strings: bright bite, fast decay, small bright body
    "uke" to PluckTimbre(t60Base = 1.1, pickSoftness = 1, bodyFreq = 190.0, bodyGainDb = 2.5, presenceDb = 2.0, level = 0.8, durationCap = 2.0),
)

/** [timbre] one of PLUCK_TIMBRES' keys (unknown → "guitar"). */
fun renderPluckPcm16(freqHz: Double, timbre: String): ShortArray {
    // 1) REAL RECORDED NOTE — every standard-tuning note of every instrument
    //    ships as a studio-model plucked-string recording in the app bundle
    //    (TunerSampleBank). Neighbouring tunings (Drop D, Open G, DADGAD,
    //    half-step-down…) play the nearest recorded note resampled to the
    //    exact target pitch, sampler-style. No network, fully offline.
    TunerSampleBank.nearestSample(timbre, freqHz)?.let { (pcm, ratio) ->
        return TunerSampleBank.resample(pcm, ratio)
    }
    // 2) FALLBACK — the physically-modelled plucked string below (same
    //    family timbre, exact pitch) for notes outside the recorded window.
    val t = PLUCK_TIMBRES[timbre] ?: PLUCK_TIMBRES["guitar"]!!
    val f = freqHz.coerceIn(20.0, 4200.0)

    // natural pitch scaling: low strings ring noticeably longer (real string
    // behaviour), clamped so a 5-string bass's B0 doesn't ring forever
    val t60 = (t.t60Base * (220.0 / f).pow(0.35)).coerceIn(0.7, 3.4)
    val durS = minOf(t60 + 0.7, t.durationCap)
    val total = (durS * SAMPLE_RATE).toInt()

    // fractional-period loop → the pitch is EXACT at any sample rate
    val period = SAMPLE_RATE / f
    val len = kotlin.math.ceil(period).toInt().coerceAtLeast(2)
    val buf = DoubleArray(len)

    // excitation: a pluck burst — filtered noise (Random with a fixed seed so
    // the same note always sounds identical — "exact sound for all notes")
    var acc = 0.0
    val rnd = Random(freqHz.hashCode())
    for (i in 0 until len) {
        var v = rnd.nextDouble() * 2 - 1
        // pick softness: average the burst over the pick width —
        // wider = softer, rounder attack (bass thumb vs ukulele bite)
        if (t.pickSoftness > 1) {
            var s = 0.0
            for (k in 0 until t.pickSoftness) s += rnd.nextDouble() * 2 - 1
            v = (v + s / t.pickSoftness) * 0.5
        }
        acc += v
        buf[i] = v
    }
    // remove the burst's DC offset (no speaker-drift thump)
    val mean = acc / len
    for (i in 0 until len) buf[i] -= mean

    // per-sample loop gain from the target T60: amplitude(t) = g^(t·f)
    val g = exp(-6.9078 / (t60 * f))

    val out = FloatArray(total)
    var w = 0
    for (i in 0 until total) {
        // EXACT fractional-delay read: the tap sits `period` samples behind
        // the write head, so the loop frequency is freqHz to the sample —
        // no integer-period quantization (which detuned the high strings)
        val r = w - period + len * 2.0          // keep positive before mod
        val rFloor = kotlin.math.floor(r)
        val r0 = rFloor.toLong().mod(len.toLong()).toInt()
        val r1 = (r0 + 1) % len
        val frac = r - rFloor
        val y0 = buf[r0]
        val y1 = buf[r1]
        val y = y0 + frac * (y1 - y0)
        out[i] = y.toFloat()
        // one-string lowpass + damping update (the Karplus–Strong loop)
        buf[w] = g * 0.5 * (y0 + y1)
        w = (w + 1) % len
    }

    // body resonance + presence shelves colour the family tone
    var smp = Biquad(SAMPLE_RATE.toDouble(), t.bodyFreq, t.bodyGainDb, 0.9, 0).process(out)
    smp = Biquad(SAMPLE_RATE.toDouble(), 3200.0, t.presenceDb, 0.9, 2).process(smp)

    // normalize to the timbre level, then a 70 ms tail fade so the buffer
    // can never end on a click
    var peak = 0.0f
    for (v in smp) { val a = kotlin.math.abs(v); if (a > peak) peak = a }
    val norm = if (peak > 1e-6) t.level / peak else 0.0
    val fadeN = (0.07 * SAMPLE_RATE).toInt().coerceAtMost(total)
    val pcm = ShortArray(total)
    for (i in 0 until total) {
        var v = smp[i] * norm
        if (i >= total - fadeN) v *= (total - i).toDouble() / fadeN
        if (v > 1.0) v = 1.0 else if (v < -1.0) v = -1.0
        pcm[i] = (v * 32767).toInt().toShort()
    }
    return pcm
}
