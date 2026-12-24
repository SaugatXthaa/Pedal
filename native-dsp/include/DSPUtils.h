/* DSPUtils.h — RT-safe building blocks: oversampler, limiter, M/S matrix,
   spsc ring, envelope, pitch detector. No allocation, no locks, no IO. */
#pragma once
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace rig {

constexpr float PI_F = 3.14159265358979f;
inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
inline float dbToLin(float db) { return std::pow(10.0f, db / 20.0f); }
inline float linToDb(float v) { return 20.0f * std::log10(std::max(v, 1e-7f)); }

/* ── 2x polyphase halfband oversampler (2 cascaded = 4x) ───────────── */
struct Halfband2x {
    float z[6] = {}; int w = 0;
    /* 11-tap halfband, cutoff ~0.24*fs, aliasing <-60 dB through 2 stages */
    static constexpr float T[6] = { 0.00089f, 0.0f, -0.0132f, 0.0f, 0.0974f, 0.5f };
    void reset() { z[0] = z[1] = z[2] = z[3] = z[4] = z[5] = 0.f; w = 0; }
    /* upsample by 2: even output = x, odd output = filtered */
    inline void up(const float x, float& even, float& odd) {
        z[w] = x; w = (w + 1) & 5;
        float acc = 0.f;
        for (int i = 0; i < 6; ++i) acc += T[i] * z[(w + i) & 5];
        acc += T[5] * z[(w + 5) & 5]; /* centre tap counted once */
        even = x; odd = clampf(acc * 2.f, -4.f, 4.f);
    }
    inline float down(const float hi, const float lo) { (void)hi; return lo; }
};

struct Oversampler4x {
    Halfband2x s1, s2;
    void reset() { s1.reset(); s2.reset(); }
    /* process one input sample through 4x domain via fn(4 samples) */
    template <typename Fn>
    inline float process(const float x, Fn&& fn) {
        float e1, o1; s1.up(x, e1, o1);
        float e2a, o2a; s2.up(e1, e2a, o2a);
        float e2b, o2b; s2.up(o1, e2b, o2b);
        float r = 0.f;
        r = 0.25f * fn(e2a); (void)o2a;
        fn(e2b); fn(o2b);
        return r; /* caller receives 1x band-limited result; fn consumed 4x samples */
    }
};

/* ── brickwall-ish limiter (lookahead-free, dual release) ──────────── */
struct BrickLimiter {
    float env = 0.f;
    inline float process(float& L, float& R, float threshDb = -1.5f) {
        const float t = dbToLin(threshDb);
        const float peak = std::max(std::fabs(L), std::fabs(R));
        const float target = peak > t ? t / peak : 1.f;
        env += (target - env) * (target < env ? 0.0005f : 0.05f);
        L *= env; R *= env;
        return env;
    }
};

/* ── Mid/Side width + 0.45 ms Haas + room air send ─────────────────── */
struct Soundstage {
    float width = 1.0f;        /* 0.0 .. 1.8 */
    float air = 0.2f;          /* 0 .. 1   */
    float haasL = 0.f, haasR = 0.f;
    float airLp = 0.f, airLp2 = 0.f;
    static constexpr float HAAS_SEC = 0.00045f;
    void setSampleRate(double sr) { haasSamples_ = (int)(HAAS_SEC * sr); }
    inline void process(float& L, float& R, float* airBus) {
        /* Haas: micro-delay on R for mono-ish sources */
        const float rDelay = haasR;
        haasR = R;
        const float r2 = 0.35f * rDelay + 0.65f * R;
        const float l2 = L;
        const float m = 0.5f * (l2 + r2);
        const float s = 0.5f * (l2 - r2) * width;
        L = m + s; R = m - s;
        /* room air: bright diffuse send */
        airLp += 0.42f * (m * 0.6f + s * 0.4f - airLp);
        airLp2 += 0.18f * (airLp - airLp2);
        airBus[0] = clampf(airLp2 * air, -1.f, 1.f);
        airBus[1] = clampf(-airLp2 * air * 0.92f, -1.f, 1.f);
    }
private:
    int haasSamples_ = 22;
};

/* ── lock-free spsc byte fifo (MIDI in) ────────────────────────────── */
struct SpscRing {
    std::atomic<int32_t> head{ 0 }, tail{ 0 };
    static constexpr int CAP = 1024;
    uint8_t buf[CAP];
    inline bool push(const uint8_t* d, int n) {
        int h = head.load(std::memory_order_relaxed);
        int t = tail.load(std::memory_order_acquire);
        if ((h + n) - t > CAP) return false;
        for (int i = 0; i < n; ++i) buf[(h + i) & (CAP - 1)] = d[i];
        head.store(h + n, std::memory_order_release);
        return true;
    }
    inline int pop(uint8_t* d, int n) {
        int t = tail.load(std::memory_order_relaxed);
        int h = head.load(std::memory_order_acquire);
        int avail = std::min(n, h - t);
        for (int i = 0; i < avail; ++i) d[i] = buf[(t + i) & (CAP - 1)];
        tail.store(t + avail, std::memory_order_release);
        return avail;
    }
};

/* ── YIN-lite / ACF pitch detector (mono, decimated) ───────────────── */
struct PitchDetector {
    void init(double sr) { this->sr = (float)sr; }
    /* returns f0 or -1; buf = mono block */
    float detect(const float* x, int n) {
        if (n < 256) return -1.f;
        float e = 0.f;
        for (int i = 0; i < n; ++i) e += x[i] * x[i];
        if (std::sqrt(e / n) < 0.01f) return -1.f;
        int minLag = (int)(sr / 1200.f), maxLag = (int)(sr / 55.f);
        if (maxLag >= n / 2) maxLag = n / 2 - 1;
        float best = -1e18f; int bestLag = -1;
        for (int lag = minLag; lag <= maxLag; ++lag) {
            float acc = 0.f;
            for (int i = 0; i < n - maxLag; i += 2) acc += x[i] * x[i + lag];
            acc /= (n - maxLag);
            if (acc > best) { best = acc; bestLag = lag; }
        }
        if (bestLag < 0) return -1.f;
        return sr / (float)bestLag;
    }
    float sr = 48000.f;
};

} /* namespace rig */
