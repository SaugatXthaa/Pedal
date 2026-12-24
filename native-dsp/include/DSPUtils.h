/* DSPUtils.h — RT-safe building blocks: oversampler, ADAA waveshapers,
   ZDF state-variable filter, limiter, M/S matrix, spsc ring, envelope,
   pitch detector. No allocation, no locks, no IO in process(). */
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

/* ── 11-tap symmetric halfband FIR (polyphase, power-of-two ring) ────
   Taps: h = {0.00089, 0, -0.0132, 0, 0.0974, 0.5, 0.0974, 0, -0.0132, 0, 0.00089}
   Centre lag 5. All ODD taps are zero except the centre — the defining
   property of a halfband, so upsampling by 2 = emit (x, fir(x)).        */
struct Halfband11 {
    static constexpr int N = 11;
    static constexpr float T[N] = { 0.00089f, 0.f, -0.0132f, 0.f, 0.0974f, 0.5f,
                                    0.0974f, 0.f, -0.0132f, 0.f, 0.00089f };
    float z[16] = {};               /* power-of-two ring, mask 15 */
    int w = 0;
    void reset() { for (auto& s : z) s = 0.f; w = 0; }
    /* push one sample, return the filtered output for THIS sample */
    inline float push(const float x) {
        z[w & 15] = x;
        float acc = T[5] * x;                       /* centre (lag 0) */
        acc += T[6] * z[(w - 1) & 15] + T[4] * z[(w - 2) & 15];
        acc += T[7] * z[(w - 3) & 15] + T[3] * z[(w - 4) & 15];
        acc += T[8] * z[(w - 5) & 15] + T[2] * z[(w - 6) & 15];
        acc += T[9] * z[(w - 7) & 15] + T[1] * z[(w - 8) & 15];
        acc += T[10] * z[(w - 9) & 15] + T[0] * z[(w - 10) & 15];
        ++w;
        return acc;
    }
};

/* ── 21-tap windowed-sinc decimator (by 4, cutoff 0.25 · fs4x) ────── */
struct Decim4 {
    static constexpr int N = 21;
    float T[N] = {};
    float z[32] = {};               /* power-of-two ring, mask 31 */
    int w = 0, phase = 0;
    void init() {
        /* Hamming-windowed sinc, fc = 0.25 (normalised to the 4x rate) */
        const float fc = 0.25f;
        for (int i = 0; i < N; ++i) {
            const int m = i - (N - 1) / 2;
            const float s = (m == 0) ? 1.f : std::sin(PI_F * fc * m) / (PI_F * m);
            const float win = 0.54f - 0.46f * std::cos(2.f * PI_F * i / (float)(N - 1));
            T[i] = s * win;
        }
        float sum = 0.f; for (float t : T) sum += t;
        for (float& t : T) t /= sum;
    }
    void reset() { for (auto& s : z) s = 0.f; w = 0; phase = 0; }
    /* push one 4x-domain output sample; returns a 1x output every 4th push */
    inline float push(const float x, bool& gotOut) {
        z[w & 31] = x;
        gotOut = false;
        if ((++phase & 3) != 0) { ++w; return 0.f; }
        /* 21-tap FIR over the 4x stream, centre lag 10 */
        float acc = 0.f;
        for (int i = 0; i < N; ++i) acc += T[i] * z[(w - i) & 31];
        ++w;
        gotOut = true;
        return acc;
    }
};

/* ── 4x oversampler: linear-interp up, FIR decimate down ─────────────
   The nonlinear fn is memoryless (circuit clipper), so a linear-phase
   FIR on the way down is what removes the aliasing; 21 taps at 4x
   keeps stopband ≈ -50 dB with a few sub-samples of latency.           */
struct Oversampler4x {
    Decim4 down;
    Oversampler4x() { down.init(); }
    void reset() { down.reset(); prevIn_ = 0.f; }
    /* process ONE input sample: fn runs on 4 upsampled sub-samples
       (time-ordered between prevIn_ and x), one decimated result out. */
    template <typename Fn>
    inline float process(const float x, Fn&& fn) {
        const float p = prevIn_;
        const float s1 = p + 0.25f * (x - p);
        const float s2 = p + 0.50f * (x - p);
        const float s3 = p + 0.75f * (x - p);
        bool got = false;
        (void)down.push(fn(s1), got);
        (void)down.push(fn(s2), got);
        (void)down.push(fn(s3), got);
        const float out = down.push(fn(x), got);   /* 4th push ⇒ output */
        prevIn_ = x;
        return got ? out : out;                    /* got is always true here */
    }
    float prevIn_ = 0.f;
};

/* ── ADAA (first-order antiderivative) clipper wrapper ───────────────
   First-order Antiderivative Anti-Derivative Aliasing compensation:
   y[n] = (F(x[n]) − F(x[n−1])) / (x[n] − x[n−1]) where F is a primitive
   of the shaping function, evaluated with a 3-point Simpson segment
   (allocation-free). The divided-difference form cancels most of the
   harmonic aliasing a plain static curve produces, then the 4x FIR
   cleans up the remainder. Falls back to f(x) when x barely moves.     */
struct AdaaClipper {
    float x1 = 0.f;
    void reset() { x1 = 0.f; }
    template <typename Fn>
    inline float process(const float x0, Fn&& f) {
        const float dx = x0 - x1;
        if (std::fabs(dx) < 1e-6f) { x1 = x0; return f(x0); }
        const float xm = 0.5f * (x0 + x1);
        /* Simpson: (F(x0)−F(x1)) ≈ (f(x0) + 4·f(xm) + f(x1))·dx/6 */
        const float dF = (f(x0) + 4.f * f(xm) + f(x1)) * dx * 0.1666667f;
        x1 = x0;
        return clampf(dF / dx, -4.f, 4.f);
    }
};

/* ── Cytomic / Andy Simper ZDF state-variable filter ─────────────────
   Zero-delay-feedback, TPT topology, stable to Nyquist. Used by the amp
   tone stacks and the cab sim.                                          */
struct ZdfSvf {
    float ic1eq = 0.f, ic2eq = 0.f, g = 0.f, k = 0.7f, a1 = 0.f, a2 = 0.f, a3 = 0.f;
    void setCoeffs(float fc, float q, double sr) {
        g = std::tan(PI_F * clampf(fc, 10.f, 0.45f * (float)sr) / (float)sr);
        k = 1.f / std::max(q, 0.1f);
        a1 = 1.f / (1.f + g * (g + k));
        a2 = g * a1;
        a3 = g * a2;
    }
    /* mode: 0 LP · 1 BP · 2 HP · 3 notch */
    inline float process(float x, int mode) {
        const float v3 = x - ic2eq;
        const float v1 = a1 * ic1eq + a2 * v3;
        const float v2 = ic2eq + a2 * ic1eq + a3 * v3;
        ic1eq = 2.f * v1 - ic1eq;
        ic2eq = 2.f * v2 - ic2eq;
        switch (mode) {
        case 0:  return v2;                        /* low */
        case 1:  return v1;                        /* band */
        case 2:  return x - k * v1 - v2;           /* high */
        default: return x - k * v1;                /* notch */
        }
    }
    void reset() { ic1eq = ic2eq = 0.f; }
};

/* ── brickwall-ish limiter (lookahead-free, dual release) ──────────── */
struct BrickLimiter {
    float env = 1.f;
    inline float process(float& L, float& R, float threshDb = -1.5f) {
        const float t = dbToLin(threshDb);
        const float peak = std::max(std::fabs(L), std::fabs(R));
        const float target = peak > t ? t / peak : 1.f;
        env += (target - env) * (target < env ? 0.0005f : 0.05f);
        L *= env; R *= env;
        return env;
    }
};

/* ── Mid/Side width + true 0.45 ms Haas + room air send ────────────── */
struct Soundstage {
    float width = 1.0f;        /* 0.0 .. 1.8 */
    float air = 0.2f;          /* 0 .. 1   */
    float airLp = 0.f, airLp2 = 0.f;
    static constexpr int HAAS_CAP = 64;              /* 0.45 ms @ 96k + guard */
    float haasZ[HAAS_CAP] = {};
    int haasW = 0, haasLen = 21;
    void setSampleRate(double sr) {
        haasLen = clampf((int)(0.00045f * (float)sr), 1, HAAS_CAP - 1);
    }
    inline void process(float& L, float& R, float* airBus) {
        /* true 0.45 ms delay on R (ring of haasLen) */
        const float rDelay = haasZ[haasW];
        haasZ[haasW] = R;
        haasW = (haasW + 1) % haasLen;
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
};

/* ── lock-free spsc byte fifo (MIDI in) ────────────────────────────── */
struct SpscRing {
    std::atomic<uint32_t> head{ 0 }, tail{ 0 };
    static constexpr uint32_t CAP = 1024;            /* power of two */
    uint8_t buf[CAP];
    inline bool push(const uint8_t* d, int n) {
        uint32_t h = head.load(std::memory_order_relaxed);
        uint32_t t = tail.load(std::memory_order_acquire);
        if ((uint32_t)(h - t) + (uint32_t)n > CAP) return false;   /* wrap-safe */
        for (int i = 0; i < n; ++i) buf[(h + (uint32_t)i) & (CAP - 1)] = d[i];
        head.store(h + (uint32_t)n, std::memory_order_release);
        return true;
    }
    inline int pop(uint8_t* d, int n) {
        uint32_t t = tail.load(std::memory_order_relaxed);
        uint32_t h = head.load(std::memory_order_acquire);
        const uint32_t avail = std::min((uint32_t)n, h - t);       /* wrap-safe */
        for (uint32_t i = 0; i < avail; ++i) d[i] = buf[(t + i) & (CAP - 1)];
        tail.store(t + avail, std::memory_order_release);
        return (int)avail;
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
        if (minLag < 2) minLag = 2;
        if (maxLag >= n / 2) maxLag = n / 2 - 1;
        float best = -1e18f; int bestLag = -1;
        for (int lag = minLag; lag <= maxLag; ++lag) {
            float acc = 0.f;
            for (int i = 0; i < n - maxLag; i += 2) acc += x[i] * x[i + lag];
            acc /= (n - maxLag);
            if (acc > best) { best = acc; bestLag = lag; }
        }
        if (bestLag < 0 || best <= 0.f) return -1.f;
        return sr / (float)bestLag;
    }
    float sr = 48000.f;
};

} /* namespace rig */
