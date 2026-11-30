// RadioSDR - Demodulatore FM broadcast stereo con RDS
// Licenza: GPL-2.0-or-later
#include "wfm.h"

namespace dsp {

void WfmDemod::init(double fsIf, double deemphUs) {
    fs_ = fsIf;
    fm_.setGain((float)(fs_ / (2 * PI * 75000.0)));
    pilotBp_.bandpass(fs_, 19000, 15);
    pilotBp2_.bandpass(fs_, 19000, 15);
    w0_ = 2 * PI * 19000 / fs_;
    dw_ = 0;
    ph_ = 0;
    // PLL del secondo ordine, banda ~ 20 Hz
    double wn = 2 * PI * 20 / fs_, zeta = 0.707, kd = 0.5;
    kp_ = 2 * zeta * wn / kd;
    ki_ = wn * wn / kd;
    amp_ = 0.1; lock_ = 0; stereo_ = false; dc_ = 0;
    auto taps = lowpass(fs_, 16000, 4000, 60);  // 15 kHz utili, 19 kHz attenuati
    lpr_.init(taps, AUDIO_DECIM);
    lmr_.init(taps, AUDIO_DECIM);
    rdsLp_.init(lowpass(fs_, 2800, 2400, 50), 10);
    double fsa = fs_ / AUDIO_DECIM;
    deL_.init(fsa, deemphUs);
    deR_.init(fsa, deemphUs);
    rds_.init(fs_ / 10);
}

int WfmDemod::process(const Cpx *in, int n, float *outLR) {
    if ((int)mpx_.size() < n) {
        mpx_.resize(n); a_.resize(n); b_.resize(n); oa_.resize(n); ob_.resize(n);
        rdsIn_.resize(n); rdsOut_.resize(n);
    }
    fm_.process(in, n, mpx_.data());
    const float *m = mpx_.data();
    // media lenta dell'uscita del discriminatore (~1 s): audio, pilota e RDS hanno media nulla
    { double sum = 0; for (int k = 0; k < n; k++) sum += m[k]; double a = std::min(1.0, n / fs_); dc_ += (sum / std::max(n, 1) - dc_) * a; }
    float *lpr = a_.data(), *lmr = b_.data();
    for (int k = 0; k < n; k++) {
        float x = m[k];
        float p = pilotBp2_.step(pilotBp_.step(x));
        // ampiezza del pilota
        amp_ = amp_ * 0.9995 + std::fabs(p) * 0.0005 * (PI / 2);
        double a = amp_ > 1e-4 ? amp_ : 1e-4;
        double s = std::sin(ph_), c = std::cos(ph_);
        double e = -p * s / a;
        if (e > 1) e = 1; else if (e < -1) e = -1;
        dw_ += ki_ * e;
        double lim = 2 * PI * 50 / fs_;
        if (dw_ > lim) dw_ = lim; else if (dw_ < -lim) dw_ = -lim;
        ph_ += w0_ + dw_ + kp_ * e;
        if (ph_ > PI) ph_ -= 2 * PI;
        lock_ = lock_ * 0.9998 + 0.0002 * (p * c / a);
        // somma e differenza: 38 kHz = 2*fase pilota
        double s2 = 2 * s * c, c2 = c * c - s * s; // sin(2θ), cos(2θ)
        lpr[k] = x;
        lmr[k] = (float)(x * (-2.0 * s2));
        // RDS: 57 kHz = 3*fase pilota
        double c3 = c2 * c - s2 * s, s3 = s2 * c + c2 * s;
        rdsIn_[k].r = (float)(x * c3);
        rdsIn_[k].i = (float)(-x * s3);
    }
    pilotLock_ = (float)lock_;
    if (!stereo_ && lock_ > 0.35) stereo_ = true;
    else if (stereo_ && lock_ < 0.25) stereo_ = false;

    int na = lpr_.process(lpr, n, oa_.data());
    lmr_.process(lmr, n, ob_.data());
    bool st = stereo_ && stereoEnabled_;
    for (int k = 0; k < na; k++) {
        float l, r;
        if (st) { l = oa_[k] + ob_[k]; r = oa_[k] - ob_[k]; }
        else { l = r = oa_[k]; }
        outLR[2 * k] = deL_.step(l);
        outLR[2 * k + 1] = deR_.step(r);
    }
    int nr = rdsLp_.process(rdsIn_.data(), n, rdsOut_.data());
    rds_.process(rdsOut_.data(), nr);
    return na;
}

} // namespace dsp
