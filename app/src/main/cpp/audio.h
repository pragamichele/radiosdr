// RadioSDR - Uscita audio con Oboe
// Licenza: GPL-2.0-or-later
#pragma once
#include <oboe/Oboe.h>
#include <atomic>
#include <vector>
#include <memory>
#include <mutex>

class AudioOut : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    static constexpr int RATE = 48000;
    bool start();
    void stop();
    // scrive frame stereo interleaved; ritorna i frame scritti
    int write(const float *lr, int frames);
    void setVolume(float v) { volume_ = v; }
    float volume() const { return volume_; }
    float fillMs() const;
    void clear();
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *s, void *data, int32_t frames) override;
    void onErrorAfterClose(oboe::AudioStream *s, oboe::Result err) override;
private:
    std::shared_ptr<oboe::AudioStream> stream_;
    std::mutex mtx_;
    static constexpr int CAP = RATE * 2; // 1 s di audio (frame)
    std::vector<float> buf_ = std::vector<float>(CAP * 2);
    std::atomic<int> rd_{0}, wr_{0};
    std::atomic<float> volume_{0.7f};
    std::atomic<bool> prefill_{true};
    std::atomic<bool> wanted_{false};
};
