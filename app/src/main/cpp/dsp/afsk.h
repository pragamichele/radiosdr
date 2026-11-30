// RadioSDR - Demodulatore AFSK 1200 (Bell 202) e deframer HDLC/AX.25 per APRS
// Licenza: GPL-2.0-or-later
#pragma once
#include <cstdint>
#include <vector>
#include <mutex>

namespace dsp {

class AfskDemod {
public:
    void init(double fs);
    void process(const float *x, int n);   // audio dal discriminatore FM
    std::vector<std::vector<uint8_t>> take();  // trame AX.25 valide (senza FCS)
    static uint16_t fcs(const uint8_t *d, int n);
private:
    struct Slicer {
        float spaceGain = 1;
        double phase = 0;
        int lastLevel = 0, prevBit = 0;
        uint8_t shift = 0;
        int ones = 0;
        std::vector<uint8_t> frame;
        uint8_t cur = 0; int nbits = 0;
        bool inFrame = false;
    };
    void onSample(Slicer &s, float d);
    void onBit(Slicer &s, int b);
    void endFrame(Slicer &s);
    double fs_ = 48000, sps_ = 40;
    std::vector<float> ring_[4];
    int rpos_ = 0, N_ = 40;
    double ph1_ = 0, ph2_ = 0, w1_ = 0, w2_ = 0;
    float sm[4] = {0, 0, 0, 0};
    float agc_ = 1e-3f;
    Slicer sl_[3];
    std::mutex mtx_;
    std::vector<std::vector<uint8_t>> out_;
    std::vector<uint8_t> lastFrame_;
    long long lastTime_ = 0, t_ = 0;
};

} // namespace dsp
