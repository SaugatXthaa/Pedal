/* IRLoader.cpp — 24-bit WAV IR parse + partitioned FFT convolution (RT-safe). */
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

}

std::shared_ptr<const IrData> loadIrWav(const std::string& path, float lowCutHz, float highCutHz) {
    std::ifstream f(path, std::ios::binary);
    if (!f.good()) return nullptr;
    uint8_t hdr[44];
    f.read((char*)hdr, 44);
    if (std::memcmp(hdr, "RIFF", 4) != 0 || std::memcmp(hdr + 8, "WAVE", 4) != 0) return nullptr;
    const uint16_t fmt = rd16(hdr + 20);
    const uint16_t ch = rd16(hdr + 22);
    const uint32_t sr = rd32(hdr + 24);
    const uint16_t bits = rd16(hdr + 34);
    auto out = std::make_shared<IrData>();
    out->sampleRate = sr;
    if (fmt != 1 && fmt != 3) return nullptr;

    if (bits == 24) {
        f.seekg(0, std::ios::end);
        const long total = (long)f.tellg() - 44;
        f.seekg(44);
        const int frames = (int)(total / (ch * 3));
        out->L.resize(frames); out->R.resize(frames);
        std::vector<uint8_t> buf((size_t)frames * ch * 3);
        f.read((char*)buf.data(), (std::streamsize)buf.size());
        for (int i = 0; i < frames; ++i) {
            for (int c = 0; c < ch; ++c) {
                const uint8_t* p = &buf[(size_t)i * ch * 3 + c * 3];
                int32_t v = p[0] | (p[1] << 8) | (p[2] << 16);
                if (v & 0x800000) v -= 0x1000000;
                const float s = v / 8388608.f;
                if (c == 0) out->L[i] = s; else out->R[i] = s;
            }
        }
    } else if (bits == 16) {
        f.seekg(0, std::ios::end);
        const long total = (long)f.tellg() - 44;
        f.seekg(44);
        const int frames = (int)(total / (ch * 2));
        out->L.resize(frames); out->R.resize(frames);
        std::vector<uint8_t> buf((size_t)frames * ch * 2);
        f.read((char*)buf.data(), (std::streamsize)buf.size());
        for (int i = 0; i < frames; ++i) {
            for (int c = 0; c < ch; ++c) {
                const uint8_t* p = &buf[(size_t)i * ch * 2 + c * 2];
                int16_t v = (int16_t)(p[0] | (p[1] << 8));
                const float s = v / 32768.f;
                if (c == 0) out->L[i] = s; else out->R[i] = s;
            }
        }
    } else return nullptr;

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
    std::vector<std::complex<float>> H, fdl;   /* K*B bins */
    std::vector<std::complex<float>> scratch, acc;
    int fdlPos = 0;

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
    void processBlock(const float* in, float* out) {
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

IrConvolver::IrConvolver() = default;
IrConvolver::~IrConvolver() = default;

void IrConvolver::setIr(std::shared_ptr<const IrData> ir, double hostSr) {
    ir_ = ir;
    if (!ir || ir->L.empty()) { ready_ = false; return; }
    const double ratio = hostSr / ir->sampleRate;
    auto resample = [&](const std::vector<float>& x) {
        std::vector<float> y;
        const int n = (int)x.size();
        y.reserve((size_t)(n * ratio) + 2);
        float pos = 0;
        for (int i = 0; i < n; ++i) {
            pos += (float)ratio;
            if (pos >= 1.f) { pos -= 1.f; y.push_back(x[i]); }
            if (y.size() >= 48000 * 4) break;
        }
        float peak = 0;
        for (float v : y) peak = std::max(peak, std::fabs(v));
        if (peak > 0.5f) for (float& v : y) v *= 0.5f / peak;
        return y;
    };
    impL_.reset(new Imp()); impR_.reset(new Imp());
    impL_->prepare(resample(ir->L));
    impR_->prepare(resample(ir->R));
    inL_.assign(Imp::B, 0.f); inR_.assign(Imp::B, 0.f);
    outL_.assign(Imp::B, 0.f); outR_.assign(Imp::B, 0.f);
    inPos_ = 0;
    ready_ = true;
}

void IrConvolver::reset() {
    if (ready_) {
        std::fill(inL_.begin(), inL_.end(), 0.f);
        std::fill(inR_.begin(), inR_.end(), 0.f);
        std::fill(outL_.begin(), outL_.end(), 0.f);
        std::fill(outR_.begin(), outR_.end(), 0.f);
        if (impL_) { impL_->fdlPos = 0; std::fill(impL_->fdl.begin(), impL_->fdl.end(), std::complex<float>(0.f, 0.f)); }
        if (impR_) { impR_->fdlPos = 0; std::fill(impR_->fdl.begin(), impR_->fdl.end(), std::complex<float>(0.f, 0.f)); }
        inPos_ = 0;
    }
}

void IrConvolver::process(float* L, float* R, int n) {
    if (!ready_) return;
    const int B = Imp::B;
    for (int i = 0; i < n; ++i) {
        inL_[inPos_] = L[i]; inR_[inPos_] = R[i];
        ++inPos_;
        if (inPos_ == B) {
            inPos_ = 0;
            impL_->processBlock(inL_.data(), outL_.data());
            impR_->processBlock(inR_.data(), outR_.data());
        }
        L[i] = clampf(outL_[inPos_], -8.f, 8.f);
        R[i] = clampf(outR_[inPos_], -8.f, 8.f);
    }
}

} /* namespace rig */
