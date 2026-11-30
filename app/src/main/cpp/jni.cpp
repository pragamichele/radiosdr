// RadioSDR - Interfaccia JNI
// Licenza: GPL-2.0-or-later
#include <jni.h>
#include "engine.h"

#define FN(name) Java_it_radiosdr_sdr_NativeSdr_##name
static Engine &E() { return Engine::get(); }

extern "C" {
JNIEXPORT jint JNICALL FN(openFd)(JNIEnv *, jclass, jint fd) { return E().openFd(fd); }
JNIEXPORT void JNICALL FN(close)(JNIEnv *, jclass) { E().close(); }
JNIEXPORT jint JNICALL FN(start)(JNIEnv *, jclass) { return E().start(); }
JNIEXPORT void JNICALL FN(stop)(JNIEnv *, jclass) { E().stop(); }
JNIEXPORT jint JNICALL FN(setCenter)(JNIEnv *, jclass, jlong hz) { return E().setCenter(hz); }
JNIEXPORT jint JNICALL FN(setSampleRate)(JNIEnv *, jclass, jint sr) { return E().setSampleRate(sr); }
JNIEXPORT jint JNICALL FN(setGain)(JNIEnv *, jclass, jboolean a, jint g) { return E().setGain(a, g); }
JNIEXPORT jint JNICALL FN(setRtlAgc)(JNIEnv *, jclass, jboolean a) { return E().setRtlAgc(a); }
JNIEXPORT jint JNICALL FN(setPpm)(JNIEnv *, jclass, jint p) { return E().setPpm(p); }
JNIEXPORT jint JNICALL FN(setBiasTee)(JNIEnv *, jclass, jboolean b) { return E().setBiasTee(b); }
JNIEXPORT void JNICALL FN(setVfoOffset)(JNIEnv *, jclass, jdouble hz) { E().setVfoOffset(hz); }
JNIEXPORT void JNICALL FN(setMode)(JNIEnv *, jclass, jint m) { E().setMode(m); }
JNIEXPORT void JNICALL FN(setVolume)(JNIEnv *, jclass, jfloat v) { E().setVolume(v); }
JNIEXPORT void JNICALL FN(setStereo)(JNIEnv *, jclass, jboolean s) { E().setStereo(s); }
JNIEXPORT void JNICALL FN(setFftSize)(JNIEnv *, jclass, jint n) { E().setFftSize(n); }
JNIEXPORT void JNICALL FN(resetRds)(JNIEnv *, jclass) { E().resetRds(); }
JNIEXPORT void JNICALL FN(setAveraging)(JNIEnv *, jclass, jfloat a) { E().setAveraging(a); }

JNIEXPORT void JNICALL FN(setChannel)(JNIEnv *, jclass, jint i, jboolean en, jdouble off, jint bw, jint sql, jint tt, jint tv, jboolean de, jint mode) {
    dsp::ChanCfg c; c.mode = mode; c.enabled = en; c.offset = off; c.bw = bw; c.sql = sql; c.toneType = tt; c.toneVal = tv; c.deemph = de;
    E().setChannel(i, c);
}
JNIEXPORT void JNICALL FN(startAudioRec)(JNIEnv *, jclass, jint fd, jboolean sq) { E().startAudioRec(fd, sq); }
JNIEXPORT jlong JNICALL FN(stopAudioRec)(JNIEnv *, jclass) { return (jlong)E().stopAudioRec(); }
JNIEXPORT void JNICALL FN(startIqRec)(JNIEnv *, jclass, jint fd) { E().startIqRec(fd); }
JNIEXPORT jlong JNICALL FN(stopIqRec)(JNIEnv *, jclass) { return (jlong)E().stopIqRec(); }
// [byte audio, byte IQ, IQ pieno]
JNIEXPORT void JNICALL FN(getRecStatus)(JNIEnv *env, jclass, jlongArray out) {
    jlong v[3] = {(jlong)E().audioRecBytes(), (jlong)E().iqRecBytes(), E().iqRecFull() ? 1 : 0};
    env->SetLongArrayRegion(out, 0, 3, v);
}
JNIEXPORT void JNICALL FN(setAprs)(JNIEnv *, jclass, jboolean on) { E().setAprs(on); }
JNIEXPORT jobjectArray JNICALL FN(getAprsFrames)(JNIEnv *env, jclass) {
    auto fr = E().aprsFrames();
    jclass bc = env->FindClass("[B");
    jobjectArray a = env->NewObjectArray((jsize)fr.size(), bc, nullptr);
    for (size_t i = 0; i < fr.size(); i++) {
        jbyteArray b = env->NewByteArray((jsize)fr[i].size());
        env->SetByteArrayRegion(b, 0, (jsize)fr[i].size(), (const jbyte *)fr[i].data());
        env->SetObjectArrayElement(a, (jsize)i, b);
        env->DeleteLocalRef(b);
    }
    return a;
}
// record da 16 byte: [lunghezza, 14 byte di messaggio, livello dB (int8)]
JNIEXPORT jbyteArray JNICALL FN(getAdsbMessages)(JNIEnv *env, jclass) {
    auto m = E().adsbMessages();
    std::vector<jbyte> v(m.size() * 16);
    for (size_t i = 0; i < m.size(); i++) {
        v[16 * i] = (jbyte)m[i].bytes;
        memcpy(&v[16 * i + 1], m[i].data, 14);
        v[16 * i + 15] = (jbyte)std::max(-127.f, std::min(127.f, m[i].level));
    }
    jbyteArray b = env->NewByteArray((jsize)v.size());
    if (!v.empty()) env->SetByteArrayRegion(b, 0, (jsize)v.size(), v.data());
    return b;
}
JNIEXPORT void JNICALL FN(startIqTap)(JNIEnv *env, jclass, jstring path, jdouble off) {
    const char *p = env->GetStringUTFChars(path, nullptr);
    E().startIqTap(p, off);
    env->ReleaseStringUTFChars(path, p);
}
JNIEXPORT void JNICALL FN(stopIqTap)(JNIEnv *, jclass) { E().stopIqTap(); }
JNIEXPORT void JNICALL FN(setAudioSelect)(JNIEnv *, jclass, jint m) { E().setAudioSelect(m); }
// per canale: [livello, rumore, portante, aperto, attivo, ctcss Hz, dcs]
JNIEXPORT void JNICALL FN(getChannels)(JNIEnv *env, jclass, jfloatArray out) {
    float v[14];
    for (int i = 0; i < 2; i++) {
        ChannelStatus s = E().channelStatus(i);
        float *p = v + 7 * i;
        p[0] = s.level; p[1] = s.noise; p[2] = s.carrier; p[3] = s.open; p[4] = s.active; p[5] = s.ctcss; p[6] = (float)s.dcs;
    }
    env->SetFloatArrayRegion(out, 0, std::min<jsize>(14, env->GetArrayLength(out)), v);
}

JNIEXPORT jintArray JNICALL FN(getGains)(JNIEnv *env, jclass) {
    auto g = E().gains();
    jintArray a = env->NewIntArray((jsize)g.size());
    if (!g.empty()) env->SetIntArrayRegion(a, 0, (jsize)g.size(), g.data());
    return a;
}
JNIEXPORT jstring JNICALL FN(getTunerName)(JNIEnv *env, jclass) { return env->NewStringUTF(E().tunerName().c_str()); }

JNIEXPORT jlong JNICALL FN(getSpectrum)(JNIEnv *env, jclass, jfloatArray out) {
    jsize n = env->GetArrayLength(out);
    float *p = env->GetFloatArrayElements(out, nullptr);
    long long f = E().getSpectrum(p, n);
    env->ReleaseFloatArrayElements(out, p, 0);
    return f;
}

// [segnale dB, pilota, stereo, in esecuzione, perso, scartati, audio ms, rds sync, PI, PTY, TP, TA, gruppi, errori]
JNIEXPORT void JNICALL FN(getStatus)(JNIEnv *env, jclass, jfloatArray out) {
    EngineStatus s = E().status();
    dsp::RdsInfo r = E().rds();
    float v[15] = {s.signalDb, s.pilot, s.stereo ? 1.f : 0.f, s.running ? 1.f : 0.f, s.lost ? 1.f : 0.f,
                   (float)s.dropped, s.audioFillMs, r.sync ? 1.f : 0.f, (float)r.pi, (float)r.pty,
                   r.tp ? 1.f : 0.f, r.ta ? 1.f : 0.f, (float)r.groups, (float)r.errors, s.fmOffset};
    jsize n = std::min<jsize>(env->GetArrayLength(out), 15);
    env->SetFloatArrayRegion(out, 0, n, v);
}

static jstring utf(JNIEnv *env, const std::string &s) {
    // costruisce la stringa da UTF-8 standard tramite String(byte[], "UTF-8")
    jbyteArray b = env->NewByteArray((jsize)s.size());
    env->SetByteArrayRegion(b, 0, (jsize)s.size(), (const jbyte *)s.data());
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    jstring enc = env->NewStringUTF("UTF-8");
    jstring r = (jstring)env->NewObject(cls, ctor, b, enc);
    env->DeleteLocalRef(b); env->DeleteLocalRef(enc); env->DeleteLocalRef(cls);
    return r;
}
// [PS, RT, orologio]
JNIEXPORT jobjectArray JNICALL FN(getRdsText)(JNIEnv *env, jclass) {
    dsp::RdsInfo r = E().rds();
    jclass sc = env->FindClass("java/lang/String");
    jobjectArray a = env->NewObjectArray(3, sc, nullptr);
    env->SetObjectArrayElement(a, 0, utf(env, r.ps));
    env->SetObjectArrayElement(a, 1, utf(env, r.rt));
    env->SetObjectArrayElement(a, 2, utf(env, r.clock));
    return a;
}
}
