/* IRLoader.h — 24-bit WAV IR parse + partitioned FFT convolution
   (wraps vendored fftconvolver; scalar fallback when absent). */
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

/* Reads a .wav IR (16/24-bit PCM or 32f), applies low/high cut biquads. */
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
    std::unique_ptr<Imp> impL_, impR_;
    std::shared_ptr<const IrData> ir_;
    std::vector<float> inL_, inR_, outL_, outR_;
    int inPos_ = 0;
    bool ready_ = false;
};

} /* namespace rig */
