package it.radiosdr

/** Controlla i dati dimostrativi restituiti dalla libreria nativa finta (solo test). */
object DemoNative {
    init { System.loadLibrary("radiosdr") }
    /** terne: posizione 0..1 nello spettro, altezza dB sul rumore, larghezza in bin (FFT 2048) */
    @JvmStatic external fun setPeaks(a: FloatArray)
    /** [segnale dB, pilota, stereo, running, perso, scartati, audio ms, rds sync, PI, PTY, TP, TA, gruppi, errori, offset FM] */
    @JvmStatic external fun setStatus(a: FloatArray)
    /** per canale A e B: [livello, rumore(-S/N), portante, aperto, attivo, ctcss Hz, dcs] */
    @JvmStatic external fun setChannels(a: FloatArray)
    @JvmStatic external fun setRds(ps: String, rt: String, clock: String)
}
