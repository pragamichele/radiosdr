// RadioSDR - Motore
// Licenza: GPL-2.0-or-later
#include "engine.h"
#include <android/log.h>
#include <unistd.h>
#include <fcntl.h>
#include <cerrno>
#include <csignal>
#include <pthread.h>
#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "RadioSDR", __VA_ARGS__)

using namespace dsp;

Engine &Engine::get() { static Engine e; return e; }

int Engine::openFd(int fd) {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    if (dev_) return 0;
    int r = rtlsdr_open_fd(&dev_, fd);
    if (r < 0) { LOG("rtlsdr_open_fd: %d", r); dev_ = nullptr; return r; }
    lost_ = false;
    rtlsdr_set_sample_rate(dev_, sampleRate_);
    rtlsdr_set_center_freq(dev_, (uint32_t)center_.load());
    rtlsdr_set_tuner_gain_mode(dev_, 0);
    rtlsdr_set_agc_mode(dev_, 0);
    LOG("aperto, tuner %d", rtlsdr_get_tuner_type(dev_));
    return 0;
}

void Engine::close() {
    stop();
    std::lock_guard<std::mutex> lk(ctlMtx_);
    if (dev_) { rtlsdr_close(dev_); dev_ = nullptr; }
}

std::string Engine::tunerName() {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    if (!dev_) return "";
    switch (rtlsdr_get_tuner_type(dev_)) {
        case RTLSDR_TUNER_E4000: return "Elonics E4000";
        case RTLSDR_TUNER_FC0012: return "Fitipower FC0012";
        case RTLSDR_TUNER_FC0013: return "Fitipower FC0013";
        case RTLSDR_TUNER_FC2580: return "FCI FC2580";
        case RTLSDR_TUNER_R820T: return "Rafael Micro R820T/2";
        case RTLSDR_TUNER_R828D: return "Rafael Micro R828D";
        default: return "sconosciuto";
    }
}

std::vector<int> Engine::gains() {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    std::vector<int> g;
    if (!dev_) return g;
    int n = rtlsdr_get_tuner_gains(dev_, nullptr);
    if (n <= 0) return g;
    g.resize(n);
    rtlsdr_get_tuner_gains(dev_, g.data());
    return g;
}

int Engine::setCenter(int64_t hz) {
    center_ = hz;
    std::lock_guard<std::mutex> lk(ctlMtx_);
    return dev_ ? rtlsdr_set_center_freq(dev_, (uint32_t)hz) : 0;
}

int Engine::setSampleRate(int sr) {
    bool wasRunning = running_;
    if (wasRunning) stop();
    sampleRate_ = sr;
    int r = 0;
    {
        std::lock_guard<std::mutex> lk(ctlMtx_);
        if (dev_) r = rtlsdr_set_sample_rate(dev_, sr);
    }
    reconfig_ = true; reconfigFft_ = true;
    if (wasRunning) start();
    return r;
}

int Engine::setGain(bool autoGain, int tenthDb) {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    if (!dev_) return -1;
    if (autoGain) return rtlsdr_set_tuner_gain_mode(dev_, 0);
    rtlsdr_set_tuner_gain_mode(dev_, 1);
    return rtlsdr_set_tuner_gain(dev_, tenthDb);
}

int Engine::setRtlAgc(bool on) {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    return dev_ ? rtlsdr_set_agc_mode(dev_, on ? 1 : 0) : -1;
}

int Engine::setPpm(int ppm) {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    if (!dev_) return -1;
    int r = rtlsdr_set_freq_correction(dev_, ppm);
    return r == -2 ? 0 : r;  // -2 = valore invariato
}

int Engine::setBiasTee(bool on) {
    std::lock_guard<std::mutex> lk(ctlMtx_);
    return dev_ ? rtlsdr_set_bias_tee(dev_, on ? 1 : 0) : -1;
}

int Engine::start() {
    if (running_) return 0;
    if (!dev_ || lost_) return -1;
    stop();  // raccoglie eventuali thread terminati
    for (int i = 0; i < 256; i++) lut_[i] = (i - 127.4f) / 128.f;
    {
        std::lock_guard<std::mutex> lk(rawMtx_);
        rawRd_ = rawWr_ = rawUsed_ = 0;
    }
    rtlsdr_reset_buffer(dev_);
    running_ = true;
    quitDsp_ = false;
    reconfig_ = true; reconfigFft_ = true;
    dspThr_ = std::thread(&Engine::dspLoop, this);
    usbThr_ = std::thread(&Engine::usbLoop, this);
    return 0;
}

void Engine::stop() {
    bool was = running_.exchange(false);
    if (was) {
        std::lock_guard<std::mutex> lk(ctlMtx_);
        if (dev_) rtlsdr_cancel_async(dev_);
    }
    if (usbThr_.joinable()) usbThr_.join();
    quitDsp_ = true;
    rawCv_.notify_all();
    if (dspThr_.joinable()) dspThr_.join();
    audio_.stop();
    curMode_ = -1;
    if (tapFd_ >= 0) { ::close(tapFd_); tapFd_ = -1; }
    tapDirty_ = true;
}

void Engine::rtlCallback(unsigned char *buf, uint32_t len, void *ctx) {
    Engine *e = (Engine *)ctx;
    if (!e->running_) { rtlsdr_cancel_async(e->dev_); return; }
    e->pushRaw(buf, len);
}

void Engine::pushRaw(const unsigned char *buf, uint32_t len) {
    std::lock_guard<std::mutex> lk(rawMtx_);
    size_t cap = raw_.size();
    if (rawUsed_ + len > cap) { dropped_ += len / 2; return; }
    size_t first = std::min<size_t>(len, cap - rawWr_);
    memcpy(&raw_[rawWr_], buf, first);
    if (first < len) memcpy(&raw_[0], buf + first, len - first);
    rawWr_ = (rawWr_ + len) % cap;
    rawUsed_ += len;
    rawCv_.notify_one();
}

void Engine::usbLoop() {
    int r = rtlsdr_read_async(dev_, rtlCallback, this, 12, 65536);
    LOG("read_async terminato: %d", r);
    if (running_) { lost_ = true; running_ = false; }  // dispositivo scollegato
    quitDsp_ = true;
    rawCv_.notify_all();
}

void Engine::applyConfig() {
    int sr = sampleRate_;
    if (rdsReset_.exchange(false)) wfm_.rds().reset();
    if (reconfigFft_.exchange(false)) {
        spectrum_.init(fftSize_, sr, 30.0, 6);
        spectrum_.setAveraging(averaging_);
    }
    if (reconfig_.exchange(false)) {
        nco_.set(vfoOffset_, sr);
        int m = mode_;
        if (m != curMode_) {
            curMode_ = m;
            if (m == MODE_WFM) {
                chain_.init(sr, sr / 240000, 100000);
                wfm_.init(240000, 50.0);
                audio_.start();
            } else if (m == MODE_ADSB) {
                adsb_.reset();
                audio_.stop();
            } else if (m == MODE_IQTAP) {
                tapDirty_ = true;
                audio_.stop();
            } else if (m == MODE_NARROW) {
                for (auto &c : nch_) c.init(sr);
                afsk_.init(NarrowChannel::AUDIO_RATE);
                chDirty_ = true;
                holder_ = -1;
                audio_.start();
            } else {
                audio_.stop();
            }
        }
    }
}

ChannelStatus Engine::channelStatus(int i) {
    auto &c = nch_[i & 1];
    int ct = c.ctcssIdx;
    return {c.levelDb, c.noiseDb, c.carrier, c.open, holder_ == i, ct >= 0 ? CTCSS_TONES[ct] : 0.f, c.dcsCode};
}

void Engine::handleTap(std::vector<Cpx> &iq, int n, std::vector<Cpx> &tmp) {
    if (tapDirty_.exchange(false)) {
        std::lock_guard<std::mutex> lk(tapMtx_);
        if (tapFd_ >= 0) { ::close(tapFd_); tapFd_ = -1; }
        if (!tapPath_.empty()) {
            tapNco_.set(tapOffset_, sampleRate_);
            tapChain_.init(sampleRate_, sampleRate_ / 240000, 110000);
        }
    }
    std::string path;
    { std::lock_guard<std::mutex> lk(tapMtx_); path = tapPath_; }
    if (path.empty()) return;
    if (tapFd_ < 0) {
        tapFd_ = ::open(path.c_str(), O_WRONLY | O_NONBLOCK);   // ENXIO finché rtl_433 non apre la FIFO
        if (tapFd_ < 0) return;
#ifdef F_SETPIPE_SZ
        fcntl(tapFd_, F_SETPIPE_SZ, 1 << 20);
#endif
    }
    tapNco_.mix(iq.data(), n);
    int no = tapChain_.process(iq.data(), n, tmp.data());
    if ((int)tapBuf_.size() < 2 * no) tapBuf_.resize(2 * no);
    for (int k = 0; k < no; k++) {
        float r = tmp[k].r * 20000.f, i = tmp[k].i * 20000.f;
        tapBuf_[2 * k] = (int16_t)std::max(-32767.f, std::min(32767.f, r));
        tapBuf_[2 * k + 1] = (int16_t)std::max(-32767.f, std::min(32767.f, i));
    }
    // blocchi da 4096 byte: scritture atomiche, nessun disallineamento dei campioni se il lettore è lento
    const uint8_t *p = (const uint8_t *)tapBuf_.data();
    size_t total = (size_t)no * 4, off = 0;
    while (off < total) {
        size_t c = std::min<size_t>(4096, total - off);
        ssize_t w = ::write(tapFd_, p + off, c);
        if (w < 0) {
            if (errno == EPIPE) { ::close(tapFd_); tapFd_ = -1; }   // rtl_433 terminato
            break;                                                  // EAGAIN: scarta il resto
        }
        off += c;
    }
}

void Engine::dspLoop() {
    const size_t CHUNK = 65536;  // byte = 32768 campioni complessi
    std::vector<uint8_t> tmp(CHUNK);
    std::vector<Cpx> iq(CHUNK / 2), ifb(CHUNK / 2);
    std::vector<float> aud(CHUNK), na0(CHUNK), na1(CHUNK);
    // la scrittura sulla FIFO di rtl_433 non deve generare SIGPIPE
    sigset_t ss; sigemptyset(&ss); sigaddset(&ss, SIGPIPE); pthread_sigmask(SIG_BLOCK, &ss, nullptr);
    curMode_ = -1;
    while (true) {
        {
            std::unique_lock<std::mutex> lk(rawMtx_);
            rawCv_.wait(lk, [&] { return rawUsed_ >= CHUNK || quitDsp_; });
            if (quitDsp_ && rawUsed_ < CHUNK) break;
            size_t cap = raw_.size();
            size_t first = std::min(CHUNK, cap - rawRd_);
            memcpy(tmp.data(), &raw_[rawRd_], first);
            if (first < CHUNK) memcpy(tmp.data() + first, &raw_[0], CHUNK - first);
            rawRd_ = (rawRd_ + CHUNK) % cap;
            rawUsed_ -= CHUNK;
        }
        applyConfig();
        int n = CHUNK / 2;
        for (int k = 0; k < n; k++) { iq[k].r = lut_[tmp[2 * k]]; iq[k].i = lut_[tmp[2 * k + 1]]; }
        if (iqRec_.active()) iqRec_.write(tmp.data(), CHUNK);
        spectrum_.feed(iq.data(), n);
        if (curMode_ == MODE_ADSB) {
            adsb_.process(tmp.data(), n);
        } else if (curMode_ == MODE_IQTAP) {
            handleTap(iq, n, ifb);
        } else if (curMode_ == MODE_WFM) {
            nco_.mix(iq.data(), n);
            int ni = chain_.process(iq.data(), n, ifb.data());
            double p = 0;
            for (int k = 0; k < ni; k++) p += ifb[k].r * ifb[k].r + ifb[k].i * ifb[k].i;
            signalDb_ = (float)(10 * std::log10(p / std::max(ni, 1) + 1e-20));
            int na = wfm_.process(ifb.data(), ni, aud.data());
            audio_.write(aud.data(), na);
            if (audioRec_.active()) audioRec_.writeFloat(aud.data(), na);
        } else if (curMode_ == MODE_NARROW) {
            if (chDirty_.exchange(false)) {
                std::lock_guard<std::mutex> lk(cfgMtx_);
                for (int i = 0; i < 2; i++) nch_[i].setConfig(chCfg_[i]);
            }
            float fl = spectrum_.floorDb() - spectrum_.binOffsetDb();
            nch_[0].setNoiseFloor(fl); nch_[1].setNoiseFloor(fl);
            bool en0 = nch_[0].config().enabled, en1 = nch_[1].config().enabled && audioSel_ != 0;
            int na = 0;
            if (en0) {
                na = nch_[0].process(iq.data(), n, na0.data());
                if (aprsOn_ && nch_[0].lastCount() > 0) afsk_.process(nch_[0].lastDemod(), nch_[0].lastCount());
            }
            if (en1) na = nch_[1].process(iq.data(), n, na1.data());
            if (!en0) { nch_[0].open = false; }
            if (!en1) { nch_[1].open = false; }
            if (na == 0) na = n / (sampleRate_ / NarrowChannel::AUDIO_RATE);
            // selezione audio (doppio ascolto stile palmare)
            bool o0 = en0 && nch_[0].open, o1 = en1 && nch_[1].open;
            int h = holder_;
            if (audioSel_ == 2 && o1) h = 1;
            else if (h >= 0 && !(h == 0 ? o0 : o1)) {
                if (++holdRelease_ > 15) { h = -1; holdRelease_ = 0; }  // ~0,2 s
            } else holdRelease_ = 0;
            if (h < 0) h = o0 ? 0 : (o1 ? 1 : -1);
            holder_ = h;
            const float *src = h == 1 ? na1.data() : na0.data();
            for (int k = 0; k < na; k++) {
                float v = (h >= 0 && (h == 0 ? en0 : en1)) ? src[k] : 0.f;
                aud[2 * k] = v; aud[2 * k + 1] = v;
            }
            audio_.write(aud.data(), na);
            if (audioRec_.active() && (!recSqlOnly_ || h >= 0)) audioRec_.writeFloat(aud.data(), na);
        }
    }
    LOG("dsp terminato");
}

EngineStatus Engine::status() {
    EngineStatus s;
    s.signalDb = signalDb_;
    s.pilot = wfm_.pilotLevel();
    s.fmOffset = wfm_.carrierOffsetHz();
    s.stereo = wfm_.stereo();
    s.running = running_;
    s.lost = lost_;
    s.dropped = dropped_;
    s.audioFillMs = audio_.fillMs();
    return s;
}
