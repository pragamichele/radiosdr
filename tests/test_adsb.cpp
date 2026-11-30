// Test ADS-B: messaggi noti modulati PPM a 2 MS/s con rumore
#include "../app/src/main/cpp/dsp/adsb.h"
#include <cstdio>
#include <random>
#include <string>
using namespace dsp;
static std::vector<uint8_t> hex(const char *h) { std::vector<uint8_t> v; for (int i = 0; h[i] && h[i+1]; i += 2) v.push_back((uint8_t)std::stoi(std::string(h + i, 2), nullptr, 16)); return v; }
int main() {
    const char *msgs[] = {"8D4840D6202CC371C32CE0576098", "8D40621D58C382D690C8AC2863A7", "8D40621D58C386435CC412692AD6", "8D485020994409940838175B284F", "5D4840D6F1A3B2"};
    printf("CRC (deve essere 0): ");
    for (int i = 0; i < 4; i++) { auto v = hex(msgs[i]); printf("%06X ", AdsbDemod::crc(v.data(), 112)); }
    printf("\n");
    std::mt19937 r(1); std::normal_distribution<float> nd(0, 6);
    std::vector<uint8_t> iq; double ph = 0;
    auto put = [&](double a) { ph += 0.3; iq.push_back((uint8_t)std::max(0.0, std::min(255.0, 127.5 + a * cos(ph) + nd(r)))); iq.push_back((uint8_t)std::max(0.0, std::min(255.0, 127.5 + a * sin(ph) + nd(r)))); };
    int sent = 0;
    for (int rep = 0; rep < 50; rep++) for (int m = 0; m < 4; m++) {
        auto v = hex(msgs[m]);
        if (rep % 7 == 3 && m == 0) v[6] ^= 0x10;   // errore di un bit da correggere
        for (int k = 0; k < 300; k++) put(0);
        double A = 40;
        int pre[16] = {1,0,1,0,0,0,0,1,0,1,0,0,0,0,0,0};
        for (int k = 0; k < 16; k++) put(pre[k] ? A : 0);
        for (int b = 0; b < 112; b++) { int bit = (v[b / 8] >> (7 - b % 8)) & 1; put(bit ? A : 0); put(bit ? 0 : A); }
        sent++;
    }
    for (int k = 0; k < 2000; k++) put(0);
    AdsbDemod d;
    int n = iq.size() / 2, pos = 0;
    while (pos < n) { int c = std::min(65536 / 2, n - pos); d.process(iq.data() + 2 * pos, c); pos += c; }
    auto out = d.take();
    int ok[4] = {0};
    for (auto &m : out) { char h[29]; for (int i = 0; i < 14; i++) sprintf(h + 2 * i, "%02X", m.data[i]); for (int k = 0; k < 4; k++) if (std::string(h) == msgs[k]) ok[k]++; }
    printf("inviati %d, decodificati %zu; per messaggio: %d %d %d %d (atteso 50 ciascuno)\n", sent, out.size(), ok[0], ok[1], ok[2], ok[3]);
}
