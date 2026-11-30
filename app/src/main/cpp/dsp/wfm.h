// RadioSDR - Demodulatore FM broadcast stereo con RDS
// Licenza: GPL-2.0-or-later
#pragma once
#include "dsp.h"
#include "rds.h"
#include <atomic>

namespace dsp {

class WfmDemod {
public:
    // fsIf deve essere 240 kHz; uscita audio 48 kHz
    void init(double fsIf, double deemphUs = 50.0);
    // ritorna il numero di frame stereo scritti in outLR (interleaved L,R)
    int process(const Cpx *in, int n, float *outLR);
    void setStereoEnabled(bool e) { stereoEnabled_ = e; }
    bool stereo() const { return stereo_; }
    float pilotLevel() const { return pilotLock_; }
    // scostamento medio della portante (Hz): misura l'errore di frequenza del quarzo
    float carrierOffsetHz() const { return (float)(dc_ * 75000.0); }
    RdsDecoder &rds() { return rds_; }
    static constexpr int AUDIO_DECIM = 5;
private:
    double fs_ = 240000;
    FmDemod fm_;
    Biquad pilotBp_, pilotBp2_;
    double ph_ = 0, w0_ = 0, dw_ = 0, kp_ = 0, ki_ = 0, amp_ = 0.1, lock_ = 0;
    float pilotLock_ = 0;
    double dc_ = 0;
    bool stereo_ = false;
    std::atomic<bool> stereoEnabled_{true};
    FirDecimR lpr_, lmr_;
    FirDecimC rdsLp_;
    Deemph deL_, deR_;
    RdsDecoder rds_;
    std::vector<float> mpx_, a_, b_, oa_, ob_;
    std::vector<Cpx> rdsIn_, rdsOut_;
};

} // namespace dsp
