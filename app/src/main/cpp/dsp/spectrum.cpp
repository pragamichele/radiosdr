// RadioSDR - Analizzatore di spettro
// Licenza: GPL-2.0-or-later
#include "spectrum.h"
#include <cstdlib>

namespace dsp {

Spectrum::~Spectrum() { if (cfg_) kiss_fft_free(cfg_); }

void Spectrum::init(int fftSize, double fs, double fps, int maxFftPerFrame) {
    std::lock_guard<std::mutex> lk(mtx_);
    if (cfg_) kiss_fft_free(cfg_);
    n_ = fftSize;
    cfg_ = kiss_fft_alloc(n_, 0, nullptr, nullptr);
    in_.assign(n_, {0, 0}); out_.assign(n_, {0, 0});
    win_.resize(n_); acc_.assign(n_, 0); smooth_.assign(n_, -120); pub_.assign(n_, -120);
    double sw = 0;
    for (int i = 0; i < n_; i++) {   // Blackman-Harris a 4 termini
        double x = 2 * PI * i / (n_ - 1);
        win_[i] = (float)(0.35875 - 0.48829 * std::cos(x) + 0.14128 * std::cos(2 * x) - 0.01168 * std::cos(3 * x));
        sw += win_[i];
    }
    norm_ = (float)(1.0 / (sw * sw));
    double sw2 = 0; for (int i = 0; i < n_; i++) sw2 += (double)win_[i] * win_[i];
    binOff_ = (float)(10 * std::log10(sw2 / (sw * sw)));  // ENBW/N
    fill_ = 0; cnt_ = 0; maxPerFrame_ = maxFftPerFrame;
    samplesPerFrame_ = fs / fps; sinceFrame_ = 0;
    // campioni da saltare tra una FFT e l'altra per limitare il carico
    double perFrame = samplesPerFrame_ / n_;
    skip_ = perFrame > maxPerFrame_ ? (samplesPerFrame_ - maxPerFrame_ * n_) / maxPerFrame_ : 0;
    first_ = true;
}

void Spectrum::feed(const Cpx *x, int n) {
    int k = 0;
    while (k < n) {
        if (skipLeft_ > 0) {
            int s = (int)std::min<double>(skipLeft_, n - k);
            if (s <= 0) s = 1;
            skipLeft_ -= s; k += s; sinceFrame_ += s;
            if (sinceFrame_ >= samplesPerFrame_) publish();
            continue;
        }
        int take = std::min(n - k, n_ - fill_);
        for (int i = 0; i < take; i++) {
            in_[fill_ + i].r = x[k + i].r * win_[fill_ + i];
            in_[fill_ + i].i = x[k + i].i * win_[fill_ + i];
        }
        fill_ += take; k += take; sinceFrame_ += take;
        if (fill_ == n_) {
            computeFft();
            fill_ = 0;
            skipLeft_ = skip_;
        }
        if (sinceFrame_ >= samplesPerFrame_) publish();
    }
}

void Spectrum::computeFft() {
    kiss_fft(cfg_, in_.data(), out_.data());
    for (int i = 0; i < n_; i++) acc_[i] += out_[i].r * out_[i].r + out_[i].i * out_[i].i;
    cnt_++;
}

void Spectrum::publish() {
    sinceFrame_ = 0;
    if (cnt_ == 0) return;
    float a = first_ ? 0.f : avg_;
    first_ = false;
    int h = n_ / 2;
    float sc = norm_ / cnt_;
    for (int i = 0; i < n_; i++) {
        float p = acc_[(i + h) % n_] * sc;
        float db = 10.f * std::log10(p + 1e-20f);
        smooth_[i] = smooth_[i] * a + db * (1.f - a);
        acc_[(i + h) % n_] = 0;
    }
    cnt_ = 0;
    // rumore di fondo sul 70% centrale: ai bordi il filtro del sintonizzatore attenua e falserebbe la stima
    int e0 = n_ * 15 / 100, e1 = n_ - e0;
    tmp_.assign(smooth_.begin() + e0, smooth_.begin() + e1);
    std::nth_element(tmp_.begin(), tmp_.begin() + tmp_.size() / 5, tmp_.end());
    floor_ = tmp_[tmp_.size() / 5];
    std::lock_guard<std::mutex> lk(mtx_);
    pub_ = smooth_;
    frame_++;
}

long long Spectrum::get(float *out, int maxN) {
    std::lock_guard<std::mutex> lk(mtx_);
    if ((int)pub_.size() != maxN) return -1;  // dimensione FFT in cambiamento
    int n = maxN;
    memcpy(out, pub_.data(), n * sizeof(float));
    return frame_;
}

} // namespace dsp
