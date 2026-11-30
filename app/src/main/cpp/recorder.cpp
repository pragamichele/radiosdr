// RadioSDR - Registrazione WAV
// Licenza: GPL-2.0-or-later
#include "recorder.h"
#include <unistd.h>
#include <cstring>
#include <cmath>

static void put32(uint8_t *p, uint32_t v) { p[0] = v; p[1] = v >> 8; p[2] = v >> 16; p[3] = v >> 24; }
static void put16(uint8_t *p, uint16_t v) { p[0] = v; p[1] = v >> 8; }

void WavWriter::header(uint64_t data) {
    uint8_t h[44];
    uint32_t d = data > 0xFFFFFFF0ull ? 0xFFFFFFF0u : (uint32_t)data;
    memcpy(h, "RIFF", 4); put32(h + 4, d + 36); memcpy(h + 8, "WAVEfmt ", 8);
    put32(h + 16, 16); put16(h + 20, 1); put16(h + 22, ch_); put32(h + 24, rate_);
    put32(h + 28, rate_ * ch_ * bits_ / 8); put16(h + 32, ch_ * bits_ / 8); put16(h + 34, bits_);
    memcpy(h + 36, "data", 4); put32(h + 40, d);
    pwrite(fd_, h, 44, 0);
}

bool WavWriter::start(int fd, int rate, int channels, int bits, uint64_t maxBytes) {
    std::lock_guard<std::mutex> lk(mtx_);
    if (fd_ >= 0) { close(fd_); }
    fd_ = fd; rate_ = rate; ch_ = channels; bits_ = bits; bytes_ = 0; max_ = maxBytes; full_ = false;
    header(0);
    lseek(fd_, 44, SEEK_SET);
    return true;
}

void WavWriter::write(const void *data, size_t n) {
    std::lock_guard<std::mutex> lk(mtx_);
    if (fd_ < 0 || full_) return;
    if (bytes_ + n > max_) { full_ = true; return; }
    const uint8_t *p = (const uint8_t *)data;
    size_t left = n;
    while (left > 0) {
        ssize_t w = ::write(fd_, p, left);
        if (w <= 0) { full_ = true; return; }   // disco pieno o errore
        p += w; left -= w;
    }
    bytes_ += n;
}

void WavWriter::writeFloat(const float *lr, int frames) {
    if (fd_ < 0) return;
    if ((int)buf_.size() < frames * 2) buf_.resize(frames * 2);
    for (int i = 0; i < frames * 2; i++) {
        float v = lr[i] * 30000.f;
        if (v > 32767.f) v = 32767.f; else if (v < -32768.f) v = -32768.f;
        buf_[i] = (int16_t)std::lrint(v);
    }
    write(buf_.data(), frames * 4);
}

uint64_t WavWriter::stop() {
    std::lock_guard<std::mutex> lk(mtx_);
    if (fd_ < 0) return 0;
    header(bytes_);
    fsync(fd_);
    close(fd_);
    fd_ = -1;
    return bytes_;
}
