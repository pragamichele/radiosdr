package it.radiosdr.ui

import android.app.Application
import android.hardware.usb.UsbDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import it.radiosdr.Favorite
import it.radiosdr.MediaFiles
import it.radiosdr.Prefs
import it.radiosdr.RadioService
import it.radiosdr.sdr.NativeSdr
import it.radiosdr.sdr.UsbSdr
import it.radiosdr.trx.TrxModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

enum class Conn { NONE, WAITING, CONNECTED, ERROR }
enum class Screen { FM, TRX, DECODER, SPECTRUM, SETTINGS }

/** Stato di zoom/pan di una vista spettro. */
class ViewState {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableLongStateOf(0L) // Hz rispetto al centro hardware
}

data class Peak(val hz: Long, val db: Float)

const val FM_MIN = 87_500_000L
const val FM_MAX = 108_000_000L

fun fmtMHz(hz: Long, dec: Int = 3): String = String.format(Locale.ITALY, "%.${dec}f", hz / 1e6)

class RadioViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private val usb = UsbSdr(app)

    var conn by mutableStateOf(Conn.NONE)
    var message by mutableStateOf<String?>(null)
    var tuner by mutableStateOf("")
    var screen by mutableStateOf(Screen.FM)

    var centerHz by mutableLongStateOf(prefs.fmFreq - 300_000)
    var vfoHz by mutableLongStateOf(prefs.fmFreq)
    var sampleRate by mutableIntStateOf(prefs.sampleRate)
    var fftSize by mutableIntStateOf(prefs.fftSize)
    var averaging by mutableFloatStateOf(prefs.averaging)
    var audioOn by mutableStateOf(true)
    var volume by mutableFloatStateOf(prefs.volume)
    var stereoEnabled by mutableStateOf(prefs.stereo)
    var gains by mutableStateOf(IntArray(0))
    var autoGain by mutableStateOf(prefs.autoGain)
    var gain by mutableIntStateOf(prefs.gain)
    var rtlAgc by mutableStateOf(prefs.rtlAgc)
    var ppm by mutableIntStateOf(prefs.ppm)
    var biasTee by mutableStateOf(prefs.biasTee)
    var step by mutableIntStateOf(prefs.specStep)
    var keepScreenOn by mutableStateOf(prefs.keepScreenOn)

    // spettro
    var spectrum = FloatArray(fftSize) { -120f }
        private set
    var maxHold = FloatArray(fftSize) { -200f }
        private set
    var maxHoldOn by mutableStateOf(false)
    var peaksOn by mutableStateOf(true)
    var frame by mutableLongStateOf(0L)
    val waterfall = Waterfall()
    var wfAuto by mutableStateOf(prefs.wfAuto)
    var wfMin by mutableFloatStateOf(prefs.wfMin)
    var wfMax by mutableFloatStateOf(prefs.wfMax)
    var floorDb by mutableFloatStateOf(-100f)
    var peakThreshold by mutableFloatStateOf(prefs.peakThreshold)
    var peakCount by mutableIntStateOf(prefs.peakCount)
    var peaks by mutableStateOf(listOf<Peak>())
    val markers = mutableStateListOf<Long>()
    val fmView = ViewState()
    val specView = ViewState()

    // stato ricezione / RDS
    var signalDb by mutableFloatStateOf(-120f)
    var stereo by mutableStateOf(false)
    var rdsSync by mutableStateOf(false)
    var pi by mutableIntStateOf(-1)
    var pty by mutableIntStateOf(-1)
    var tp by mutableStateOf(false)
    var ta by mutableStateOf(false)
    var ps by mutableStateOf("")
    var rt by mutableStateOf("")
    var clock by mutableStateOf("")
    var dropped by mutableLongStateOf(0L)
    var seeking by mutableStateOf(false)
    var fmOffsetHz by mutableFloatStateOf(0f)
    var calibrating by mutableStateOf(false)
    var radioMode by mutableIntStateOf(NativeSdr.MODE_WFM)

    val favorites = mutableStateListOf<Favorite>().apply { addAll(prefs.favorites) }
    val bookmarks = mutableStateListOf<Favorite>().apply { addAll(prefs.bookmarks) }

    // registrazioni
    var recAudio by mutableStateOf(false)
    var recIq by mutableStateOf(false)
    var recAudioBytes by mutableLongStateOf(0L)
    var recIqBytes by mutableLongStateOf(0L)
    var recSqlOnly by mutableStateOf(prefs.recSqlOnly)
    private var recAudioUri: Uri? = null
    private var recIqUri: Uri? = null
    private val recBuf = LongArray(3)

    // memorizzazione automatica FM
    var autoStoreText by mutableStateOf<String?>(null)
    private var autoStoreJob: Job? = null

    private var seekJob: Job? = null
    private val status = FloatArray(15)

    val trx = TrxModel(this)
    val dec = it.radiosdr.dec.DecoderModel(this)

    init {
        RadioService.onStopRequest = { disconnect() }
        viewModelScope.launch { pollLoop() }
    }

    // ------------------------------------------------------------ connessione
    fun connect(dev: UsbDevice? = null) {
        if (conn == Conn.CONNECTED) return
        val d = dev ?: usb.findDevice()
        if (d == null) { conn = Conn.NONE; message = "Nessun RTL-SDR trovato: collega la chiavetta con l'adattatore OTG."; return }
        if (!usb.hasPermission(d)) {
            conn = Conn.WAITING
            usb.requestPermission(d) { ok ->
                if (ok) openDevice(d) else { conn = Conn.NONE; message = "Permesso USB negato." }
            }
        } else openDevice(d)
    }

    private fun openDevice(d: UsbDevice) {
        val err = usb.open(d)
        if (err != null) { conn = Conn.ERROR; message = err; return }
        tuner = NativeSdr.getTunerName()
        gains = NativeSdr.getGains()
        NativeSdr.setSampleRate(sampleRate)
        NativeSdr.setPpm(ppm)
        NativeSdr.setRtlAgc(rtlAgc)
        NativeSdr.setGain(autoGain, gain)
        NativeSdr.setBiasTee(biasTee)
        NativeSdr.setFftSize(fftSize)
        NativeSdr.setAveraging(averaging)
        NativeSdr.setVolume(volume)
        NativeSdr.setStereo(stereoEnabled)
        NativeSdr.setCenter(centerHz)
        NativeSdr.setVfoOffset((vfoHz - centerHz).toDouble())
        NativeSdr.setMode(if (audioOn) radioMode else NativeSdr.MODE_NONE)
        val r = NativeSdr.start()
        if (r < 0) { usb.close(); conn = Conn.ERROR; message = "Avvio streaming fallito ($r)"; return }
        conn = Conn.CONNECTED
        message = null
        if (tuner.contains("Fitipower", true) && autoGain) {
            // con i Fitipower il guadagno automatico rende poco: imposta il massimo manuale
            gains.maxOrNull()?.let { updateGain(false, it) }
            message = "Sintonizzatore $tuner: impostato il guadagno manuale al massimo. Vedi Impost. per i consigli."
        }
        if (radioMode == NativeSdr.MODE_NARROW) trx.apply()
        updateService()
    }

    fun disconnect(msg: String? = null) {
        seekJob?.cancel()
        dec.stop()
        autoStoreJob?.cancel(); autoStoreText = null
        if (recAudio) stopAudioRec()
        if (recIq) stopIqRec()
        trx.stopScan()
        NativeSdr.stop()
        usb.close()
        conn = Conn.NONE
        message = msg
        RadioService.stop(getApplication())
    }

    fun onDetached() { if (conn == Conn.CONNECTED) disconnect("Dispositivo scollegato.") }

    private var lastServiceText = ""
    private fun updateService() {
        if (conn == Conn.CONNECTED && audioOn) {
            val text = if (radioMode == NativeSdr.MODE_NARROW) {
                val e = trx.displayEff(0)
                "A: ${fmtMHz(e.hz, 4)} MHz" + (if (e.ch > 0) " CH${e.ch} ${e.name}" else "")
            } else {
                val name = if (ps.isNotBlank()) " - ${ps.trim()}" else ""
                "${fmtMHz(vfoHz, 2)} MHz$name"
            }
            if (text != lastServiceText) { lastServiceText = text; RadioService.update(getApplication(), text) }
        } else { lastServiceText = ""; RadioService.stop(getApplication()) }
    }
    fun refreshService() = updateService()

    /** Usato dalla modalità palmare: imposta centro hardware e frequenza mostrata. */
    fun setNarrowView(center: Long, vfo: Long) {
        if (center != centerHz) {
            centerHz = center
            if (conn == Conn.CONNECTED) NativeSdr.setCenter(center)
            maxHold.fill(-200f)
            fmView.pan = 0; specView.pan = 0
        }
        vfoHz = vfo
    }

    /** Livello massimo dello spettro in una banda attorno a hz. */
    fun levelBand(hz: Long, bwHz: Int): Float = levelAt(hz, bwHz)

    fun activateFm() {
        dec.stop()
        trx.deactivate()
        radioMode = NativeSdr.MODE_WFM
        if (conn == Conn.CONNECTED) NativeSdr.setMode(if (audioOn) NativeSdr.MODE_WFM else NativeSdr.MODE_NONE)
        if (vfoHz !in FM_MIN..FM_MAX) tune(prefs.fmFreq, recenter = true) else tune(vfoHz)
    }

    /** Sintonia da tocco sullo spettro: dipende dalla modalità radio. */
    fun tuneFromSpectrum(hz: Long) {
        if (radioMode == NativeSdr.MODE_NARROW) trx.setVfoFreq(hz) else tune(hz)
    }
    val vfoBandwidth: Int get() = if (radioMode == NativeSdr.MODE_NARROW) trx.displayEff(0).step else 200_000

    // ------------------------------------------------------------ sintonia
    /** Sintonizza il VFO; ricentra l'hardware solo se necessario. */
    fun tune(hz: Long, recenter: Boolean = false) {
        val f = hz.coerceIn(24_000_000L, 1_766_000_000L)
        val half = sampleRate / 2
        val off = f - centerHz
        val margin = 120_000 + sampleRate / 20
        if (recenter || abs(off) > half - margin || abs(off) < 100_000) {
            val up = f >= vfoHz
            centerHz = if (up) f - 300_000 else f + 300_000
            NativeSdr.setCenter(centerHz)
            maxHold.fill(-200f)
            fmView.pan = 0; specView.pan = 0
        }
        if (f != vfoHz) {
            NativeSdr.resetRds()
            ps = ""; rt = ""; pi = -1; pty = -1; clock = ""
        }
        vfoHz = f
        NativeSdr.setVfoOffset((f - centerHz).toDouble())
        if (f in FM_MIN..FM_MAX) prefs.fmFreq = f
        updateService()
    }

    /** Preferito successivo/precedente rispetto alla frequenza attuale. */
    fun nextFavorite(dir: Int) {
        if (favorites.isEmpty()) return
        val list = favorites.sortedBy { it.hz }
        val f = if (dir > 0) list.firstOrNull { it.hz > vfoHz + 1000 } ?: list.first()
                else list.lastOrNull { it.hz < vfoHz - 1000 } ?: list.last()
        seekJob?.cancel(); seeking = false
        tune(f.hz)
    }

    fun stepFm(dir: Int) {
        seekJob?.cancel(); seeking = false
        var f = vfoHz + dir * 100_000L
        if (f > FM_MAX) f = FM_MIN; if (f < FM_MIN) f = FM_MAX
        tune(f)
    }


    /** Ricerca automatica della prossima stazione FM. */
    fun seek(up: Boolean) {
        seekJob?.cancel()
        seekJob = viewModelScope.launch {
            seeking = true
            var from = vfoHz
            var wrapped = 0
            for (iter in 0 until 40) {
                val c = findStation(from, up)
                if (c != null) { tune(c); break }
                // sposta la finestra
                val span = (sampleRate * 0.8).toLong()
                var next = if (up) centerHz + span else centerHz - span
                if (up && next - sampleRate / 2 > FM_MAX) { next = FM_MIN + sampleRate / 2 - 200_000; wrapped++ }
                if (!up && next + sampleRate / 2 < FM_MIN) { next = FM_MAX - sampleRate / 2 + 200_000; wrapped++ }
                if (wrapped > 1) break
                centerHz = next
                NativeSdr.setCenter(centerHz)
                NativeSdr.setVfoOffset((vfoHz - centerHz).toDouble())
                from = if (up) centerHz - sampleRate / 2 else centerHz + sampleRate / 2
                val f0 = frame
                while (frame < f0 + 6) delay(20)
            }
            seeking = false
        }
    }

    private fun levelAt(hz: Long, bwHz: Int): Float {
        val n = spectrum.size
        val b0 = binOf(hz - bwHz / 2); val b1 = binOf(hz + bwHz / 2)
        var m = -200f
        for (b in max(0, b0)..minOf(n - 1, b1)) m = max(m, spectrum[b])
        return m
    }

    private fun binOf(hz: Long): Int = (((hz - (centerHz - sampleRate / 2)).toDouble() / sampleRate) * spectrum.size).toInt()

    private fun findStation(from: Long, up: Boolean): Long? {
        val lo = max(FM_MIN, centerHz - sampleRate / 2 + 100_000)
        val hi = minOf(FM_MAX, centerHz + sampleRate / 2 - 100_000)
        val dir = if (up) 1 else -1
        var f = (from / 50_000) * 50_000 + dir * 50_000
        if (up && f < lo) f = (lo / 50_000) * 50_000
        if (!up && f > hi) f = (hi / 50_000) * 50_000
        while (f in lo..hi) {
            if (abs(f - centerHz) > 60_000) {
                val l = levelAt(f, 40_000)
                val localMax = l >= levelAt(f - 50_000, 30_000) && l >= levelAt(f + 50_000, 30_000)
                if (l > floorDb + 15 && localMax) return f
            }
            f += dir * 50_000
        }
        return null
    }

    // ------------------------------------------------------------ impostazioni
    fun updateSampleRate(sr: Int) {
        if (recIq) stopIqRec()
        sampleRate = sr; prefs.sampleRate = sr
        if (conn == Conn.CONNECTED) NativeSdr.setSampleRate(sr)
        if (radioMode == NativeSdr.MODE_NARROW) trx.apply() else tune(vfoHz, recenter = true)
    }
    fun updateFftSize(n: Int) { fftSize = n; prefs.fftSize = n; NativeSdr.setFftSize(n) }
    fun updateAveraging(a: Float) { averaging = a; prefs.averaging = a; NativeSdr.setAveraging(a) }
    fun updateGain(auto: Boolean, g: Int) {
        autoGain = auto; gain = g; prefs.autoGain = auto; prefs.gain = g
        if (conn == Conn.CONNECTED) NativeSdr.setGain(auto, g)
    }
    fun updateRtlAgc(on: Boolean) { rtlAgc = on; prefs.rtlAgc = on; if (conn == Conn.CONNECTED) NativeSdr.setRtlAgc(on) }
    fun updatePpm(p: Int) { ppm = p; prefs.ppm = p; if (conn == Conn.CONNECTED) NativeSdr.setPpm(p) }
    fun updateBiasTee(on: Boolean) { biasTee = on; prefs.biasTee = on; if (conn == Conn.CONNECTED) NativeSdr.setBiasTee(on) }
    fun updateVolume(v: Float) { volume = v; prefs.volume = v; NativeSdr.setVolume(v) }
    fun updateStereo(on: Boolean) { stereoEnabled = on; prefs.stereo = on; NativeSdr.setStereo(on) }
    fun updateAudio(on: Boolean) {
        audioOn = on
        if (dec.mode != it.radiosdr.dec.DecMode.NONE) { NativeSdr.setVolume(if (on) volume else 0f); return }
        NativeSdr.setMode(if (on) radioMode else NativeSdr.MODE_NONE)
        if (on && radioMode == NativeSdr.MODE_NARROW) trx.apply()
        updateService()
    }
    fun updateStep(s: Int) { step = s; prefs.specStep = s }
    fun updateWaterfall(auto: Boolean, mn: Float, mx: Float) {
        wfAuto = auto; prefs.wfAuto = auto
        if (!auto) { wfMin = mn; wfMax = mx; prefs.wfMin = mn; prefs.wfMax = mx }
    }
    fun updatePeaks(thr: Float, n: Int) { peakThreshold = thr; peakCount = n; prefs.peakThreshold = thr; prefs.peakCount = n }
    fun updateKeepScreen(on: Boolean) { keepScreenOn = on; prefs.keepScreenOn = on }
    fun resetMaxHold() { maxHold.fill(-200f) }

    // ------------------------------------------------------------ preferiti
    fun addFavorite() {
        val name = ps.trim().ifEmpty { fmtMHz(vfoHz, 2) }
        favorites.removeAll { abs(it.hz - vfoHz) < 1000 }
        favorites.add(Favorite(vfoHz, name))
        favorites.sortBy { it.hz }
        prefs.favorites = favorites.toList()
    }
    fun removeFavorite(f: Favorite) { favorites.remove(f); prefs.favorites = favorites.toList() }
    fun renameFavorite(f: Favorite, name: String) {
        val i = favorites.indexOf(f); if (i < 0) return
        favorites[i] = f.copy(name = name.trim().ifEmpty { fmtMHz(f.hz, 2) })
        prefs.favorites = favorites.toList()
    }

    /** Ricerca tutte le stazioni FM e le salva nei preferiti con il nome RDS. */
    fun startAutoStore(replace: Boolean) {
        if (conn != Conn.CONNECTED) return
        seekJob?.cancel(); autoStoreJob?.cancel()
        autoStoreJob = viewModelScope.launch {
            val levels = HashMap<Long, Float>()
            val span = (sampleRate * 0.7).toLong()
            var c = FM_MIN - 200_000
            while (c - span / 2 < FM_MAX) {
                autoStoreText = "Ricerca stazioni… ${fmtMHz(c, 1)} MHz"
                centerHz = c; NativeSdr.setCenter(c); NativeSdr.setVfoOffset((vfoHz - c).toDouble())
                val f0 = frame
                while (frame < f0 + 10) delay(20)
                var f = ((c - span / 2) / 50_000) * 50_000
                while (f <= c + span / 2) {
                    if (f in FM_MIN..FM_MAX && abs(f - c) > 60_000) {
                        val l = levelAt(f, 40_000)
                        if (l > floorDb + 15 && l >= levelAt(f - 50_000, 30_000) && l >= levelAt(f + 50_000, 30_000))
                            levels[f] = max(levels[f] ?: -200f, l)
                    }
                    f += 50_000
                }
                c += span / 2
            }
            // una stazione ogni 150 kHz al massimo: tiene la più forte
            val found = ArrayList<Long>()
            for ((f, l) in levels.entries.sortedByDescending { it.value }) {
                if (found.none { abs(it - f) < 150_000 }) found.add(f)
            }
            found.sort()
            if (replace) favorites.clear()
            found.forEachIndexed { i, f ->
                autoStoreText = "Lettura RDS ${i + 1}/${found.size}: ${fmtMHz(f, 2)} MHz"
                tune(f, recenter = true)
                var t = 0
                while (t < 3500 && ps.isBlank()) { delay(100); t += 100 }
                if (ps.isNotBlank()) delay(600)  // il PS può arrivare a segmenti
                val name = ps.trim().ifEmpty { fmtMHz(f, 2) }
                favorites.removeAll { abs(it.hz - f) < 1000 }
                favorites.add(Favorite(f, name))
            }
            favorites.sortBy { it.hz }
            prefs.favorites = favorites.toList()
            autoStoreText = null
            message = "Memorizzate ${found.size} stazioni."
            if (found.isNotEmpty()) tune(found.first(), recenter = true)
        }
    }
    /**
     * Calibrazione automatica: la portante di una stazione FM è precisissima, quindi lo scostamento medio
     * misurato dal demodulatore è l'errore del quarzo della chiavetta. ppm_nuovo = ppm - scostamento/f.
     */
    fun calibratePpm() {
        if (conn != Conn.CONNECTED || radioMode != NativeSdr.MODE_WFM || !audioOn) {
            message = "Sintonizza una stazione FM forte (scheda Radio FM, audio acceso) e riprova."; return
        }
        if (signalDb - floorDb < 15) { message = "Segnale troppo debole: scegli una stazione FM più forte."; return }
        viewModelScope.launch {
            calibrating = true
            val first = calibrationLoop()
            calibrating = false
            reportCalibration(first)
        }
    }

    private suspend fun calibrationLoop(): Double {
        var first = Double.NaN
        for (round in 0 until 3) {           // tre passi: il secondo e il terzo affinano
            delay(3500)
            val off = fmOffsetHz.toDouble()
            if (first.isNaN()) first = off
            val corr = Math.round(-off * 1e6 / vfoHz).toInt()
            if (corr == 0) break
            updatePpm((ppm + corr).coerceIn(-200, 200))
        }
        return first
    }

    private fun reportCalibration(first: Double) {
        message = String.format(Locale.ITALY, "Calibrazione completata: correzione %d ppm (errore iniziale %.1f kHz a %s MHz).",
            ppm, first / 1000, fmtMHz(vfoHz, 1))
    }

    /**
     * Calibrazione con un tocco da qualunque schermata: cerca la stazione FM più forte, misura, corregge
     * e torna alla modalità precedente.
     */
    fun autoCalibrate() {
        if (conn != Conn.CONNECTED) { message = "Collega la chiavetta."; return }
        if (calibrating) return
        viewModelScope.launch {
            calibrating = true
            val wasNarrow = radioMode == NativeSdr.MODE_NARROW && trx.active
            val prevFm = prefs.fmFreq
            dec.stop(); trx.deactivate()
            radioMode = NativeSdr.MODE_WFM
            NativeSdr.setMode(NativeSdr.MODE_WFM)
            NativeSdr.setVolume(0f)
            message = "Calibrazione: cerco la stazione FM più forte…"
            var best = 0L; var bestL = -999f
            val span = (sampleRate * 0.7).toLong()
            var c = FM_MIN - 200_000
            while (c - span / 2 < FM_MAX) {
                centerHz = c; NativeSdr.setCenter(c); NativeSdr.setVfoOffset((vfoHz - c).toDouble())
                val f0 = frame
                while (frame < f0 + 8) delay(20)
                var f = ((c - span / 2) / 50_000) * 50_000
                while (f <= c + span / 2) {
                    if (f in FM_MIN..FM_MAX && abs(f - c) > 60_000) {
                        val l = levelAt(f, 40_000) - floorDb
                        if (l > bestL) { bestL = l; best = f }
                    }
                    f += 50_000
                }
                c += span
            }
            if (best == 0L || bestL < 20) {
                message = "Nessuna stazione FM abbastanza forte: avvicina l'antenna a una finestra e riprova."
            } else {
                message = "Calibrazione su ${fmtMHz(best, 2)} MHz…"
                tune(best, recenter = true)
                delay(1500)
                val first = calibrationLoop()
                reportCalibration(first)
            }
            prefs.fmFreq = prevFm
            NativeSdr.setVolume(volume)
            if (wasNarrow) trx.activate()
            else {
                tune(prevFm, recenter = true)
                if (!audioOn) NativeSdr.setMode(NativeSdr.MODE_NONE)
            }
            calibrating = false
        }
    }

    fun cancelAutoStore() { autoStoreJob?.cancel(); autoStoreText = null }

    // ------------------------------------------------------------ segnalibri spettro
    fun goBookmark(b: Favorite) {
        if (radioMode == NativeSdr.MODE_NARROW && trx.bandOf(b.hz) >= 0) trx.setVfoFreq(b.hz) else tune(b.hz, recenter = true)
    }
    fun addBookmark(name: String) {
        bookmarks.add(Favorite(vfoHz, name.ifBlank { fmtMHz(vfoHz, 4) })); bookmarks.sortBy { it.hz }
        prefs.bookmarks = bookmarks.toList()
    }
    fun removeBookmark(b: Favorite) { bookmarks.remove(b); prefs.bookmarks = bookmarks.toList() }
    fun resetBookmarks() {
        bookmarks.clear(); prefs.bookmarks = Prefs.DEFAULT_BOOKMARKS.split('\n').map { val (f, n) = it.split('|', limit = 2); Favorite(f.toLong(), n) }
        bookmarks.addAll(prefs.bookmarks)
    }

    // ------------------------------------------------------------ registrazione
    private fun ts(utc: Boolean): String {
        val f = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT)
        if (utc) f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return f.format(java.util.Date())
    }

    fun toggleAudioRec() { if (recAudio) stopAudioRec() else startAudioRec() }
    fun toggleIqRec() { if (recIq) stopIqRec() else startIqRec() }

    private fun startAudioRec() {
        if (conn != Conn.CONNECTED) { message = "Collega la chiavetta per registrare."; return }
        val narrow = radioMode == NativeSdr.MODE_NARROW
        val hz = if (narrow) trx.displayEff(0).hz else vfoHz
        val md = if (narrow) it.radiosdr.trx.modeName(trx.displayEff(0).mode) else "WFM"
        val name = "RadioSDR_${ts(false)}_${String.format(Locale.ROOT, "%.4f", hz / 1e6)}MHz_$md.wav"
        val t = MediaFiles.create(getApplication(), name, true) ?: run { message = "Impossibile creare il file audio."; return }
        NativeSdr.startAudioRec(t.fd, recSqlOnly && narrow)
        recAudioUri = t.uri; recAudio = true
        message = "Registrazione audio in ${t.where}" + if (recSqlOnly && narrow) " (solo con squelch aperto)" else ""
    }

    fun stopAudioRec() {
        val b = NativeSdr.stopAudioRec()
        MediaFiles.finish(getApplication(), recAudioUri)
        recAudio = false; recAudioUri = null
        message = String.format(Locale.ITALY, "Audio salvato in Musica/RadioSDR (%.1f MB)", b / 1e6)
    }

    private fun startIqRec() {
        if (conn != Conn.CONNECTED) { message = "Collega la chiavetta per registrare."; return }
        // nome compatibile con SDR#/SDR++ (frequenza centrale e ora UTC)
        val name = "RadioSDR_${ts(true)}Z_${centerHz}Hz_IQ.wav"
        val t = MediaFiles.create(getApplication(), name, false) ?: run { message = "Impossibile creare il file IQ."; return }
        NativeSdr.startIqRec(t.fd)
        recIqUri = t.uri; recIq = true
        message = String.format(Locale.ITALY, "Registrazione IQ in %s (%.1f MB/s, max 4 GB)", t.where, sampleRate * 2 / 1e6)
    }

    fun stopIqRec() {
        val b = NativeSdr.stopIqRec()
        MediaFiles.finish(getApplication(), recIqUri)
        recIq = false; recIqUri = null
        message = String.format(Locale.ITALY, "IQ salvato in Download/RadioSDR (%.0f MB)", b / 1e6)
    }

    fun updateRecSqlOnly(on: Boolean) { recSqlOnly = on; prefs.recSqlOnly = on }

    // ------------------------------------------------------------ marker
    fun addMarker(hz: Long) {
        if (markers.size >= 2) markers.removeAt(0)
        markers.add(hz)
    }
    fun clearMarkers() = markers.clear()
    fun levelAtHz(hz: Long): Float {
        val b = binOf(hz)
        return if (b in spectrum.indices) spectrum[b] else -200f
    }

    // ------------------------------------------------------------ ciclo di aggiornamento
    private suspend fun pollLoop() {
        var buf = FloatArray(fftSize)
        var last = 0L
        var tick = 0
        val sortBuf = FloatArray(512)
        while (viewModelScope.isActive) {
            if (conn == Conn.CONNECTED) {
                if (buf.size != fftSize) buf = FloatArray(fftSize)
                val f = NativeSdr.getSpectrum(buf)
                if (f > 0 && f != last) {
                    last = f
                    if (spectrum.size != buf.size) {
                        spectrum = FloatArray(buf.size); maxHold = FloatArray(buf.size) { -200f }
                    }
                    System.arraycopy(buf, 0, spectrum, 0, buf.size)
                    if (maxHoldOn) for (i in buf.indices) if (buf[i] > maxHold[i]) maxHold[i] = buf[i]
                    // rumore di fondo: 20° percentile
                    val stepS = max(1, buf.size / sortBuf.size)
                    var k = 0
                    var i = 0
                    while (i < buf.size && k < sortBuf.size) { sortBuf[k++] = buf[i]; i += stepS }
                    java.util.Arrays.sort(sortBuf, 0, k)
                    val p20 = sortBuf[k / 5]
                    floorDb = if (floorDb < -150 || floorDb > 50) p20 else floorDb * 0.9f + p20 * 0.1f
                    if (wfAuto) { wfMin = floorDb - 5f; wfMax = floorDb + 45f }
                    waterfall.push(spectrum, wfMin, wfMax)
                    if (peaksOn) computePeaks()
                    frame++
                }
                if (radioMode == NativeSdr.MODE_NARROW) trx.poll()
                if (dec.mode != it.radiosdr.dec.DecMode.NONE && tick % 4 == 0) dec.poll()
                if (++tick % 8 == 0) pollStatus()
            }
            delay(15)
        }
    }

    private fun computePeaks() {
        val v = if (screen == Screen.SPECTRUM) specView else fmView
        val n = spectrum.size
        val span = sampleRate / v.zoom
        val left = centerHz + v.pan - span / 2
        val b0 = max(1, binOf(left.toLong()))
        val b1 = minOf(n - 2, binOf((left + span).toLong()))
        val sep = max(3, (b1 - b0) / 60)
        val thr = floorDb + peakThreshold
        val res = ArrayList<Peak>()
        var b = b0
        while (b <= b1) {
            val x = spectrum[b]
            if (x > thr) {
                var isMax = true
                for (j in max(0, b - sep)..minOf(n - 1, b + sep)) if (spectrum[j] > x) { isMax = false; break }
                if (isMax) {
                    val hz = centerHz - sampleRate / 2 + ((b + 0.5) * sampleRate / n).roundToLong()
                    res.add(Peak(hz, x)); b += sep
                }
            }
            b++
        }
        res.sortByDescending { it.db }
        peaks = res.take(peakCount)
    }

    private fun pollStatus() {
        NativeSdr.getStatus(status)
        signalDb = status[0]
        stereo = status[2] > 0.5f
        dropped = status[5].toLong()
        fmOffsetHz = status[14]
        rdsSync = status[7] > 0.5f
        pi = status[8].toInt(); pty = status[9].toInt(); tp = status[10] > 0.5f; ta = status[11] > 0.5f
        val t = NativeSdr.getRdsText()
        if (t[0] != ps) { ps = t[0]; updateService() }
        rt = t[1]; clock = t[2]
        if (recAudio || recIq) {
            NativeSdr.getRecStatus(recBuf)
            recAudioBytes = recBuf[0]; recIqBytes = recBuf[1]
            if (recIq && recBuf[2] == 1L) { stopIqRec(); message = "Registrazione IQ fermata: limite 4 GB o memoria piena." }
        }
        if (status[4] > 0.5f) disconnect("Dispositivo scollegato o errore USB.")
    }

    override fun onCleared() {
        if (conn == Conn.CONNECTED) disconnect()
        else { if (recAudio) stopAudioRec(); if (recIq) stopIqRec() }
        RadioService.onStopRequest = null
        dec.loc.stop()
        super.onCleared()
    }
}
