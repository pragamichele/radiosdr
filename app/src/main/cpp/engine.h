// RadioSDR - Motore: dispositivo RTL-SDR, thread di acquisizione e DSP
// Licenza: GPL-2.0-or-later
#pragma once
#include <rtl-sdr.h>
#include <atomic>
#include <thread>
#include <mutex>
#include <condition_variable>
#include <string>
#include <vector>
#include "dsp/dsp.h"
#include "dsp/wfm.h"
#include "dsp/spectrum.h"
#include "dsp/narrow.h"
#include "dsp/adsb.h"
#include "dsp/afsk.h"
#include "audio.h"
#include "recorder.h"

enum DemodMode { MODE_NONE = 0, MODE_WFM = 1, MODE_NARROW = 2, MODE_ADSB = 3, MODE_IQTAP = 4 };

struct ChannelStatus { float level, noise; bool carrier, open, active; float ctcss; int dcs; };

struct EngineStatus {
    float signalDb = -120, pilot = 0, audioFillMs = 0, fmOffset = 0;
    bool stereo = false, running = false, lost = false;
    long long dropped = 0;
};

class Engine {
public:
    static Engine &get();
    int openFd(int fd);
    void close();
    bool isOpen() const { return dev_ != nullptr; }
    int start();
    void stop();
    bool running() const { return running_; }

    int setCenter(int64_t hz);
    int64_t center() const { return center_; }
    int setSampleRate(int sr);
    int sampleRate() const { return sampleRate_; }
    int setGain(bool autoGain, int tenthDb);
    int setRtlAgc(bool on);
    int setPpm(int ppm);
    int setBiasTee(bool on);
    std::vector<int> gains();
    std::string tunerName();

    void setVfoOffset(double hz) { vfoOffset_ = hz; reconfig_ = true; }
    void setMode(int m) { mode_ = m; reconfig_ = true; }
    void resetRds() { rdsReset_ = true; }
    void setVolume(float v) { audio_.setVolume(v); }
    void setStereo(bool s) { wfm_.setStereoEnabled(s); }
    void setFftSize(int n) { fftSize_ = n; reconfigFft_ = true; }
    void setAveraging(float a) { averaging_ = a; reconfigFft_ = true; }
    long long getSpectrum(float *out, int n) { return spectrum_.get(out, n); }
    int fftSize() const { return fftSize_; }
    EngineStatus status();
    dsp::RdsInfo rds() { return wfm_.rds().info(); }
    void setChannel(int i, const dsp::ChanCfg &c) { std::lock_guard<std::mutex> lk(cfgMtx_); chCfg_[i & 1] = c; chDirty_ = true; }
    // 0 = solo A, 1 = doppio ascolto (primo che apre), 2 = doppio ascolto con priorità su B
    void setAudioSelect(int m) { audioSel_ = m; }
    ChannelStatus channelStatus(int i);
    // registrazioni: fd ottenuto da MediaStore, chiuso alla fine
    void startAudioRec(int fd, bool squelchOnly) { recSqlOnly_ = squelchOnly; audioRec_.start(fd, AudioOut::RATE, 2, 16, 0xFFFFFFF0ull); }
    uint64_t stopAudioRec() { return audioRec_.stop(); }
    void startIqRec(int fd) { iqRec_.start(fd, sampleRate_, 2, 8, 0xFFFFFFF0ull); }
    uint64_t stopIqRec() { return iqRec_.stop(); }
    // decoder
    void setAprs(bool on) { aprsOn_ = on; }
    std::vector<std::vector<uint8_t>> aprsFrames() { return afsk_.take(); }
    std::vector<dsp::ModeSMsg> adsbMessages() { return adsb_.take(); }
    // flusso IQ decimato a 240 kHz (cs16) verso una FIFO, per rtl_433
    void startIqTap(const std::string &path, double offset) { std::lock_guard<std::mutex> lk(tapMtx_); tapPath_ = path; tapOffset_ = offset; tapDirty_ = true; }
    void stopIqTap() { std::lock_guard<std::mutex> lk(tapMtx_); tapPath_.clear(); tapDirty_ = true; }
    uint64_t audioRecBytes() const { return audioRec_.bytes(); }
    uint64_t iqRecBytes() const { return iqRec_.bytes(); }
    bool iqRecFull() const { return iqRec_.full(); }

private:
    Engine() = default;
    void usbLoop();
    void dspLoop();
    static void rtlCallback(unsigned char *buf, uint32_t len, void *ctx);
    void pushRaw(const unsigned char *buf, uint32_t len);
    void applyConfig();

    rtlsdr_dev_t *dev_ = nullptr;
    std::mutex ctlMtx_;
    std::thread usbThr_, dspThr_;
    std::atomic<bool> running_{false}, lost_{false}, quitDsp_{false};

    // buffer circolare dei campioni grezzi
    std::vector<uint8_t> raw_ = std::vector<uint8_t>(16 * 1024 * 1024);
    size_t rawRd_ = 0, rawWr_ = 0, rawUsed_ = 0;
    std::mutex rawMtx_;
    std::condition_variable rawCv_;
    std::atomic<long long> dropped_{0};

    std::atomic<int64_t> center_{100000000};
    std::atomic<int> sampleRate_{2400000};
    std::atomic<double> vfoOffset_{0};
    std::atomic<int> mode_{MODE_NONE};
    std::atomic<int> fftSize_{2048};
    std::atomic<float> averaging_{0.5f};
    std::atomic<bool> reconfig_{true}, reconfigFft_{true}, rdsReset_{false};

    // DSP (solo thread DSP)
    float lut_[256];
    dsp::Nco nco_;
    dsp::DecimChain chain_;
    dsp::WfmDemod wfm_;
    dsp::Spectrum spectrum_;
    int curMode_ = -1;
    std::atomic<float> signalDb_{-120};
    AudioOut audio_;
    dsp::NarrowChannel nch_[2];
    dsp::ChanCfg chCfg_[2];
    std::mutex cfgMtx_;
    std::atomic<bool> chDirty_{true};
    std::atomic<int> audioSel_{0}, holder_{-1};
    int holdRelease_ = 0;
    WavWriter audioRec_, iqRec_;
    dsp::AdsbDemod adsb_;
    dsp::AfskDemod afsk_;
    std::atomic<bool> aprsOn_{false};
    std::mutex tapMtx_;
    std::string tapPath_;
    double tapOffset_ = 0;
    std::atomic<bool> tapDirty_{false};
    int tapFd_ = -1;
    dsp::Nco tapNco_;
    dsp::DecimChain tapChain_;
    std::vector<int16_t> tapBuf_;
    void handleTap(std::vector<dsp::Cpx> &iq, int n, std::vector<dsp::Cpx> &tmp);
    std::atomic<bool> recSqlOnly_{false};
};
