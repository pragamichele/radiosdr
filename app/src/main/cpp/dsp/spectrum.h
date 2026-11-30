// RadioSDR - Analizzatore di spettro (FFT con KissFFT)
// Licenza: GPL-2.0-or-later
#pragma once
#include "dsp.h"
#include <mutex>
#include <atomic>
#include "kiss_fft.h"

namespace dsp {

class Spectrum {
public:
    ~Spectrum();
    void init(int fftSize, double fs, double fps = 30.0, int maxFftPerFrame = 6);
    void feed(const Cpx *x, int n);
    // copia l'ultimo spettro in dB (DC al centro); ritorna l'id del frame
    long long get(float *out, int maxN);
    int size() const { return n_; }
    void setAveraging(float a) { avg_ = a; }
    // rumore di fondo per bin (20° percentile) e correzione per convertirlo in densità
    float floorDb() const { return floor_; }
    float binOffsetDb() const { return binOff_; }  // = 10log10(ENBW/N)
private:
    void computeFft();
    void publish();
    int n_ = 0;
    kiss_fft_cfg cfg_ = nullptr;
    std::vector<kiss_fft_cpx> in_, out_;
    std::vector<float> win_, acc_, smooth_, pub_;
    int fill_ = 0, cnt_ = 0, maxPerFrame_ = 6;
    double samplesPerFrame_ = 0, sinceFrame_ = 0, skip_ = 0, skipLeft_ = 0;
    float norm_ = 1, avg_ = 0.5f;
    bool first_ = true;
    std::mutex mtx_;
    long long frame_ = 0;
    std::atomic<float> floor_{-100};
    float binOff_ = 0;
    std::vector<float> tmp_;
};

} // namespace dsp
