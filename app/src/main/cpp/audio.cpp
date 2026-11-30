// RadioSDR - Uscita audio con Oboe
// Licenza: GPL-2.0-or-later
#include "audio.h"
#include <android/log.h>
#include <cstring>
#include <thread>
#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "RadioSDR", __VA_ARGS__)

bool AudioOut::start() {
    std::lock_guard<std::mutex> lk(mtx_);
    wanted_ = true;
    if (stream_) return true;
    oboe::AudioStreamBuilder b;
    b.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::None)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(2)
        ->setSampleRate(RATE)
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    oboe::Result r = b.openStream(stream_);
    if (r != oboe::Result::OK) { LOG("openStream: %s", oboe::convertToText(r)); stream_.reset(); return false; }
    clear();
    r = stream_->requestStart();
    if (r != oboe::Result::OK) { LOG("start: %s", oboe::convertToText(r)); stream_->close(); stream_.reset(); return false; }
    return true;
}

void AudioOut::stop() {
    std::lock_guard<std::mutex> lk(mtx_);
    wanted_ = false;
    if (stream_) { stream_->requestStop(); stream_->close(); stream_.reset(); }
}

void AudioOut::onErrorAfterClose(oboe::AudioStream *, oboe::Result err) {
    LOG("audio error %s, riapro", oboe::convertToText(err));
    // es. cuffie scollegate: riapre lo stream
    std::thread([this] {
        { std::lock_guard<std::mutex> lk(mtx_); stream_.reset(); }
        if (wanted_) start();
    }).detach();
}

void AudioOut::clear() { rd_ = 0; wr_ = 0; prefill_ = true; }

float AudioOut::fillMs() const {
    int f = wr_.load() - rd_.load();
    if (f < 0) f += CAP;
    return f * 1000.f / RATE;
}

int AudioOut::write(const float *lr, int frames) {
    int w = wr_.load(std::memory_order_relaxed), r = rd_.load(std::memory_order_acquire);
    int used = w - r; if (used < 0) used += CAP;
    // compensa la deriva di clock: se il buffer supera 400 ms scarta
    if (used > RATE * 4 / 10) return 0;
    int freeF = CAP - 1 - used;
    int n = frames < freeF ? frames : freeF;
    for (int k = 0; k < n; k++) {
        buf_[2 * w] = lr[2 * k];
        buf_[2 * w + 1] = lr[2 * k + 1];
        if (++w >= CAP) w = 0;
    }
    wr_.store(w, std::memory_order_release);
    return n;
}

oboe::DataCallbackResult AudioOut::onAudioReady(oboe::AudioStream *, void *data, int32_t frames) {
    float *out = (float *)data;
    int r = rd_.load(std::memory_order_relaxed), w = wr_.load(std::memory_order_acquire);
    int avail = w - r; if (avail < 0) avail += CAP;
    if (prefill_) {
        if (avail < RATE / 10) { memset(out, 0, frames * 2 * sizeof(float)); return oboe::DataCallbackResult::Continue; }
        prefill_ = false;
    }
    float v = volume_;
    int n = frames < avail ? frames : avail;
    for (int k = 0; k < n; k++) {
        out[2 * k] = buf_[2 * r] * v;
        out[2 * k + 1] = buf_[2 * r + 1] * v;
        if (++r >= CAP) r = 0;
    }
    if (n < frames) { memset(out + 2 * n, 0, (frames - n) * 2 * sizeof(float)); prefill_ = true; }
    rd_.store(r, std::memory_order_release);
    return oboe::DataCallbackResult::Continue;
}
