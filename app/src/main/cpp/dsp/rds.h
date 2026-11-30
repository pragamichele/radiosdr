// RadioSDR - Demodulatore e decoder RDS (EN 50067 / IEC 62106)
// Licenza: GPL-2.0-or-later
#pragma once
#include "dsp.h"
#include <mutex>
#include <string>

namespace dsp {

struct RdsInfo {
    bool sync = false;
    int pi = -1, pty = -1;
    bool tp = false, ta = false, ms = false;
    std::string ps, rt, clock;
    uint32_t groups = 0, errors = 0;
};

class RdsDecoder {
public:
    // fs: frequenza di campionamento della banda base complessa RDS (es. 24 kHz)
    void init(double fs);
    void reset();
    void process(const Cpx *in, int n);
    RdsInfo info();
    // per test
    uint32_t groupsDecoded() const { return groups_; }
private:
    void onSymbol(float v);
    void onBit(int b);
    void onGroup(const uint16_t blk[4], const bool ok[4]);
    static uint16_t syndrome16(uint16_t data);
    bool checkBlock(uint32_t reg, int type) const;

    double fs_ = 24000, sps_ = 0;
    // Costas
    double ph_ = 0, freq_ = 0, pwr_ = 1e-6;
    // filtro adattato bifase
    std::vector<float> mfBuf_;
    int mfPos_ = 0, mfHalf_ = 10, mfCnt_ = 0;
    float mfSum1_ = 0, mfSum2_ = 0;
    // sincronismo di simbolo (Gardner)
    double tNext_ = 0, tMid_ = 0, t_ = 0;
    float prevSample_ = 0, prevSym_ = 0, midVal_ = 0, symPwr_ = 1e-6f;
    bool midTaken_ = false;
    int prevBit_ = 0;
    // sincronismo di blocco
    uint32_t reg_ = 0;
    bool synced_ = false;
    int bitCnt_ = 0, expect_ = 0;
    long long bitsTotal_ = 0, lastPos_ = -1;
    int lastType_ = -1;
    uint16_t blk_[4]{};
    bool ok_[4]{};
    int blkErr_ = 0, blkTot_ = 0;
    // stato decodificato
    std::mutex mtx_;
    int pi_ = -1, pty_ = -1;
    bool tp_ = false, ta_ = false, ms_ = false;
    uint8_t ps_[8]{}, psNew_[8]{};
    int psMask_ = 0;
    bool psValid_ = false;
    uint8_t rt_[64]{};
    uint64_t rtMask_ = 0;
    int rtAb_ = -1;
    std::string clock_;
    uint32_t groups_ = 0, errors_ = 0;
};

} // namespace dsp
