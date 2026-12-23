/* Effects.h — per-block DSP units. Every Block is RT-safe: no alloc, no locks.
   Parameters arrive through setParam() (engine stores atomics). */
#pragma once
#include "DSPUtils.h"
#include <memory>
#include <atomic>

namespace rig {

struct Block {
    explicit Block(double sr) : sr((float)sr) {}
    virtual ~Block() = default;
    virtual void process(float* L, float* R, int n) = 0;
    virtual void setParam(int idx, float v) {}
    float sr;
};

/* ── dynamics ──────────────────────────────────────────────────────── */
struct GateBlock : Block {                       /* smart noise gate */
    GateBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float threshDb = -52, releaseSec = 0.09f, depth = 0.8f, gain = 0.f;
};
struct CompBlock : Block {                       /* opto (LA-2A style) */
    CompBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float gr = 0.35f, ratio = 3.f, makeup = 3.f, env = 0.f;
};

/* ── nonlinear drive core (shared by pedals + amps, 4x oversampled) ── */
enum class DriveCurve { Soft808, Klon, Rat, Fuzz, Metal, Darkglass,
                        Blackface, Vox, Plexi, Recto, Msv, BassHead,
                        Acoustic, Keys };
struct DriveCore {
    static inline float shape(DriveCurve c, float x, float k);
};

struct DriveBlock : Block {                      /* pedal-grade, oversampled */
    DriveBlock(double s, DriveCurve c);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    DriveCurve curve;
    float drive = 0.5f, tone = 0.5f, level = 0.7f, blend = 0.6f;
    float lpZ = 0.f, hpZ = 0.f;
};

/* ── amps: gain stack + tone stack + presence ──────────────────────── */
struct AmpBlock : Block {
    AmpBlock(double s, DriveCurve c);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    DriveCurve curve;
    float gain = 0.5f, bass = 0.5f, mid = 0.5f, treble = 0.5f, presence = 0.5f, deep = 0.5f;
    float b1z = 0.f, b2z = 0.f, t1z = 0.f;
};

/* ── 7-band graphic EQ 60 Hz .. 6.4 kHz ────────────────────────────── */
struct Eq7Block : Block {
    Eq7Block(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    static constexpr int NB = 7;
    static constexpr float F[NB] = { 60.f, 150.f, 400.f, 800.f, 2400.f, 4800.f, 6400.f };
    float g[NB] = {};
    /* biquad state per band per channel (RBJ peaking) */
    float z[NB][2][2] = {};
    void recalc(int b);
    float a[NB][3] = {}, bb[NB][3] = {};
};

/* ── modulation ────────────────────────────────────────────────────── */
struct ChorusBlock : Block {
    ChorusBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float rate = 1.8f, depth = 0.45f, mix = 0.4f, phase = 0.f;
    float zL[4096] = {}, zR[4096] = {}; int w = 0;
};
struct PhaserBlock : Block {
    PhaserBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float rate = 0.8f, depth = 0.55f, fb = 0.35f, phase = 0.f, fstate = 0.f;
    float ap[4][2] = {};
};
struct FlangerBlock : Block {
    FlangerBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float rate = 0.35f, depth = 0.5f, fb = 0.45f, phase = 0.f;
    float z[2048] = {}; int w = 0;
};
struct TremoloBlock : Block {
    TremoloBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float rate = 4.5f, depth = 0.5f, phase = 0.f;
};
struct RotaryBlock : Block {
    RotaryBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float speedNorm = 0.55f, width = 0.6f, mix = 1.f, phase = 0.f;
    float zL[2048] = {}, zR[2048] = {}; int w = 0;
};

/* ── delays ────────────────────────────────────────────────────────── */
struct BbdEchoBlock : Block {                    /* BBD wobble + darkened repeats */
    BbdEchoBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float timeSec = 0.42f, fb = 0.42f, tone = 0.45f;
    float z[48000 * 2] = {}; int w = 0; float lfo = 0.f, lpz = 0.f;
};
struct DigitalDelayBlock : Block {               /* ping-pong stereo + tap */
    DigitalDelayBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float timeSec = 0.5f, fb = 0.38f; int pingpong = 1;
    float zL[48000 * 2] = {}, zR[48000 * 2] = {}; int wL = 0, wR = 0;
    void setTapSeconds(float s) { timeSec = clampf(s, 0.08f, 1.2f); }
};

/* ── pitch ─────────────────────────────────────────────────────────── */
struct PolyShiftBlock : Block {                  /* dual-grain delay shifter ±12 st */
    PolyShiftBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float shiftSt = 3.f, mix = 0.5f, glide = 0.25f;
    float z[2][9600] = {}; int w = 0; float gphase[2] = { 0.15f, 0.65f };
};
struct SubOctBlock : Block {                     /* tracked sine sub-octave */
    SubOctBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float subLvl = 0.55f, upperLvl = 0.7f;
    PitchDetector pd; float f0 = -1.f, subPhase = 0.f;
    int decim = 0; float decBuf[512] = {}; int decN = 0;
};
struct WahBlock : Block {                        /* envelope wah */
    WahBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float sens = 0.55f, center = 900.f, q = 4.f, env = 0.f;
    float z1 = 0.f, z2 = 0.f;
};

/* ── reverb ────────────────────────────────────────────────────────── */
struct Spring63Block : Block {                   /* comb + allpass spring */
    Spring63Block(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float damp = 0.35f, mix = 0.3f, drip = 0.25f;
    float c1[3000] = {}, c2[3600] = {}, c3[4200] = {};
    int w1 = 0, w2 = 0, w3 = 0; float allz1 = 0.f, allz2 = 0.f;
};
struct HallShimmerBlock : Block {                /* FDN hall + shimmer send */
    HallShimmerBlock(double s);
    void process(float*, float*, int n) override;
    void setParam(int i, float v) override;
    float size = 0.7f, shimmer = 0.25f, mix = 0.32f;
    float d[4][48000] = {}; int w[4] = {};
    float lpfL = 0.f, lpfR = 0.f;
};

/* ── utility ───────────────────────────────────────────────────────── */
struct VolPedBlock : Block {
    VolPedBlock(double s) : Block(s) {}
    void process(float* L, float* R, int n) override {
        const float g = level.load(std::memory_order_relaxed);
        for (int i = 0; i < n; ++i) { L[i] *= g; R[i] *= g; }
    }
    std::atomic<float> level{ 1.f };
};

} /* namespace rig */
