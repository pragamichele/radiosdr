// RadioSDR - Demodulatore AFSK 1200 / AX.25
// Licenza: GPL-2.0-or-later
#include "afsk.h"
#include <cmath>
#include <algorithm>

namespace dsp {

static const double TWO_PI = 6.283185307179586;

uint16_t AfskDemod::fcs(const uint8_t *d, int n) {
    uint16_t c = 0xFFFF;
    for (int i = 0; i < n; i++) {
        c ^= d[i];
        for (int k = 0; k < 8; k++) c = (c & 1) ? (c >> 1) ^ 0x8408 : c >> 1;
    }
    return c ^ 0xFFFF;
}

void AfskDemod::init(double fs) {
    fs_ = fs; sps_ = fs / 1200.0; N_ = (int)std::lround(sps_);
    for (auto &r : ring_) r.assign(N_, 0.f);
    rpos_ = 0; ph1_ = ph2_ = 0;
    w1_ = TWO_PI * 1200 / fs; w2_ = TWO_PI * 2200 / fs;
    for (float &v : sm) v = 0;
    // tre "twist" diversi per gestire la pre/de-enfasi dei trasmettitori
    const float g[3] = {0.5f, 1.f, 2.f};
    for (int i = 0; i < 3; i++) { sl_[i] = Slicer(); sl_[i].spaceGain = g[i]; }
}

void AfskDemod::process(const float *x, int n) {
    for (int k = 0; k < n; k++, t_++) {
        float v = x[k];
        agc_ = std::max(agc_ * 0.9999f, std::fabs(v));
        v /= agc_ + 1e-6f;
        // correlazione in quadratura su una finestra di un bit (somma mobile)
        float c1 = (float)std::cos(ph1_), s1 = (float)std::sin(ph1_);
        float c2 = (float)std::cos(ph2_), s2 = (float)std::sin(ph2_);
        ph1_ += w1_; if (ph1_ > TWO_PI) ph1_ -= TWO_PI;
        ph2_ += w2_; if (ph2_ > TWO_PI) ph2_ -= TWO_PI;
        float in[4] = {v * c1, v * s1, v * c2, v * s2};
        for (int i = 0; i < 4; i++) { sm[i] += in[i] - ring_[i][rpos_]; ring_[i][rpos_] = in[i]; }
        rpos_ = (rpos_ + 1) % N_;
        float mark = sm[0] * sm[0] + sm[1] * sm[1];
        float space = sm[2] * sm[2] + sm[3] * sm[3];
        for (auto &s : sl_) {
            float m = std::sqrt(mark), sp = std::sqrt(space) * s.spaceGain;
            onSample(s, (m - sp) / (m + sp + 1e-9f));
        }
    }
}

void AfskDemod::onSample(Slicer &s, float d) {
    int level = d > 0 ? 1 : 0;
    // PLL digitale: ogni transizione riallinea la fase verso il bordo del bit
    if (level != s.lastLevel) {
        double err = s.phase - 0.5;          // la transizione dovrebbe cadere a fase 0.5... spostata
        s.phase -= err * 0.3;
        s.lastLevel = level;
    }
    double prev = s.phase;
    s.phase += 1.0 / sps_;
    if (prev < 1.0 && s.phase >= 1.0) {
        s.phase -= 1.0;
        // NRZI: nessun cambio = 1, cambio = 0
        int bit = (level == s.prevBit) ? 1 : 0;
        s.prevBit = level;
        onBit(s, bit);
    }
}

void AfskDemod::onBit(Slicer &s, int b) {
    s.shift = (uint8_t)((s.shift >> 1) | (b << 7));
    if (s.shift == 0x7E) {           // flag HDLC
        if (s.inFrame && s.frame.size() >= 17) endFrame(s);
        s.frame.clear(); s.cur = 0; s.nbits = 0; s.ones = 0; s.inFrame = true;
        return;
    }
    if (!s.inFrame) return;
    if (b) {
        if (++s.ones > 6) { s.inFrame = false; return; }  // abort
    } else {
        if (s.ones == 5) { s.ones = 0; return; }   // bit di riempimento
        s.ones = 0;
    }
    s.cur = (uint8_t)((s.cur >> 1) | (b << 7));
    if (++s.nbits == 8) {
        s.frame.push_back(s.cur);
        s.nbits = 0;
        if (s.frame.size() > 400) s.inFrame = false;
    }
}

void AfskDemod::endFrame(Slicer &s) {
    // l'ultimo bit del flag (sei 1 + 0) è già entrato nel registro: i 7 bit spuri non formano un byte
    auto &f = s.frame;
    if (f.size() < 17) return;
    int n = (int)f.size() - 2;
    uint16_t got = f[n] | (f[n + 1] << 8);
    if (fcs(f.data(), n) != got) return;
    std::vector<uint8_t> fr(f.begin(), f.begin() + n);
    std::lock_guard<std::mutex> lk(mtx_);
    // scarta i duplicati prodotti dagli altri slicer
    if (fr == lastFrame_ && t_ - lastTime_ < (long long)(fs_ * 0.3)) return;
    lastFrame_ = fr; lastTime_ = t_;
    if (out_.size() < 200) out_.push_back(fr);
}

std::vector<std::vector<uint8_t>> AfskDemod::take() {
    std::lock_guard<std::mutex> lk(mtx_);
    std::vector<std::vector<uint8_t>> r;
    r.swap(out_);
    return r;
}

} // namespace dsp
