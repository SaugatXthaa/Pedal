/* IRLoader.h — 24-bit WAV IR parse + partitioned FFT convolution
   (RT-safe atomic ImpPair swap; full RIFF chunk scan in the parser). */
#pragma once
#include "DSPUtils.h"
#include <memory>
#include <string>
#include <vector>

namespace rig {

struct IrData {
    std::vector<float> L, R;
    double sampleRate = 48000.0;
};

/* Reads a .wav IR (16/24/32-bit PCM or 32f, any chunk order),
   applies low/high cut biquads. Mono IRs are duplicated to stereo. */
std::shared_ptr<const IrData> loadIrWav(const std::string& path,
                                        float lowCutHz, float highCutHz);

/* Partitioned FFT convolver (uniform partition overlap-add, B = 256,
   precomputed partition spectra, circular frequency delay line). */
class IrConvolver {
public:
    IrConvolver();                /* defined in IRLoader.cpp (Imp is complete there) */
    ~IrConvolver();
    void setIr(std::shared_ptr<const IrData> ir, double hostSr);  /* call off audio thread */
    void reset();
    void process(float* L, float* R, int n);                      /* RT thread */
private:
    struct Imp;
    struct ImpPair;
    std::shared_ptr<const ImpPair> impPair_;   /* C++17 atomic_load/store swap */
    std::vector<float> inL_, inR_, outL_, outR_;
    int inPos_ = 0;
    bool ready_ = false;
};

} /* namespace rig */
