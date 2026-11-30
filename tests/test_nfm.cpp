// Test canale NFM: calibrazione squelch, CTCSS, DCS
#include "../app/src/main/cpp/dsp/narrow.h"
#include <cstdio>
#include <random>
using namespace dsp;

struct Res { float noise; float openFrac; int ctcss; int dcs; double audioRms; };

Res run(double cnrDb, int toneType, int toneVal, int cfgTone, int cfgVal, int sql, bool carrierOn = true, int bw = 12500) {
    const double FS = 2400000, OFF = 300000, SEC = 3.0;
    double dev = bw >= 25000 ? 5000 : 2500;
    NarrowChannel ch; ch.init(FS);
    ChanCfg c; c.enabled = true; c.offset = OFF; c.bw = bw; c.sql = sql; c.toneType = cfgTone; c.toneVal = cfgVal;
    ch.setConfig(c);
    double A = 0.3;
    double sigma = std::sqrt(A * A / std::pow(10, cnrDb / 10) / (2 * 12500 / FS));
    std::mt19937 rng(7); std::normal_distribution<float> nd(0, (float)sigma);
    uint32_t cw = toneType == 2 ? dcsCodeword(toneVal) : 0;
    const int BLK = 32768; std::vector<Cpx> b(BLK); std::vector<float> o(BLK);
    long N = (long)(FS * SEC), t = 0; double ph = 0, lp = 0;
    double nsum = 0; int ncnt = 0, opens = 0, tot = 0; double arms = 0; long an = 0;
    int lastC = -1, lastD = -1;
    while (t < N) {
        int n = (int)std::min<long>(BLK, N - t);
        for (int k = 0; k < n; k++, t++) {
            double tt = t / FS;
            double m = 0.6 * std::sin(2 * PI * 1000 * tt);
            if (toneType == 1) m += 0.15 * std::sin(2 * PI * toneVal / 10.0 * tt);
            if (toneType == 2) {
                int bit = (int)(tt * 134.4) % 23;
                double v = ((cw >> bit) & 1) ? 0.2 : -0.2;
                lp += (v - lp) * 0.0005;  // filtro passa-basso ~200 Hz
                m += lp;
            }
            ph += 2 * PI * dev * m / FS;
            double a = carrierOn ? A : 0;
            b[k].r = (float)(a * std::cos(ph + 2 * PI * OFF * tt)) + nd(rng);
            b[k].i = (float)(a * std::sin(ph + 2 * PI * OFF * tt)) + nd(rng);
        }
        int na = ch.process(b.data(), n, o.data());
        if (t > FS * 1.0) {
            nsum += ch.noiseDb; ncnt++; opens += ch.open ? 1 : 0; tot++;
            for (int k = 0; k < na; k++) { arms += o[k] * o[k]; an++; }
        }
        lastC = ch.ctcssIdx; lastD = ch.dcsCode;
    }
    return {(float)(nsum / ncnt), (float)opens / tot, lastC, lastD, std::sqrt(arms / std::max(an, 1L))};
}

int main() {
    printf("--- calibrazione rumore (sql 0) ---\n");
    Res r0 = run(0, 0, 0, 0, 0, 0, false);
    printf("solo rumore: noise=%.2f dB\n", r0.noise);
    for (double cnr : {3.0, 6.0, 9.0, 12.0, 15.0, 20.0, 25.0, 30.0}) {
        Res r = run(cnr, 0, 0, 0, 0, 0);
        printf("CNR %4.0f dB: noise=%6.2f dB  audio rms %.3f\n", cnr, r.noise - r0.noise, r.audioRms);
    }
    Res w0 = run(0, 0, 0, 0, 0, 0, false, 25000);
    printf("solo rumore larga: noise=%.2f dB\n", w0.noise);
    printf("--- squelch livello 3 / 7 ---\n");
    for (int sql : {3, 7}) for (double cnr : {4.0, 8.0, 12.0, 20.0}) {
        Res r = run(cnr, 0, 0, 0, 0, sql); printf("sql %d CNR %2.0f: aperto %.0f%%\n", sql, cnr, r.openFrac * 100); }
    Res rn = run(0, 0, 0, 0, 0, 1, false); printf("sql 1 senza segnale: aperto %.0f%%\n", rn.openFrac * 100);
    printf("--- CTCSS ---\n");
    for (int tone : {670, 693, 885, 1318, 2541}) {
        Res r = run(15, 1, tone, 1, tone, 3);
        Res w = run(15, 1, tone, 1, tone == 670 ? 693 : 670, 3);
        printf("tono %.1f: rilevato %.1f, aperto %.0f%% (tono giusto), %.0f%% (tono sbagliato)\n", tone / 10.0,
               r.ctcss >= 0 ? CTCSS_TONES[r.ctcss] : 0.f, r.openFrac * 100, w.openFrac * 100);
    }
    printf("--- DCS ---\n");
    for (int code : {023, 0115, 0754, 0411}) {
        Res r = run(15, 2, code, 2, code, 3);
        Res w = run(15, 2, code, 2, 025, 3);
        printf("DCS %03o: rilevato %03o%s, aperto %.0f%% (giusto) %.0f%% (sbagliato)\n", code, r.dcs & 0x1FF, (r.dcs & 0x1000) ? "I" : "N", r.openFrac * 100, w.openFrac * 100);
    }
    return 0;
}
