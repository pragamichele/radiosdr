package it.radiosdr.trx

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

const val TONE_NONE = 0
const val TONE_CTCSS = 1
const val TONE_DCS = 2
const val NUM_MEMORIES = 128
const val MOD_NFM = 0
const val MOD_AM = 1

/** Canale di memoria. toneVal: CTCSS in decimi di Hz, DCS come valore ottale (es. 0x13 = 023).
 *  step: 8333 (8,33 kHz), 10000, 12500 (filtro stretto), 25000 (filtro largo). */
data class Memory(
    val ch: Int, val name: String, val hz: Long, val step: Int = 12_500,
    val sql: Int = 3, val toneType: Int = TONE_NONE, val toneVal: Int = 0, val scan: Boolean = true,
    val mode: Int = MOD_NFM,
)

fun stepName(st: Int) = when (st) { 8333 -> "8,33 kHz"; 12_500 -> "12,5 kHz"; else -> "${st / 1000} kHz" }
fun modeName(m: Int) = if (m == MOD_AM) "AM" else "NFM"

/** Banchi di memorie, ciascuno con i propri canali preimpostati (modificabili). */
enum class Bank(val key: String, val title: String, val size: Int) {
    PERSONALI("memorie", "Personali", 128),
    AEREO("aereo", "Aereo", 64),
    PMR("pmr", "PMR446", 32),
    NAUTICA("nautica", "Nautica", 64),
    CB("cb", "CB 27 MHz", 64),
}

object Presets {
    private fun mhz(v: Double) = Math.round(v * 1e6)
    fun of(b: Bank): List<Memory> = when (b) {
        Bank.PERSONALI -> listOf(
            Memory(1, "CHIAM 2M", 145_500_000), Memory(2, "APRS", 144_800_000, scan = false),
            Memory(3, "ISS VOCE", 145_800_000, 25_000), Memory(4, "ISS APRS", 145_825_000, 25_000, scan = false),
            Memory(5, "CHIAM 70", 433_500_000),
        )
        // Verona Villafranca (LIPX). Frequenze con "?" da verificare sull'AIP ENAV.
        // ATIS: canale 124.130 (spaziatura 8,33 kHz) = 124,1250 MHz
        Bank.AEREO -> listOf(
            Memory(1, "VRN TWR", mhz(118.650), 8333, 2, mode = MOD_AM),
            Memory(2, "VRN GND", mhz(121.750), 8333, 2, mode = MOD_AM),
            Memory(3, "VRN ATIS", mhz(124.125), 8333, 2, mode = MOD_AM),
            Memory(4, "GARDA APP?", mhz(124.450), 8333, 2, mode = MOD_AM),
            Memory(5, "GARDA APP2?", mhz(124.250), 8333, 2, mode = MOD_AM),
            Memory(6, "APP 135.90?", mhz(135.900), 8333, 2, mode = MOD_AM),
            Memory(7, "PADOVA INF?", mhz(123.250), 8333, 2, mode = MOD_AM),
            Memory(8, "EMERGENZA", mhz(121.500), 8333, 2, mode = MOD_AM),
            Memory(9, "AIR-AIR", mhz(123.450), 8333, 2, mode = MOD_AM),
            Memory(10, "VRN APP", mhz(118.550), 8333, 2, mode = MOD_AM),   // da AIP ENAV
        )
        Bank.PMR -> (1..16).map { Memory(it, "PMR $it", 446_006_250L + (it - 1) * 12_500L, 12_500, 3) }
        Bank.NAUTICA -> listOf(
            16 to 156.800, 6 to 156.300, 8 to 156.400, 9 to 156.450, 10 to 156.500, 11 to 156.550, 12 to 156.600,
            13 to 156.650, 14 to 156.700, 15 to 156.750, 17 to 156.850, 67 to 156.375, 68 to 156.425, 69 to 156.475,
            71 to 156.575, 72 to 156.625, 73 to 156.675, 74 to 156.725, 77 to 156.875
        ).mapIndexed { i, (c, f) -> Memory(i + 1, if (c == 16) "CH16 SOCC" else "CH$c", mhz(f), 25_000, 3) }
        Bank.CB -> listOf(
            26.965, 26.975, 26.985, 27.005, 27.015, 27.025, 27.035, 27.055, 27.065, 27.075, 27.085, 27.105, 27.115,
            27.125, 27.135, 27.155, 27.165, 27.175, 27.185, 27.205, 27.215, 27.225, 27.255, 27.235, 27.245, 27.265,
            27.275, 27.285, 27.295, 27.305, 27.315, 27.325, 27.335, 27.345, 27.355, 27.365, 27.375, 27.385, 27.395, 27.405
        ).mapIndexed { i, f -> Memory(i + 1, "CB ${i + 1}", mhz(f), 10_000, 3, mode = MOD_AM) }
    }
}

object Tones {
    val CTCSS = listOf(
        670, 693, 719, 744, 770, 797, 825, 854, 885, 915, 948, 974, 1000, 1035, 1072, 1109, 1148, 1188, 1230, 1273,
        1318, 1365, 1413, 1462, 1514, 1567, 1598, 1622, 1655, 1679, 1713, 1738, 1773, 1799, 1835, 1862, 1899, 1928,
        1966, 1995, 2035, 2065, 2107, 2181, 2257, 2291, 2336, 2418, 2503, 2541
    )
    val DCS = listOf(
        "023", "025", "026", "031", "032", "036", "043", "047", "051", "053", "054", "065", "071", "072", "073", "074",
        "114", "115", "116", "122", "125", "131", "132", "134", "143", "145", "152", "155", "156", "162", "165", "172",
        "174", "205", "212", "223", "225", "226", "243", "244", "245", "246", "251", "252", "255", "261", "263", "265",
        "266", "271", "274", "306", "311", "315", "325", "331", "332", "343", "346", "351", "356", "364", "365", "371",
        "411", "412", "413", "423", "431", "432", "445", "446", "452", "454", "455", "462", "464", "465", "466", "503",
        "506", "516", "523", "526", "532", "546", "565", "606", "612", "624", "627", "631", "632", "654", "662", "664",
        "703", "712", "723", "731", "732", "734", "743", "754"
    ).map { it.toInt(8) }

    fun ctcssLabel(v: Int) = String.format(Locale.ITALY, "%.1f", v / 10.0)
    fun dcsLabel(v: Int) = String.format(Locale.ROOT, "%03o", v and 0x1FF)
    fun label(type: Int, v: Int) = when (type) {
        TONE_CTCSS -> "CT ${ctcssLabel(v)}"
        TONE_DCS -> "DCS ${dcsLabel(v)}"
        else -> ""
    }
}

class MemoryStore(ctx: Context, private val bank: Bank = Bank.PERSONALI) {
    private val file = File(ctx.filesDir, if (bank == Bank.PERSONALI) "memorie.json" else "banco_${bank.key}.json")

    fun presets(): Array<Memory?> {
        val arr = arrayOfNulls<Memory>(bank.size)
        Presets.of(bank).forEach { if (it.ch in 1..bank.size) arr[it.ch - 1] = it }
        return arr
    }

    fun load(): Array<Memory?> {
        val arr = arrayOfNulls<Memory>(bank.size)
        if (!file.exists()) {
            val p = presets()
            save(p)
            return p
        }
        try {
            val ja = JSONArray(file.readText())
            for (i in 0 until ja.length()) {
                val o = ja.getJSONObject(i)
                val m = Memory(
                    o.getInt("ch"), o.optString("name"), o.getLong("hz"), o.optInt("step", 12500),
                    o.optInt("sql", 3), o.optInt("tt", 0), o.optInt("tv", 0), o.optBoolean("scan", true), o.optInt("mode", 0)
                )
                if (m.ch in 1..bank.size) arr[m.ch - 1] = m
            }
        } catch (_: Exception) {}
        return arr
    }

    fun save(arr: Array<Memory?>) {
        val ja = JSONArray()
        arr.filterNotNull().forEach {
            ja.put(JSONObject().put("ch", it.ch).put("name", it.name).put("hz", it.hz).put("step", it.step)
                .put("sql", it.sql).put("tt", it.toneType).put("tv", it.toneVal).put("scan", it.scan).put("mode", it.mode))
        }
        file.writeText(ja.toString(1))
    }

    companion object {
        private val HEADER = listOf(
            "Location", "Name", "Frequency", "Duplex", "Offset", "Tone", "rToneFreq", "cToneFreq", "DtcsCode",
            "DtcsPolarity", "Mode", "TStep", "Skip", "Comment"
        )

        private fun splitCsv(line: String): List<String> {
            val out = ArrayList<String>(); val sb = StringBuilder(); var q = false
            for (c in line) {
                when {
                    c == '"' -> q = !q
                    c == ',' && !q -> { out.add(sb.toString()); sb.clear() }
                    else -> sb.append(c)
                }
            }
            out.add(sb.toString())
            return out
        }

        /** Importa un file CSV di CHIRP. Ritorna le memorie lette (canale = Location+1 se 0..127). */
        fun importChirp(text: String, size: Int = NUM_MEMORIES): List<Memory> {
            val lines = text.lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) return emptyList()
            val h = splitCsv(lines[0]).map { it.trim() }
            fun idx(n: String) = h.indexOf(n)
            val iLoc = idx("Location"); val iName = idx("Name"); val iFreq = idx("Frequency"); val iTone = idx("Tone")
            val iC = idx("cToneFreq"); val iR = idx("rToneFreq"); val iD = idx("DtcsCode"); val iMode = idx("Mode"); val iSkip = idx("Skip")
            if (iFreq < 0) return emptyList()
            val res = ArrayList<Memory>()
            var auto = 1
            for (l in lines.drop(1)) {
                val f = splitCsv(l)
                fun g(i: Int) = if (i >= 0 && i < f.size) f[i].trim() else ""
                val mhz = g(iFreq).replace(',', '.').toDoubleOrNull() ?: continue
                if (mhz <= 0) continue
                val loc = g(iLoc).toIntOrNull()
                val ch = if (loc != null && loc in 0 until size) loc + 1 else auto
                auto = ch + 1
                if (ch !in 1..size) continue
                val tone = g(iTone)
                var tt = TONE_NONE; var tv = 0
                when (tone) {
                    "TSQL" -> { tt = TONE_CTCSS; tv = Math.round((g(iC).toDoubleOrNull() ?: 88.5) * 10).toInt() }
                    "DTCS" -> { tt = TONE_DCS; tv = g(iD).toIntOrNull(8) ?: 0x13 }
                    "Cross" -> { // usa il tono di ricezione se presente
                        val c = g(iC).toDoubleOrNull(); if (c != null) { tt = TONE_CTCSS; tv = Math.round(c * 10).toInt() }
                    }
                }
                if (tt == TONE_NONE && tone == "Tone" && iR >= 0) { /* solo tono in trasmissione: ricezione libera */ }
                val md = g(iMode)
                val am = md == "AM"
                val step = when { am && mhz in 118.0..137.0 -> 8333; am -> 10_000; md == "FM" || md == "WFM" -> 25_000; else -> 12_500 }
                res.add(Memory(ch, g(iName).take(12), Math.round(mhz * 1e6), step, 3, tt, tv, g(iSkip) != "S", if (am) MOD_AM else MOD_NFM))
            }
            return res
        }

        fun exportChirp(mem: List<Memory>): String {
            val sb = StringBuilder(HEADER.joinToString(",")).append('\n')
            for (m in mem.sortedBy { it.ch }) {
                val tone = when (m.toneType) { TONE_CTCSS -> "TSQL"; TONE_DCS -> "DTCS"; else -> "" }
                val ct = if (m.toneType == TONE_CTCSS) String.format(Locale.ROOT, "%.1f", m.toneVal / 10.0) else "88.5"
                val dc = if (m.toneType == TONE_DCS) String.format(Locale.ROOT, "%03o", m.toneVal) else "023"
                sb.append(listOf(
                    (m.ch - 1).toString(), m.name.replace(",", " "), String.format(Locale.ROOT, "%.6f", m.hz / 1e6),
                    "", "0.000000", tone, ct, ct, dc, "NN", if (m.mode == MOD_AM) "AM" else if (m.step >= 25_000) "FM" else "NFM",
                    String.format(Locale.ROOT, "%.2f", m.step / 1000.0), if (m.scan) "" else "S", ""
                ).joinToString(",")).append('\n')
            }
            return sb.toString()
        }
    }
}
