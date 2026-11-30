// Libreria nativa "finta" per i test su PC (Robolectric): stesse funzioni JNI di libradiosdr,
// senza chiavetta. Restituisce dati dimostrativi impostati dai test tramite it.radiosdr.DemoNative.
#include <jni.h>
#include <cmath>
#include <cstring>
#include <random>
#include <string>
#include <vector>

static std::vector<float> g_peaks;           // terne: posizione 0..1, altezza dB, larghezza bin
static float g_status[15] = {-40, 0.5f, 1, 1, 0, 0, 120, 1, (float)0x5201, 10, 1, 0, 100, 0, 0};
static float g_chan[14] = {-60, -20, 1, 1, 1, 0, -1, -110, 0, 0, 0, 0, 0, -1};
static std::string g_ps = "RADIO IT", g_rt = "", g_clock = "";
static long long g_frame = 0;
static std::mt19937 g_rng(5);

#define FN(name) Java_it_radiosdr_sdr_NativeSdr_##name
#define DN(name) Java_it_radiosdr_DemoNative_##name
extern "C" {
JNIEXPORT jint JNICALL FN(openFd)(JNIEnv *, jclass, jint) { return 0; }
JNIEXPORT void JNICALL FN(close)(JNIEnv *, jclass) {}
JNIEXPORT jint JNICALL FN(start)(JNIEnv *, jclass) { return 0; }
JNIEXPORT void JNICALL FN(stop)(JNIEnv *, jclass) {}
JNIEXPORT jint JNICALL FN(setCenter)(JNIEnv *, jclass, jlong) { return 0; }
JNIEXPORT jint JNICALL FN(setSampleRate)(JNIEnv *, jclass, jint) { return 0; }
JNIEXPORT jint JNICALL FN(setGain)(JNIEnv *, jclass, jboolean, jint) { return 0; }
JNIEXPORT jint JNICALL FN(setRtlAgc)(JNIEnv *, jclass, jboolean) { return 0; }
JNIEXPORT jint JNICALL FN(setPpm)(JNIEnv *, jclass, jint) { return 0; }
JNIEXPORT jint JNICALL FN(setBiasTee)(JNIEnv *, jclass, jboolean) { return 0; }
JNIEXPORT void JNICALL FN(setVfoOffset)(JNIEnv *, jclass, jdouble) {}
JNIEXPORT void JNICALL FN(setMode)(JNIEnv *, jclass, jint) {}
JNIEXPORT void JNICALL FN(setVolume)(JNIEnv *, jclass, jfloat) {}
JNIEXPORT void JNICALL FN(setStereo)(JNIEnv *, jclass, jboolean) {}
JNIEXPORT void JNICALL FN(setFftSize)(JNIEnv *, jclass, jint) {}
JNIEXPORT void JNICALL FN(setAveraging)(JNIEnv *, jclass, jfloat) {}
JNIEXPORT void JNICALL FN(resetRds)(JNIEnv *, jclass) {}
JNIEXPORT void JNICALL FN(setChannel)(JNIEnv *, jclass, jint, jboolean, jdouble, jint, jint, jint, jint, jboolean, jint) {}
JNIEXPORT void JNICALL FN(setAudioSelect)(JNIEnv *, jclass, jint) {}
JNIEXPORT void JNICALL FN(startAudioRec)(JNIEnv *, jclass, jint, jboolean) {}
JNIEXPORT jlong JNICALL FN(stopAudioRec)(JNIEnv *, jclass) { return 0; }
JNIEXPORT void JNICALL FN(startIqRec)(JNIEnv *, jclass, jint) {}
JNIEXPORT jlong JNICALL FN(stopIqRec)(JNIEnv *, jclass) { return 0; }
JNIEXPORT void JNICALL FN(getRecStatus)(JNIEnv *env, jclass, jlongArray out) { jlong v[3] = {0, 0, 0}; env->SetLongArrayRegion(out, 0, 3, v); }
JNIEXPORT void JNICALL FN(setAprs)(JNIEnv *, jclass, jboolean) {}
JNIEXPORT jobjectArray JNICALL FN(getAprsFrames)(JNIEnv *env, jclass) { return env->NewObjectArray(0, env->FindClass("[B"), nullptr); }
JNIEXPORT jbyteArray JNICALL FN(getAdsbMessages)(JNIEnv *env, jclass) { return env->NewByteArray(0); }
JNIEXPORT void JNICALL FN(startIqTap)(JNIEnv *, jclass, jstring, jdouble) {}
JNIEXPORT void JNICALL FN(stopIqTap)(JNIEnv *, jclass) {}
JNIEXPORT jintArray JNICALL FN(getGains)(JNIEnv *env, jclass) {
    static const int g[] = {0, 9, 14, 27, 37, 77, 87, 125, 144, 157, 166, 197, 207, 229, 254, 280, 297, 328, 338, 364, 372, 386, 402, 421, 434, 439, 445, 480, 496};
    jintArray a = env->NewIntArray(29); env->SetIntArrayRegion(a, 0, 29, g); return a;
}
JNIEXPORT jstring JNICALL FN(getTunerName)(JNIEnv *env, jclass) { return env->NewStringUTF("Rafael Micro R820T/2"); }
JNIEXPORT jlong JNICALL FN(getSpectrum)(JNIEnv *env, jclass, jfloatArray out) {
    jsize n = env->GetArrayLength(out);
    std::vector<float> v(n);
    std::normal_distribution<float> nd(0, 1.6f);
    for (int i = 0; i < n; i++) {
        float edge = 1.f - 0.6f * std::pow(std::fabs(i - n / 2.f) / (n / 2.f), 6.f);   // attenuazione ai bordi
        v[i] = -100 + 4 * (1 - edge) * -2 + nd(g_rng);
        for (size_t k = 0; k + 2 < g_peaks.size(); k += 3) {
            float p = g_peaks[k] * n, h = g_peaks[k + 1], w = g_peaks[k + 2] * n / 2048.f;
            float x = (i - p) / std::max(w, 0.5f);
            v[i] = std::max(v[i], -100 + h * std::exp(-x * x) + nd(g_rng) * 0.5f);
        }
    }
    v[n / 2] = std::max(v[n / 2], -78.f);   // spike DC tipico
    env->SetFloatArrayRegion(out, 0, n, v.data());
    return ++g_frame;
}
JNIEXPORT void JNICALL FN(getStatus)(JNIEnv *env, jclass, jfloatArray out) {
    env->SetFloatArrayRegion(out, 0, std::min<jsize>(15, env->GetArrayLength(out)), g_status);
}
JNIEXPORT void JNICALL FN(getChannels)(JNIEnv *env, jclass, jfloatArray out) {
    env->SetFloatArrayRegion(out, 0, std::min<jsize>(14, env->GetArrayLength(out)), g_chan);
}
static jstring utf(JNIEnv *env, const std::string &s) {
    jbyteArray b = env->NewByteArray((jsize)s.size());
    env->SetByteArrayRegion(b, 0, (jsize)s.size(), (const jbyte *)s.data());
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    return (jstring)env->NewObject(cls, ctor, b, env->NewStringUTF("UTF-8"));
}
JNIEXPORT jobjectArray JNICALL FN(getRdsText)(JNIEnv *env, jclass) {
    jobjectArray a = env->NewObjectArray(3, env->FindClass("java/lang/String"), nullptr);
    env->SetObjectArrayElement(a, 0, utf(env, g_ps));
    env->SetObjectArrayElement(a, 1, utf(env, g_rt));
    env->SetObjectArrayElement(a, 2, utf(env, g_clock));
    return a;
}

// ---- controllo dei dati dimostrativi (solo test)
JNIEXPORT void JNICALL DN(setPeaks)(JNIEnv *env, jclass, jfloatArray a) {
    g_peaks.resize(env->GetArrayLength(a)); env->GetFloatArrayRegion(a, 0, (jsize)g_peaks.size(), g_peaks.data());
}
JNIEXPORT void JNICALL DN(setStatus)(JNIEnv *env, jclass, jfloatArray a) { env->GetFloatArrayRegion(a, 0, 15, g_status); }
JNIEXPORT void JNICALL DN(setChannels)(JNIEnv *env, jclass, jfloatArray a) { env->GetFloatArrayRegion(a, 0, 14, g_chan); }
JNIEXPORT void JNICALL DN(setRds)(JNIEnv *env, jclass, jstring ps, jstring rt, jstring clk) {
    auto get = [&](jstring s) { const char *c = env->GetStringUTFChars(s, nullptr); std::string r(c); env->ReleaseStringUTFChars(s, c); return r; };
    g_ps = get(ps); g_rt = get(rt); g_clock = get(clk);
}
}
