// RadioSDR - Demodulatore Mode S / ADS-B a 2 MS/s (CRC-24, correzione di 1 bit)
// Licenza: GPL-2.0-or-later
#pragma once
#include <cstdint>
#include <vector>
#include <mutex>
#include <string>
#include <unordered_map>

namespace dsp {

struct ModeSMsg { uint8_t data[14]; int bytes; float level; };

class AdsbDemod {
public:
    AdsbDemod();
    void reset();
    // campioni grezzi RTL (I,Q u8) a 2 MS/s
    void process(const uint8_t *iq, int nComplex);
    // preleva i messaggi validi accumulati
    std::vector<ModeSMsg> take();
    uint64_t total() const { return total_; }
    static uint32_t crc(const uint8_t *msg, int bits);
private:
    bool decodeAt(const uint16_t *m, int j);
    std::vector<uint16_t> magTab_;
    std::vector<uint16_t> mag_;
    int carry_ = 0;
    std::mutex mtx_;
    std::vector<ModeSMsg> out_;
    std::unordered_map<uint32_t, int> fix112_;   // sindrome -> bit da correggere
    std::unordered_map<uint32_t, int64_t> icaoSeen_;
    int64_t clock_ = 0;
    uint64_t total_ = 0;
};

} // namespace dsp
