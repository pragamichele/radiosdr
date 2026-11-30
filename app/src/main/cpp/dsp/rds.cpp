// RadioSDR - Demodulatore e decoder RDS
// Licenza: GPL-2.0-or-later
#include "rds.h"
#include <cstdio>

namespace dsp {

static const uint16_t OFFSET[5] = {0x0FC, 0x198, 0x168, 0x1B4, 0x350}; // A B C D C'
static const int RDS_POLY = 0x5B9;

void RdsDecoder::init(double fs) {
    fs_ = fs;
    sps_ = fs / 1187.5;
    mfHalf_ = (int)std::lround(sps_ / 2.0);
    mfBuf_.assign(2 * mfHalf_, 0.f);
    reset();
}

void RdsDecoder::reset() {
    ph_ = 0; freq_ = 0; pwr_ = 1e-6;
    std::fill(mfBuf_.begin(), mfBuf_.end(), 0.f);
    mfPos_ = 0; mfSum1_ = mfSum2_ = 0;
    t_ = 0; tNext_ = sps_; tMid_ = sps_ / 2; prevSample_ = 0; prevSym_ = 0; midVal_ = 0; symPwr_ = 1e-6f;
    prevBit_ = 0; reg_ = 0; synced_ = false; bitCnt_ = 0; expect_ = 0;
    bitsTotal_ = 0; lastPos_ = -1; lastType_ = -1; blkErr_ = 0; blkTot_ = 0;
    std::lock_guard<std::mutex> lk(mtx_);
    pi_ = -1; pty_ = -1; tp_ = ta_ = ms_ = false;
    memset(ps_, ' ', 8); memset(psNew_, ' ', 8); psMask_ = 0; psValid_ = false;
    memset(rt_, ' ', 64); rtMask_ = 0; rtAb_ = -1; clock_.clear();
    groups_ = 0; errors_ = 0;
}

void RdsDecoder::process(const Cpx *in, int n) {
    for (int k = 0; k < n; k++) {
        // Costas loop BPSK
        float c = (float)std::cos(ph_), s = (float)std::sin(ph_);
        float yr = in[k].r * c + in[k].i * s;
        float yi = in[k].i * c - in[k].r * s;
        float p = yr * yr + yi * yi;
        pwr_ = pwr_ * 0.999 + p * 0.001;
        double err = (yr * yi) / (pwr_ + 1e-12);
        if (err > 1) err = 1; else if (err < -1) err = -1;
        const double kp = 0.004, ki = 4e-6;
        freq_ += ki * err;
        if (freq_ > 0.01) freq_ = 0.01; else if (freq_ < -0.01) freq_ = -0.01;
        ph_ += freq_ + kp * err;
        if (ph_ > PI) ph_ -= 2 * PI; else if (ph_ < -PI) ph_ += 2 * PI;

        // filtro adattato bifase: somma prima metà - somma seconda metà
        // (buffer circolare di 2*half campioni)
        int L = 2 * mfHalf_;
        float old = mfBuf_[mfPos_];             // esce dalla finestra (più vecchio)
        float mid = mfBuf_[(mfPos_ + mfHalf_) % L]; // passa dalla metà recente a quella vecchia
        mfBuf_[mfPos_] = yr;
        mfPos_ = (mfPos_ + 1) % L;
        mfSum1_ += yr - mid;   // metà recente
        mfSum2_ += mid - old;  // metà vecchia
        if (++mfCnt_ >= 8192) { // ricalcolo per evitare deriva numerica
            mfCnt_ = 0; mfSum1_ = mfSum2_ = 0;
            for (int j = 0; j < mfHalf_; j++) { mfSum2_ += mfBuf_[(mfPos_ + j) % L]; mfSum1_ += mfBuf_[(mfPos_ + mfHalf_ + j) % L]; }
        }
        float v = mfSum2_ - mfSum1_;
        onSymbol(v);
    }
}

// Recupero del clock di simbolo con rilevatore di Gardner e interpolazione lineare
void RdsDecoder::onSymbol(float v) {
    t_ += 1.0;
    if (!midTaken_ && t_ >= tMid_) {
        double frac = 1.0 - (t_ - tMid_);
        midVal_ = prevSample_ + (float)frac * (v - prevSample_);
        midTaken_ = true;
    }
    if (t_ >= tNext_) {
        double frac = 1.0 - (t_ - tNext_);
        float sym = prevSample_ + (float)frac * (v - prevSample_);
        symPwr_ = symPwr_ * 0.99f + 0.01f * sym * sym;
        float e = midVal_ * (prevSym_ - sym) / (symPwr_ + 1e-12f);
        if (e > 1) e = 1; else if (e < -1) e = -1;
        double adj = 0.04 * e * sps_ * 0.25;
        double tS = tNext_;
        tNext_ = tS + sps_ + adj;
        tMid_ = tS + (sps_ + adj) / 2.0;
        midTaken_ = false;
        prevSym_ = sym;
        int b = sym > 0 ? 1 : 0;
        onBit(b ^ prevBit_);  // decodifica differenziale
        prevBit_ = b;
        // evita la crescita illimitata dei contatori
        if (t_ > 1e6) { t_ -= 1e6; tNext_ -= 1e6; tMid_ -= 1e6; }
    }
    prevSample_ = v;
}

uint16_t RdsDecoder::syndrome16(uint16_t data) {
    uint32_t reg = 0;
    for (int i = 16; i > 0; i--) {
        reg = (reg << 1) | ((data >> (i - 1)) & 1);
        if (reg & (1 << 10)) reg ^= RDS_POLY;
    }
    for (int i = 10; i > 0; i--) {
        reg <<= 1;
        if (reg & (1 << 10)) reg ^= RDS_POLY;
    }
    return (uint16_t)(reg & 0x3FF);
}

bool RdsDecoder::checkBlock(uint32_t reg, int type) const {
    uint16_t data = (uint16_t)((reg >> 10) & 0xFFFF);
    uint16_t chk = (uint16_t)(reg & 0x3FF);
    return (syndrome16(data) ^ OFFSET[type]) == chk;
}

void RdsDecoder::onBit(int b) {
    reg_ = ((reg_ << 1) | (uint32_t)b) & 0x3FFFFFF;
    bitsTotal_++;
    if (!synced_) {
        for (int t = 0; t < 5; t++) {
            if (!checkBlock(reg_, t)) continue;
            int idx = (t == 4) ? 2 : t;
            if (lastPos_ >= 0) {
                long long d = bitsTotal_ - lastPos_;
                if (d % 26 == 0 && d <= 26 * 8) {
                    int lidx = (lastType_ == 4) ? 2 : lastType_;
                    if ((lidx + d / 26) % 4 == idx) {
                        synced_ = true;
                        expect_ = (idx + 1) % 4;
                        bitCnt_ = 0;
                        blkErr_ = 0; blkTot_ = 0;
                        for (auto &o : ok_) o = false;
                        blk_[idx] = (uint16_t)(reg_ >> 10);
                        ok_[idx] = true;
                    }
                }
            }
            lastPos_ = bitsTotal_;
            lastType_ = t;
            break;
        }
        return;
    }
    if (++bitCnt_ < 26) return;
    bitCnt_ = 0;
    bool good = checkBlock(reg_, expect_);
    if (!good && expect_ == 2) good = checkBlock(reg_, 4);
    blk_[expect_] = (uint16_t)(reg_ >> 10);
    ok_[expect_] = good;
    blkTot_++;
    if (!good) { blkErr_++; std::lock_guard<std::mutex> lk(mtx_); errors_++; }
    if (expect_ == 3) {
        onGroup(blk_, ok_);
        for (auto &o : ok_) o = false;
    }
    expect_ = (expect_ + 1) % 4;
    if (blkTot_ >= 50) {
        if (blkErr_ > 35) { synced_ = false; lastPos_ = -1; }
        blkTot_ = 0; blkErr_ = 0;
    }
}

void RdsDecoder::onGroup(const uint16_t b[4], const bool ok[4]) {
    std::lock_guard<std::mutex> lk(mtx_);
    if (ok[0]) pi_ = b[0];
    if (!ok[1]) return;
    groups_++;
    int type = (b[1] >> 12) & 0xF;
    int ver = (b[1] >> 11) & 1;
    tp_ = (b[1] >> 10) & 1;
    pty_ = (b[1] >> 5) & 0x1F;
    if (type == 0) {
        ta_ = (b[1] >> 4) & 1;
        ms_ = (b[1] >> 3) & 1;
        if (ok[3]) {
            int a = b[1] & 3;
            psNew_[a * 2] = (uint8_t)(b[3] >> 8);
            psNew_[a * 2 + 1] = (uint8_t)(b[3] & 0xFF);
            psMask_ |= 1 << a;
            if (psValid_) { ps_[a * 2] = psNew_[a * 2]; ps_[a * 2 + 1] = psNew_[a * 2 + 1]; }
            if (psMask_ == 0xF) { memcpy(ps_, psNew_, 8); psValid_ = true; psMask_ = 0; }
        }
    } else if (type == 2) {
        int ab = (b[1] >> 4) & 1;
        if (ab != rtAb_) { memset(rt_, ' ', 64); rtMask_ = 0; rtAb_ = ab; }
        int a = b[1] & 0xF;
        if (ver == 0) {
            if (ok[2]) { rt_[a * 4] = b[2] >> 8; rt_[a * 4 + 1] = b[2] & 0xFF; }
            if (ok[3]) { rt_[a * 4 + 2] = b[3] >> 8; rt_[a * 4 + 3] = b[3] & 0xFF; }
            if (ok[2] && ok[3]) rtMask_ |= 1ull << a;
        } else {
            if (ok[3]) { rt_[a * 2] = b[3] >> 8; rt_[a * 2 + 1] = b[3] & 0xFF; rtMask_ |= 1ull << a; }
        }
    } else if (type == 4 && ver == 0 && ok[2] && ok[3]) {
        long mjd = ((long)(b[1] & 3) << 15) | (b[2] >> 1);
        int hour = ((b[2] & 1) << 4) | (b[3] >> 12);
        int minute = (b[3] >> 6) & 0x3F;
        int off = b[3] & 0x1F;
        if (b[3] & 0x20) off = -off;
        // conversione MJD -> data
        long yp = (long)((mjd - 15078.2) / 365.25);
        long mp = (long)((mjd - 14956.1 - (long)(yp * 365.25)) / 30.6001);
        long day = mjd - 14956 - (long)(yp * 365.25) - (long)(mp * 30.6001);
        int k = (mp == 14 || mp == 15) ? 1 : 0;
        long year = 1900 + yp + k, month = mp - 1 - k * 12;
        int tot = hour * 60 + minute + off * 30;
        tot = ((tot % 1440) + 1440) % 1440;
        if (hour < 24 && minute < 60 && month >= 1 && month <= 12) {
            char buf[64];
            snprintf(buf, sizeof buf, "%02ld/%02ld/%04ld %02d:%02d", day, month, year, tot / 60, tot % 60);
            clock_ = buf;
        }
    }
}

// Tabella caratteri RDS (G0, EN 50067 allegato E) -> UTF-8
static void appendRdsChar(std::string &s, uint8_t c) {
    static const char *hi[] = {
        // 0x80..0x9F
        "á","à","é","è","í","ì","ó","ò","ú","ù","Ñ","Ç","Ş","ß","¡","Ĳ",
        "â","ä","ê","ë","î","ï","ô","ö","û","ü","ñ","ç","ş","ğ","ı","ĳ",
    };
    static const char *hc[] = {
        // 0xC0..0xDF
        "Á","À","É","È","Í","Ì","Ó","Ò","Ú","Ù","Ř","Č","Š","Ž","Đ","Ŀ",
        "Â","Ä","Ê","Ë","Î","Ï","Ô","Ö","Û","Ü","ř","č","š","ž","đ","ŀ",
    };
    if (c >= 0x20 && c < 0x7F) {
        s += (char)c;
    } else if (c >= 0x80 && c <= 0x9F) s += hi[c - 0x80];
    else if (c >= 0xC0 && c <= 0xDF) s += hc[c - 0xC0];
    else s += ' ';
}

RdsInfo RdsDecoder::info() {
    RdsInfo r;
    std::lock_guard<std::mutex> lk(mtx_);
    r.sync = synced_;
    r.pi = pi_; r.pty = pty_; r.tp = tp_; r.ta = ta_; r.ms = ms_;
    if (psValid_) for (int i = 0; i < 8; i++) appendRdsChar(r.ps, ps_[i]);
    if (rtMask_) {
        int len = 64;
        for (int i = 0; i < 64; i++) if (rt_[i] == 0x0D) { len = i; break; }
        std::string t;
        for (int i = 0; i < len; i++) appendRdsChar(t, rt_[i]);
        size_t e = t.find_last_not_of(' ');
        r.rt = (e == std::string::npos) ? "" : t.substr(0, e + 1);
    }
    r.clock = clock_;
    r.groups = groups_; r.errors = errors_;
    return r;
}

} // namespace dsp
