// Test APRS: trama AX.25 -> AFSK -> FM -> canale NFM -> demodulatore
#include "../app/src/main/cpp/dsp/afsk.h"
#include "../app/src/main/cpp/dsp/narrow.h"
#include <cstdio>
#include <random>
#include <string>
using namespace dsp;
static void addr(std::vector<uint8_t> &f, const char *call, int ssid, bool last) {
    for (int i = 0; i < 6; i++) f.push_back((uint8_t)((call[i] ? call[i] : ' ') << 1));
    f.push_back((uint8_t)(0x60 | (ssid << 1) | (last ? 1 : 0)));
}
int main(int argc, char **argv) {
    double cnr = argc > 1 ? atof(argv[1]) : 20;
    std::vector<uint8_t> f;
    addr(f, "APRS  ", 0, false); addr(f, "IZ3ABC", 9, false); addr(f, "WIDE1 ", 1, true);
    f.push_back(0x03); f.push_back(0xF0);
    std::string info = "!4526.40N/01059.40E>Test RadioSDR";
    for (char c : info) f.push_back((uint8_t)c);
    uint16_t c = AfskDemod::fcs(f.data(), f.size());
    f.push_back(c & 0xFF); f.push_back(c >> 8);
    // bit HDLC con stuffing, NRZI
    std::vector<int> bits;
    auto flag = [&] { for (int i = 0; i < 8; i++) bits.push_back((0x7E >> i) & 1); };
    for (int i = 0; i < 30; i++) flag();
    int ones = 0;
    for (uint8_t b : f) for (int i = 0; i < 8; i++) { int v = (b >> i) & 1; bits.push_back(v); if (v) { if (++ones == 5) { bits.push_back(0); ones = 0; } } else ones = 0; }
    for (int i = 0; i < 4; i++) flag();
    const double FS = 2400000, OFF = 250000;
    NarrowChannel ch; ch.init(FS);
    ChanCfg cc; cc.enabled = true; cc.offset = OFF; cc.sql = 0; ch.setConfig(cc);
    AfskDemod d; d.init(48000);
    std::mt19937 r(2);
    double A = 0.3, sigma = std::sqrt(A * A / std::pow(10, cnr / 10) / (2 * 12500 / FS));
    std::normal_distribution<float> nd(0, (float)sigma);
    std::vector<Cpx> buf(32768); std::vector<float> o(32768);
    double fph = 0, tone = 0, ph = 0; int level = 0; long t = 0; int found = 0;
    for (int rep = 0; rep < 10; rep++) {
        long total = (long)(bits.size() * FS / 1200) + (long)(FS * 0.3);
        long start = t;
        while (t - start < total) {
            int n = (int)std::min<long>(buf.size(), total - (t - start));
            for (int k = 0; k < n; k++, t++) {
                long bi = (long)((t - start) * 1200 / FS);
                double fr = 0;
                if (bi < (long)bits.size()) {
                    static long lastBi = -1;
                    if (bi != lastBi) { if (bits[bi] == 0) level ^= 1; lastBi = bi; }
                    fr = level ? 2200 : 1200;
                    tone += 2 * M_PI * fr / FS;
                }
                double m = fr ? 0.6 * std::sin(tone) : 0;
                ph += 2 * M_PI * 2500 * m / FS;
                double p = ph + 2 * M_PI * OFF * t / FS;
                buf[k].r = (float)(A * cos(p)) + nd(r); buf[k].i = (float)(A * sin(p)) + nd(r);
            }
            ch.process(buf.data(), n, o.data());
            d.process(ch.lastDemod(), ch.lastCount());
        }
        for (auto &fr : d.take()) {
            found++;
            if (found == 1) { std::string s(fr.begin() + 23, fr.end()); printf("trama: %zu byte, info='%s'\n", fr.size(), s.c_str()); }
        }
    }
    printf("CNR %.0f dB: decodificate %d trame su 10\n", cnr, found);
}
