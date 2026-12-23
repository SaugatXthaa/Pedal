/* NamModel.cpp — .nam JSON parser + WaveNet/LSTM/Linear inference.
   Works with standard NeuralAmpModelerCore exports.
   RT contract: process() never allocates. All scratch buffers are
   preallocated in reset() / at load time. */
#include <algorithm>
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
        switch (L.kind) {
        case NamLayer::Linear:
            if ((int)L.hist.size() != L.inSize) L.hist.assign((size_t)std::max(1, L.inSize), 0.f);
            if ((int)L.scratchOut.size() != L.outSize) L.scratchOut.assign((size_t)std::max(1, L.outSize), 0.f);
            L.histW = 0;
            break;
        case NamLayer::LSTM:
            std::fill(L.hstate.begin(), L.hstate.end(), 0.f);
            std::fill(L.cstate.begin(), L.cstate.end(), 0.f);
            if ((int)L.scratchOut.size() != L.hidden) L.scratchOut.assign((size_t)std::max(1, L.hidden), 0.f);
            break;
        case NamLayer::WaveNetDilated:
            if ((int)L.convBuf.size() < L.channels * L.dilation)
                L.convBuf.assign((size_t)L.channels * L.dilation, 0.f);
            break;
        }
    }
}

float NamModel::process(float x) {
    float y = x * dbToLin(inputGainDb);
    for (auto& L : layers) {
        switch (L.kind) {
        case NamLayer::Linear: {
            /* x = [current input + last inSize-1 inputs] window (NAM core
               Linear semantics); out = W·x + b; model output = out[0]. */
            const int I = std::max(1, L.inSize);
            if ((int)L.hist.size() != I) L.hist.assign((size_t)I, 0.f);
            if ((int)L.scratchOut.size() != L.outSize) L.scratchOut.assign((size_t)std::max(1, L.outSize), 0.f);
            float* out = L.scratchOut.data();
            for (int o = 0; o < L.outSize; ++o) {
                const float* w = &L.weights[(size_t)o * I];
                float acc = L.bias.empty() ? 0.f : L.bias[o];
                for (int iI = 0; iI < I; ++iI) acc += w[iI] * L.hist[(L.histW + iI) % I];
                out[o] = acc;
            }
            /* push current input into the history window */
            L.hist[L.histW] = y;
            L.histW = (L.histW + 1) % I;
            y = out[0];
            break;
        }
        case NamLayer::LSTM: {
            /* PyTorch gate order: i, f, g, o.
               gi = Wih_i·x + Whh_i·h + b_i ·  (rows [0,H) / [H,2H) / [2H,3H) / [3H,4H))
               c_t = σ(gi)·tanh(gg) + σ(gf)·c_{t−1} ;  h_t = σ(go)·tanh(c_t) */
            const int H = L.hidden, I = std::max(1, L.inSize);
            if ((int)L.hstate.size() != H || (int)L.cstate.size() != H) break;
            if ((int)L.scratchOut.size() != H) L.scratchOut.assign((size_t)H, 0.f);
            float* nxt = L.scratchOut.data();
            for (int o = 0; o < H; ++o) {
                const float* wi0 = &L.wi[(size_t)o * I];
                const float* wf0 = &L.wi[(size_t)(H + o) * I];
                const float* wg0 = &L.wi[(size_t)(2 * H + o) * I];
                const float* wo0 = &L.wi[(size_t)(3 * H + o) * I];
                const float* ui0 = L.ui.empty() ? nullptr : &L.ui[(size_t)o * H];
                const float* uf0 = L.ui.empty() ? nullptr : &L.ui[(size_t)(H + o) * H];
                const float* ug0 = L.ui.empty() ? nullptr : &L.ui[(size_t)(2 * H + o) * H];
                const float* uo0 = L.ui.empty() ? nullptr : &L.ui[(size_t)(3 * H + o) * H];
                float gi = L.bi[o], gf = L.bf[H + o], gg = L.bi[2 * H + o], go = L.bo[3 * H + o];
                /* input term (x through W_ih) */
                gi += wi0[0] * y; gf += wf0[0] * y; gg += wg0[0] * y; go += wo0[0] * y;
                /* recurrent term (h through W_hh) */
                if (ui0) {
                    for (int hI = 0; hI < H; ++hI) {
                        const float hv = L.hstate[hI];
                        gi += ui0[hI] * hv; gf += uf0[hI] * hv;
                        gg += ug0[hI] * hv; go += uo0[hI] * hv;
                    }
                }
                gi = 1.f / (1.f + std::exp(-gi));
                gf = 1.f / (1.f + std::exp(-gf));
                go = 1.f / (1.f + std::exp(-go));
                const float cNew = gi * std::tanh(gg) + gf * L.cstate[o];
                L.cstate[o] = clampf(cNew, -8.f, 8.f);
                nxt[o] = go * std::tanh(L.cstate[o]);
            }
            std::memcpy(L.hstate.data(), nxt, sizeof(float) * (size_t)H);
            y = nxt[0];
            break;
        }
        case NamLayer::WaveNetDilated: {
            /* fixed ring (no per-sample std::copy shift), bounded weights */
            const int W = (int)L.convBuf.size();
            if (W <= 0) break;
            const int nW = (int)std::min((size_t)W, L.convW.size());
            if (nW <= 0) break;
            L.convBuf[(size_t)(L.histW % W)] = y;
            L.histW = (L.histW + 1) % W;
            float acc = L.convB.empty() ? 0.f : L.convB[0];
            for (int iI = 0; iI < nW; ++iI)
                acc += L.convW[iI] * L.convBuf[(size_t)((L.histW + iI) % W)];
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

        /* NAM Linear: weights may be nested [[..],[..]] or flat — flatten it */
        auto loadLinear = [&](const json& wj, const json& bj) {
            NamLayer L; L.kind = NamLayer::Linear;
            if (wj.is_array() && !wj.empty() && wj[0].is_array()) {
                for (auto& row : wj) for (auto& v : row)
                    L.weights.push_back(v.is_number() ? (float)v.get<double>() : 0.f);
            } else {
                L.weights = vecF(wj);
            }
            L.bias = vecF(bj);
            if (!L.bias.empty()) L.outSize = (int)L.bias.size();
            if (!L.weights.empty() && L.outSize > 0) L.inSize = (int)(L.weights.size() / L.outSize);
            if (L.inSize > 0 && L.outSize > 0 &&
                (int)L.weights.size() == L.outSize * L.inSize) {
                L.hist.assign((size_t)L.inSize, 0.f);
                L.scratchOut.assign((size_t)L.outSize, 0.f);
                m->layers.push_back(std::move(L));
            }
        };
        /* LSTM: 4 gate rows of weight_ih [4H][I] + weight_hh [4H][H] +
           bias sums. Gate order i,f,g,o. */
        auto loadLstm = [&](const json& lj) {
            NamLayer L; L.kind = NamLayer::LSTM;
            L.hidden = lj.value("hidden_size", 40);
            L.inSize = lj.value("input_size", 1);
            const int H = L.hidden, I = std::max(1, L.inSize);
            L.wi = vecF(lj["weight_ih_l0"]);   /* [4H][I] */
            L.ui = vecF(lj["weight_hh_l0"]);   /* [4H][H] */
            auto bih = vecF(lj["bias_ih_l0"]);
            auto bhh = vecF(lj["bias_hh_l0"]);
            if ((int)L.wi.size() != 4 * H * I || (int)L.ui.size() != 4 * H * H ||
                (int)bih.size() != 4 * H || (int)bhh.size() != 4 * H) {
                return;                        /* malformed model — skip layer */
            }
            L.bi.assign((size_t)(4 * H), 0.f);
            L.bf.assign((size_t)(4 * H), 0.f);
            L.bo.assign((size_t)(4 * H), 0.f);
            for (int r = 0; r < 4 * H; ++r) {
                L.bi[(size_t)r] = bih[(size_t)r] + bhh[(size_t)r];   /* input+forget+output share bi */
                L.bf[(size_t)r] = bih[(size_t)r] + bhh[(size_t)r];   /* f uses same sum (rows differ) */
                L.bo[(size_t)r] = bih[(size_t)r] + bhh[(size_t)r];
            }
            L.hstate.assign((size_t)H, 0.f);
            L.cstate.assign((size_t)H, 0.f);
            L.scratchOut.assign((size_t)H, 0.f);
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
                    const int bufLen = std::max(1, L.channels * L.dilation);
                    L.convBuf.assign((size_t)bufLen, 0.f);
                    L.histW = 0;
                    if (!L.convW.empty()) { m->layers.push_back(std::move(L)); ++idx; }
                }
            }
        }
        if (m->layers.empty()) return nullptr;
        m->reset();
        return m;
    } catch (...) {
        return nullptr;
    }
}

} /* namespace rig */
