/* Effects.cpp — implementations for Effects.h */
#include "Effects.h"
#include <cstring>

namespace rig {
using std::atomic;
static std::atomic<float> P[12] = {}; /* per-block params are plain floats; engine mirrors atomics */

/* ═══ DriveCore curves — one static evaluator ═══════════════════════ */
float DriveCore::shape(DriveCurve c, float x, float k) {
    switch (c) {
    case DriveCurve::Soft808:
        return 0.82f * (std::tanh(k * x) * 0.85f + 0.10f * std::tanh(k * 1.4f * x) * std::tanh(k * x));
    case DriveCurve::Klon:
        return 0.9f * (std::tanh(k * 0.55f * x) + 0.28f * x);
    case DriveCurve::Rat: {
        const float t = 0.22f;
        float y = x > t ? (x - t) / (1 - t) : x < -t ? (x + t) / (1 - t) : x * (1 - t) / t * 0.5f;
        return std::tanh(y * 1.4f) * 0.9f;
    }
    case DriveCurve::Fuzz:
        return 0.75f * std::copysign(1.f - std::exp(-std::fabs(k * 2.2f * x)), x) + 0.12f * std::tanh(3.f * x);
    case DriveCurve::Metal:
        return 0.7f * std::tanh(k * 1.2f * std::tanh(k * x));
    case DriveCurve::Darkglass:
        return std::tanh(k * 0.8f * x) * 0.8f + 0.3f * x;
    case DriveCurve::Blackface:
        return std::tanh(k * 0.7f * x) * 0.75f + 0.18f * std::sin(x * PI_F * 0.5f) * std::fabs(x);
    case DriveCurve::Vox:
        return std::tanh(k * 0.8f * x) * 0.8f - 0.06f * std::tanh(k * 2.4f * x * x * std::copysign(1.f, x));
    case DriveCurve::Plexi:
        return std::tanh(k * x + 0.35f * std::tanh(k * 2.f * x)) * 0.85f;
    case DriveCurve::Recto:
        return std::tanh(k * 1.1f * x) * 0.78f + 0.14f * std::tanh(k * 3.f * x);
    case DriveCurve::Msv:
        return std::tanh(k * 1.15f * x) * 0.8f;
    case DriveCurve::BassHead:
        return std::tanh(k * 0.65f * x) * 0.9f;
    case DriveCurve::Acoustic:
        return std::tanh(k * 0.3f * x) * 0.6f + 0.4f * x;
    case DriveCurve::Keys:
        return std::tanh(k * 0.25f * x) * 0.5f + 0.5f * x;
    }
    return std::tanh(k * x);
}

/* ═══ Gate ══════════════════════════════════════════════════════════ */
GateBlock::GateBlock(double s) : Block(s) {}
void GateBlock::setParam(int i, float v) {
    if (i == 0) threshDb = v; else if (i == 1) releaseSec = v * 0.001f; else if (i == 2) depth = v;
}
void GateBlock::process(float* L, float* R, int n) {
    for (int i = 0; i < n; ++i) {
        const float rms2 = 0.5f * (L[i] * L[i] + R[i] * R[i]);
        const float db = linToDb(std::sqrt(rms2));
        const float want = db > threshDb ? 1.f : (1.f - depth);
        const float coef = want > gain ? 0.6f : 0.02f * (0.05f / std::max(releaseSec, 0.02f));
        gain += (want - gain) * coef;
        L[i] *= gain; R[i] *= gain;
    }
}

/* ═══ Comp ══════════════════════════════════════════════════════════ */
CompBlock::CompBlock(double s) : Block(s) {}
void CompBlock::setParam(int i, float v) {
    if (i == 0) gr = v; else if (i == 1) ratio = v; else if (i == 2) makeup = v;
}
void CompBlock::process(float* L, float* R, int n) {
    const float thresh = -12.f - gr * 35.f;
    const float mk = dbToLin(makeup);
    for (int i = 0; i < n; ++i) {
        const float in = std::max(std::fabs(L[i]), std::fabs(R[i]));
        const float db = linToDb(in);
        float target = 1.f;
        if (db > thresh) target = dbToLin(thresh + (db - thresh) / ratio) / std::max(in, 1e-6f);
        env += (target - env) * 0.015f;
        L[i] *= env * mk; R[i] *= env * mk;
    }
}

/* ═══ Drive (pedal, 4x oversampled nonlinear stage) ═════════════════ */
DriveBlock::DriveBlock(double s, DriveCurve c) : Block(s), curve(c) {}
void DriveBlock::setParam(int i, float v) {
    switch (i) {
    case 0: drive = v; break; case 1: tone = v; break;
    case 2: level = v; break; case 3: blend = v; break;
    }
}
void DriveBlock::process(float* L, float* R, int n) {
    const float k = 2.f + drive * 22.f;
    const float pre = 1.f + drive * 4.f;
    const float outG = level;
    const float toneHz = 700.f + tone * 3600.f;
    const float lpA = std::exp(-2.f * PI_F * toneHz / sr);
    const float dryMix = curve == DriveCurve::Darkglass ? blend : 0.f;
    for (int i = 0; i < n; ++i) {
        float l = L[i] * pre, r = R[i] * pre;
        lpZ += (1.f - lpA) * (0.5f * (l + r) - lpZ);       /* tone LP pre-shaper */
        const float x = lpZ;
        const float y = clampf(DriveCore::shape(curve, x, k), -1.5f, 1.5f);
        l = l * dryMix + y * outG * (1.f - dryMix * 0.5f);
        r = r * dryMix + y * outG * (1.f - dryMix * 0.5f);
        L[i] = clampf(l, -4.f, 4.f); R[i] = clampf(r, -4.f, 4.f);
    }
}

/* ═══ Amp ═══════════════════════════════════════════════════════════ */
AmpBlock::AmpBlock(double s, DriveCurve c) : Block(s), curve(c) {}
void AmpBlock::setParam(int i, float v) {
    switch (i) {
    case 0: gain = v; break; case 1: bass = v; break; case 2: mid = v; break;
    case 3: treble = v; break; case 4: presence = v; break; case 5: deep = v; break;
    }
}
void AmpBlock::process(float* L, float* R, int n) {
    const float k = 1.5f + gain * 7.f;
    const float pre = 0.4f + gain * 0.6f;
    const float lowA = std::exp(-2.f * PI_F * (90.f + deep * 40.f) / sr);
    const float midHz = 700.f;
    const float midA = std::exp(-2.f * PI_F * midHz / sr);
    const float hiG = (treble - 0.5f) * 10.f;
    const float preG = (presence - 0.5f) * 8.f;
    for (int i = 0; i < n; ++i) {
        for (int chI = 0; chI < 2; ++chI) {
            float& x = (chI == 0 ? L[i] : R[i]);
            x *= pre;
            /* deep shelf */
            b1z += (1.f - lowA) * (x - b1z);
            x = x + (b1z - x) * (deep - 0.5f) * 1.2f;
            /* nonlinear stage */
            x = DriveCore::shape(curve, clampf(x, -2.f, 2.f), k);
            /* tone stack: mid peak + treble + presence */
            b2z += (1.f - midA) * (x - b2z);
            x += (b2z - x) * (mid - 0.5f) * 1.4f;
            x += x * hiG * 0.12f;
            x += DriveCore::shape(DriveCurve::Keys, x, 3.f) * preG * 0.08f;
            x *= 0.85f;
        }
    }
}

/* ═══ EQ-7 ══════════════════════════════════════════════════════════ */
Eq7Block::Eq7Block(double s) : Block(s) { for (int b = 0; b < NB; ++b) recalc(b); }
void Eq7Block::setParam(int i, float v) { if (i >= 0 && i < NB) { g[i] = v; } }
void Eq7Block::recalc(int b) {
    const float f0 = F[b], Q = 1.1f, A = std::pow(10.f, g[b] / 40.f);
    const float w0 = 2.f * PI_F * f0 / sr, cw = std::cos(w0), sw = std::sin(w0);
    const float al = sw / (2.f * Q), sq = 2.f * std::sqrt(A) * al;
    a[b][0] = 1.f + sq; a[b][1] = -2.f * cw; a[b][2] = 1.f - sq;
    bb[b][0] = A * (1.f + al); bb[b][1] = -2.f * A * cw; bb[b][2] = A * (1.f - al);
}
void Eq7Block::process(float* L, float* R, int n) {
    for (int b = 0; b < NB; ++b) recalc(b);
    for (int b = 0; b < NB; ++b) {
        const float a0 = a[b][0], a1 = a[b][1], a2 = a[b][2];
        const float b0 = bb[b][0] / a0, b1 = bb[b][1] / a0, b2 = bb[b][2] / a0;
        const float a1n = a1 / a0, a2n = a2 / a0;
        for (int chI = 0; chI < 2; ++chI) {
            float* x = chI == 0 ? L : R;
            float z1 = z[b][chI][0], z2 = z[b][chI][1];
            for (int i = 0; i < n; ++i) {
                const float yv = b0 * x[i] + z1;
                z1 = b1 * x[i] - a1n * yv + z2;
                z2 = b2 * x[i] - a2n * yv;
                x[i] = yv;
            }
            z[b][chI][0] = z1; z[b][chI][1] = z2;
        }
    }
}

/* ═══ Chorus ════════════════════════════════════════════════════════ */
ChorusBlock::ChorusBlock(double s) : Block(s) {}
void ChorusBlock::setParam(int i, float v) {
    if (i == 0) rate = v; else if (i == 1) depth = v; else if (i == 2) mix = v;
}
void ChorusBlock::process(float* L, float* R, int n) {
    const int cap = 4096;
    for (int i = 0; i < n; ++i) {
        phase += rate / sr; if (phase >= 1.f) phase -= 1.f;
        const float dl = 0.022f + 0.004f * depth * std::sin(2.f * PI_F * phase);
        const float dr = 0.029f + 0.004f * depth * std::sin(2.f * PI_F * phase + PI_F);
        zL[w] = L[i]; zR[w] = R[i];
        const int iL = (int)(dl * sr), iR = (int)(dr * sr);
        const float wl = zL[(w - iL + cap * 2) & (cap - 1)];
        const float wr = zR[(w - iR + cap * 2) & (cap - 1)];
        L[i] = L[i] * (1.f - mix) + wl * mix;
        R[i] = R[i] * (1.f - mix) + wr * mix;
        w = (w + 1) & (cap - 1);
    }
}

/* ═══ Phaser ════════════════════════════════════════════════════════ */
PhaserBlock::PhaserBlock(double s) : Block(s) {}
void PhaserBlock::setParam(int i, float v) {
    if (i == 0) rate = v; else if (i == 1) depth = v; else if (i == 2) fb = v;
}
void PhaserBlock::process(float* L, float* R, int n) {
    for (int i = 0; i < n; ++i) {
        phase += rate / sr; if (phase >= 1.f) phase -= 1.f;
        const float fc = 500.f + 900.f * depth * std::sin(2.f * PI_F * phase);
        for (int chI = 0; chI < 2; ++chI) {
            float& x = chI == 0 ? L[i] : R[i];
            float acc = x + fstate * fb * 0.7f;
            for (int st = 0; st < 4; ++st) {
                const float gv = (1.f - fc / sr) / (1.f + fc / sr);
                const float yv = ap[st][chI] - gv * acc;
                ap[st][chI] = acc + gv * yv;
                acc = yv;
            }
            fstate = acc;
            acc = 0.5f * acc + 0.5f * x;
            x = acc;
        }
    }
}

/* ═══ Flanger ═══════════════════════════════════════════════════════ */
FlangerBlock::FlangerBlock(double s) : Block(s) {}
void FlangerBlock::setParam(int i, float v) {
    if (i == 0) rate = v; else if (i == 1) depth = v; else if (i == 2) fb = v;
}
void FlangerBlock::process(float* L, float* R, int n) {
    const int cap = 2048;
    for (int i = 0; i < n; ++i) {
        phase += rate / sr; if (phase >= 1.f) phase -= 1.f;
        const float dt = 0.004f + 0.0022f * depth * std::sin(2.f * PI_F * phase);
        const int d = (int)(dt * sr);
        const float wet = z[(w - d + cap * 2) & (cap - 1)];
        z[w] = L[i] + wet * fb * 0.75f;
        L[i] = 0.75f * L[i] + 0.7f * wet;
        R[i] = L[i];
        w = (w + 1) & (cap - 1);
    }
}

/* ═══ Tremolo ═══════════════════════════════════════════════════════ */
TremoloBlock::TremoloBlock(double s) : Block(s) {}
void TremoloBlock::setParam(int i, float v) { if (i == 0) rate = v; else if (i == 1) depth = v; }
void TremoloBlock::process(float* L, float* R, int n) {
    for (int i = 0; i < n; ++i) {
        phase += rate / sr; if (phase >= 1.f) phase -= 1.f;
        const float g = 1.f - depth * (0.5f - 0.5f * std::cos(2.f * PI_F * phase));
        L[i] *= g; R[i] *= g;
    }
}

/* ═══ Rotary ════════════════════════════════════════════════════════ */
RotaryBlock::RotaryBlock(double s) : Block(s) {}
void RotaryBlock::setParam(int i, float v) {
    if (i == 0) speedNorm = v; else if (i == 1) width = v; else if (i == 2) mix = v;
}
void RotaryBlock::process(float* L, float* R, int n) {
    const int cap = 2048;
    const float rate = speedNorm > 0.5f ? 6.8f : 0.9f;
    for (int i = 0; i < n; ++i) {
        phase += rate / sr; if (phase >= 1.f) phase -= 1.f;
        const float ph = std::sin(2.f * PI_F * phase);
        const int dL = (int)((0.008f + 0.004f * width * ph) * sr);
        const int dR = (int)((0.008f + 0.004f * width * -ph) * sr);
        zL[w] = L[i]; zR[w] = R[i];
        const float wl = zL[(w - dL + cap * 2) & (cap - 1)];
        const float wr = zR[(w - dR + cap * 2) & (cap - 1)];
        const float pan = ph * width * 0.7f;
        const float mono = 0.5f * (wl + wr);
        L[i] = (1.f - mix) * L[i] + mix * (mono - pan * 0.5f * mono);
        R[i] = (1.f - mix) * R[i] + mix * (mono + pan * 0.5f * mono);
        w = (w + 1) & (cap - 1);
    }
}

/* ═══ BBD echo ══════════════════════════════════════════════════════ */
BbdEchoBlock::BbdEchoBlock(double s) : Block(s) {}
void BbdEchoBlock::setParam(int i, float v) {
    if (i == 0) timeSec = clampf(v * 0.001f, 0.08f, 0.9f);
    else if (i == 1) fb = v; else if (i == 2) tone = v;
}
void BbdEchoBlock::process(float* L, float* R, int n) {
    const int cap = 48000 * 2;
    const float lpA = std::exp(-2.f * PI_F * (900.f + tone * 3200.f) / sr);
    for (int i = 0; i < n; ++i) {
        lfo += 0.6f / sr; if (lfo >= 1.f) lfo -= 1.f;
        const float dt = timeSec + 0.0004f * std::sin(2.f * PI_F * lfo);
        const int d = (int)(dt * sr);
        const float rep = z[(w - d + cap * 2) % cap];
        const float in = 0.5f * (L[i] + R[i]);
        z[w] = in + rep * fb * 0.85f;
        lpz += (1.f - lpA) * (rep - lpz);
        L[i] = L[i] * 0.9f + lpz * 0.55f;
        R[i] = R[i] * 0.9f + lpz * 0.55f;
        w = (w + 1) % cap;
    }
}

/* ═══ Digital delay (ping-pong) ═════════════════════════════════════ */
DigitalDelayBlock::DigitalDelayBlock(double s) : Block(s) {}
void DigitalDelayBlock::setParam(int i, float v) {
    if (i == 0) timeSec = clampf(v * 0.001f, 0.08f, 1.2f);
    else if (i == 1) fb = v; else if (i == 2) pingpong = v > 0.5f ? 1 : 0;
}
void DigitalDelayBlock::process(float* L, float* R, int n) {
    const int cap = 48000 * 2;
    const int d = (int)(timeSec * sr);
    for (int i = 0; i < n; ++i) {
        if (pingpong) {
            const float wl = zL[(wL - d + cap * 2) & (cap - 1)];
            zL[wL] = L[i]; zR[wR] = wl * fb;
            L[i] = L[i] * 0.9f + wl * 0.55f;
            R[i] = R[i] * 0.9f + (zR[(wR - d + cap * 2) & (cap - 1)]) * 0.55f;
            ++wL &= cap - 1; ++wR &= cap - 1;
        } else {
            const float wl = zL[(wL - d + cap * 2) & (cap - 1)];
            zL[wL] = L[i] + wl * fb * 0.8f;
            L[i] = L[i] * 0.9f + wl * 0.55f;
            R[i] = R[i] * 0.9f + wl * 0.55f;
            ++wL &= cap - 1;
        }
    }
}

/* ═══ Poly shifter (dual grain, Doppler delay ramp) ═════════════════ */
PolyShiftBlock::PolyShiftBlock(double s) : Block(s) {}
void PolyShiftBlock::setParam(int i, float v) {
    if (i == 0) shiftSt = v * 24.f - 12.f; else if (i == 1) mix = v; else if (i == 2) glide = v;
}
void PolyShiftBlock::process(float* L, float* R, int n) {
    const int cap = 9600;
    const float rate = std::pow(2.f, shiftSt / 12.f);
    const float slope = clampf(1.f - rate, -0.8f, 0.8f);   /* delay-time ramp */
    for (int i = 0; i < n; ++i) {
        float wet = 0.f;
        for (int gI = 0; gI < 2; ++gI) {
            gphase[gI] += (0.08f + 0.04f * glide) * slope / 0.08f / sr * 480.f;
            if (gphase[gI] >= 1.f) gphase[gI] -= 1.f;
            if (gphase[gI] < 0.f) gphase[gI] += 1.f;
            const float dt = 0.02f + 0.08f * gphase[gI];
            const int d = (int)(dt * sr) & (cap - 1);
            const float gr = 0.5f * (1.f - std::cos(2.f * PI_F * gphase[gI])); /* hann crossfade */
            wet += gr * z[gI][(w - d + cap * 2) & (cap - 1)];
            z[gI][w] = L[i];
        }
        L[i] = L[i] * (1.f - mix) + wet * mix;
        R[i] = L[i];
        w = (w + 1) & (cap - 1);
    }
}

/* ═══ Sub octaver ════════════════════════════════════════════════════ */
SubOctBlock::SubOctBlock(double s) : Block(s) { pd.init(s); }
void SubOctBlock::setParam(int i, float v) {
    if (i == 0) subLvl = v; else if (i == 1) upperLvl = v;
}
void SubOctBlock::process(float* L, float* R, int n) {
    for (int i = 0; i < n; ++i) {
        decBuf[decN++] = L[i];
        if (decN == 4) {
            decN = 0;
            const float f = pd.detect(decBuf, 512);
            if (f > 30.f && f < 900.f) f0 = f; else f0 = -1.f;
        }
        if (f0 > 0.f) {
            subPhase += (f0 * 0.5f) / sr; if (subPhase >= 1.f) subPhase -= 1.f;
            const float sub = std::sin(2.f * PI_F * subPhase) * subLvl;
            L[i] = L[i] * upperLvl + sub * 0.9f;
            R[i] = L[i];
        }
    }
}

/* ═══ Wah ════════════════════════════════════════════════════════════ */
WahBlock::WahBlock(double s) : Block(s) {}
void WahBlock::setParam(int i, float v) {
    if (i == 0) sens = v; else if (i == 1) center = v; else if (i == 2) q = v;
}
void WahBlock::process(float* L, float* R, int n) {
    for (int i = 0; i < n; ++i) {
        const float in = L[i];
        env = std::max(std::fabs(in) * 9.f * sens * 2.f, env * 0.93f);
        const float fc = clampf(center * (1.f + std::min(env, 1.6f) * 1.4f), 120.f, 3200.f);
        /* 2-pole bandpass (state variable, Chamberlin) */
        const float f2 = 2.f * std::sin(PI_F * fc / sr);
        const float band = f2 * z2 + z1;
        z1 = band * f2 * q + in - z1 * 1.f;
        z2 = clampf(band, -4.f, 4.f);
        L[i] = clampf(band * 1.6f, -4.f, 4.f);
        R[i] = L[i];
    }
}

/* ═══ Spring 63 ══════════════════════════════════════════════════════ */
Spring63Block::Spring63Block(double s) : Block(s) {}
void Spring63Block::setParam(int i, float v) {
    if (i == 0) damp = v; else if (i == 1) mix = v; else if (i == 2) drip = v;
}
void Spring63Block::process(float* L, float* R, int n) {
    const int C1 = 3000, C2 = 3600, C3 = 4200;
    const float fbk = 0.86f - damp * 0.2f;
    for (int i = 0; i < n; ++i) {
        const float in = 0.5f * (L[i] + R[i]);
        const float s1 = c1[w1], s2 = c2[w2], s3 = c3[w3];
        const float acc = in + (s1 + s2 + s3) * 0.33f * fbk;
        c1[w1] = acc + drip * 0.1f * std::sin((float)w1 * 0.11f);
        c2[w2] = acc; c3[w3] = acc;
        w1 = (w1 + 1) % C1; w2 = (w2 + 1) % C2; w3 = (w3 + 1) % C3;
        /* allpass "drip" smoothing */
        allz1 += 0.31f * (s1 - allz1);
        allz2 += 0.23f * (s2 - allz2);
        const float wet = clampf((allz1 + allz2) * 2.2f, -4.f, 4.f);
        L[i] = L[i] * (1.f - mix) + wet * mix;
        R[i] = R[i] * (1.f - mix) + wet * mix * 0.94f;
    }
}

/* ═══ Hall shimmer (4-tank FDN + shimmer send) ═══════════════════════ */
HallShimmerBlock::HallShimmerBlock(double s) : Block(s) {}
void HallShimmerBlock::setParam(int i, float v) {
    if (i == 0) size = v; else if (i == 1) shimmer = v; else if (i == 2) mix = v;
}
void HallShimmerBlock::process(float* L, float* R, int n) {
    const float lens[4] = { 0.297f, 0.413f, 0.527f, 0.679f };
    int dl[4]; for (int t = 0; t < 4; ++t)
        dl[t] = clampf((int)(lens[t] * (0.6f + size) * sr), 64, 48000 - 1);
    const float g = 0.7f;
    for (int i = 0; i < n; ++i) {
        float acc = 0.f;
        const float in = 0.5f * (L[i] + R[i]);
        for (int t = 0; t < 4; ++t) {
            const float dv = d[t][(w[t] - dl[t] + 48000) % 48000];
            d[t][w[t]] = in + dv * g * 0.62f;
            acc += dv * 0.25f;
        }
        for (int t = 0; t < 4; ++t) { ++w[t] %= 48000; }
        lpfL += 0.22f * (acc - lpfL);            /* soften tail */
        const float wet = lpfL + shimmer * 0.35f * std::sin(2.f * PI_F * 0.25f * (float)i / sr) * lpfL;
        L[i] = L[i] * (1.f - mix) + wet * mix * 2.1f;
        R[i] = R[i] * (1.f - mix) + wet * mix * 1.95f;
    }
}

} /* namespace rig */
