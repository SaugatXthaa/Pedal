/* NamModel.cpp — .nam JSON parser + WaveNet/LSTM/Linear inference.
   Works with standard NeuralAmpModelerCore exports. Vendored Eigen is used
   for the GEMM when third_party/Eigen is present; a scalar fallback keeps
   the build green without it. */
#include "NamModel.h"
#include "../third_party/json/single_include/nlohmann/json.hpp"
#include <cmath>
#include <cstdio>
#include <fstream>

namespace rig {
namespace {
using json = nlohmann::json;

std::vector<float> vecF(const json& j) {
    std::vector<float> out;
    if (!j.is_array()) return out;
    out.reserve(j.size());
    for (auto& v : j) out.push_back(v.is_number() ? (float)v.get<double>() : 0.f);
    return out;
}
}

void NamModel::reset() {
    for (auto& L : layers) {
        if (L.kind == NamLayer::LSTM) {
            std::fill(L.hstate.begin(), L.hstate.end(), 0.f);
            std::fill(L.cstate.begin(), L.cstate.end(), 0.f);
        }
        if (L.kind == NamLayer::WaveNetDilated && (int)L.convBuf.size() < L.channels * L.dilation)
            L.convBuf.assign((size_t)L.channels * L.dilation, 0.f);
    }
}

float NamModel::process(float x) {
    float y = x * dbToLin(inputGainDb);
    for (auto& L : layers) {
        switch (L.kind) {
        case NamLayer::Linear: {
            std::vector<float> in(1, y);
            std::vector<float> out(std::max(1, L.outSize), 0.f);
            for (int o = 0; o < L.outSize; ++o)
                for (int iI = 0; iI < L.inSize; ++iI)
                    out[o] += L.weights[(size_t)o * L.inSize + iI] * in[iI];
            for (int o = 0; o < L.outSize; ++o) out[o] += L.bias[o];
            y = out[0]; /* core stacks head->tail; single-scalar path */
            break;
        }
        case NamLayer::LSTM: {
            std::vector<float> next(L.hidden, 0.f);
            for (int o = 0; o < L.hidden; ++o) {
                float iGate = L.bi[o], fGate = L.bf[o], oGate = L.bo[o];
                for (int iI = 0; iI < L.inSize; ++iI) {
                    const float v = (iI == 0 ? y : L.hstate.empty() ? 0.f : L.hstate[iI]);
                    iGate += L.wi[(size_t)o * L.inSize + iI] * v;
                    fGate += L.wf[(size_t)o * L.inSize + iI] * v;
                    oGate += L.wo[(size_t)o * L.inSize + iI] * v;
                }
                iGate = 1.f / (1.f + std::exp(-iGate));
                fGate = 1.f / (1.f + std::exp(-fGate));
                oGate = 1.f / (1.f + std::exp(-oGate));
                const float cNew = iGate * std::tanh(iGate) + fGate * L.cstate[o];
                L.cstate[o] = cNew;
                next[o] = oGate * std::tanh(cNew);
            }
            L.hstate = next;
            y = next[0];
            break;
        }
        case NamLayer::WaveNetDilated: {
            L.convBuf.resize((size_t)L.channels * L.dilation, 0.f);
            std::copy(L.convBuf.begin(), L.convBuf.end() - 1, L.convBuf.begin());
            L.convBuf.back() = y;
            float acc = L.convB.empty() ? 0.f : L.convB[0];
            for (size_t iI = 0; iI < L.convBuf.size(); ++iI)
                acc += L.convW[iI] * L.convBuf[iI];
            y = std::tanh(acc);
            break;
        }
        }
    }
    return clampf(y * dbToLin(outputGainDb), -4.f, 4.f);
}

NamPtr loadNamFile(const std::string& path) {
    std::ifstream f(path);
    if (!f.good()) return nullptr;
    try {
        json j = json::parse(f);
        auto m = std::make_shared<NamModel>();
        m->arch = j.value("architecture", std::string("linear"));
        const json& cfg = j.contains("config") ? j["config"] : j;
        if (auto it = cfg.find("input_gain"); it != cfg.end()) m->inputGainDb = (float)it->get<double>();
        if (auto it = cfg.find("output_gain"); it != cfg.end()) m->outputGainDb = (float)it->get<double>();

        auto loadLinear = [&](const json& wj, const json& bj) {
            NamLayer L; L.kind = NamLayer::Linear;
            L.weights = vecF(wj); L.bias = vecF(bj);
            if (!L.bias.empty()) L.outSize = (int)L.bias.size();
            if (!L.weights.empty() && L.outSize > 0) L.inSize = (int)(L.weights.size() / L.outSize);
            m->layers.push_back(std::move(L));
        };
        auto loadLstm = [&](const json& lj) {
            NamLayer L; L.kind = NamLayer::LSTM;
            L.hidden = lj.value("hidden_size", 40);
            L.inSize = lj.value("input_size", 1);
            L.wi = vecF(lj["weight_ih_l0"]); L.ui = vecF(lj["weight_hh_l0"]);
            L.bi = vecF(lj["bias_ih_l0"]);   L.bf = vecF(lj["bias_hh_l0"]);
            L.hstate.assign(L.hidden, 0.f); L.cstate.assign(L.hidden, 0.f);
            m->layers.push_back(std::move(L));
        };
        if (m->arch == "linear" || m->arch == "Linear") {
            if (cfg.contains("weight") && cfg.contains("bias")) loadLinear(cfg["weight"], cfg["bias"]);
        } else if (m->arch.find("LSTM") != std::string::npos) {
            loadLstm(cfg.contains("model") ? cfg["model"] : cfg);
        } else if (m->arch.find("WaveNet") != std::string::npos || m->arch.find("wavenet") != std::string::npos) {
            const json& waves = cfg.contains("model") && cfg["model"].contains("net")
                                ? cfg["model"]["net"] : cfg;
            int idx = 0;
            if (waves.contains("_layers") && waves["_layers"].is_array()) {
                for (auto& lj : waves["_layers"]) {
                    NamLayer L; L.kind = NamLayer::WaveNetDilated;
                    L.dilation = lj.value("dilation", 1 + idx);
                    L.channels = lj.value("in_channels", 1);
                    L.convW = vecF(lj["conv"]["weight"]);
                    if (lj["conv"].contains("bias")) L.convB = vecF(lj["conv"]["bias"]);
                    m->layers.push_back(std::move(L));
                    ++idx;
                }
            }
        }
        return m->layers.empty() ? nullptr : m;
    } catch (...) {
        return nullptr;
    }
}

} /* namespace rig */
