// RadioSDR - Canale a banda stretta (NFM) con squelch a rumore, CTCSS e DCS
// Licenza: GPL-2.0-or-later
#pragma once
#include "dsp.h"
#include <atomic>

namespace dsp {

extern const float CTCSS_TONES[50];
extern const int DCS_CODES[104];       // codici ottali standard (come interi, es. 023 ottale)
uint32_t dcsCodeword(int code);        // parola Golay a 23 bit, bit0 = primo trasmesso

struct ChanCfg {
    bool enabled = false;
    double offset = 0;      // Hz rispetto al centro
    int bw = 12500;         // 12500 (stretta) o 25000 (larga)
    int sql = 3;            // 0 = aperto, 1..9
    int toneType = 0;       // 0 nessuno, 1 CTCSS, 2 DCS
    int toneVal = 0;        // CTCSS in decimi di Hz (885 = 88,5) o codice DCS (ottale come intero)
    bool deemph = true;
    int mode = 0;           // 0 NFM, 1 AM
};

class CtcssDetector {
public:
    void init(double fs);
    // ritorna true se è stata fatta una nuova analisi
    bool push(float x);
    int best() const { return best_; }       // indice del tono, -1 se nessuno
    float ratio() const { return ratio_; }
private:
    double fs_ = 2400;
    std::vector<float> buf_, win_;
    std::vector<double> coef_;
    int pos_ = 0, cnt_ = 0, hop_ = 240, N_ = 1440;
    int best_ = -1; float ratio_ = 0; double sumW_ = 0, sumW2_ = 0;
};

class DcsDecoder {
public:
    void init(double fs);
    // ritorna il codice rilevato (o -1) quando una parola a 23 bit corrisponde
    int push(float x);
    uint32_t word() const { return reg_; }
private:
    double fs_ = 2400, bitStep_ = 0, phase_ = 0, mean_ = 0;
    float prev_ = 0;
    uint32_t reg_ = 0;
    int bits_ = 0;
};

class NarrowChannel {
public:
    void init(double fsIn);
    void setConfig(const ChanCfg &c);
    const ChanCfg &config() const { return cfg_; }
    // uscita audio mono 48 kHz (silenzio se lo squelch è chiuso); ritorna i campioni
    int process(const Cpx *in, int n, float *out);
    // uscita grezza del discriminatore (48 kHz) dell'ultimo blocco, per i decoder dati
    const float *lastDemod() const { return dem_.data(); }
    int lastCount() const { return lastN_; }
    std::atomic<float> levelDb{-120}, noiseDb{0};
    std::atomic<bool> open{false}, carrier{false};
    std::atomic<int> ctcssIdx{-1}, dcsCode{-1};
    static constexpr int AUDIO_RATE = 48000;
    // soglie di rumore (dB) per i livelli di squelch 1..9 (calibrate con test sintetici)
    static float squelchThreshold(int level);
    // rumore di fondo del canale stimato dallo spettro (dBFS), usato dallo squelch AM
    void setNoiseFloor(float db) { floorDb_ = db; }
    static constexpr float AM_FLOOR_CAL = 1.0f;
    static constexpr float NOISE_REF_N = -4.05f, NOISE_REF_W = -6.79f;
private:
    int processAm(int nc, float *out);
    double fsIn_ = 2400000;
    ChanCfg cfg_;
    Nco nco_;
    DecimChain chain_;
    FirDecimC chan_;
    FmDemod fm_;
    Biquad hp1_, hp2_, lp1_, lp2_, nb1_, nb2_;
    Deemph de_;
    FirDecimR sub1_, sub2_;
    float subHpY_ = 0, subHpX_ = 0;
    CtcssDetector ctcss_;
    DcsDecoder dcs_;
    double noisePow_ = 1, noiseA_ = 0.002;
    float floorDb_ = -100;
    double amMean_ = 0, levelS_ = 1e-10;
    bool sqlOpen_ = false;
    int closeCnt_ = 0;
    long long t_ = 0, lastTone_ = -1000000, lastDcs_ = -1000000;
    uint32_t dcsTarget_ = 0;
    float gain_ = 0;
    std::vector<float> delay_;
    int dpos_ = 0;
    std::vector<Cpx> work_, ifb_, ch_;
    std::vector<float> dem_, s1_, s2_;
    int lastN_ = 0;
};

} // namespace dsp
