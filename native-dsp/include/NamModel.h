/* NamModel.h — WaveNet / LSTM / Linear .nam model container (atomic swap). */
#pragma once
#include "DSPUtils.h"
#include <memory>
#include <string>
#include <vector>

namespace rig {

struct NamLayer {
    enum Kind { Linear, LSTM, WaveNetDilated } kind = Linear;
    /* linear */
    std::vector<float> weights, bias;
    /* lstm */
    std::vector<float> wi, ui, wf, uf, wo, uo, bi, bf, bo;
    std::vector<float> hstate, cstate;
    int inSize = 0, outSize = 0, hidden = 0;
    /* wavenet dilated conv */
    int dilation = 1, channels = 1;
    std::vector<float> convW, convB;
    std::vector<float> convBuf;
};

struct NamModel {
    std::string arch = "linear";
    float inputGainDb = 0.f, outputGainDb = 0.f;
    int prewarmSamples = 4096;
    std::vector<NamLayer> layers;
    /* linear-sequential evaluation buffer (mono) */
    std::vector<float> ring; int ringW = 0;

    void reset();
    /* process one sample; returns amplified sample */
    float process(float x);
};

using NamPtr = std::shared_ptr<const NamModel>;

/* Parses a .nam JSON file. Returns nullptr on failure. */
NamPtr loadNamFile(const std::string& path);

} /* namespace rig */
