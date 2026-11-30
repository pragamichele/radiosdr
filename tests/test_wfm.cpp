// Test desktop della catena WFM: segnale FM stereo sintetico con RDS
#include "../app/src/main/cpp/dsp/dsp.h"
#include "../app/src/main/cpp/dsp/wfm.h"
#include <cstdio>
#include <random>
using namespace dsp;

static const uint16_t OFF[5] = {0x0FC, 0x198, 0x168, 0x1B4, 0x350};
static uint16_t synd(uint16_t data) {
    uint32_t reg = 0;
    for (int i = 16; i > 0; i--) { reg = (reg << 1) | ((data >> (i - 1)) & 1); if (reg & 1024) reg ^= 0x5B9; }
    for (int i = 10; i > 0; i--) { reg <<= 1; if (reg & 1024) reg ^= 0x5B9; }
    return reg & 0x3FF;
}
static std::vector<int> bits;
static void addBlock(uint16_t d, int t) {
    uint32_t w = ((uint32_t)d << 10) | (synd(d) ^ OFF[t]);
    for (int i = 25; i >= 0; i--) bits.push_back((w >> i) & 1);
}

int main(int argc, char **argv) {
    int sign = argc > 1 ? atoi(argv[1]) : 1;
    const char *ps = "RADIO IT";
    const char *rt = "Benvenuti su RadioSDR test RDS ";
    uint16_t pi = 0x5201;
    for (int rep = 0; rep < 40; rep++) {
        for (int seg = 0; seg < 4; seg++) {
            addBlock(pi, 0);
            addBlock((0 << 12) | (0 << 11) | (1 << 10) | (10 << 5) | seg, 1);
            addBlock(0xE0CD, 2);
            addBlock(((uint8_t)ps[seg * 2] << 8) | (uint8_t)ps[seg * 2 + 1], 3);
        }
        for (int seg = 0; seg < 8; seg++) {
            addBlock(pi, 0);
            addBlock((2 << 12) | (10 << 5) | seg, 1);
            addBlock(((uint8_t)rt[seg * 4] << 8) | (uint8_t)rt[seg * 4 + 1], 2);
            addBlock(((uint8_t)rt[seg * 4 + 2] << 8) | (uint8_t)rt[seg * 4 + 3], 3);
        }
    }
    // codifica differenziale
    std::vector<int> enc(bits.size()); int prev = 0;
    for (size_t i = 0; i < bits.size(); i++) { prev ^= bits[i]; enc[i] = prev; }

    const double FS = 2400000, OFFSET = 250000, ERR = argc > 3 ? atof(argv[3]) : 0;
    double seconds = (double)enc.size() / 1187.5;
    if (seconds > 12) seconds = 12;
    long N = (long)(FS * seconds);
    std::mt19937 rng(1); std::normal_distribution<float> nd(0, (float)(argc>2?atof(argv[2]):0.02));
    WfmDemod w; w.init(240000);
    DecimChain dc; dc.init(FS, 10, 100000);
    Nco nco; nco.set(OFFSET, FS);
    const int BLK = 65536;
    std::vector<Cpx> buf(BLK), ifb(BLK);
    std::vector<float> aud(BLK * 2);
    double fph = 0, pph = 0.3;
    long t = 0;
    double cL1 = 0, cL3 = 0, cR1 = 0, cR3 = 0, sL1 = 0, sL3 = 0, sR1 = 0, sR3 = 0;
    long audN = 0;
    while (t < N) {
        int n = (int)std::min<long>(BLK, N - t);
        for (int k = 0; k < n; k++, t++) {
            double tt = t / FS;
            double L = 0.5 * std::sin(2 * PI * 1000 * tt), R = 0.5 * std::sin(2 * PI * 3000 * tt);
            double pil = 2 * PI * 19000 * tt + pph;
            double sym = tt * 1187.5; long si = (long)sym; double fr = sym - si;
            double bi = 0;
            if (si < (long)enc.size()) { int e = enc[si]; bi = (fr < 0.5 ? 1 : -1) * (e ? 1 : -1); }
            double mpx = 0.45 * (L + R) + 0.45 * (L - R) * std::sin(2 * pil) + 0.09 * std::sin(pil) + 0.04 * bi * std::sin(3 * pil + 0.7);
            fph += 2 * PI * 75000 * mpx / FS;
            double ph = fph + 2 * PI * (OFFSET + ERR) * tt;
            buf[k].r = (float)std::cos(ph) * 0.5f + nd(rng);
            buf[k].i = (float)std::sin(ph) * 0.5f + nd(rng);
        }
        nco.mix(buf.data(), n);
        int ni = dc.process(buf.data(), n, ifb.data());
        int na = w.process(ifb.data(), ni, aud.data());
        for (int k = 0; k < na; k++, audN++) {
            if (audN < 48000) continue; // assestamento
            double tt = audN / 48000.0;
            double l = aud[2 * k], r = aud[2 * k + 1];
            // correlazione in quadratura (de-enfasi introduce fase)
            cL1 += l * std::sin(2 * PI * 1000 * tt); sL1 += l * std::cos(2 * PI * 1000 * tt);
            cL3 += l * std::sin(2 * PI * 3000 * tt); sL3 += l * std::cos(2 * PI * 3000 * tt);
            cR1 += r * std::sin(2 * PI * 1000 * tt); sR1 += r * std::cos(2 * PI * 1000 * tt);
            cR3 += r * std::sin(2 * PI * 3000 * tt); sR3 += r * std::cos(2 * PI * 3000 * tt);
        }
    }
    auto mag = [](double a, double b) { return std::sqrt(a * a + b * b); };
    double l1 = mag(cL1, sL1), l3 = mag(cL3, sL3), r1 = mag(cR1, sR1), r3 = mag(cR3, sR3);
    printf("stereo=%d pilotLock=%.3f scostamento misurato=%.0f Hz (simulato %.0f)\n", w.stereo(), w.pilotLevel(), w.carrierOffsetHz(), ERR);
    printf("L: 1k=%.1f 3k=%.1f  -> separazione %.1f dB\n", l1, l3, 20 * log10(l1 / l3));
    printf("R: 1k=%.1f 3k=%.1f  -> separazione %.1f dB\n", r1, r3, 20 * log10(r3 / r1));
    RdsInfo ri = w.rds().info();
    printf("RDS sync=%d PI=%04X PTY=%d TP=%d PS='%s' RT='%s' gruppi=%u errori=%u (gruppi inviati in %.1fs: %.0f)\n",
           ri.sync, ri.pi, ri.pty, ri.tp, ri.ps.c_str(), ri.rt.c_str(), ri.groups, ri.errors, seconds, seconds * 1187.5 / 104);
    return 0;
}
