# RadioSDR – ricevitore RTL-SDR per Android

Interfaccia in italiano · Kotlin + Jetpack Compose · DSP in C++ (NDK) · licenza GPL-2.0-or-later

App nativa (Kotlin + Jetpack Compose, DSP in C++ via NDK) per chiavette RTL2832U + R820T,
collegate via OTG. Nessun driver esterno, nessun root: il file descriptor USB ottenuto da
`UsbManager` viene passato a libusb (`libusb_wrap_sys_device`) tramite `rtlsdr_open_fd()`,
una piccola patch a librtlsdr in `third_party/rtl-sdr/src/librtlsdr.c`.

## Fase 1 (questa versione)
- Connessione USB automatica (all'inserimento della chiavetta) o con il pulsante *Connetti*
- Spettro + cascata: tocco = sintonia, pressione lunga = marker (max 2, con Δ), pizzico = zoom,
  doppio tocco = zoom 1×; picchi automatici, max hold
- Radio FM broadcast: stereo (PLL sul pilota a 19 kHz), de-enfasi 50 µs, RDS (PS, RadioText,
  PI, PTY, TP/TA, ora), ricerca automatica, preferiti, ascolto in background

## Fase 2 – modalità palmare (VHF/UHF)
- NFM su 144-146 / 430-440 MHz, VFO con passo 12,5 kHz (filtro stretto) o 25 kHz (largo)
- 128 memorie (nome, frequenza, passo, squelch 0-9, CTCSS/DCS, esclusione dalla scansione),
  import/export CSV compatibile CHIRP
- Squelch a rumore come i palmari, tono CTCSS (50 toni) e DCS (104 codici, entrambe le polarità),
  visualizzazione del tono ricevuto
- Scansione memorie e VFO con pre-controllo veloce sullo spettro, ripresa 2 s dopo la fine della trasmissione
- Doppio ascolto A/B con due demodulatori in parallelo (canali entro la banda acquisita)
- Canale prioritario: ascoltato in parallelo se nella banda acquisita, altrimenti controllato ogni 3 s
- Test DSP: `tests/test_nfm.cpp`, `tests/test_dw.cpp`

## Fase 3 – AM aereo, PMR446, banchi di preset, registrazione
- Demodulazione AM (filtro 8,33 kHz o ±4,7 kHz) con AGC e squelch sul rapporto segnale/rumore
- Banchi di memorie con preset modificabili e ripristinabili: Personali, Aereo (Verona Villafranca),
  PMR446 (16 canali), Nautica (VHF marino), CB 27 MHz (40 canali AM)
- Bande VFO: 2 m, 70 cm, Aereo (AM, 8,33 kHz), PMR446, Nautica, CB
- Registrazione audio (WAV 48 kHz, Musica/RadioSDR; opzione solo squelch aperto) e IQ
  (WAV 8 bit 2 canali, Download/RadioSDR, nome compatibile SDR#/SDR++)
- FM: memorizzazione automatica delle stazioni con nome RDS, rinomina preferiti
- Spettro: segnalibri preimpostati e personalizzabili

## Fase 4 – decoder
- ADS-B 1090 MHz (2 MS/s, CRC-24 con correzione di 1 bit, CPR globale/locale, quota, velocità,
  nominativo, squawk) con mappa OpenStreetMap e scie
- APRS AFSK 1200 su 144,800 (o 145,825 ISS): AX.25, posizioni normali/compresse/Mic-E, oggetti, mappa
- Sensori 433/868 MHz: rtl_433 compilato per Android (`app/src/main/jniLibs/arm64-v8a/librtl_433.so`)
  eseguito come programma separato, alimentato via FIFO con IQ cs16 a 240 kHz
- Satelliti: ISS e Meteor-M, passaggi previsti (SGP4, TLE da CelesTrak), correzione Doppler
- Test: `tests/test_adsb.cpp`, `tests/test_afsk.cpp`, JUnit `app/src/test/.../DecoderTest.kt`

Ricompilare rtl_433 (patch Android in `src/output_rtltcp.c`):
    cd third_party/rtl_433 && mkdir build-android && cd build-android
    cmake .. -G Ninja -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake -DANDROID_ABI=arm64-v8a \
      -DANDROID_PLATFORM=android-28 -DCMAKE_BUILD_TYPE=Release -DENABLE_RTLSDR=OFF -DENABLE_SOAPYSDR=OFF -DENABLE_OPENSSL=OFF
    ninja rtl_433 && llvm-strip -o ../../../app/src/main/jniLibs/arm64-v8a/librtl_433.so src/rtl_433

## Compilazione
    export ANDROID_HOME=/percorso/android-sdk   # platform 36, NDK 27.2.12479018, CMake 3.22.1
    ./gradlew assembleRelease
La chiave di firma `keystore/radiosdr.jks` **non è nel repository** (è negli zip dei sorgenti
consegnati). Copiala in `keystore/` prima di compilare: serve perché gli aggiornamenti si installino
sopra la versione già presente sul telefono. Senza chiave la build usa la firma di debug.

Gli APK pronti e il manuale sono nelle *Releases* del repository.

## Test DSP sul PC
    cd tests && g++ -O2 -std=c++17 -I../third_party/kissfft test_wfm.cpp ../app/src/main/cpp/dsp/wfm.cpp ../app/src/main/cpp/dsp/rds.cpp -o test_wfm && ./test_wfm

## Licenze
Il progetto è GPL-2.0-or-later (perché incorpora librtlsdr, GPL-2.0).
- librtlsdr (osmocom) – GPL-2.0 · libusb 1.0.27 – LGPL-2.1 · KissFFT – BSD-3-Clause
- rtl_433 – GPL-2.0 · predict4java – GPL-2.0 · osmdroid – Apache-2.0 (mappe © OpenStreetMap)
- Oboe – Apache-2.0 · AndroidX/Compose – Apache-2.0
