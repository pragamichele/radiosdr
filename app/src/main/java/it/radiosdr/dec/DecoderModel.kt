package it.radiosdr.dec

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.github.amsacode.predict4java.SatPassTime
import it.radiosdr.sdr.NativeSdr
import it.radiosdr.trx.MOD_NFM
import it.radiosdr.ui.Conn
import it.radiosdr.ui.RadioViewModel
import it.radiosdr.ui.Screen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class DecMode(val title: String) { NONE(""), ADSB("ADS-B 1090 MHz"), APRS("APRS"), SENSORI("Sensori") }

const val MODE_ADSB = 3
const val MODE_IQTAP = 4

/** Gestione dei decoder dati: uno alla volta, perché la chiavetta è una sola. */
class DecoderModel(private val vm: RadioViewModel) {
    private val ctx = vm.getApplication<android.app.Application>()
    private val sp = ctx.getSharedPreferences("decoder", android.content.Context.MODE_PRIVATE)
    var mode by mutableStateOf(DecMode.NONE)
        private set

    // ADS-B
    val adsb = AdsbDecoder()
    var aircraft by mutableStateOf(listOf<Aircraft>())
        private set
    var adsbRate by mutableFloatStateOf(0f)
    private var adsbCount = 0L
    private var lastAdsbTick = 0L

    // APRS
    val aprsPackets = mutableStateListOf<AprsPacket>()
    val aprsStations = mutableStateMapOf<String, AprsPacket>()
    var aprsFreq by mutableLongStateOf(sp.getLong("aprsF", 144_800_000L))

    // sensori
    val sensors = mutableStateMapOf<String, SensorReading>()
    var sensorFreq by mutableLongStateOf(sp.getLong("sensF", 433_920_000L))
    var sensorEvents by mutableIntStateOf(0)
    var sensorExtra by mutableStateOf(sp.getBoolean("sensX", true))
        private set
    var sensorFilter by mutableStateOf<SensorCat?>(null)
    private val rtl = Rtl433(ctx)

    // posizione e satelliti
    var locVersion by mutableIntStateOf(0)
    val loc = RxLocation(ctx) { la, lo -> adsb.refLat = la; adsb.refLon = lo; locVersion++ }
    val sat = SatTracker(ctx)
    var satIndex by mutableIntStateOf(0)
    var passes by mutableStateOf(listOf<SatPassTime>())
    var satNow by mutableStateOf<DoubleArray?>(null)
    var satMsg by mutableStateOf<String?>(null)
    var doppler by mutableStateOf(false)
    var dopplerHz by mutableLongStateOf(0L)
    private var dopplerTarget: Pair<Long, Boolean>? = null   // frequenza nominale, true = APRS
    private var dopplerJob: Job? = null

    var message by mutableStateOf<String?>(null)
    private var savedSr: Int? = null

    // ------------------------------------------------------------ avvio / arresto
    fun start(m: DecMode) {
        if (vm.conn != Conn.CONNECTED) { message = "Collega la chiavetta."; return }
        stop()
        vm.trx.deactivate()
        when (m) {
            DecMode.ADSB -> {
                if (vm.sampleRate != 2_000_000) {
                    savedSr = vm.sampleRate
                    NativeSdr.setSampleRate(2_000_000); vm.sampleRate = 2_000_000
                }
                vm.radioMode = MODE_ADSB
                NativeSdr.setMode(MODE_ADSB)
                vm.setNarrowView(1_090_000_000L, 1_090_000_000L)
                lastAdsbTick = System.currentTimeMillis(); adsbCount = adsb.total
            }
            DecMode.APRS -> {
                vm.radioMode = NativeSdr.MODE_NARROW
                NativeSdr.setMode(NativeSdr.MODE_NARROW)
                tuneAprs(aprsFreq)
                NativeSdr.setAprs(true)
            }
            DecMode.SENSORI -> {
                vm.radioMode = MODE_IQTAP
                NativeSdr.setMode(MODE_IQTAP)
                val c = sensorFreq + 300_000
                vm.setNarrowView(c, sensorFreq)
                if (!rtl.start(vm.viewModelScope, sensorFreq, sensorExtra) { o, raw -> onSensor(o, raw) }) {
                    message = "Impossibile avviare rtl_433: ${rtl.lastError}"; return
                }
                NativeSdr.startIqTap(rtl.fifo.absolutePath, (sensorFreq - c).toDouble())
            }
            DecMode.NONE -> {}
        }
        mode = m
        message = null
    }

    fun stop() {
        if (mode == DecMode.NONE) return
        NativeSdr.setAprs(false)
        NativeSdr.stopIqTap()
        rtl.stop()
        if (mode == DecMode.APRS && dopplerTarget?.second == true) stopDoppler()
        savedSr?.let { NativeSdr.setSampleRate(it); vm.sampleRate = it }
        savedSr = null
        NativeSdr.setMode(NativeSdr.MODE_NONE)
        vm.radioMode = NativeSdr.MODE_WFM
        mode = DecMode.NONE
    }

    private fun tuneAprs(f: Long) {
        val c = if (abs(f - vm.centerHz) in 30_000..(vm.sampleRate / 2 - 60_000).toLong()) vm.centerHz else f + 200_000
        vm.setNarrowView(c, f)
        NativeSdr.setChannel(0, true, (f - c).toDouble(), 25_000, 3, 0, 0, true, MOD_NFM)
        NativeSdr.setChannel(1, false, 0.0, 12_500, 3, 0, 0, true, MOD_NFM)
        NativeSdr.setAudioSelect(0)
    }

    fun setAprsFrequency(f: Long) {
        aprsFreq = f; sp.edit().putLong("aprsF", f).apply()
        if (mode == DecMode.APRS) tuneAprs(f)
    }

    fun updateSensorExtra(on: Boolean) {
        sensorExtra = on; sp.edit().putBoolean("sensX", on).apply()
        if (mode == DecMode.SENSORI) start(DecMode.SENSORI)
    }

    fun setSensorFrequency(f: Long) {
        sensorFreq = f; sp.edit().putLong("sensF", f).apply()
        if (mode == DecMode.SENSORI) start(DecMode.SENSORI)
    }

    // ------------------------------------------------------------ dati
    private fun onSensor(o: org.json.JSONObject, raw: String) {
        val now = System.currentTimeMillis()
        val key = o.optString("model") + "|" + (o.opt("id") ?: "") + "|" + (o.opt("channel") ?: "")
        // rtl_433 ripete spesso lo stesso pacchetto: conta una volta ogni 2 s
        val prev = sensors[key]
        if (prev != null && now - prev.time < 2000 && prev.raw == raw) return
        sensors[key] = Rtl433.reading(o, raw, prev?.count ?: 0, now)
        sensorEvents++
    }

    fun poll() {
        val now = System.currentTimeMillis()
        when (mode) {
            DecMode.ADSB -> {
                val b = NativeSdr.getAdsbMessages()
                var i = 0
                while (i + 16 <= b.size) {
                    val len = b[i].toInt()
                    adsb.decode(b.copyOfRange(i + 1, i + 15), len, b[i + 15].toFloat(), now)
                    i += 16
                }
                if (now - lastAdsbTick >= 1000) {
                    adsbRate = (adsb.total - adsbCount) * 1000f / (now - lastAdsbTick)
                    adsbCount = adsb.total; lastAdsbTick = now
                    adsb.prune(now)
                    aircraft = adsb.aircraft.values.sortedBy { a ->
                        val la = a.lat; val lo = a.lon
                        if (la != null && lo != null) distKm(la, lo, loc.lat, loc.lon) else 1e9
                    }
                }
            }
            DecMode.APRS -> {
                for (f in NativeSdr.getAprsFrames()) {
                    val p = Aprs.parseFrame(f, now) ?: continue
                    aprsPackets.add(0, p)
                    if (aprsPackets.size > 300) aprsPackets.removeAt(aprsPackets.size - 1)
                    if (p.lat != null) aprsStations[p.label] = p
                }
            }
            else -> {}
        }
    }

    fun clearAdsb() { adsb.aircraft.clear(); aircraft = emptyList() }
    fun clearAprs() { aprsPackets.clear(); aprsStations.clear() }
    fun clearSensors() { sensors.clear() }

    // ------------------------------------------------------------ satelliti
    fun loadPasses() {
        val s = SATELLITES[satIndex]
        vm.viewModelScope.launch {
            var tle = sat.cachedTle(s.norad)
            if (tle == null || sat.tleAgeHours(s.norad) > 24) {
                satMsg = "Aggiornamento orbite da CelesTrak…"
                if (io { sat.refresh(s.norad) }) tle = sat.cachedTle(s.norad)
            }
            if (tle == null) { satMsg = "Orbite non disponibili: serve la connessione internet la prima volta."; passes = emptyList(); return@launch }
            satMsg = null
            passes = io { sat.passes(tle, loc.lat, loc.lon, 48) }
        }
    }

    fun updateSatNow() {
        val s = SATELLITES[satIndex]
        val tle = sat.cachedTle(s.norad) ?: return
        satNow = sat.now(tle, loc.lat, loc.lon, s.downlinks.first().second)
    }

    /** Ascolta una discesa del satellite selezionato, con correzione Doppler opzionale. */
    fun listen(index: Int) {
        val s = SATELLITES[satIndex]
        val (label, f) = s.downlinks[index]
        if (label.contains("APRS")) {
            setAprsFrequency(f)
            start(DecMode.APRS)
            dopplerTarget = f to true
        } else if (label.contains("LRPT")) {
            stop()
            vm.screen = Screen.SPECTRUM
            vm.trx.activate()
            vm.trx.setVfoFreq(f); vm.trx.setStepMode(25_000, MOD_NFM)
            message = "Il decoder LRPT arriverà nella fase 6: per ora puoi vedere il segnale nello spettro."
            dopplerTarget = null
            return
        } else {
            stop()
            vm.screen = Screen.TRX
            vm.trx.activate()
            vm.trx.setVfoFreq(f); vm.trx.setStepMode(25_000, MOD_NFM)
            dopplerTarget = f to false
        }
        if (doppler) startDoppler()
    }

    fun toggleDoppler() {
        doppler = !doppler
        if (doppler) startDoppler() else stopDoppler()
    }

    private fun startDoppler() {
        dopplerJob?.cancel()
        val target = dopplerTarget ?: return
        val s = SATELLITES[satIndex]
        dopplerJob = vm.viewModelScope.launch {
            var last = 0L
            while (isActive) {
                val tle = sat.cachedTle(s.norad)
                if (tle != null) {
                    val n = sat.now(tle, loc.lat, loc.lon, target.first)
                    if (n != null) {
                        val f = n[3].toLong()
                        dopplerHz = f - target.first
                        if (abs(f - last) >= 300) {
                            last = f
                            if (target.second) { if (mode == DecMode.APRS) { aprsFreq = f; tuneAprs(f) } }
                            else if (vm.radioMode == NativeSdr.MODE_NARROW) { vm.trx.setVfoFreq(f) }
                        }
                    }
                }
                delay(2000)
            }
        }
    }

    private fun stopDoppler() { dopplerJob?.cancel(); dopplerJob = null; dopplerHz = 0 }
}
