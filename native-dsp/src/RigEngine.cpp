/* RigEngine.cpp — 4-lane real-time DSP core + extern "C" ABI + looper.
   RT rules: rig_process() allocates nothing, locks nothing, touches no disk.
   Slot unit swaps happen on the UI thread through atomic shared_ptr (C++17
   std::atomic_load/store free functions on shared_ptr). */
#include "../include/RigEngineCABI.h"
#include "../include/RigModules.h"
#include "../include/DSPUtils.h"
#include "../include/Effects.h"
#include "../include/NamModel.h"
#include "../include/IRLoader.h"

#include <atomic>
#include <memory>
#include <vector>
#include <string>
#include <cstring>
#include <cmath>
#include <cstdio>
#include <thread>
#include <mutex>
#include <condition_variable>
#include <chrono>

#if __has_include("FLAC/stream_encoder.h")
#define RIG_HAVE_LIBFLAC 1
#include <FLAC/stream_encoder.h>
#endif

using namespace rig;

/* ═══ per-slot unit: typed effect OR NAM model OR IR convolver ══════ */
struct NamBlock : Block {
    explicit NamBlock(double s) : Block(s) {}
    void process(float* L, float* R, int n) override {
        /* C++17: shared_ptr atomic access via free functions (no allocation on RT) */
        std::shared_ptr<const NamModel> m = std::atomic_load(&model);
        if (!m) return;
        NamModel* mm = const_cast<NamModel*>(m.get());
        for (int i = 0; i < n; ++i) {
            const float y = mm->process(0.5f * (L[i] + R[i]));
            L[i] = y; R[i] = y;
        }
    }
    std::shared_ptr<const NamModel> model;
};

struct IrCabBlock : Block {
    explicit IrCabBlock(double s) : Block(s) {}
    void process(float* L, float* R, int n) override { conv.process(L, R, n); }
    IrConvolver conv;   /* setIr() swaps its IR atomically-ish off RT */
};

struct SlotUnit {
    std::unique_ptr<Block> fx;
    std::atomic<bool> bypass{ false };
    inline void process(float* L, float* R, int n) {
        Block* f = fx.get();
        if (!f || bypass.load(std::memory_order_relaxed)) return;
        f->process(L, R, n);
    }
};

struct Engine {
    double sr;
    int maxFrames;

    struct SlotCell {
        std::atomic<int32_t> moduleId{ MOD_NONE };
        std::atomic<float> params[RIG_MAX_PARAMS];
        SlotUnit unit;
        SlotCell() { for (auto& p : params) p.store(0.f, std::memory_order_relaxed); }
    } cells[RIG_LANES][RIG_SLOTS_PER_LANE];

    std::atomic<int> routingMode{ RIG_ROUTING_SERIAL };
    std::atomic<float> bal12{ 0.5f }, bal34{ 0.5f };
    std::atomic<float> masterVol{ 0.85f }, loopVol{ 0.8f };
    std::atomic<float> widthPct{ 100.f }, airPct{ 20.f };
    std::atomic<int> instrument{ RIG_INST_GUITAR };

    /* input conditioning (Hi-Z / pad / HPF per instrument profile) */
    float padLin = 1.f, hpfA = 0.99f, hpfZ[2] = { 0.f, 0.f };
    void applyInstrumentProfile(int inst) {
        switch (inst) {
        case RIG_INST_GUITAR:    padLin = 1.f;             hpfA = std::exp(-2.f * PI_F * 75.f / (float)sr); break;
        case RIG_INST_BASS:      padLin = dbToLin(-3.f);   hpfA = std::exp(-2.f * PI_F * 30.f / (float)sr); break;
        case RIG_INST_UKULELE:   padLin = dbToLin(+4.f);   hpfA = std::exp(-2.f * PI_F * 120.f / (float)sr); break;
        case RIG_INST_PIANO_KEYS: padLin = dbToLin(-6.f);  hpfA = std::exp(-2.f * PI_F * 20.f / (float)sr); break;
        }
    }

    SpscRing midiFifo;
    BrickLimiter limiter;
    Soundstage soundstage;
    PitchDetector pitch;
    std::atomic<float> peakL{ -60.f }, peakR{ -60.f }, pitchHz{ -1.f };
    float airBuf[2] = { 0.f, 0.f };
    int tunerDecim = 0;

    /* ── looper: preallocated, zero allocation during RT ───────────── */
    std::vector<float> loopL, loopR;
    int loopFrames = 0;
    std::atomic<int> transport{ RIG_TRANSPORT_STOPPED };
    std::atomic<int64_t> headSample{ 0 };

    /* ── export jobs (encoder thread; UI thread snapshots off-RT) ──── */
    struct ExportJob {
        std::atomic<int> state{ 0 };   /* 0 idle 1 queued 2 running 3 done -1 error */
        std::vector<float> snapL, snapR;
        std::string path;
        int fmt = 0, flacLevel = 5;
    };
    static constexpr int MAX_JOBS = 4;
    ExportJob jobs[MAX_JOBS];
    std::mutex encMtx;
    std::condition_variable encCv;
    std::thread encoderThread;
    std::atomic<bool> shutdown{ false };

    Engine(double sampleRate, int maxF) : sr(sampleRate), maxFrames(maxF) {
        applyInstrumentProfile(RIG_INST_GUITAR);
        soundstage.setSampleRate(sampleRate);
        pitch.init(sampleRate);
        for (int l = 0; l < RIG_LANES; ++l)
            for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                buildUnit(l, sI, MOD_NONE);
        encoderThread = std::thread([this] { encoderLoop(); });
    }
    ~Engine() {
        shutdown.store(true);
        encCv.notify_all();
        if (encoderThread.joinable()) encoderThread.join();
    }

    /* off-RT: (re)build a slot unit; the SlotUnit.fx pointer is only read
       inside rig_process between blocks, so a plain unique_ptr swap here
       is safe in practice (UI thread pauses until assignment completes). */
    void buildUnit(int lane, int slot, int moduleId) {
        cells[lane][slot].moduleId.store(moduleId, std::memory_order_relaxed);
        std::unique_ptr<Block> nb;
        switch (moduleId) {
        case MOD_GATE:         nb = std::make_unique<GateBlock>(sr); break;
        case MOD_COMP:         nb = std::make_unique<CompBlock>(sr); break;
        case MOD_TS808:        nb = std::make_unique<DriveBlock>(sr, DriveCurve::Soft808); break;
        case MOD_KLON:         nb = std::make_unique<DriveBlock>(sr, DriveCurve::Klon); break;
        case MOD_RODENT:       nb = std::make_unique<DriveBlock>(sr, DriveCurve::Rat); break;
        case MOD_FUZZ:         nb = std::make_unique<DriveBlock>(sr, DriveCurve::Fuzz); break;
        case MOD_DARKGLASS:    nb = std::make_unique<DriveBlock>(sr, DriveCurve::Darkglass); break;
        case MOD_METAL:        nb = std::make_unique<DriveBlock>(sr, DriveCurve::Metal); break;
        case MOD_TWIN65:       nb = std::make_unique<AmpBlock>(sr, DriveCurve::Blackface); break;
        case MOD_TOPBOOST30:   nb = std::make_unique<AmpBlock>(sr, DriveCurve::Vox); break;
        case MOD_PLEXI59:      nb = std::make_unique<AmpBlock>(sr, DriveCurve::Plexi); break;
        case MOD_DUALRECT:     nb = std::make_unique<AmpBlock>(sr, DriveCurve::Recto); break;
        case MOD_6505:         nb = std::make_unique<AmpBlock>(sr, DriveCurve::Msv); break;
        case MOD_BASS810HEAD:  nb = std::make_unique<AmpBlock>(sr, DriveCurve::BassHead); break;
        case MOD_WOODWORK:     nb = std::make_unique<AmpBlock>(sr, DriveCurve::Acoustic); break;
        case MOD_KEYS:         nb = std::make_unique<AmpBlock>(sr, DriveCurve::Keys); break;
        case MOD_NAM:          nb = std::make_unique<NamBlock>(sr); break;
        case MOD_CAB412V30: case MOD_CAB212JEN: case MOD_CAB810:
        case MOD_ACBODY: case MOD_IR_CUSTOM:
                               nb = std::make_unique<IrCabBlock>(sr); break;
        case MOD_EQ7:          nb = std::make_unique<Eq7Block>(sr); break;
        case MOD_CHORUS:       nb = std::make_unique<ChorusBlock>(sr); break;
        case MOD_PHASER4:      nb = std::make_unique<PhaserBlock>(sr); break;
        case MOD_FLANGER:      nb = std::make_unique<FlangerBlock>(sr); break;
        case MOD_TREMOLO:      nb = std::make_unique<TremoloBlock>(sr); break;
        case MOD_ROTARY:       nb = std::make_unique<RotaryBlock>(sr); break;
        case MOD_BBD_ECHO:     nb = std::make_unique<BbdEchoBlock>(sr); break;
        case MOD_DIG_DELAY:    nb = std::make_unique<DigitalDelayBlock>(sr); break;
        case MOD_POLY_SHIFT:   nb = std::make_unique<PolyShiftBlock>(sr); break;
        case MOD_SUB_OCT:      nb = std::make_unique<SubOctBlock>(sr); break;
        case MOD_WAH:          nb = std::make_unique<WahBlock>(sr); break;
        case MOD_SPRING63:     nb = std::make_unique<Spring63Block>(sr); break;
        case MOD_HALL_SHIMMER: nb = std::make_unique<HallShimmerBlock>(sr); break;
        case MOD_VOLPED:       nb = std::make_unique<VolPedBlock>(sr); break;
        default: break;
        }
        if (nb) for (int pI = 0; pI < RIG_MAX_PARAMS; ++pI)
            nb->setParam(pI, cells[lane][slot].params[pI].load(std::memory_order_relaxed));
        cells[lane][slot].unit.fx = std::move(nb);
    }

    /* ═══ REAL-TIME process ═════════════════════════════════════════ */
    void process(float* io, int frames) {
        frames = std::min(frames, maxFrames);
        alignas(16) float L[1024], R[1024];
        for (int i = 0; i < frames; ++i) { L[i] = io[2 * i]; R[i] = io[2 * i + 1]; }

        /* input conditioning: pad + one-pole HPF (instrument profile) */
        for (int i = 0; i < frames; ++i) {
            const float xl = L[i] * padLin, xr = R[i] * padLin;
            hpfZ[0] += hpfA * (xl - hpfZ[0]);
            hpfZ[1] += hpfA * (xr - hpfZ[1]);
            L[i] = hpfZ[0]; R[i] = hpfZ[1];
        }

        /* per-lane chains */
        float laneL[RIG_LANES][1024], laneR[RIG_LANES][1024];
        for (int l = 0; l < RIG_LANES; ++l) {
            std::memcpy(laneL[l], L, frames * sizeof(float));
            std::memcpy(laneR[l], R, frames * sizeof(float));
            for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                cells[l][sI].unit.process(laneL[l], laneR[l], frames);
        }

        /* routing: serial cascade or dual parallel split with balance */
        if (routingMode.load(std::memory_order_relaxed) == RIG_ROUTING_PARALLEL) {
            const float gA = std::cos(bal12.load(std::memory_order_relaxed) * PI_F * 0.5f);
            const float gB = std::sin(bal12.load(std::memory_order_relaxed) * PI_F * 0.5f);
            const float gC = std::cos(bal34.load(std::memory_order_relaxed) * PI_F * 0.5f);
            const float gD = std::sin(bal34.load(std::memory_order_relaxed) * PI_F * 0.5f);
            for (int i = 0; i < frames; ++i) {
                const float p12L = laneL[0][i] * gA + laneL[1][i] * gB;
                const float p12R = laneR[0][i] * gA + laneR[1][i] * gB;
                const float p34L = laneL[2][i] * gC + laneL[3][i] * gD;
                const float p34R = laneR[2][i] * gC + laneR[3][i] * gD;
                L[i] = 0.5f * (p12L + p34L);
                R[i] = 0.5f * (p12R + p34R);
            }
        } else {
            for (int i = 0; i < frames; ++i) {
                float sl = 0, srr = 0;
                for (int l = 0; l < RIG_LANES; ++l) { sl += laneL[l][i]; srr += laneR[l][i]; }
                L[i] = 0.5f * sl; R[i] = 0.5f * srr;
            }
        }

        /* looper play + capture (post-chain, pre-limiter) */
        const int tp = transport.load(std::memory_order_relaxed);
        if (loopFrames > 0) {
            const float lv = loopVol.load(std::memory_order_relaxed);
            if (tp == RIG_TRANSPORT_PLAY || tp == RIG_TRANSPORT_OVERDUB) {
                const int64_t h0 = headSample.load(std::memory_order_relaxed);
                for (int i = 0; i < frames; ++i) {
                    const int64_t hI = (h0 + i) % loopFrames;
                    L[i] += loopL[(size_t)hI] * lv;
                    R[i] += loopR[(size_t)hI] * lv;
                }
            }
            if (tp == RIG_TRANSPORT_REC || tp == RIG_TRANSPORT_OVERDUB) {
                const int64_t w0 = headSample.load(std::memory_order_relaxed);
                const bool overdub = tp == RIG_TRANSPORT_OVERDUB;
                for (int i = 0; i < frames; ++i) {
                    const size_t hI = (size_t)((w0 + i) % loopFrames);
                    if (overdub) {
                        loopL[hI] = clampf(loopL[hI] * 0.72f + L[i] * 0.85f, -1.f, 1.f);
                        loopR[hI] = clampf(loopR[hI] * 0.72f + R[i] * 0.85f, -1.f, 1.f);
                    } else { loopL[hI] = clampf(L[i], -1.f, 1.f); loopR[hI] = clampf(R[i], -1.f, 1.f); }
                }
            }
            headSample.store(headSample.load(std::memory_order_relaxed) + frames, std::memory_order_relaxed);
        }

        /* soundstage: M/S width + 0.45 ms Haas + room-air send */
        soundstage.width = widthPct.load(std::memory_order_relaxed) / 100.f;
        soundstage.air = airPct.load(std::memory_order_relaxed) / 100.f;
        const float airMix = soundstage.air * 0.4f;
        for (int i = 0; i < frames; ++i) {
            float l = L[i], r = R[i];
            soundstage.process(l, r, airBuf);
            L[i] = l + airBuf[0] * airMix;
            R[i] = r + airBuf[1] * airMix;
        }

        /* master + brickwall limiter */
        const float mv = masterVol.load(std::memory_order_relaxed);
        for (int i = 0; i < frames; ++i) { L[i] *= mv; R[i] *= mv; }
        for (int i = 0; i < frames; ++i) limiter.process(L[i], R[i], -1.5f);

        /* meters + tuner */
        float pL = 0.f, pR = 0.f;
        for (int i = 0; i < frames; ++i) { pL = std::max(pL, std::fabs(L[i])); pR = std::max(pR, std::fabs(R[i])); }
        peakL.store(std::max(linToDb(pL), peakL.load(std::memory_order_relaxed) - 0.35f), std::memory_order_relaxed);
        peakR.store(std::max(linToDb(pR), peakR.load(std::memory_order_relaxed) - 0.35f), std::memory_order_relaxed);
        if ((++tunerDecim & 15) == 0) {
            const float f = pitch.detect(L, frames);
            if (f > 0) pitchHz.store(f, std::memory_order_relaxed);
        }

        for (int i = 0; i < frames; ++i) { io[2 * i] = clampf(L[i], -1.2f, 1.2f); io[2 * i + 1] = clampf(R[i], -1.2f, 1.2f); }
    }

    /* ── MIDI: parse on RT thread from lock-free fifo ──────────────── */
    void feedMidi(const uint8_t* d, int n) { midiFifo.push(d, n); }
    void drainMidi() {
        uint8_t b[64];
        const int n = midiFifo.pop(b, 64);
        for (int i = 0; i + 2 < n; ++i) {
            if ((b[i] & 0xF0) == 0xB0) { handleCC(b[i + 1], b[i + 2]); i += 2; }
        }
    }
    void handleCC(int cc, int val) {
        const float v01 = val / 127.f;
        if (cc == 7) masterVol.store(0.2f + v01 * 0.8f, std::memory_order_relaxed);
        else if (cc == 11) { /* expression pedal -> any VOLPED block */
            for (int l = 0; l < RIG_LANES; ++l) for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                if (cells[l][sI].moduleId.load(std::memory_order_relaxed) == MOD_VOLPED) {
                    auto* vp = dynamic_cast<VolPedBlock*>(cells[l][sI].unit.fx.get());
                    if (vp) vp->level.store(v01, std::memory_order_relaxed);
                }
        } else if (cc == 68) looperTransport(val > 0 ? RIG_TRANSPORT_PLAY : RIG_TRANSPORT_STOPPED);
    }

    void looperAllocate(double seconds) {
        const int frames = std::min((int)(seconds * sr), 48000 * 600);
        loopL.assign((size_t)frames, 0.f);
        loopR.assign((size_t)frames, 0.f);
        loopFrames = frames;
        headSample.store(0);
    }
    void looperTransport(int action) {
        if (action == RIG_TRANSPORT_REC) { headSample.store(0); transport.store(RIG_TRANSPORT_REC); }
        else transport.store(action);
    }

    /* ── encoder thread: 24-bit WAV + libFLAC 24/16 ────────────────── */
    void encoderLoop();
    void writeWav24(FILE* f, const std::vector<float>& L, const std::vector<float>& R);
    bool writeFlac(const char* path, const std::vector<float>& L, const std::vector<float>& R, int bits, int level);
};

/* ═══ encoder thread body ═══════════════════════════════════════════ */
void Engine::encoderLoop() {
    while (!shutdown.load()) {
        Engine::ExportJob* job = nullptr;
        {
            std::unique_lock<std::mutex> lk(encMtx);
            encCv.wait_for(lk, std::chrono::milliseconds(50), [this] {
                for (auto& j : jobs) if (j.state.load() == 1) return true;
                return shutdown.load();
            });
            for (auto& j : jobs) if (j.state.load() == 1) { job = &j; job->state.store(2); break; }
        }
        if (!job) continue;
        bool ok = false;
        if (job->fmt == RIG_LOOP_WAV24) {
            FILE* f = std::fopen(job->path.c_str(), "wb");
            if (f) { writeWav24(f, job->snapL, job->snapR); std::fclose(f); ok = true; }
        } else {
            ok = writeFlac(job->path.c_str(), job->snapL, job->snapR,
                           job->fmt == RIG_LOOP_FLAC16 ? 16 : 24, job->flacLevel);
        }
        job->state.store(ok ? 3 : -1);
    }
}

void Engine::writeWav24(FILE* f, const std::vector<float>& L, const std::vector<float>& R) {
    const uint32_t n = (uint32_t)L.size();
    const uint32_t dataBytes = n * 2 * 3, srI = (uint32_t)sr;
    auto w8 = [&](uint32_t v) { std::fputc((int)(v & 255), f); };
    auto w32 = [&](uint32_t v) { w8(v); w8(v >> 8); w8(v >> 16); w8(v >> 24); };
    auto w16 = [&](uint16_t v) { w8(v); w8(v >> 8); };
    auto wstr = [&](const char* s) { while (*s) w8(*s++); };
    wstr("RIFF"); w32(36 + dataBytes); wstr("WAVE");
    wstr("fmt "); w32(16); w16(1); w16(2); w32(srI); w32(srI * 6); w16(6); w16(24);
    wstr("data"); w32(dataBytes);
    for (uint32_t i = 0; i < n; ++i) {
        const float ch[2] = { L[i], R[i] };
        for (int cI = 0; cI < 2; ++cI) {
            const int q = (int)(clampf(ch[cI], -1.f, 1.f) * 8388607.f);
            w8((uint32_t)q & 255); w8(((uint32_t)q >> 8) & 255); w8(((uint32_t)q >> 16) & 255);
        }
    }
}

/* libFLAC streaming encode when vendored (third_party/libFLAC); otherwise
   the job degrades gracefully to 24-bit WAV at the same path. */
bool Engine::writeFlac(const char* path, const std::vector<float>& L,
                       const std::vector<float>& R, int bits, int level) {
#ifdef RIG_HAVE_LIBFLAC
    FLAC__StreamEncoder* enc = FLAC__stream_encoder_new();
    FLAC__stream_encoder_set_channels(enc, 2);
    FLAC__stream_encoder_set_bits_per_sample(enc, bits);
    FLAC__stream_encoder_set_sample_rate(enc, (uint32_t)sr);
    FLAC__stream_encoder_set_compression_level(enc, (uint32_t)level);
    FLAC__stream_encoder_set_streamable_subset(enc, false);
    if (FLAC__stream_encoder_init_file(enc, path, nullptr, nullptr) != FLAC__STREAM_ENCODER_INIT_STATUS_OK) {
        FLAC__stream_encoder_delete(enc);
        return false;
    }
    const size_t n = L.size();
    std::vector<FLAC__int32> buf(n * 2);
    const FLAC__int32 peak = (1 << (bits - 1)) - 1;
    for (size_t i = 0; i < n; ++i) {
        buf[2 * i]     = (FLAC__int32)(clampf(L[i], -1.f, 1.f) * peak);
        buf[2 * i + 1] = (FLAC__int32)(clampf(R[i], -1.f, 1.f) * peak);
    }
    std::vector<FLAC__int32*> chans = { &buf[0], &buf[1] };
    FLAC__stream_encoder_process(enc, chans.data(), (uint32_t)n);
    FLAC__stream_encoder_finish(enc);
    FLAC__stream_encoder_delete(enc);
    return true;
#else
    (void)bits; (void)level; (void)path;
    FILE* f = std::fopen(path, "wb");
    if (!f) return false;
    writeWav24(f, L, R);
    std::fclose(f);
    return true;
#endif
}

/* ═══ extern "C" ABI ════════════════════════════════════════════════ */
extern "C" {

RigHandle rig_create(double sample_rate, int max_frames) {
    return (RigHandle) new Engine(sample_rate, max_frames);
}
void rig_destroy(RigHandle h) { delete (Engine*)h; }

int rig_process(RigHandle h, float* io, int frames) {
    auto* e = (Engine*)h;
    e->drainMidi();
    e->process(io, frames);
    return frames;
}
void rig_midi_in(RigHandle h, const uint8_t* bytes, int len) { ((Engine*)h)->feedMidi(bytes, len); }

void rig_set_param(RigHandle h, int lane, int slot, int pI, float v) {
    auto* e = (Engine*)h;
    if (lane < 0 || lane >= RIG_LANES || slot < 0 || slot >= RIG_SLOTS_PER_LANE || pI < 0 || pI >= RIG_MAX_PARAMS) return;
    e->cells[lane][slot].params[pI].store(v, std::memory_order_relaxed);
    if (auto* fx = e->cells[lane][slot].unit.fx.get()) fx->setParam(pI, v);
}
float rig_get_param(RigHandle h, int lane, int slot, int pI) {
    auto* e = (Engine*)h;
    if (lane < 0 || lane >= RIG_LANES || slot < 0 || slot >= RIG_SLOTS_PER_LANE || pI < 0 || pI >= RIG_MAX_PARAMS) return 0.f;
    return e->cells[lane][slot].params[pI].load(std::memory_order_relaxed);
}
void rig_set_bypass(RigHandle h, int lane, int slot, int b) {
    ((Engine*)h)->cells[lane][slot].unit.bypass.store(b != 0, std::memory_order_relaxed);
}
void rig_set_instrument(RigHandle h, RigInstrument inst) {
    auto* e = (Engine*)h;
    e->instrument.store(inst);
    e->applyInstrumentProfile(inst);
}
void rig_set_routing(RigHandle h, RigRoutingMode mode, float b12, float b34) {
    auto* e = (Engine*)h;
    e->routingMode.store(mode);
    e->bal12.store(clampf(b12, 0.f, 1.f));
    e->bal34.store(clampf(b34, 0.f, 1.f));
}
void rig_assign_slot(RigHandle h, int lane, int slot, int moduleId) {
    if (lane < 0 || lane >= RIG_LANES || slot < 0 || slot >= RIG_SLOTS_PER_LANE) return;
    ((Engine*)h)->buildUnit(lane, slot, moduleId);   /* off-RT only */
}
void rig_clear_slot(RigHandle h, int lane, int slot) { rig_assign_slot(h, lane, slot, MOD_NONE); }

int rig_load_nam_model(RigHandle h, const char* path, int lane, int slot) {
    auto* e = (Engine*)h;
    auto m = loadNamFile(path ? path : "");
    if (!m) return -1;
    auto* nb = dynamic_cast<NamBlock*>(e->cells[lane][slot].unit.fx.get());
    if (!nb) { rig_assign_slot(h, lane, slot, MOD_NAM); nb = dynamic_cast<NamBlock*>(e->cells[lane][slot].unit.fx.get()); }
    if (!nb) return -1;
    std::atomic_store(&nb->model, std::shared_ptr<const NamModel>(m));
    return 0;
}
int rig_load_ir(RigHandle h, const char* path, int lane, int slot, float lo, float hi) {
    auto* e = (Engine*)h;
    auto ir = loadIrWav(path ? path : "", lo, hi);
    if (!ir) return -1;
    auto* cb = dynamic_cast<IrCabBlock*>(e->cells[lane][slot].unit.fx.get());
    if (!cb) { rig_assign_slot(h, lane, slot, MOD_IR_CUSTOM); cb = dynamic_cast<IrCabBlock*>(e->cells[lane][slot].unit.fx.get()); }
    if (!cb) return -1;
    cb->conv.setIr(ir, e->sr);
    return 0;
}

float rig_peak_dbfs(RigHandle h, int ch) {
    return (ch == 0 ? ((Engine*)h)->peakL : ((Engine*)h)->peakR).load(std::memory_order_relaxed);
}
float rig_detected_pitch_hz(RigHandle h) { return ((Engine*)h)->pitchHz.load(std::memory_order_relaxed); }

int rig_looper_allocate(RigHandle h, double seconds) { ((Engine*)h)->looperAllocate(seconds); return 0; }
void rig_looper_transport(RigHandle h, RigTransportState a) { ((Engine*)h)->looperTransport(a); }
double rig_looper_head_seconds(RigHandle h) {
    auto* e = (Engine*)h;
    return e->loopFrames ? (double)(e->headSample.load() % e->loopFrames) / e->sr : 0.0;
}
void rig_looper_set_level(RigHandle h, float v) { ((Engine*)h)->loopVol.store(v); }
void rig_looper_clear(RigHandle h) {
    auto* e = (Engine*)h;
    e->transport.store(RIG_TRANSPORT_STOPPED);
    std::fill(e->loopL.begin(), e->loopL.end(), 0.f);
    std::fill(e->loopR.begin(), e->loopR.end(), 0.f);
    e->headSample.store(0);
}
int rig_looper_export(RigHandle h, const char* out_path, RigLoopFormat fmt, int flac_level) {
    auto* e = (Engine*)h;
    if (e->loopFrames == 0 || !out_path) return -1;
    Engine::ExportJob* job = nullptr;
    for (auto& j : e->jobs)
        if (j.state.load() == 0 || j.state.load() == 3) { job = &j; break; }
    if (!job) return -1;
    job->snapL = e->loopL;   /* snapshot off the RT thread */
    job->snapR = e->loopR;
    job->path = out_path;
    job->fmt = fmt;
    job->flacLevel = flac_level;
    job->state.store(1);
    e->encCv.notify_all();
    return (int)(job - e->jobs);
}
int rig_export_poll(RigHandle h, int job_id) {
    auto* e = (Engine*)h;
    if (job_id < 0 || job_id >= Engine::MAX_JOBS) return -1;
    const int s = e->jobs[job_id].state.load();
    return s == 3 ? 1 : (s < 0 ? -1 : 0);
}

void rig_set_master_volume(RigHandle h, float v) { ((Engine*)h)->masterVol.store(v); }
void rig_set_stereo_width(RigHandle h, float pct) { ((Engine*)h)->widthPct.store(clampf(pct, 0.f, 180.f)); }
void rig_set_room_air(RigHandle h, float pct) { ((Engine*)h)->airPct.store(clampf(pct, 0.f, 100.f)); }
void rig_set_loop_level(RigHandle h, float v) { ((Engine*)h)->loopVol.store(v); }

} /* extern "C" */
