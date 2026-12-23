/* NamModel.h — WaveNet / LSTM / Linear .nam model container (atomic swap).
   ALL inference state is preallocated at load time: process() is
   allocation-free, lock-free, and called only from the RT thread. */
#pragma once
#include "DSPUtils.h"
#include <memory>
#include <string>
#include <vector>

namespace rig {

struct NamLayer {
    enum Kind { Linear, LSTM, WaveNetDilated } kind = Linear;
    /* linear (input-window model): weights [outSize][inSize] */
    std::vector<float> weights, bias;
    /* lstm: wi = weight_ih [4H][I] · ui = weight_hh [4H][H]
            b  = bias_ih + bias_hh summed [4H] (i,f,g,o rows) */
    std::vector<float> wi, ui, wf, uf, wo, uo, bi, bf, bo;
    std::vector<float> hstate, cstate;
    /* wavenet dilated conv */
    int dilation = 1, channels = 1;
    std::vector<float> convW, convB;
    std::vector<float> convBuf;
    int inSize = 0, outSize = 0, hidden = 0;
    /* ── preallocated RT scratch (filled at load / reset) ── */
    std::vector<float> hist;          /* Linear: input history ring   */
    std::vector<float> scratchOut;    /* Linear/LSTM output buffer    */
    int histW = 0;
};

struct NamModel {
    std::string arch = "linear";
    float inputGainDb = 0.f, outputGainDb = 0.f;
    std::vector<NamLayer> layers;

    void reset();
    /* process one sample; returns amplified sample (RT-safe, no alloc) */
    float process(float x);
};

using NamPtr = std::shared_ptr<const NamModel>;

/* Parses a .nam JSON file. Returns nullptr on failure. */
NamPtr loadNamFile(const std::string& path);

} /* namespace rig */
