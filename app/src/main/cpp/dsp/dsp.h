// RadioSDR - DSP di base (filtri FIR, decimatori, NCO, biquad)
// Licenza: GPL-2.0-or-later
#pragma once
#include <vector>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <algorithm>

namespace dsp {

struct Cpx { float r, i; };

constexpr double PI = 3.14159265358979323846;

inline double besselI0(double x) {
    double s = 1, t = 1;
    for (int k = 1; k < 60; k++) {
        double q = x / (2.0 * k);
        t *= q * q;
        s += t;
        if (t < 1e-14 * s) break;
    }
    return s;
}

// Filtro passa-basso FIR con finestra di Kaiser. Guadagno DC = 1.
inline std::vector<float> lowpass(double fs, double cutoff, double transition, double attenDb = 60.0, int maxTaps = 1023) {
    double dw = 2.0 * PI * transition / fs;
    int n = (int)std::ceil((attenDb - 7.95) / (2.285 * dw)) + 1;
    if (n < 5) n = 5;
    if (n > maxTaps) n = maxTaps;
    if ((n & 1) == 0) n++;
    double beta = attenDb > 50 ? 0.1102 * (attenDb - 8.7)
                : (attenDb >= 21 ? 0.5842 * std::pow(attenDb - 21, 0.4) + 0.07886 * (attenDb - 21) : 0.0);
    std::vector<float> h(n);
    double fc = cutoff / fs, sum = 0;
    int m = (n - 1) / 2;
    double i0b = besselI0(beta);
    for (int i = 0; i < n; i++) {
        int k = i - m;
        double s = (k == 0) ? 2.0 * fc : std::sin(2.0 * PI * fc * k) / (PI * k);
        double r = (double)k / m;
        double w = besselI0(beta * std::sqrt(std::max(0.0, 1.0 - r * r))) / i0b;
        h[i] = (float)(s * w);
        sum += h[i];
    }
    for (auto &v : h) v = (float)(v / sum);
    return h;
}

// FIR decimante complesso (anche D=1)
class FirDecimC {
public:
    FirDecimC() {}
    FirDecimC(const std::vector<float> &taps, int decim) { init(taps, decim); }
    void init(const std::vector<float> &taps, int decim) {
        taps_ = taps; n_ = (int)taps.size(); d_ = decim;
        buf_.assign(2 * n_, Cpx{0, 0}); pos_ = 0; ph_ = 0;
    }
    // ritorna il numero di campioni in uscita
    int process(const Cpx *in, int count, Cpx *out) {
        int o = 0;
        const float *t = taps_.data();
        for (int i = 0; i < count; i++) {
            if (--pos_ < 0) pos_ = n_ - 1;
            buf_[pos_] = in[i];
            buf_[pos_ + n_] = in[i];
            if (++ph_ >= d_) {
                ph_ = 0;
                const Cpx *b = &buf_[pos_];
                float ar = 0, ai = 0;
                for (int k = 0; k < n_; k++) { ar += t[k] * b[k].r; ai += t[k] * b[k].i; }
                out[o].r = ar; out[o].i = ai; o++;
            }
        }
        return o;
    }
    int decim() const { return d_; }
private:
    std::vector<float> taps_;
    std::vector<Cpx> buf_;
    int n_ = 0, d_ = 1, pos_ = 0, ph_ = 0;
};

// FIR decimante reale
class FirDecimR {
public:
    FirDecimR() {}
    FirDecimR(const std::vector<float> &taps, int decim) { init(taps, decim); }
    void init(const std::vector<float> &taps, int decim) {
        taps_ = taps; n_ = (int)taps.size(); d_ = decim;
        buf_.assign(2 * n_, 0.f); pos_ = 0; ph_ = 0;
    }
    int process(const float *in, int count, float *out) {
        int o = 0;
        const float *t = taps_.data();
        for (int i = 0; i < count; i++) {
            if (--pos_ < 0) pos_ = n_ - 1;
            buf_[pos_] = in[i];
            buf_[pos_ + n_] = in[i];
            if (++ph_ >= d_) {
                ph_ = 0;
                const float *b = &buf_[pos_];
                float a = 0;
                for (int k = 0; k < n_; k++) a += t[k] * b[k];
                out[o++] = a;
            }
        }
        return o;
    }
private:
    std::vector<float> taps_;
    std::vector<float> buf_;
    int n_ = 0, d_ = 1, pos_ = 0, ph_ = 0;
};

// Catena di decimazione multistadio per segnali complessi.
// passband: semi-banda utile da proteggere (Hz).
class DecimChain {
public:
    void init(double fsIn, int totalDecim, double passband, double attenDb = 60.0) {
        stages_.clear();
        std::vector<int> f;
        int d = totalDecim;
        const int cand[] = {5, 4, 3, 2};
        while (d > 1) {
            bool ok = false;
            for (int c : cand) if (d % c == 0) { f.push_back(c); d /= c; ok = true; break; }
            if (!ok) { f.push_back(d); d = 1; }
        }
        double r = fsIn;
        for (size_t s = 0; s < f.size(); s++) {
            double out = r / f[s];
            bool last = (s == f.size() - 1);
            double stop = last ? out / 2.0 : out - passband;
            double pass = std::min(passband, stop * 0.95);
            double cutoff = (pass + stop) / 2.0;
            stages_.emplace_back(lowpass(r, cutoff, stop - pass, attenDb), f[s]);
            r = out;
        }
        if (f.empty()) stages_.emplace_back(std::vector<float>{1.f}, 1);
        fsOut_ = r;
    }
    int process(const Cpx *in, int count, Cpx *out) {
        if (tmp_.size() < (size_t)count) { tmp_.resize(count); tmp2_.resize(count); }
        const Cpx *src = in;
        int n = count;
        for (size_t s = 0; s < stages_.size(); s++) {
            Cpx *dst = (s == stages_.size() - 1) ? out : ((s & 1) ? tmp2_.data() : tmp_.data());
            n = stages_[s].process(src, n, dst);
            src = dst;
        }
        return n;
    }
    double fsOut() const { return fsOut_; }
private:
    std::vector<FirDecimC> stages_;
    std::vector<Cpx> tmp_, tmp2_;
    double fsOut_ = 0;
};

// Oscillatore/mixer complesso: sposta il segnale di -freq
class Nco {
public:
    void set(double freq, double fs) {
        double w = -2.0 * PI * freq / fs;
        cr_ = std::cos(w); ci_ = std::sin(w);
    }
    void mix(Cpx *x, int n) {
        if (ci_ == 0.0 && cr_ == 1.0) return;
        for (int k = 0; k < n; k++) {
            float xr = x[k].r, xi = x[k].i;
            x[k].r = (float)(xr * pr_ - xi * pi_);
            x[k].i = (float)(xr * pi_ + xi * pr_);
            double nr = pr_ * cr_ - pi_ * ci_;
            double ni = pr_ * ci_ + pi_ * cr_;
            pr_ = nr; pi_ = ni;
        }
        double mag = std::sqrt(pr_ * pr_ + pi_ * pi_);
        pr_ /= mag; pi_ /= mag;
    }
private:
    double cr_ = 1, ci_ = 0, pr_ = 1, pi_ = 0;
};

// Biquad (RBJ)
class Biquad {
public:
    void bandpass(double fs, double f0, double q) {
        double w0 = 2 * PI * f0 / fs, al = std::sin(w0) / (2 * q), a0 = 1 + al;
        b0 = al / a0; b1 = 0; b2 = -al / a0; a1 = -2 * std::cos(w0) / a0; a2 = (1 - al) / a0;
        z1 = z2 = 0;
    }
    void lowpass(double fs, double f0, double q) {
        double w0 = 2 * PI * f0 / fs, al = std::sin(w0) / (2 * q), c = std::cos(w0), a0 = 1 + al;
        b0 = (1 - c) / 2 / a0; b1 = (1 - c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - al) / a0;
        z1 = z2 = 0;
    }
    void highpass(double fs, double f0, double q) {
        double w0 = 2 * PI * f0 / fs, al = std::sin(w0) / (2 * q), c = std::cos(w0), a0 = 1 + al;
        b0 = (1 + c) / 2 / a0; b1 = -(1 + c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - al) / a0;
        z1 = z2 = 0;
    }
    inline float step(float x) {
        double y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return (float)y;
    }
private:
    double b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0, z1 = 0, z2 = 0;
};

// De-enfasi a un polo
class Deemph {
public:
    void init(double fs, double tauUs) { a_ = (float)std::exp(-1.0 / (fs * tauUs * 1e-6)); y_ = 0; }
    inline float step(float x) { y_ = y_ * a_ + x * (1.f - a_); return y_; }
private:
    float a_ = 0, y_ = 0;
};

// Discriminatore FM polare
class FmDemod {
public:
    void setGain(float g) { gain_ = g; }
    void process(const Cpx *in, int n, float *out) {
        for (int k = 0; k < n; k++) {
            float re = in[k].r * pr_ + in[k].i * pi_;
            float im = in[k].i * pr_ - in[k].r * pi_;
            out[k] = std::atan2(im, re) * gain_;
            pr_ = in[k].r; pi_ = in[k].i;
        }
    }
private:
    float pr_ = 1, pi_ = 0, gain_ = 1;
};

} // namespace dsp
