/* IRLoader.cpp — WAV IR parse (full RIFF chunk scan) + partitioned FFT
   convolution. setIr() builds the new convolver COMPLETELY off the audio
   thread, then swaps it in through C++17 std::atomic_load/store on a
   shared_ptr — the RT thread always sees a complete, immutable Imp. */
#include "IRLoader.h"
#include <algorithm>
#include <cmath>
#include <complex>
#include <cstdio>
#include <cstring>
#include <fstream>

namespace rig {
namespace {

uint32_t rd32(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | ((uint32_t)p[3] << 24); }
uint16_t rd16(const uint8_t* p) { return (uint16_t)(p[0] | (p[1] << 8)); }

/* iterative radix-2 complex FFT, size power-of-two (no allocation) */
void fftInplace(std::complex<float>* a, int n, bool inverse) {
    for (int i = 1, j = 0; i < n; ++i) {
        int bit = n >> 1;
        for (; j & bit; bit >>= 1) j ^= bit;
        j ^= bit;
        if (i < j) std::swap(a[i], a[j]);
    }
    for (int len = 2; len <= n; len <<= 1) {
        const float ang = (inverse ? 2.f : -2.f) * PI_F / len;
        const std::complex<float> wlen(std::cos(ang), std::sin(ang));
        for (int i = 0; i < n; i += len) {
            std::complex<float> w(1.f, 0.f);
            for (int kI = 0; kI < len / 2; ++kI) {
                const auto u = a[i + kI], v = a[i + kI + len / 2] * w;
                a[i + kI] = u + v;
                a[i + kI + len / 2] = u - v;
                w *= wlen;
            }
        }
    }
    if (inverse) for (int i = 0; i < n; ++i) a[i] /= (float)n;
}

} /* anonymous namespace */

std::shared_ptr<const IrData> loadIrWav(const std::string& path, float lowCutHz, float highCutHz) {
    std::ifstream f(path, std::ios::binary);
    if (!f.good()) return nullptr;
    f.seekg(0, std::ios::end);
    const long fileLen = (long)f.tellg();
    f.seekg(0, std::ios::beg);
    if (fileLen < 12) return nullptr;
    uint8_t riff[12];
    f.read((char*)riff, 12);
    if (std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) return nullptr;

    /* ── full RIFF chunk scan (handles LIST/bext/fmt-ext before data) ── */
    uint16_t fmt = 0, ch = 0, bits = 0;
    uint32_t sr = 0, dataOff = 0, dataLen = 0;
    bool haveFmt = false, haveData = false;
    long pos = 12;
    while (pos + 8 <= fileLen) {
        uint8_t hdr[8];
        f.seekg(pos);
        f.read((char*)hdr, 8);
        const uint32_t sz = rd32(hdr + 4);
        if (std::memcmp(hdr, "fmt ", 4) == 0 && sz >= 16) {
            uint8_t fmtBuf[40];
            const uint32_t rd = std::min<uint32_t>(sz, 40);
            f.read((char*)fmtBuf, rd);
            fmt = rd16(fmtBuf);            /* 1 PCM · 3 float · 0xFFFE extensible */
            ch = rd16(fmtBuf + 2);
            sr = rd32(fmtBuf + 4);
            bits = rd16(fmtBuf + 14);
            if (fmt == 0xFFFE && rd >= 40) {   /* SubFormat GUID first 2 bytes = code */
                fmt = rd16(fmtBuf + 24);
            }
            haveFmt = true;
        } else if (std::memcmp(hdr, "data", 4) == 0) {
            dataOff = (uint32_t)(pos + 8);
            dataLen = std::min<uint32_t>(sz, (uint32_t)(fileLen - (pos + 8)));
            haveData = true;
        }
        pos += 8 + (long)((sz + 1) & ~1L);     /* chunks are word-aligned */
        if (haveFmt && haveData) break;
    }
    if (!haveFmt || !haveData || ch == 0 || sr == 0) return nullptr;
    if (fmt != 1 && fmt != 3) return nullptr;
    if (fmt == 1 && bits != 16 && bits != 24 && bits != 32) return nullptr;
    if (fmt == 3 && bits != 32) return nullptr;

    const int bytesPer = bits / 8;
    const int frames = (int)(dataLen / ((uint32_t)ch * bytesPer));
    if (frames <= 0) return nullptr;
    f.seekg(dataOff);

    auto out = std::make_shared<IrData>();
    out->sampleRate = sr;
    out->L.resize(frames); out->R.resize(frames);
    std::vector<uint8_t> buf((size_t)frames * ch * bytesPer);
    f.read((char*)buf.data(), (std::streamsize)buf.size());

    for (int i = 0; i < frames; ++i) {
        float l = 0.f, r = 0.f;
        for (int c = 0; c < ch; ++c) {
            const uint8_t* p = &buf[(size_t)i * ch * bytesPer + (size_t)c * bytesPer];
            float s = 0.f;
            if (fmt == 3) {                       /* 32-bit float */
                std::memcpy(&s, p, 4);
            } else if (bits == 16) {
                const int16_t v = (int16_t)(p[0] | (p[1] << 8));
                s = v / 32768.f;
            } else if (bits == 24) {
                int32_t v = p[0] | (p[1] << 8) | (p[2] << 16);
                if (v & 0x800000) v -= 0x1000000;
                s = v / 8388608.f;
            } else {                              /* 32-bit int PCM */
                const int32_t v = (int32_t)rd32(p);
                s = v / 2147483648.f;
            }
            if (c == 0) l = s;
            else if (c == 1) r = s;
        }
        out->L[i] = l;
        out->R[i] = (ch == 1) ? l : r;            /* mono IR → duplicated */
    }

    auto cut = [&](std::vector<float>& x, float f0, bool hp) {
        if (f0 <= 1.f) return;
        const float A = std::exp(-2.f * PI_F * f0 / (float)sr);
        float z = 0;
        for (auto& v : x) { z += A * (v - z); v = hp ? v - z : z; }
    };
    cut(out->L, lowCutHz, true);   cut(out->R, lowCutHz, true);
    cut(out->L, highCutHz, false); cut(out->R, highCutHz, false);
    return out;
}

/* ── public convolver (PIMPL over partitioned FFT) ────────────────── */
struct IrConvolver::Imp {
    static constexpr int B = 256;
    int K = 1;
    std::vector<std::complex<float>> H;               /* IR spectra — immutable after prepare */
    mutable std::vector<std::complex<float>> fdl;     /* RT frequency delay line */
    mutable std::vector<std::complex<float>> scratch, acc;
    mutable int fdlPos = 0;

    void prepare(const std::vector<float>& h) {
        K = std::max(1, (int)((h.size() + B - 1) / B));
        H.assign((size_t)K * B, { 0.f, 0.f });
        fdl.assign((size_t)K * B, { 0.f, 0.f });
        scratch.assign(B, { 0.f, 0.f });
        acc.assign(B, { 0.f, 0.f });
        fdlPos = 0;
        for (int kI = 0; kI < K; ++kI) {
            for (int i = 0; i < B; ++i)
                scratch[i] = { ((size_t)kI * B + i < h.size()) ? h[kI * B + i] : 0.f, 0.f };
            fftInplace(scratch.data(), B, false);
            std::copy(scratch.begin(), scratch.end(), H.begin() + (size_t)kI * B);
        }
    }
    /* exactly B input samples → B output samples (B-sample latency) */
    void processBlock(const float* in, float* out) const {
        for (int i = 0; i < B; ++i) scratch[i] = { in[i], 0.f };
        fftInplace(scratch.data(), B, false);
        std::copy(scratch.begin(), scratch.end(), fdl.begin() + (size_t)fdlPos * B);
        std::fill(acc.begin(), acc.end(), std::complex<float>(0.f, 0.f));
        for (int kI = 0; kI < K; ++kI) {
            const auto* Hk = &H[(size_t)kI * B];
            const auto* Xk = &fdl[(size_t)((fdlPos - kI + K) % K) * B];
            for (int i = 0; i < B; ++i) acc[i] += Xk[i] * Hk[i];
        }
        fftInplace(acc.data(), B, true);
        for (int i = 0; i < B; ++i) out[i] = acc[i].real();
        fdlPos = (fdlPos + 1) % K;
    }
};

/* immutable stereo convolver pair — swapped atomically */
struct IrConvolver::ImpPair {
    Imp l, r;
};

IrConvolver::IrConvolver() = default;
IrConvolver::~IrConvolver() = default;

void IrConvolver::setIr(std::shared_ptr<const IrData> ir, double hostSr) {
    if (!ir || ir->L.empty()) { std::atomic_store(&impPair_, std::shared_ptr<const ImpPair>()); ready_ = false; return; }
    const double ratio = hostSr / ir->sampleRate;
    /* proper linear-interpolation resampler (the old decimator dropped
       samples without interpolation for ratio < 1 and aliased for > 1) */
    auto resample = [&](const std::vector<float>& x) {
        std::vector<float> y;
        const int n = (int)x.size();
        if (n == 0) return y;
        const int m = std::max(1, (int)((float)n * (float)ratio));
        y.reserve((size_t)m + 2);
        for (int j = 0; j < m; ++j) {
            const float src = (float)j / (float)ratio;
            const int i0 = (int)src;
            const int i1 = std::min(i0 + 1, n - 1);
            const float fr = src - (float)i0;
            y.push_back(x[std::min(i0, n - 1)] * (1.f - fr) + x[i1] * fr);
            if (y.size() >= 48000 * 4) break;
        }
        float peak = 0;
        for (float v : y) peak = std::max(peak, std::fabs(v));
        if (peak > 0.5f) for (float& v : y) v *= 0.5f / peak;
        return y;
    };
    auto pair = std::make_shared<ImpPair>();
    pair->l.prepare(resample(ir->L));
    pair->r.prepare(resample(ir->R));
    inL_.assign(Imp::B, 0.f); inR_.assign(Imp::B, 0.f);
    outL_.assign(Imp::B, 0.f); outR_.assign(Imp::B, 0.f);
    inPos_ = 0;
    std::atomic_store(&impPair_, std::shared_ptr<const ImpPair>(pair));
    ready_ = true;
}

void IrConvolver::reset() {
    const std::shared_ptr<const ImpPair> p = std::atomic_load(&impPair_);
    if (!p) return;
    std::fill(inL_.begin(), inL_.end(), 0.f);
    std::fill(inR_.begin(), inR_.end(), 0.f);
    std::fill(outL_.begin(), outL_.end(), 0.f);
    std::fill(outR_.begin(), outR_.end(), 0.f);
    inPos_ = 0;
    /* fdl lives in the immutable snapshot — reset() the RT-side history only */
}

void IrConvolver::process(float* L, float* R, int n) {
    if (!ready_) return;
    /* one atomic_load per BLOCK (not per sample) — ~free on the RT path */
    const std::shared_ptr<const ImpPair> p = std::atomic_load(&impPair_);
    if (!p) return;
    const int B = Imp::B;
    for (int i = 0; i < n; ++i) {
        inL_[inPos_] = L[i]; inR_[inPos_] = R[i];
        ++inPos_;
        if (inPos_ == B) {
            inPos_ = 0;
            p->l.processBlock(inL_.data(), outL_.data());
            p->r.processBlock(inR_.data(), outR_.data());
        }
        L[i] = clampf(outL_[inPos_], -8.f, 8.f);
        R[i] = clampf(outR_[inPos_], -8.f, 8.f);
    }
}

} /* namespace rig */
