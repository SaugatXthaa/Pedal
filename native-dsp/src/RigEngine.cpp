/* RigEngine.cpp — 4-lane real-time DSP core + extern "C" ABI + looper.
   RT rules: rig_process() allocates nothing, locks nothing, touches no disk.
   Slot unit swaps happen on the UI thread through atomic shared_ptr (C++17
   std::atomic_load/store free functions on shared_ptr). */
#include <algorithm>
#include "../include/RigEngineCABI.h"
#include "../include/RigModules.h"
#include "../include/RigCatalogTable.h"
#include "../include/RigCatalogTable.h"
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
        const float inG = dbToLin(inDb.load(std::memory_order_relaxed));
        const float outG = dbToLin(outDb.load(std::memory_order_relaxed));
        const float ch = charPct.load(std::memory_order_relaxed);   /* 0..100 */
        const float tilt = (ch - 50.f) / 50.f;                      /* -1 dark .. +1 bright */
        for (int i = 0; i < n; ++i) {
            float x = 0.5f * (L[i] + R[i]) * inG;
            /* character tilt around the model: dark = LP blend, bright = HP lift */
            lpZ += 0.32f * (x - lpZ);
            x = tilt < 0.f ? (x + (lpZ - x) * -tilt) : (x + (x - lpZ) * tilt * 0.6f);
            const float y = mm->process(x);
            L[i] = y * outG; R[i] = y * outG;
        }
    }
    void setParam(int i, float v) override {
        if (i == 0) inDb.store(clampf(v, -12.f, 12.f), std::memory_order_relaxed);
        else if (i == 1) outDb.store(clampf(v, -12.f, 12.f), std::memory_order_relaxed);
        else if (i == 2) charPct.store(clampf(v, 0.f, 100.f), std::memory_order_relaxed);
    }
    std::shared_ptr<const NamModel> model;
    std::atomic<float> inDb{ 0.f }, outDb{ 0.f }, charPct{ 50.f };
    float lpZ = 0.f;
};

struct IrCabBlock : Block {
    /* (sr) generic loader · (sr, loHz, hiHz) fixed-anchor cab IR (e.g.
       234/235 EVH/Zilla 4x12 = 85 Hz..7.8 kHz, 236 Vibrolux 2x10 =
       70 Hz..9.2 kHz, 237 JBL 1x15 = 40 Hz..6.5 kHz). The band anchors
       pre-shape the convolver's factory identity until a WAV IR loads. */
    explicit IrCabBlock(double s) : Block(s) {}
    IrCabBlock(double s, float loHz, float hiHz) : Block(s), loCutHz(loHz), hiCutHz(hiHz) {}
    void process(float* L, float* R, int n) override { conv.process(L, R, n); }
    void setParam(int i, float v) override {
        if (i == 2) loCutHz = clampf(v, 20.f, 500.f);          /* LOW CUT */
        else if (i == 5) hiCutHz = clampf(v, 2000.f, 20000.f); /* HIGH CUT */
    }
    float loCutHz = 80.f, hiCutHz = 9500.f;
    IrConvolver conv;   /* setIr() swaps its IR atomically-ish off RT */
};

struct SlotUnit {
    /* shared_ptr + C++17 atomic free functions: the RT thread snapshots the
       pointer per block; a UI-thread swap can never tear or use-after-free. */
    std::shared_ptr<Block> fx;
    std::atomic<bool> bypass{ false };
    std::atomic<bool> phase{ false };   /* PHASE Ø — native polarity param slot */
    inline void process(float* L, float* R, int n) {
        if (bypass.load(std::memory_order_relaxed)) return;
        const std::shared_ptr<Block> f = std::atomic_load(&fx);
        if (f) f->process(L, R, n);
        if (phase.load(std::memory_order_relaxed)) {
            for (int i = 0; i < n; ++i) { L[i] = -L[i]; R[i] = -R[i]; }
        }
    }
};

/* ═══ Drum machine — 9 styles × 16 steps, zero-alloc synth voices ═══ */
struct DrumMachine {
    std::atomic<int> style{ -1 };                /* -1 = off */
    std::atomic<float> bpm{ 120.f }, level{ 0.f };
    double sr = 48000.0;
    /* patterns: [style][voice][step]  voices: 0 kick 1 snare 2 hat 3 ohat 4 tom */
    static const uint8_t PAT[9][5][16];
    /* voice states */
    float kickEnv = 0, kickPh = 0, snareEnv = 0, snrPh = 0, hatEnv = 0, hatHpZ = 0;
    float tomEnv = 0, tomPh = 0;
    double stepAcc = 0; int step = 0;
    float noise = 0;
    void setSampleRate(double s) { sr = s; }
    inline float rnd() {                         /* cheap deterministic noise */
        noise = noise * 0.918f + 0.031f * std::sin(noise * 123.7f) + 0.19f;
        return noise * 2.f - 1.f;
    }
    void render(float* L, float* R, int n) {
        const int st = style.load(std::memory_order_relaxed);
        const float lv = level.load(std::memory_order_relaxed);
        if (st < 0 || st > 8 || lv <= 0.001f) return;
        const float bpm = clampf(bpm_.load(std::memory_order_relaxed), 40.f, 240.f);
        const double stepSec = 60.0 / bpm / 4.0;             /* 16th notes */
        for (int i = 0; i < n; ++i) {
            stepAcc += 1.0 / sr;
            if (stepAcc >= stepSec) {
                stepAcc -= stepSec;
                step = (step + 1) & 15;
                const auto& p = PAT[st];
                if (p[0][step]) { kickEnv = 1.f; kickPh = 0.f; }
                if (p[1][step]) { snareEnv = 1.f; snrPh = 0.f; }
                if (p[2][step]) { hatEnv = 0.7f; }
                if (p[3][step]) { hatEnv = 1.f; }
                if (p[4][step]) { tomEnv = 0.9f; tomPh = 0.f; }
            }
            /* kick: sine sweep 120→45 Hz, fast decay */
            float out = 0.f;
            if (kickEnv > 0.001f) {
                const float f = 45.f + 75.f * kickEnv;
                kickPh += 2.f * PI_F * f / sr; if (kickPh > PI_F) kickPh -= 2.f * PI_F;
                out += std::sin(kickPh) * kickEnv * 1.1f;
                kickEnv *= 0.9975f;
            }
            /* snare: noise + 190 Hz ring */
            if (snareEnv > 0.001f) {
                snrPh += 2.f * PI_F * 190.f / sr; if (snrPh > PI_F) snrPh -= 2.f * PI_F;
                out += (rnd() * 0.7f + std::sin(snrPh) * 0.35f) * snareEnv * 0.6f;
                snareEnv *= 0.9971f;
            }
            /* hats: HP-filtered noise */
            if (hatEnv > 0.001f) {
                const float w = rnd();
                hatHpZ = hatHpZ * 0.72f + w * 0.28f;
                out += (w - hatHpZ) * hatEnv * 0.32f;
                hatEnv *= 0.9988f;
            }
            /* tom: 220 Hz sweep */
            if (tomEnv > 0.001f) {
                tomPh += 2.f * PI_F * (160.f + 90.f * tomEnv) / sr;
                if (tomPh > PI_F) tomPh -= 2.f * PI_F;
                out += std::sin(tomPh) * tomEnv * 0.5f;
                tomEnv *= 0.9982f;
            }
            out *= lv * 0.62f;
            L[i] += out; R[i] += out * 0.97f;
        }
    }
    std::atomic<float> bpm_{ 120.f };
    void setBpm(float b) { bpm_.store(clampf(b, 40.f, 240.f), std::memory_order_relaxed); bpm.store(clampf(b, 40.f, 240.f), std::memory_order_relaxed); }
};
const uint8_t DrumMachine::PAT[9][5][16] = {
    /* ROCK */  {{1,0,0,0, 0,0,1,0, 0,0,1,0, 0,0,0,0}, {0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,0},
                 {0,0,1,0, 0,0,1,0, 0,0,1,0, 0,0,1,0}, {}, {}},
    /* METAL */ {{1,0,0,0, 1,0,0,0, 1,0,0,0, 1,0,0,0}, {0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,1,0},
                 {0,0,1,0, 0,0,1,0, 0,0,1,0, 0,0,1,1}, {}, {}},
    /* FUNK */  {{1,0,0,0, 0,0,1,0, 0,1,0,0, 0,0,0,0}, {0,0,0,1, 0,0,0,0, 1,0,0,1, 0,0,1,0},
                 {1,0,1,0, 1,0,1,0, 1,0,1,0, 1,1,1,0}, {}, {}},
    /* JAZZ */  {{1,0,0,0, 0,0,0,0, 0,0,1,0, 0,0,0,0}, {0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,1},
                 {0,1,1,0, 1,1,0,1, 1,0,1,1, 0,1,1,0}, {0,0,0,1, 0,0,1,0, 0,1,0,0, 1,0,0,1}, {}},
    /* BLUES */ {{1,0,0,0, 0,0,0,0, 1,0,0,0, 0,0,0,0}, {0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,0},
                 {0,0,1,0, 0,1,0,0, 0,0,1,0, 0,1,0,1}, {}, {}},
    /* LATIN */ {{1,0,0,1, 0,0,1,0, 0,1,0,0, 1,0,0,0}, {0,0,1,0, 0,0,0,1, 0,0,1,0, 0,1,0,0},
                 {0,1,0,1, 0,1,0,1, 0,1,0,1, 0,1,1,1}, {}, {0,0,0,0, 0,1,0,0, 0,0,0,0, 0,0,1,0}},
    /* HIPHOP*/ {{1,0,0,0, 0,0,0,1, 0,0,1,0, 0,0,0,0}, {0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,0},
                 {1,0,0,1, 0,0,1,1, 0,1,0,0, 1,0,1,0}, {}, {}},
    /* DANCE */ {{1,0,0,0, 0,0,0,0, 1,0,0,0, 0,0,0,0}, {0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,0},
                 {0,0,1,0, 0,0,1,0, 0,0,1,0, 0,0,1,0}, {0,1,0,0, 0,1,0,0, 0,1,0,0, 0,1,0,1}, {}},
    /* REGGAE*/ {{0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,0}, {0,0,0,0, 0,0,1,0, 0,0,0,0, 0,0,1,0},
                 {0,1,0,0, 0,1,0,0, 0,1,0,0, 0,1,0,0}, {}, {0,0,0,1, 0,0,0,0, 0,0,0,1, 0,0,1,0}},
};

struct Engine {
    double sr;
    int maxFrames;

    /* Factory parameter defaults per module — read from the GENERATED
       RigCatalogTable.h (same source as Kotlin DefaultModuleCatalog and
       the preview catalog.js). CATALOG units: dB/Hz/ms/%. */
    static float moduleParamDefault(int moduleId, int pI) {
        if (moduleId <= 0 || moduleId >= MOD_COUNT) return 0.f;
        const ModelEntry& me = RIG_MODELS[moduleId];
        return (pI >= 0 && pI < 12) ? me.defaults[pI] : 0.f;
    }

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

    /* ── workstation: drum machine · crossover · output EQ · EXP matrix ─ */
    DrumMachine drums;
    ZdfSvf xoLow[2], xoHigh[2];
    std::atomic<float> xoHz{ 250.f };
    std::unique_ptr<EqVoiceBlock> outEq;            /* 10-band master EQ */
    std::atomic<float> eqGains[10] = {};
    struct ExpMap {
        std::atomic<int> cc{ 0 }, lane{ -1 }, slot{ -1 }, param{ 0 };
        std::atomic<float> lo{ 0.f }, hi{ 1.f };
    } exp[2];

    /* input conditioning (Hi-Z / pad / HPF per instrument profile) */
    float padLin = 1.f, hpfA = 0.0097f, hpfZ[2] = { 0.f, 0.f };
    void applyInstrumentProfile(int inst) {
        /* one-pole LPF alpha: a = 1 − exp(−2π·fc/sr). The HPF output is
           x − lpf(x). (The old exp() alpha made the subtractor cancel the
           entire signal — the guitar path went silently dead.) */
        auto alpha = [this](float fc) { return 1.f - std::exp(-2.f * PI_F * fc / (float)sr); };
        switch (inst) {
        case RIG_INST_GUITAR:    padLin = 1.f;             hpfA = alpha(75.f);  break;
        case RIG_INST_BASS:      padLin = dbToLin(-3.f);   hpfA = alpha(30.f);  break;
        case RIG_INST_UKULELE:   padLin = dbToLin(+4.f);   hpfA = alpha(120.f); break;
        case RIG_INST_PIANO_KEYS: padLin = dbToLin(-6.f);  hpfA = alpha(20.f);  break;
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
    std::atomic<int> loopReverse{ 0 }, loopHalf{ 0 };
    /* punch-segment undo (snapshot copied OFF the audio thread) */
    struct PunchSeg { int64_t start; int len; std::vector<float> L, R; };
    std::vector<PunchSeg> undoStack, redoStack;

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
        drums.setSampleRate(sampleRate);
        outEq.reset(new EqVoiceBlock(sampleRate, EqVoiceBlock::GEQ10));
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

    /* off-RT: (re)build a slot unit. The new Block is fully constructed and
       parameter-loaded BEFORE the atomic pointer swap, so the audio thread
       (which atomic_loads per block) always sees a complete object.
       205 models route through 28 DSP archetypes via the generated table:
       each model id → (archetype, circuit voice, 12 defaults). */
    void buildUnit(int lane, int slot, int moduleId) {
        cells[lane][slot].moduleId.store(moduleId, std::memory_order_relaxed);
        std::shared_ptr<Block> nb;
        const ModelEntry* me = (moduleId > 0 && moduleId < MOD_COUNT) ? &RIG_MODELS[moduleId] : nullptr;
        const Arch arch = me ? (Arch)me->arch : ARCH_NONE;

        /* ── flagship curve specials (exact ids, user spec) ─────────────
           156..159 AmpBlock(Msv) · 160 AmpBlock(Vox) · 161 AmpBlock(BassHead)
           334/335 DriveBlock(Rat) · 336..338 DriveBlock(Fuzz) · 339 Klon
           234/235 IrCabBlock(85, 7800) · 236 (70, 9200) · 237 (40, 6500) */
        if (!nb) switch (moduleId) {
        case 156: case 157: case 158: case 159:
            nb = std::make_unique<AmpBlock>(sr, DriveCurve::Msv); break;
        case 160: nb = std::make_unique<AmpBlock>(sr, DriveCurve::Vox); break;
        case 161: nb = std::make_unique<AmpBlock>(sr, DriveCurve::BassHead); break;
        case 334: case 335: nb = std::make_unique<DriveBlock>(sr, DriveCurve::Rat); break;
        case 336: case 337: case 338: nb = std::make_unique<DriveBlock>(sr, DriveCurve::Fuzz); break;
        case 339: nb = std::make_unique<DriveBlock>(sr, DriveCurve::Klon); break;
        case 234: case 235: nb = std::make_unique<IrCabBlock>(sr, 85.f, 7800.f); break;
        case 236:           nb = std::make_unique<IrCabBlock>(sr, 70.f, 9200.f); break;
        case 237:           nb = std::make_unique<IrCabBlock>(sr, 40.f, 6500.f); break;
        default: break;
        }
        if (!nb) switch (arch) {
        case ARCH_GATE:   nb = std::make_unique<GateBlock>(sr); break;
        case ARCH_COMP:   nb = std::make_unique<CompBlock>(sr); break;
        case ARCH_DRIVE:  nb = std::make_unique<DriveBlock>(sr,
                              PedalVoice{ me->clip, me->bias, me->preHp, me->postLp, me->octave }); break;
        case ARCH_AMP:    nb = std::make_unique<AmpBlock>(sr,
                              AmpVoice{ me->clip, me->stack, me->bias, me->preHp, me->postLp,
                                        me->headroomDb, me->sag, me->bright }); break;
        case ARCH_NAM:    nb = std::make_unique<NamBlock>(sr); break;
        case ARCH_CAB:    nb = std::make_unique<CabVoiceBlock>(sr); break;
        case ARCH_IR:     nb = std::make_unique<IrCabBlock>(sr); break;
        case ARCH_EQ7:    nb = std::make_unique<Eq7Block>(sr); break;
        case ARCH_EQ10:   nb = std::make_unique<EqVoiceBlock>(sr, EqVoiceBlock::GEQ10); break;
        case ARCH_P1A:    nb = std::make_unique<EqVoiceBlock>(sr, EqVoiceBlock::P1A); break;
        case ARCH_EQ5:    nb = std::make_unique<EqVoiceBlock>(sr, EqVoiceBlock::EQ5); break;
        case ARCH_TILT:   nb = std::make_unique<EqVoiceBlock>(sr, EqVoiceBlock::TILT); break;
        case ARCH_EXC:    nb = std::make_unique<EqVoiceBlock>(sr, EqVoiceBlock::EXCITER); break;
        case ARCH_LCUT:   nb = std::make_unique<EqVoiceBlock>(sr, EqVoiceBlock::LOCUT); break;
        case ARCH_CHORUS: nb = std::make_unique<ChorusBlock>(sr); break;
        case ARCH_PHASER: nb = std::make_unique<PhaserBlock>(sr); break;
        case ARCH_FLANGER: nb = std::make_unique<FlangerBlock>(sr); break;
        case ARCH_TREM:   nb = std::make_unique<TremoloBlock>(sr); break;
        case ARCH_ROTARY: nb = std::make_unique<RotaryBlock>(sr); break;
        case ARCH_BBD:    nb = std::make_unique<BbdEchoBlock>(sr); break;
        case ARCH_DIG:    nb = std::make_unique<DigitalDelayBlock>(sr); break;
        case ARCH_SPRING: nb = std::make_unique<Spring63Block>(sr); break;
        case ARCH_HALL:   nb = std::make_unique<HallShimmerBlock>(sr); break;
        case ARCH_POLY:   nb = std::make_unique<PolyShiftBlock>(sr); break;
        case ARCH_SUB:    nb = std::make_unique<SubOctBlock>(sr); break;
        case ARCH_WAH:    nb = std::make_unique<WahBlock>(sr); break;
        case ARCH_VOL:    nb = std::make_unique<VolPedBlock>(sr); break;
        case ARCH_UTIL:   nb = std::make_unique<UtilityBlock>(sr); break;
        default: break;
        }
        if (nb) {
            /* per-model circuit voicing: every moduleId owns a UNIQUE
               VoicingProfile (gain staging / clip symmetry / SVF centers
               +Q / speaker peaks / mod+reverb decay curves) */
            nb->setVoicing(voicingFor(moduleId));
            /* Factory defaults (catalog units) when the cell was NEVER
               configured — prevents silent freshly-dropped modules. If any
               param was explicitly set (non-zero somewhere), the stored
               values win and are pushed verbatim. */
            bool anySet = false;
            for (int pI = 0; pI < RIG_MAX_PARAMS && !anySet; ++pI)
                anySet = cells[lane][slot].params[pI].load(std::memory_order_relaxed) != 0.f;
            for (int pI = 0; pI < RIG_MAX_PARAMS; ++pI) {
                const float stored = cells[lane][slot].params[pI].load(std::memory_order_relaxed);
                const float v = (!anySet) ? moduleParamDefault(moduleId, pI) : stored;
                cells[lane][slot].params[pI].store(v, std::memory_order_relaxed);
                nb->setParam(pI, v);
            }
        }
        std::atomic_store(&cells[lane][slot].unit.fx, std::shared_ptr<Block>(std::move(nb)));
    }

    /* ═══ REAL-TIME process ═════════════════════════════════════════ */
    void process(float* io, int frames) {
        frames = std::min(frames, std::min(maxFrames, 1024));   /* stack buffers are 1024 */
        alignas(16) float L[1024], R[1024];
        for (int i = 0; i < frames; ++i) { L[i] = io[2 * i]; R[i] = io[2 * i + 1]; }

        /* input conditioning: pad + one-pole HPF (instrument profile).
           HPF output = x − lowpass(x); the lowpass STATE is NOT the result. */
        for (int i = 0; i < frames; ++i) {
            const float xl = L[i] * padLin, xr = R[i] * padLin;
            hpfZ[0] += hpfA * (xl - hpfZ[0]);
            hpfZ[1] += hpfA * (xr - hpfZ[1]);
            L[i] = xl - hpfZ[0]; R[i] = xr - hpfZ[1];
        }

        /* routing: SERIAL = true cascade (L1→L2→L3→L4). Each lane's output
           feeds the next lane's input; a lane with no blocks is a pass-through.
           CROSSOVER = (L1+L2) low band, (L3+L4) high band at the split Hz.
           WETDRY   = L1 dry · L2 wet-L · L3 wet-R · L4 aux mono wet. */
        float laneL[RIG_LANES][1024], laneR[RIG_LANES][1024];
        const int mode = routingMode.load(std::memory_order_relaxed);
        if (mode == RIG_ROUTING_SERIAL) {
            std::memcpy(laneL[0], L, frames * sizeof(float));
            std::memcpy(laneR[0], R, frames * sizeof(float));
            for (int l = 0; l < RIG_LANES; ++l) {
                for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                    cells[l][sI].unit.process(laneL[l], laneR[l], frames);
                if (l + 1 < RIG_LANES) {
                    std::memcpy(laneL[l + 1], laneL[l], frames * sizeof(float));
                    std::memcpy(laneR[l + 1], laneR[l], frames * sizeof(float));
                }
            }
            std::memcpy(L, laneL[RIG_LANES - 1], frames * sizeof(float));
            std::memcpy(R, laneR[RIG_LANES - 1], frames * sizeof(float));
        } else if (mode == RIG_ROUTING_CROSSOVER) {
            /* frequency split: low band through L1+L2, high band through L3+L4 */
            const float xo = clampf(xoHz.load(std::memory_order_relaxed), 80.f, 500.f);
            xoLow[0].setCoeffs(xo, 0.71f, sr); xoLow[1].setCoeffs(xo, 0.71f, sr);
            xoHigh[0].setCoeffs(xo, 0.71f, sr); xoHigh[1].setCoeffs(xo, 0.71f, sr);
            for (int i = 0; i < frames; ++i) {
                laneL[0][i] = xoLow[0].process(L[i], 0);  laneR[0][i] = xoLow[1].process(R[i], 0);
                laneL[1][i] = laneL[0][i]; laneR[1][i] = laneR[0][i];
                laneL[2][i] = xoHigh[0].process(L[i], 2); laneR[2][i] = xoHigh[1].process(R[i], 2);
                laneL[3][i] = laneL[2][i]; laneR[3][i] = laneR[2][i];
            }
            for (int l = 0; l < RIG_LANES; ++l)
                for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                    cells[l][sI].unit.process(laneL[l], laneR[l], frames);
            for (int i = 0; i < frames; ++i) {
                L[i] = 0.5f * (laneL[0][i] + laneL[1][i]) + 0.5f * (laneL[2][i] + laneL[3][i]);
                R[i] = 0.5f * (laneR[0][i] + laneR[1][i]) + 0.5f * (laneR[2][i] + laneR[3][i]);
            }
        } else if (mode == RIG_ROUTING_WETDRY) {
            /* wet-dry-wet: L1 = clean dry, L2/L3 = full wet stereo, L4 = aux */
            for (int l = 0; l < RIG_LANES; ++l) {
                std::memcpy(laneL[l], L, frames * sizeof(float));
                std::memcpy(laneR[l], R, frames * sizeof(float));
                for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                    cells[l][sI].unit.process(laneL[l], laneR[l], frames);
            }
            const float w12 = bal12.load(std::memory_order_relaxed);
            for (int i = 0; i < frames; ++i) {
                const float dry = laneL[0][i] * (1.f - w12 * 0.5f);
                L[i] = dry + laneL[1][i] * w12 + laneL[3][i] * 0.25f;
                R[i] = dry + laneR[2][i] * w12 + laneR[3][i] * 0.25f;
            }
        } else {
            for (int l = 0; l < RIG_LANES; ++l) {
                std::memcpy(laneL[l], L, frames * sizeof(float));
                std::memcpy(laneR[l], R, frames * sizeof(float));
                for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                    cells[l][sI].unit.process(laneL[l], laneR[l], frames);
            }
            /* parallel: (L1||L2) blended, (L3||L4) blended, pairs summed */
            const float w12 = bal12.load(std::memory_order_relaxed);
            const float w34 = bal34.load(std::memory_order_relaxed);
            const float gA = std::cos(w12 * PI_F * 0.5f);
            const float gB = std::sin(w12 * PI_F * 0.5f);
            const float gC = std::cos(w34 * PI_F * 0.5f);
            const float gD = std::sin(w34 * PI_F * 0.5f);
            for (int i = 0; i < frames; ++i) {
                const float p12L = laneL[0][i] * gA + laneL[1][i] * gB;
                const float p12R = laneR[0][i] * gA + laneR[1][i] * gB;
                const float p34L = laneL[2][i] * gC + laneL[3][i] * gD;
                const float p34R = laneR[2][i] * gC + laneR[3][i] * gD;
                L[i] = 0.5f * (p12L + p34L);
                R[i] = 0.5f * (p12R + p34R);
            }
        }

        /* looper play + capture (post-chain, pre-limiter) */
        const int tp = transport.load(std::memory_order_relaxed);
        if (loopFrames > 0) {
            const float lv = loopVol.load(std::memory_order_relaxed);
            const bool rev = loopReverse.load(std::memory_order_relaxed) != 0;
            const float step = loopHalf.load(std::memory_order_relaxed) ? 0.5f : 1.f;
            if (tp == RIG_TRANSPORT_PLAY || tp == RIG_TRANSPORT_OVERDUB) {
                const double h0 = (double)headSample.load(std::memory_order_relaxed);
                for (int i = 0; i < frames; ++i) {
                    /* reverse = read backwards; half-speed = read at half rate;
                       write head always advances 1:1 (punch stays in sync) */
                    double pos = rev ? (double)loopFrames - 1.0
                                  - std::fmod(h0 + i * step, (double)loopFrames)
                                     : std::fmod(h0 + i * step, (double)loopFrames);
                    const int hI = (int)pos;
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

        /* drum machine (stage backing track) + 10-band master output EQ */
        drums.render(L, R, frames);
        if (outEq) {
            for (int b = 0; b < 10; ++b) outEq->setParam(b, eqGains[b].load(std::memory_order_relaxed));
            outEq->setParam(10, 100.f);
            outEq->process(L, R, frames);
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
        /* fully drain the fifo each block (bounded loop) so bursts never back up */
        for (int guard = 0; guard < 16; ++guard) {
            const int n = midiFifo.pop(b, 64);
            if (n <= 0) break;
            for (int i = 0; i + 2 < n; ++i) {
                if ((b[i] & 0xF0) == 0xB0) { handleCC(b[i + 1], b[i + 2]); i += 2; }
            }
        }
    }
    void handleCC(int cc, int val) {
        const float v01 = val / 127.f;
        if (cc == 7) masterVol.store(0.2f + v01 * 0.8f, std::memory_order_relaxed);
        else if (cc == 11) { /* expression pedal -> any VOLPED block */
            for (int l = 0; l < RIG_LANES; ++l) for (int sI = 0; sI < RIG_SLOTS_PER_LANE; ++sI)
                if (cells[l][sI].moduleId.load(std::memory_order_relaxed) == MOD_VOLPED) {
                    /* NO dynamic_cast on the RT thread: snapshot the shared_ptr
                       and static_cast (the moduleId guard proves the type). */
                    const std::shared_ptr<Block> snap = std::atomic_load(&cells[l][sI].unit.fx);
                    if (auto* vp = static_cast<VolPedBlock*>(snap.get()))
                        vp->level.store(v01, std::memory_order_relaxed);
                }
        } else if (cc == 68) looperTransport(val > 0 ? RIG_TRANSPORT_PLAY : RIG_TRANSPORT_STOPPED);
        else {
            /* EXP1/2 pedal matrix: bound CC sweeps a bound slot parameter */
            for (int e = 0; e < 2; ++e) {
                if (exp[e].cc.load(std::memory_order_relaxed) != cc) continue;
                const int ln = exp[e].lane.load(std::memory_order_relaxed);
                const int sl = exp[e].slot.load(std::memory_order_relaxed);
                if (ln < 0 || ln >= RIG_LANES || sl < 0 || sl >= RIG_SLOTS_PER_LANE) continue;
                const float lo = exp[e].lo.load(std::memory_order_relaxed);
                const float hi = exp[e].hi.load(std::memory_order_relaxed);
                const float mapped = lo + (hi - lo) * v01;
                const int pI = exp[e].param.load(std::memory_order_relaxed);
                cells[ln][sl].params[pI].store(mapped, std::memory_order_relaxed);
                const std::shared_ptr<Block> snap = std::atomic_load(&cells[ln][sl].unit.fx);
                if (snap) snap->setParam(pI, mapped);
            }
        }
    }

    void looperAllocate(double seconds) {
        const int frames = std::min((int)(seconds * sr), 48000 * 600);
        loopL.assign((size_t)frames, 0.f);
        loopR.assign((size_t)frames, 0.f);
        loopFrames = frames;
        headSample.store(0);
        undoStack.clear(); redoStack.clear();
    }
    void looperTransport(int action) {
        if (action == RIG_TRANSPORT_REC) { headSample.store(0); transport.store(RIG_TRANSPORT_REC); }
        else transport.store(action);
    }
    /* off-RT: snapshot the punch that just ended into the undo stack */
    void looperPunchSnapshot() {
        if (loopFrames <= 0) return;
        const int64_t head = headSample.load();
        const int len = (int)std::min<int64_t>(head, loopFrames);
        if (len <= 0) return;
        PunchSeg seg;
        seg.start = 0;
        seg.len = len;
        seg.L.assign(loopL.begin(), loopL.begin() + len);
        seg.R.assign(loopR.begin(), loopR.begin() + len);
        undoStack.push_back(std::move(seg));
        if (undoStack.size() > 8) undoStack.erase(undoStack.begin());
        redoStack.clear();
    }
    /* off-RT: swap a punch segment (transport must be STOPPED) */
    void looperUndoRestore(bool redo) {
        auto& from = redo ? redoStack : undoStack;
        auto& to = redo ? undoStack : redoStack;
        if (from.empty() || loopFrames <= 0) return;
        PunchSeg seg = std::move(from.back()); from.pop_back();
        /* push the CURRENT state of that segment so redo can flip back */
        PunchSeg cur;
        cur.start = seg.start; cur.len = std::min(seg.len, loopFrames);
        cur.L.assign(loopL.begin(), loopL.begin() + cur.len);
        cur.R.assign(loopR.begin(), loopR.begin() + cur.len);
        to.push_back(std::move(cur));
        for (int i = 0; i < seg.len && seg.start + i < loopFrames; ++i) {
            loopL[(size_t)(seg.start + i)] = seg.L[(size_t)i];
            loopR[(size_t)(seg.start + i)] = seg.R[(size_t)i];
        }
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
    std::vector<FLAC__int32> chL(n), chR(n);   /* SEPARATE plane buffers */
    const FLAC__int32 peak = (1 << (bits - 1)) - 1;
    for (size_t i = 0; i < n; ++i) {
        chL[i] = (FLAC__int32)(clampf(L[i], -1.f, 1.f) * peak);
        chR[i] = (FLAC__int32)(clampf(R[i], -1.f, 1.f) * peak);
    }
    FLAC__int32* chans[2] = { chL.data(), chR.data() };
    FLAC__stream_encoder_process(enc, chans, (uint32_t)n);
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

/* PHASE Ø — polarity param slot: flips the slot's output sample sign.
   Lock-free: relaxed-order atomic, safe against the RT audio thread. */
void rig_set_phase(RigHandle h, int lane, int slot, int ph) {
    if (!h || lane < 0 || lane > 3 || slot < 0 || slot > 7) return;
    ((Engine*)h)->cells[lane][slot].unit.phase.store(ph != 0, std::memory_order_relaxed);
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

/* off-RT helper: make sure the slot is the requested module type, then
   return its raw Block pointer from an atomic snapshot (no dynamic_cast). */
static Block* atomicSlotGet(Engine* e, int lane, int slot, int moduleId) {
    if (lane < 0 || lane >= RIG_LANES || slot < 0 || slot >= RIG_SLOTS_PER_LANE) return nullptr;
    if (e->cells[lane][slot].moduleId.load(std::memory_order_relaxed) != moduleId)
        e->buildUnit(lane, slot, moduleId);
    return std::atomic_load(&e->cells[lane][slot].unit.fx).get();
}

int rig_load_nam_model(RigHandle h, const char* path, int lane, int slot) {
    auto* e = (Engine*)h;
    auto m = loadNamFile(path ? path : "");
    if (!m) return -1;
    auto* nb = static_cast<NamBlock*>(atomicSlotGet(e, lane, slot, MOD_NAM));
    if (!nb) return -1;
    std::atomic_store(&nb->model, std::shared_ptr<const NamModel>(m));
    return 0;
}
int rig_load_ir(RigHandle h, const char* path, int lane, int slot, float lo, float hi) {
    auto* e = (Engine*)h;
    auto ir = loadIrWav(path ? path : "", lo, hi);
    if (!ir) return -1;
    auto* cb = static_cast<IrCabBlock*>(atomicSlotGet(e, lane, slot, MOD_IR_CUSTOM));
    if (!cb) return -1;
    cb->conv.setIr(ir, e->sr);   /* internally atomic — RT-safe swap */
    return 0;
}

float rig_peak_dbfs(RigHandle h, int ch) {
    return (ch == 0 ? ((Engine*)h)->peakL : ((Engine*)h)->peakR).load(std::memory_order_relaxed);
}
float rig_detected_pitch_hz(RigHandle h) { return ((Engine*)h)->pitchHz.load(std::memory_order_relaxed); }

int rig_looper_allocate(RigHandle h, double seconds) { ((Engine*)h)->looperAllocate(seconds); return 0; }
/* rig_looper_transport is defined at the bottom with punch-undo snapshotting */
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

/* ── workstation ABI ───────────────────────────────────────────────── */
void rig_set_crossover(RigHandle h, float hz) { ((Engine*)h)->xoHz.store(clampf(hz, 80.f, 500.f)); }
void rig_set_drum(RigHandle h, int style, float bpm, float level) {
    auto* e = (Engine*)h;
    e->drums.style.store(style, std::memory_order_relaxed);
    e->drums.setBpm(bpm);
    e->drums.level.store(clampf(level, 0.f, 1.f), std::memory_order_relaxed);
}
void rig_set_output_eq(RigHandle h, const float* gains10) {
    auto* e = (Engine*)h;
    if (gains10)
        for (int b = 0; b < 10; ++b) e->eqGains[b].store(clampf(gains10[b], -15.f, 15.f));
}
void rig_set_exp_map(RigHandle h, int pedal, int cc, int lane, int slot, int param_index, float lo, float hi) {
    auto* e = (Engine*)h;
    if (pedal < 0 || pedal >= 2) return;
    e->exp[pedal].cc.store(cc);
    e->exp[pedal].lane.store(lane);
    e->exp[pedal].slot.store(slot);
    e->exp[pedal].param.store(param_index);
    e->exp[pedal].lo.store(lo);
    e->exp[pedal].hi.store(hi);
}
void rig_looper_set_playback(RigHandle h, int reverse, int half_speed) {
    auto* e = (Engine*)h;
    e->loopReverse.store(reverse != 0);
    e->loopHalf.store(half_speed != 0);
}
int rig_looper_undo(RigHandle h, int redo) {
    auto* e = (Engine*)h;
    const bool had = redo ? !e->redoStack.empty() : !e->undoStack.empty();
    e->looperUndoRestore(redo != 0);
    return had ? 0 : -1;
}

/* rig_looper_transport: snapshot the punch into the undo stack when the
   punch ENDS (REC/OVERDUB -> anything else). UI thread only. */
void rig_looper_transport(RigHandle h, RigTransportState a) {
    auto* e = (Engine*)h;
    const int prev = e->transport.load();
    if ((prev == RIG_TRANSPORT_REC || prev == RIG_TRANSPORT_OVERDUB)
        && (a == RIG_TRANSPORT_STOPPED || a == RIG_TRANSPORT_PLAY))
        e->looperPunchSnapshot();
    e->looperTransport((int)a);
}

} /* extern "C" */
