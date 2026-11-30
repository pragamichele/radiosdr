// RadioSDR - Demodulatore Mode S / ADS-B
// Licenza: GPL-2.0-or-later
// Algoritmo di rilevamento del preambolo come nel dump1090 classico (Salvatore Sanfilippo, BSD).
#include "adsb.h"
#include <cmath>
#include <cstring>

namespace dsp {

static const int PRE = 16;        // campioni del preambolo (8 µs)
static const int LONG = 112;

uint32_t AdsbDemod::crc(const uint8_t *msg, int bits) {
    // CRC Mode S, polinomio 0xFFF409; ritorna il resto sugli ultimi 24 bit
    uint32_t rem = 0;
    int n = bits / 8;
    uint8_t buf[14];
    memcpy(buf, msg, n);
    for (int i = 0; i < n - 3; i++) {
        for (int b = 0; b < 8; b++) {
            if (buf[i] & (0x80 >> b)) {
                // XOR del generatore 1111111111111010000001001 (25 bit) allineato al bit corrente
                uint32_t g = 0x1FFF409;
                int pos = i * 8 + b;
                for (int k = 0; k < 25; k++) {
                    if (g & (1u << (24 - k))) {
                        int p = pos + k;
                        buf[p / 8] ^= (0x80 >> (p % 8));
                    }
                }
            }
        }
    }
    rem = ((uint32_t)buf[n - 3] << 16) | ((uint32_t)buf[n - 2] << 8) | buf[n - 1];
    return rem;
}

AdsbDemod::AdsbDemod() {
    magTab_.resize(256 * 256);
    for (int i = 0; i < 256; i++)
        for (int q = 0; q < 256; q++) {
            double a = i - 127.5, b = q - 127.5;
            magTab_[i * 256 + q] = (uint16_t)std::lround(std::sqrt(a * a + b * b) * 360);
        }
    // tabella per la correzione di un singolo bit nei messaggi lunghi (escluso il campo DF)
    uint8_t z[14];
    for (int bit = 5; bit < LONG; bit++) {
        memset(z, 0, 14);
        z[bit / 8] = 0x80 >> (bit % 8);
        fix112_[crc(z, LONG)] = bit;
    }
    reset();
}

void AdsbDemod::reset() {
    std::lock_guard<std::mutex> lk(mtx_);
    mag_.assign(PRE + 2 * LONG, 0);
    carry_ = 0; out_.clear(); icaoSeen_.clear(); clock_ = 0;
}

bool AdsbDemod::decodeAt(const uint16_t *m, int j) {
    const uint16_t *p = m + j;
    // impulsi a 0, 1, 3.5, 4.5 µs => campioni 0, 2, 7, 9
    if (!(p[0] > p[1] && p[1] < p[2] && p[2] > p[3] && p[3] < p[0] && p[4] < p[0] &&
          p[5] < p[0] && p[6] < p[0] && p[7] > p[8] && p[8] < p[9] && p[9] > p[6])) return false;
    int high = (p[0] + p[2] + p[7] + p[9]) / 6;
    if (p[4] >= high || p[5] >= high) return false;
    if (p[11] >= high || p[12] >= high || p[13] >= high || p[14] >= high) return false;
    uint8_t msg[14];
    memset(msg, 0, 14);
    const uint16_t *b = p + PRE;
    int errs = 0, prev = 0;
    for (int i = 0; i < LONG; i++) {
        int lo = b[2 * i], hi = b[2 * i + 1];
        int bit;
        if (lo > hi) bit = 1; else if (lo < hi) bit = 0;
        else { bit = prev; if (i < 56) errs++; }
        prev = bit;
        if (bit) msg[i / 8] |= 0x80 >> (i % 8);
    }
    if (errs > 3) return false;
    int df = msg[0] >> 3;
    int bits = (df >= 16) ? LONG : 56;
    uint32_t r = crc(msg, bits);
    bool ok = false;
    uint32_t icao = ((uint32_t)msg[1] << 16) | (msg[2] << 8) | msg[3];
    if (df == 17 || df == 18) {
        if (r == 0) ok = true;
        else {
            auto it = fix112_.find(r);
            if (it != fix112_.end()) { msg[it->second / 8] ^= 0x80 >> (it->second % 8); ok = true; }
        }
        if (ok) icao = ((uint32_t)msg[1] << 16) | (msg[2] << 8) | msg[3];
    } else if (df == 11) {
        ok = (r & ~0x7Fu) == 0;   // resto = codice interrogatore
    } else if (df == 0 || df == 4 || df == 5 || df == 16 || df == 20 || df == 21) {
        // parità sovrapposta all'indirizzo: valido se l'aereo è già noto
        auto it = icaoSeen_.find(r);
        ok = it != icaoSeen_.end() && clock_ - it->second < 2000000 * 60LL;
        icao = r;
    }
    if (!ok) return false;
    if (df == 11 || df == 17 || df == 18) icaoSeen_[icao] = clock_ + j;
    ModeSMsg mm;
    memcpy(mm.data, msg, 14);
    mm.bytes = bits / 8;
    if (df != 11 && df != 17 && df != 18) {
        // sostituisce la parità con l'indirizzo ricavato, utile a chi decodifica
        mm.data[mm.bytes - 3] = icao >> 16; mm.data[mm.bytes - 2] = icao >> 8; mm.data[mm.bytes - 1] = icao;
    }
    mm.level = (float)(20 * std::log10((p[0] + p[2] + p[7] + p[9]) / 4.0 / 46000.0 + 1e-9));
    std::lock_guard<std::mutex> lk(mtx_);
    if (out_.size() < 4000) out_.push_back(mm);
    total_++;
    return true;
}

void AdsbDemod::process(const uint8_t *iq, int n) {
    int need = PRE + 2 * LONG;
    // buffer: coda del blocco precedente + blocco nuovo
    mag_.resize(carry_ + n);
    for (int k = 0; k < n; k++) mag_[carry_ + k] = magTab_[iq[2 * k] * 256 + iq[2 * k + 1]];
    int len = carry_ + n;
    int j = 0;
    while (j < len - need) {
        if (decodeAt(mag_.data(), j)) {
            j += PRE + 2 * 56;   // salta almeno un messaggio corto
        } else j++;
    }
    // conserva la coda per il blocco successivo
    int keep = len - j;
    memmove(mag_.data(), mag_.data() + j, keep * sizeof(uint16_t));
    carry_ = keep;
    clock_ += n;
    // pulizia periodica della tabella indirizzi
    if (icaoSeen_.size() > 2000) icaoSeen_.clear();
}

std::vector<ModeSMsg> AdsbDemod::take() {
    std::lock_guard<std::mutex> lk(mtx_);
    std::vector<ModeSMsg> r;
    r.swap(out_);
    return r;
}

} // namespace dsp
