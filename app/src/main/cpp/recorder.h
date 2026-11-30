// RadioSDR - Registrazione WAV (audio 16 bit e IQ 8 bit) su file descriptor
// Licenza: GPL-2.0-or-later
#pragma once
#include <cstdint>
#include <mutex>
#include <atomic>
#include <vector>

class WavWriter {
public:
    // bits = 16 (audio, PCM con segno) oppure 8 (IQ, PCM senza segno come i campioni RTL)
    bool start(int fd, int rate, int channels, int bits, uint64_t maxBytes);
    void write(const void *data, size_t bytes);
    void writeFloat(const float *lr, int frames);  // stereo float -> 16 bit
    uint64_t stop();
    bool active() const { return fd_ >= 0; }
    uint64_t bytes() const { return bytes_; }
    bool full() const { return full_; }
private:
    void header(uint64_t dataBytes);
    std::mutex mtx_;
    std::atomic<int> fd_{-1};
    int rate_ = 0, ch_ = 0, bits_ = 0;
    std::atomic<uint64_t> bytes_{0};
    uint64_t max_ = 0;
    std::atomic<bool> full_{false};
    std::vector<int16_t> buf_;
};
