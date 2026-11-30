package it.radiosdr.trx

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.viewModelScope
import it.radiosdr.sdr.NativeSdr
import it.radiosdr.ui.Conn
import it.radiosdr.ui.RadioViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToLong

/** Banda del VFO con modulazione e passo predefiniti. base = primo canale della griglia. */
data class VBand(val name: String, val range: LongRange, val mode: Int, val step: Int, val base: Long = range.first, val def: Long)

val BANDS = listOf(
    VBand("2 m", 144_000_000L..146_000_000L, MOD_NFM, 12_500, def = 145_500_000L),
    VBand("70 cm", 430_000_000L..440_000_000L, MOD_NFM, 12_500, def = 433_500_000L),
    VBand("Aereo", 118_000_000L..137_000_000L, MOD_AM, 8333, def = 118_650_000L),
    VBand("PMR446", 446_000_000L..446_200_000L, MOD_NFM, 12_500, base = 446_006_250L, def = 446_006_250L),
    VBand("Nautica", 156_000_000L..162_025_000L, MOD_NFM, 25_000, def = 156_800_000L),
    VBand("CB", 26_965_000L..27_405_000L, MOD_AM, 10_000, base = 26_965_000L, def = 27_185_000L),
)

fun stepHz(st: Int): Double = if (st == 8333) 25000.0 / 3 else st.toDouble()

class Side(val id: Int) {
    var memMode by mutableStateOf(false)
    var bank by mutableIntStateOf(0)
    var ch by mutableIntStateOf(1)
    var vfoHz by mutableLongStateOf(145_500_000L)
    var vfoStep by mutableIntStateOf(12_500)
    var vfoSql by mutableIntStateOf(3)
    var vfoTt by mutableIntStateOf(TONE_NONE)
    var vfoTv by mutableIntStateOf(885)
    var vfoMode by mutableIntStateOf(MOD_NFM)
}

/** Parametri effettivi di un lato (memoria o VFO). ch = 0 per VFO. */
data class Eff(
    val hz: Long, val step: Int, val sql: Int, val tt: Int, val tv: Int, val name: String, val ch: Int,
    val mode: Int, val bank: Int,
)

data class ChanStat(
    val level: Float = -120f, val noise: Float = 0f, val carrier: Boolean = false, val open: Boolean = false,
    val active: Boolean = false, val ctcss: Float = 0f, val dcs: Int = -1,
)

fun Memory.toEff(bank: Int) = Eff(hz, step, sql, toneType, toneVal, name, ch, mode, bank)

class BankData(val bank: Bank, val store: MemoryStore) {
    val mem: SnapshotStateList<Memory?> = mutableStateListOf<Memory?>().apply { addAll(store.load()) }
    fun save() = store.save(mem.toTypedArray())
}

/** Logica "palmare": VFO/MR, banchi, A/B, doppio ascolto, scansione, canale prioritario. */
class TrxModel(private val vm: RadioViewModel) {
    private val ctx = vm.getApplication<android.app.Application>()
    private val sp = ctx.getSharedPreferences("trx", Context.MODE_PRIVATE)
    val banks = Bank.entries.map { BankData(it, MemoryStore(ctx, it)) }
    val sides = listOf(Side(0), Side(1))
    var sel by mutableIntStateOf(0)
    var dw by mutableStateOf(false)
    var priOn by mutableStateOf(false)
    var priBank by mutableIntStateOf(0)
    var priCh by mutableIntStateOf(0)
    var monitor by mutableStateOf(false)
    var scanning by mutableStateOf(false)
    var scanHold by mutableStateOf(false)
    var dwBlocked by mutableStateOf(false)
    var priRx by mutableStateOf(false)
    var override by mutableStateOf<Eff?>(null)
        private set
    var stat by mutableStateOf(listOf(ChanStat(), ChanStat()))
        private set
    var active = false
        private set
    val isActive get() = active
    private var bInWindow = false
    private var scanJob: Job? = null
    private var priJob: Job? = null

    init { loadState() }

    fun mem(bank: Int) = banks[bank].mem

    // ------------------------------------------------------------ stato persistente
    private fun loadState() {
        sides.forEach { s ->
            val k = "s${s.id}_"
            s.memMode = sp.getBoolean(k + "mm", false); s.ch = sp.getInt(k + "ch", 1)
            s.bank = sp.getInt(k + "bk", 0).coerceIn(0, banks.size - 1)
            s.vfoHz = sp.getLong(k + "hz", if (s.id == 0) 145_500_000L else 433_500_000L)
            s.vfoStep = sp.getInt(k + "st", 12_500); s.vfoSql = sp.getInt(k + "sq", 3)
            s.vfoTt = sp.getInt(k + "tt", 0); s.vfoTv = sp.getInt(k + "tv", 885); s.vfoMode = sp.getInt(k + "md", MOD_NFM)
        }
        sel = sp.getInt("sel", 0); dw = sp.getBoolean("dw", false)
        priOn = sp.getBoolean("pri", false); priCh = sp.getInt("pch", 0); priBank = sp.getInt("pbk", 0)
    }

    private fun saveState() {
        val e = sp.edit()
        sides.forEach { s ->
            val k = "s${s.id}_"
            e.putBoolean(k + "mm", s.memMode).putInt(k + "ch", s.ch).putInt(k + "bk", s.bank).putLong(k + "hz", s.vfoHz)
                .putInt(k + "st", s.vfoStep).putInt(k + "sq", s.vfoSql).putInt(k + "tt", s.vfoTt).putInt(k + "tv", s.vfoTv)
                .putInt(k + "md", s.vfoMode)
        }
        e.putInt("sel", sel).putBoolean("dw", dw).putBoolean("pri", priOn).putInt("pch", priCh).putInt("pbk", priBank).apply()
    }

    fun eff(i: Int): Eff {
        val s = sides[i]
        val m = if (s.memMode) mem(s.bank).getOrNull(s.ch - 1) else null
        return m?.toEff(s.bank) ?: Eff(s.vfoHz, s.vfoStep, s.vfoSql, s.vfoTt, s.vfoTv, "", 0, s.vfoMode, -1)
    }

    fun floorRef(): Float = vm.floorDb
    fun displayEff(i: Int): Eff = if (i == 0) override ?: eff(0) else eff(1)
    private fun priMemory(): Memory? = if (priCh > 0) mem(priBank).getOrNull(priCh - 1) else null

    // ------------------------------------------------------------ attivazione
    fun activate() {
        active = true
        vm.radioMode = NativeSdr.MODE_NARROW
        NativeSdr.setMode(if (vm.audioOn) NativeSdr.MODE_NARROW else NativeSdr.MODE_NONE)
        apply()
    }

    fun deactivate() {
        active = false
        stopScan()
        priJob?.cancel(); priJob = null
        override = null
    }

    private fun fits(c: Long, f: Long): Boolean {
        val half = vm.sampleRate / 2
        return abs(f - c) <= half - 60_000 && abs(f - c) >= 25_000
    }

    private fun program(idx: Int, e: Eff?, c: Long, sqlOverride: Int? = null) {
        if (e == null) { NativeSdr.setChannel(idx, false, 0.0, 12_500, 3, 0, 0, true, MOD_NFM); return }
        NativeSdr.setChannel(idx, true, (e.hz - c).toDouble(), e.step, sqlOverride ?: e.sql,
            if (e.mode == MOD_AM) TONE_NONE else e.tt, e.tv, true, e.mode)
    }

    /** Calcola il centro hardware e programma i due canali nativi. */
    fun apply() {
        if (!active) return
        val sr = vm.sampleRate
        val a = override ?: eff(0)
        val priMem = if (priOn && !dw) priMemory() else null
        val b: Eff? = if (override != null) null else if (dw) eff(1) else priMem?.toEff(priBank)
        var c = vm.centerHz
        dwBlocked = false
        if (b != null && abs(a.hz - b.hz) <= sr - 170_000) {
            if (!(fits(c, a.hz) && fits(c, b.hz))) {
                c = (a.hz + b.hz) / 2
                if (abs(a.hz - c) < 25_000) c += 150_000
            }
        } else if (b != null && dw) dwBlocked = true
        if (!fits(c, a.hz)) c = a.hz + 200_000
        bInWindow = b != null && fits(c, b.hz)
        vm.setNarrowView(c, a.hz)
        if (vm.conn == Conn.CONNECTED) {
            program(0, a, c, if (monitor) 0 else null)
            program(1, if (bInWindow) b else null, c)
            NativeSdr.setAudioSelect(if (!bInWindow) 0 else if (dw) 1 else 2)
        }
        saveState()
        managePriority(priMem != null && !bInWindow)
        vm.refreshService()
    }

    // ------------------------------------------------------------ comandi
    fun bandOf(hz: Long) = BANDS.indexOfFirst { hz in it.range }

    private fun snap(b: VBand, f: Double, st: Int): Long {
        val sd = stepHz(st)
        return (b.base + Math.round((f - b.base) / sd) * sd).roundToLong()
    }

    fun step(dir: Int) {
        stopScan()
        val s = sides[sel]
        if (s.memMode) {
            val used = mem(s.bank).filterNotNull().map { it.ch }.sorted()
            if (used.isEmpty()) return
            val i = used.indexOf(s.ch)
            s.ch = if (i < 0) used.first() else used[(i + dir + used.size) % used.size]
        } else {
            val bi = bandOf(s.vfoHz)
            val sd = stepHz(s.vfoStep)
            if (bi < 0) { s.vfoHz = (s.vfoHz + dir * sd).roundToLong(); apply(); return }
            val b = BANDS[bi]
            var f = snap(b, s.vfoHz + dir * sd, s.vfoStep)
            if (f > b.range.last) f = snap(b, b.range.first.toDouble(), s.vfoStep).let { if (it < b.range.first) (it + sd).roundToLong() else it }
            if (f < b.range.first) f = snap(b, b.range.last.toDouble(), s.vfoStep).let { if (it > b.range.last) (it - sd).roundToLong() else it }
            s.vfoHz = f
        }
        apply()
    }

    fun toggleMode() {
        stopScan()
        val s = sides[sel]
        if (s.memMode) s.memMode = false
        else {
            val used = mem(s.bank).filterNotNull()
            if (used.isEmpty()) { vm.message = "Nessuna memoria nel banco ${banks[s.bank].bank.title}."; return }
            if (mem(s.bank).getOrNull(s.ch - 1) == null) s.ch = used.first().ch
            s.memMode = true
        }
        apply()
    }

    fun swapSide() { sel = 1 - sel; saveState() }
    fun select(i: Int) { sel = i; saveState() }

    private fun currentMemory(): Memory? { val s = sides[sel]; return if (s.memMode) mem(s.bank).getOrNull(s.ch - 1) else null }

    fun changeSql(d: Int) {
        val m = currentMemory()
        if (m != null) updateMemory(sides[sel].bank, m.copy(sql = (m.sql + d).coerceIn(0, 9)))
        else sides[sel].vfoSql = (sides[sel].vfoSql + d).coerceIn(0, 9)
        apply()
    }

    fun setTone(tt: Int, tv: Int) {
        val m = currentMemory()
        if (m != null) updateMemory(sides[sel].bank, m.copy(toneType = tt, toneVal = tv))
        else { sides[sel].vfoTt = tt; sides[sel].vfoTv = tv }
        apply()
    }

    fun setStepMode(st: Int, mode: Int) {
        val m = currentMemory()
        if (m != null) updateMemory(sides[sel].bank, m.copy(step = st, mode = mode))
        else {
            val s = sides[sel]
            s.vfoStep = st; s.vfoMode = mode
            val bi = bandOf(s.vfoHz)
            if (bi >= 0) s.vfoHz = snap(BANDS[bi], s.vfoHz.toDouble(), st)
        }
        apply()
    }

    fun toggleDw() { dw = !dw; stopScan(); apply() }

    fun togglePri() {
        if (!priOn && priMemory() == null) {
            vm.message = "Imposta prima un canale prioritario dall'elenco memorie."; return
        }
        priOn = !priOn
        apply()
    }

    fun toggleMonitor() { monitor = !monitor; apply() }

    /** VFO: passa alla banda successiva. MR: passa al banco successivo. */
    fun nextBandOrBank() {
        stopScan()
        val s = sides[sel]
        if (s.memMode) {
            var nb = s.bank
            for (k in 1..banks.size) {
                nb = (s.bank + k) % banks.size
                if (mem(nb).any { it != null }) break
            }
            selectBank(nb)
            return
        }
        val b = bandOf(s.vfoHz)
        if (b >= 0) sp.edit().putLong("band$b", s.vfoHz).apply()
        setBand((b + 1) % BANDS.size)
    }

    fun setBand(nb: Int) {
        val s = sides[sel]
        val cur = bandOf(s.vfoHz)
        if (cur >= 0) sp.edit().putLong("band$cur", s.vfoHz).apply()
        val b = BANDS[nb]
        s.memMode = false
        s.vfoHz = sp.getLong("band$nb", b.def).let { if (it in b.range) it else b.def }
        s.vfoMode = b.mode; s.vfoStep = b.step
        apply()
    }

    fun selectBank(bank: Int) {
        val s = sides[sel]
        s.bank = bank
        val used = mem(bank).filterNotNull()
        if (used.isEmpty()) { s.memMode = false; vm.message = "Il banco ${banks[bank].bank.title} è vuoto."; apply(); return }
        if (mem(bank).getOrNull(s.ch - 1) == null) s.ch = used.first().ch
        s.memMode = true
        apply()
    }

    fun setVfoFreq(hz: Long) {
        stopScan()
        val s = sides[sel]
        s.memMode = false
        val bi = bandOf(hz)
        if (bi >= 0 && bandOf(s.vfoHz) != bi) { s.vfoMode = BANDS[bi].mode; s.vfoStep = BANDS[bi].step }
        s.vfoHz = hz
        apply()
    }

    fun selectMemory(bank: Int, ch: Int) {
        stopScan()
        val s = sides[sel]
        s.memMode = true; s.bank = bank; s.ch = ch
        apply()
    }

    fun firstFree(bank: Int): Int = (1..banks[bank].bank.size).firstOrNull { mem(bank)[it - 1] == null } ?: 1

    fun saveCurrent(bank: Int, ch: Int, name: String) {
        val e = eff(sel)
        updateMemory(bank, Memory(ch, name.take(12), e.hz, e.step, e.sql, e.tt, e.tv, true, e.mode))
    }

    fun updateMemory(bank: Int, m: Memory) {
        mem(bank)[m.ch - 1] = m
        banks[bank].save()
        apply()
    }

    fun deleteMemory(bank: Int, ch: Int) {
        mem(bank)[ch - 1] = null
        if (priCh == ch && priBank == bank) { priCh = 0; priOn = false }
        sides.forEach { if (it.memMode && it.bank == bank && it.ch == ch) it.memMode = false }
        banks[bank].save()
        apply()
    }

    fun resetPresets(bank: Int) {
        val p = banks[bank].store.presets()
        for (i in p.indices) mem(bank)[i] = p[i]
        banks[bank].save()
        apply()
    }

    fun setPriority(bank: Int, ch: Int) { priBank = bank; priCh = ch; if (ch == 0) priOn = false; apply() }

    fun importCsv(bank: Int, text: String): Int {
        val list = MemoryStore.importChirp(text, banks[bank].bank.size)
        list.forEach { mem(bank)[it.ch - 1] = it }
        banks[bank].save()
        apply()
        return list.size
    }

    fun exportCsv(bank: Int): String = MemoryStore.exportChirp(mem(bank).filterNotNull())

    // ------------------------------------------------------------ stato dai canali nativi
    private val buf = FloatArray(14)
    fun poll() {
        NativeSdr.getChannels(buf)
        val n = (0..1).map { i ->
            val p = 7 * i
            ChanStat(Math.round(buf[p]).toFloat(), buf[p + 1], buf[p + 2] > 0.5f, buf[p + 3] > 0.5f, buf[p + 4] > 0.5f, buf[p + 5], buf[p + 6].toInt())
        }
        if (n != stat) stat = n
    }

    // ------------------------------------------------------------ scansione
    fun toggleScan() { if (scanning) stopScan() else startScan() }

    fun stopScan() {
        scanJob?.cancel(); scanJob = null
        scanning = false; scanHold = false
    }

    private suspend fun waitFrames(n: Int) {
        val f0 = vm.frame
        var t = 0
        while (vm.frame < f0 + n && t < 1500) { delay(15); t += 15 }
    }

    /** Pre-controllo rapido sullo spettro: c'è energia sulla frequenza? */
    private suspend fun candidate(hz: Long, bw: Int): Boolean {
        if (!fits(vm.centerHz, hz)) {
            val c = hz + (vm.sampleRate * 0.35).toLong()
            vm.setNarrowView(c, hz)
            waitFrames(4)
        }
        if (abs(hz - vm.centerHz) < 30_000) return true   // vicino al DC: verifica con lo squelch
        return vm.levelBand(hz, (bw * 6 / 10).coerceAtLeast(5000)) > vm.floorDb + 7
    }

    private suspend fun awaitOpen(tone: Boolean): Boolean {
        val tmax = if (tone) 900 else 180
        var t = 0
        delay(60)
        while (t < tmax) {
            if (stat[0].open) return true
            if (!tone && t > 100 && !stat[0].carrier) return false
            delay(20); t += 20
        }
        return stat[0].open
    }

    private suspend fun hold() {
        scanHold = true
        var closed = 0
        while (closed < 2000) { delay(50); closed = if (stat[0].open) 0 else closed + 50 }
        scanHold = false
    }

    private fun startScan() {
        if (vm.conn != Conn.CONNECTED) return
        if (sel != 0) { sel = 0; vm.message = "La scansione usa il lato A." }
        val s = sides[0]
        scanning = true
        scanJob = vm.viewModelScope.launch {
            if (s.memMode) {
                while (isActive) {
                    val list = mem(s.bank).filterNotNull().filter { it.scan }.sortedBy { it.ch }
                    if (list.isEmpty()) { vm.message = "Nessuna memoria del banco inclusa nella scansione."; break }
                    val start = list.indexOfFirst { it.ch > s.ch }.let { if (it < 0) 0 else it }
                    for (k in list.indices) {
                        val m = list[(start + k) % list.size]
                        if (!candidate(m.hz, m.step)) continue
                        s.ch = m.ch; apply()
                        if (awaitOpen(m.mode == MOD_NFM && m.toneType != TONE_NONE)) hold()
                    }
                    waitFrames(1)  // attende uno spettro aggiornato prima del giro successivo
                }
            } else {
                var bi = bandOf(s.vfoHz); if (bi < 0) bi = 0
                val b = BANDS[bi]
                val sd = stepHz(s.vfoStep)
                val count = ((b.range.last - b.base) / sd).toLong()
                var n = Math.round((s.vfoHz - b.base) / sd)
                var sinceWait = 0L
                while (isActive) {
                    n++
                    if (n > count) n = 0
                    val f = (b.base + n * sd).roundToLong()
                    // dopo un intero giro di banda senza candidati attende un nuovo spettro
                    if (++sinceWait > count) { sinceWait = 0; waitFrames(1) }
                    if (!candidate(f, s.vfoStep)) continue
                    sinceWait = 0
                    s.vfoHz = f; apply()
                    if (awaitOpen(s.vfoMode == MOD_NFM && s.vfoTt != TONE_NONE)) hold()
                }
            }
            scanning = false
        }
    }

    // ------------------------------------------------------------ canale prioritario fuori finestra
    private fun managePriority(needed: Boolean) {
        if (!needed) { if (override == null) { priJob?.cancel(); priJob = null }; return }
        if (priJob?.isActive == true) return
        priJob = vm.viewModelScope.launch {
            while (isActive) {
                delay(3000)
                if (scanning || stat[0].open || !active) continue
                val p = priMemory() ?: break
                override = p.toEff(priBank); apply()
                if (awaitOpen(p.mode == MOD_NFM && p.toneType != TONE_NONE)) {
                    priRx = true
                    var closed = 0
                    while (closed < 2000) { delay(50); closed = if (stat[0].open) 0 else closed + 50 }
                    priRx = false
                }
                override = null; apply()
            }
        }
    }
}
