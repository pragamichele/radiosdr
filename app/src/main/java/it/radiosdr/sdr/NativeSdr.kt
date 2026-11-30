package it.radiosdr.sdr

/** Ponte JNI verso il motore C++ (librtlsdr + DSP). */
object NativeSdr {
    init { System.loadLibrary("radiosdr") }

    const val MODE_NONE = 0
    const val MODE_WFM = 1
    const val MODE_NARROW = 2

    @JvmStatic external fun openFd(fd: Int): Int
    @JvmStatic external fun close()
    @JvmStatic external fun start(): Int
    @JvmStatic external fun stop()
    @JvmStatic external fun setCenter(hz: Long): Int
    @JvmStatic external fun setSampleRate(sr: Int): Int
    @JvmStatic external fun setGain(auto: Boolean, tenthDb: Int): Int
    @JvmStatic external fun setRtlAgc(on: Boolean): Int
    @JvmStatic external fun setPpm(ppm: Int): Int
    @JvmStatic external fun setBiasTee(on: Boolean): Int
    @JvmStatic external fun setVfoOffset(hz: Double)
    @JvmStatic external fun setMode(mode: Int)
    @JvmStatic external fun setVolume(v: Float)
    @JvmStatic external fun setStereo(on: Boolean)
    @JvmStatic external fun setFftSize(n: Int)
    @JvmStatic external fun setAveraging(a: Float)
    @JvmStatic external fun resetRds()
    @JvmStatic external fun setChannel(idx: Int, enabled: Boolean, offsetHz: Double, bw: Int, sql: Int, toneType: Int, toneVal: Int, deemph: Boolean, mode: Int)
    @JvmStatic external fun setAudioSelect(mode: Int)
    @JvmStatic external fun startAudioRec(fd: Int, squelchOnly: Boolean)
    @JvmStatic external fun stopAudioRec(): Long
    @JvmStatic external fun startIqRec(fd: Int)
    @JvmStatic external fun stopIqRec(): Long
    @JvmStatic external fun getRecStatus(out: LongArray)
    @JvmStatic external fun setAprs(on: Boolean)
    @JvmStatic external fun getAprsFrames(): Array<ByteArray>
    @JvmStatic external fun getAdsbMessages(): ByteArray
    @JvmStatic external fun startIqTap(fifoPath: String, offsetHz: Double)
    @JvmStatic external fun stopIqTap()
    @JvmStatic external fun getChannels(out: FloatArray)
    @JvmStatic external fun getGains(): IntArray
    @JvmStatic external fun getTunerName(): String
    @JvmStatic external fun getSpectrum(out: FloatArray): Long
    @JvmStatic external fun getStatus(out: FloatArray)
    @JvmStatic external fun getRdsText(): Array<String>
}
