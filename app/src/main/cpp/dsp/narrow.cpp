// RadioSDR - Canale NFM con squelch, CTCSS, DCS
// Licenza: GPL-2.0-or-later
// Equazioni di parità DCS da onfreq.com/syntorx (riprese anche in SDRangel, GPL).
#include "narrow.h"
#include <map>

namespace dsp {

const float CTCSS_TONES[50] = {
    67.0f, 69.3f, 71.9f, 74.4f, 77.0f, 79.7f, 82.5f, 85.4f, 88.5f, 91.5f, 94.8f, 97.4f, 100.0f,
    103.5f, 107.2f, 110.9f, 114.8f, 118.8f, 123.0f, 127.3f, 131.8f, 136.5f, 141.3f, 146.2f, 151.4f,
    156.7f, 159.8f, 162.2f, 165.5f, 167.9f, 171.3f, 173.8f, 177.3f, 179.9f, 183.5f, 186.2f, 189.9f,
    192.8f, 196.6f, 199.5f, 203.5f, 206.5f, 210.7f, 218.1f, 225.7f, 229.1f, 233.6f, 241.8f, 250.3f, 254.1f};

const int DCS_CODES[104] = {
    023, 025, 026, 031, 032, 036, 043, 047, 051, 053, 054, 065, 071, 072, 073, 074, 0114, 0115, 0116,
    0122, 0125, 0131, 0132, 0134, 0143, 0145, 0152, 0155, 0156, 0162, 0165, 0172, 0174, 0205, 0212,
    0223, 0225, 0226, 0243, 0244, 0245, 0246, 0251, 0252, 0255, 0261, 0263, 0265, 0266, 0271, 0274,
    0306, 0311, 0315, 0325, 0331, 0332, 0343, 0346, 0351, 0356, 0364, 0365, 0371, 0411, 0412, 0413,
    0423, 0431, 0432, 0445, 0446, 0452, 0454, 0455, 0462, 0464, 0465, 0466, 0503, 0506, 0516, 0523,
    0526, 0532, 0546, 0565, 0606, 0612, 0624, 0627, 0631, 0632, 0654, 0662, 0664, 0703, 0712, 0723,
    0731, 0732, 0734, 0743, 0754};

static int par(unsigned v) { return __builtin_popcount(v) & 1; }

uint32_t dcsCodeword(int c) {
    unsigned d = (unsigned)c & 0x1FF;
    unsigned p[11];
    p[0] = par(d & 0b10011111);
    p[1] = par(d & 0b100111110) ^ 1;
    p[2] = par(d & 0b11100011);
    p[3] = par(d & 0b111000110) ^ 1;
    p[4] = par(d & 0b100010011) ^ 1;
    p[5] = par(d & 0b10111001) ^ 1;
    p[6] = par(d & 0b111101101);
    p[7] = par(d & 0b111011010);
    p[8] = par(d & 0b110110100);
    p[9] = par(d & 0b101101000) ^ 1;
    p[10] = par(d & 0b1001111) ^ 1;
    uint32_t w = d | (1u << 11);   // bit 9,10 = 0, bit 11 = 1
    for (int i = 0; i < 11; i++) w |= p[i] << (12 + i);
    return w;
}

static const std::map<uint32_t, int> &dcsTable() {
    static std::map<uint32_t, int> t = [] {
        std::map<uint32_t, int> m;
        for (int c : DCS_CODES) m[(~dcsCodeword(c)) & 0x7FFFFF] = c | 0x1000; // polarità invertita
        for (int c : DCS_CODES) m[dcsCodeword(c)] = c;                        // normale (prevale)
        return m;
    }();
    return t;
}

// ---------------------------------------------------------------- CTCSS
void CtcssDetector::init(double fs) {
    fs_ = fs; N_ = (int)(fs * 0.6); hop_ = (int)(fs * 0.1);
    buf_.assign(N_, 0); win_.resize(N_); coef_.resize(50);
    sumW_ = sumW2_ = 0;
    for (int i = 0; i < N_; i++) {
        win_[i] = (float)(0.5 - 0.5 * std::cos(2 * PI * i / (N_ - 1)));
        sumW_ += win_[i]; sumW2_ += win_[i] * win_[i];
    }
    for (int k = 0; k < 50; k++) coef_[k] = 2 * std::cos(2 * PI * CTCSS_TONES[k] / fs_);
    pos_ = 0; cnt_ = 0; best_ = -1; ratio_ = 0;
}

bool CtcssDetector::push(float x) {
    buf_[pos_] = x;
    pos_ = (pos_ + 1) % N_;
    if (++cnt_ < hop_) return false;
    cnt_ = 0;
    double e = 0;
    static thread_local std::vector<float> xw;
    xw.resize(N_);
    for (int i = 0; i < N_; i++) { float v = buf_[(pos_ + i) % N_] * win_[i]; xw[i] = v; e += (double)v * v; }
    double ptot = e / sumW2_;
    int bi = -1; double bp = 0;
    for (int k = 0; k < 50; k++) {
        double s1 = 0, s2 = 0, c = coef_[k];
        for (int i = 0; i < N_; i++) { double s0 = xw[i] + c * s1 - s2; s2 = s1; s1 = s0; }
        double pw = s1 * s1 + s2 * s2 - c * s1 * s2;   // |X|^2
        double a = 2 * std::sqrt(std::max(pw, 0.0)) / sumW_;
        double pk = a * a / 2;
        if (pk > bp) { bp = pk; bi = k; }
    }
    ratio_ = ptot > 1e-12 ? (float)(bp / ptot) : 0.f;
    best_ = ratio_ > 0.25f ? bi : -1;
    return true;
}

// ---------------------------------------------------------------- DCS
void DcsDecoder::init(double fs) { fs_ = fs; bitStep_ = 134.4 / fs; phase_ = 0; mean_ = 0; prev_ = 0; reg_ = 0; bits_ = 0; }

int DcsDecoder::push(float x) {
    mean_ = mean_ * 0.9995 + x * 0.0005;   // segue l'offset DC (scostamento di frequenza)
    float v = x - (float)mean_;
    if ((prev_ < 0 && v >= 0) || (prev_ > 0 && v <= 0)) phase_ = 0;  // transizione = inizio bit
    prev_ = v;
    double ph0 = phase_;
    phase_ += bitStep_;
    int found = -1;
    if (ph0 < 0.5 && phase_ >= 0.5) {
        uint32_t b = v > 0 ? 1 : 0;
        reg_ = (reg_ >> 1) | (b << 22);
        if (++bits_ >= 23) {
            found = -2;  // nuova parola completa, non riconosciuta
            auto &t = dcsTable();
            auto it = t.find(reg_);
            if (it != t.end()) found = it->second;
        }
    }
    if (phase_ >= 1.0) phase_ -= 1.0;
    return found;
}

// ---------------------------------------------------------------- canale
float NarrowChannel::squelchThreshold(int level) {
    // rumore HF in dB (0 dB = solo rumore). Livello 1 apre con segnali molto deboli.
    static const float thr[10] = {100, -3.0f, -5.0f, -7.0f, -9.0f, -11.0f, -13.0f, -16.0f, -19.0f, -23.0f};
    return thr[std::min(9, std::max(0, level))];
}

void NarrowChannel::init(double fsIn) {
    fsIn_ = fsIn;
    chain_.init(fsIn, (int)std::lround(fsIn / AUDIO_RATE), 12000);
    sub1_.init(lowpass(AUDIO_RATE, 400, 1600, 60), 10);
    sub2_.init(lowpass(4800, 290, 120, 60), 2);
    ctcss_.init(2400);
    dcs_.init(2400);
    delay_.assign(AUDIO_RATE / 20, 0.f);  // 50 ms: elimina la coda di rumore alla chiusura
    dpos_ = 0;
    noisePow_ = 1; sqlOpen_ = false; closeCnt_ = 0; t_ = 0; lastTone_ = -1000000; gain_ = 0;
    ChanCfg c = cfg_; cfg_.bw = -1; setConfig(c);
}

void NarrowChannel::setConfig(const ChanCfg &c) {
    bool filt = c.bw != cfg_.bw || c.mode != cfg_.mode;
    cfg_ = c;
    nco_.set(c.offset, fsIn_);
    if (filt) {
        bool wide = c.bw >= 25000;
        if (c.mode == 1) {   // AM: 8,33 kHz -> ±3,4 kHz, altrimenti ±4,5 kHz
            bool n833 = c.bw < 9000;
            chan_.init(lowpass(AUDIO_RATE, n833 ? 3600 : 4700, n833 ? 1400 : 2000, 60), 1);
        } else
            chan_.init(lowpass(AUDIO_RATE, wide ? 9500 : 6000, wide ? 3000 : 2000, 60), 1);
        fm_.setGain((float)(AUDIO_RATE / (2 * PI * (wide ? 5000.0 : 2500.0))));
        double nc = wide ? 7500 : 5000;
        nb1_.bandpass(AUDIO_RATE, nc, 2.5); nb2_.bandpass(AUDIO_RATE, nc, 2.5);
        hp1_.highpass(AUDIO_RATE, 300, 0.541); hp2_.highpass(AUDIO_RATE, 300, 1.307);
        double lpf = (c.mode == 1 && c.bw < 9000) ? 2700 : 3000;
        lp1_.lowpass(AUDIO_RATE, lpf, 0.541); lp2_.lowpass(AUDIO_RATE, lpf, 1.307);
        de_.init(AUDIO_RATE, 750);
    }
    lastTone_ = -1000000;
    dcsTarget_ = dcsCodeword(c.toneVal);
}

int NarrowChannel::process(const Cpx *in, int n, float *out) {
    if ((int)work_.size() < n) { work_.resize(n); ifb_.resize(n); ch_.resize(n); dem_.resize(n); s1_.resize(n); s2_.resize(n); }
    memcpy(work_.data(), in, n * sizeof(Cpx));
    nco_.mix(work_.data(), n);
    int ni = chain_.process(work_.data(), n, ifb_.data());
    int nc = chan_.process(ifb_.data(), ni, ch_.data());
    double p = 0;
    for (int k = 0; k < nc; k++) p += ch_[k].r * ch_[k].r + ch_[k].i * ch_[k].i;
    if (nc > 0) levelDb = (float)(10 * std::log10(p / nc + 1e-20));
    if (cfg_.mode == 1) { lastN_ = 0; return processAm(nc, out); }
    fm_.process(ch_.data(), nc, dem_.data());
    lastN_ = nc;

    // sub-audio: CTCSS / DCS
    int n1 = sub1_.process(dem_.data(), nc, s1_.data());
    int n2 = sub2_.process(s1_.data(), n1, s2_.data());
    for (int k = 0; k < n2; k++) {
        float x = s2_[k];
        // passa-alto 30 Hz per il CTCSS
        float y = 0.926f * (subHpY_ + x - subHpX_);
        subHpX_ = x; subHpY_ = y;
        if (ctcss_.push(y)) {
            int b = ctcss_.best();
            ctcssIdx = b;
            if (cfg_.toneType == 1 && b >= 0 && std::lround(CTCSS_TONES[b] * 10) == cfg_.toneVal) lastTone_ = t_;
        }
        int d = dcs_.push(x);
        if (d != -1) {
            if (d >= 0 && !(cfg_.toneType == 2 && t_ - lastTone_ < AUDIO_RATE / 2)) { dcsCode = d; lastDcs_ = t_; }
            uint32_t r = dcs_.word();
            if (cfg_.toneType == 2 && (r == dcsTarget_ || r == (~dcsTarget_ & 0x7FFFFF))) {
                lastTone_ = t_; lastDcs_ = t_; dcsCode = cfg_.toneVal | (r == dcsTarget_ ? 0 : 0x1000);
            }
        }
    }

    const double aN = noiseA_;
    const float thr = squelchThreshold(cfg_.sql);
    for (int k = 0; k < nc; k++, t_++) {
        float x = dem_[k];
        float nz = nb2_.step(nb1_.step(x));
        noisePow_ = noisePow_ * (1 - aN) + nz * nz * aN;
        // audio vocale: 300-3000 Hz, de-enfasi
        float a = lp2_.step(lp1_.step(hp2_.step(hp1_.step(x))));
        if (cfg_.deemph) a = de_.step(a) * 3.0f;
        float delayed = delay_[dpos_];
        delay_[dpos_] = a;
        dpos_ = (dpos_ + 1) % (int)delay_.size();
        if ((k & 31) == 0) {
            // rumore normalizzato: 0 dB = assenza di segnale
            float nd = (float)(10 * std::log10(noisePow_ + 1e-12)) - (cfg_.bw >= 25000 ? NOISE_REF_W : NOISE_REF_N);
            noiseDb = nd;
            bool carrierNow = nd < thr;
            if (cfg_.sql == 0) carrierNow = true;
            if (carrierNow) { sqlOpen_ = true; closeCnt_ = 0; }
            else if (sqlOpen_ && nd > thr + 1.5f) { if (++closeCnt_ > 40) sqlOpen_ = false; } // ~27 ms
            carrier = sqlOpen_;
            bool toneOk = cfg_.toneType == 0 || (t_ - lastTone_) < AUDIO_RATE * 6 / 10;
            open = sqlOpen_ && toneOk;
            if (t_ - lastDcs_ > AUDIO_RATE) dcsCode = -1;
        }
        float target = open ? 1.f : 0.f;
        gain_ += (target - gain_) * 0.01f;   // rampa ~2 ms
        out[k] = delayed * gain_;
    }
    return nc;
}

// Demodulazione AM a inviluppo con AGC (normalizza sulla portante) e squelch sul livello
int NarrowChannel::processAm(int nc, float *out) {
    const float thr = -squelchThreshold(cfg_.sql);   // dB sopra il rumore
    // larghezza di banda equivalente di rumore del filtro di canale
    double bn = cfg_.bw < 9000 ? 2 * 3600.0 : 2 * 4700.0;
    // floorDb_ = potenza totale di rumore stimata (dBFS su tutta la banda acquisita)
    double noiseCh = floorDb_ + AM_FLOOR_CAL + 10 * std::log10(bn / fsIn_);
    for (int k = 0; k < nc; k++, t_++) {
        double pw = (double)ch_[k].r * ch_[k].r + (double)ch_[k].i * ch_[k].i;
        double env = std::sqrt(pw);
        amMean_ += (env - amMean_) * 0.0005;          // ~40 ms
        levelS_ += (pw - levelS_) * 0.002;
        float a = (float)((env - amMean_) / (amMean_ + 1e-9));
        a = lp2_.step(lp1_.step(hp2_.step(hp1_.step(a)))) * 0.8f;
        if (a > 1.5f) a = 1.5f; else if (a < -1.5f) a = -1.5f;
        float delayed = delay_[dpos_];
        delay_[dpos_] = a;
        dpos_ = (dpos_ + 1) % (int)delay_.size();
        if ((k & 31) == 0) {
            float snr = (float)(10 * std::log10(levelS_ + 1e-20) - noiseCh);
            noiseDb = -snr;
            bool c = cfg_.sql == 0 || snr > thr;
            if (c) { sqlOpen_ = true; closeCnt_ = 0; }
            else if (sqlOpen_ && snr < thr - 1.5f) { if (++closeCnt_ > 40) sqlOpen_ = false; }
            carrier = sqlOpen_;
            open = sqlOpen_;
        }
        gain_ += ((open ? 1.f : 0.f) - gain_) * 0.01f;
        out[k] = delayed * gain_;
    }
    ctcssIdx = -1; dcsCode = -1;
    return nc;
}

} // namespace dsp
