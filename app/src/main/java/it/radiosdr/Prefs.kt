package it.radiosdr

import android.content.Context

data class Favorite(val hz: Long, val name: String)

/** Impostazioni persistenti. */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("radiosdr", Context.MODE_PRIVATE)

    var fmFreq: Long get() = p.getLong("fmFreq", 101_300_000L); set(v) = p.edit().putLong("fmFreq", v).apply()
    var specFreq: Long get() = p.getLong("specFreq", 100_000_000L); set(v) = p.edit().putLong("specFreq", v).apply()
    var sampleRate: Int get() = p.getInt("sr", 2_400_000); set(v) = p.edit().putInt("sr", v).apply()
    var fftSize: Int get() = p.getInt("fft", 2048); set(v) = p.edit().putInt("fft", v).apply()
    var averaging: Float get() = p.getFloat("avg", 0.5f); set(v) = p.edit().putFloat("avg", v).apply()
    var autoGain: Boolean get() = p.getBoolean("agc", true); set(v) = p.edit().putBoolean("agc", v).apply()
    var gain: Int get() = p.getInt("gain", 297); set(v) = p.edit().putInt("gain", v).apply()
    var rtlAgc: Boolean get() = p.getBoolean("rtlagc", false); set(v) = p.edit().putBoolean("rtlagc", v).apply()
    var ppm: Int get() = p.getInt("ppm", 0); set(v) = p.edit().putInt("ppm", v).apply()
    var biasTee: Boolean get() = p.getBoolean("bias", false); set(v) = p.edit().putBoolean("bias", v).apply()
    var volume: Float get() = p.getFloat("vol", 0.7f); set(v) = p.edit().putFloat("vol", v).apply()
    var stereo: Boolean get() = p.getBoolean("stereo", true); set(v) = p.edit().putBoolean("stereo", v).apply()
    var wfAuto: Boolean get() = p.getBoolean("wfauto", true); set(v) = p.edit().putBoolean("wfauto", v).apply()
    var wfMin: Float get() = p.getFloat("wfmin", -110f); set(v) = p.edit().putFloat("wfmin", v).apply()
    var wfMax: Float get() = p.getFloat("wfmax", -40f); set(v) = p.edit().putFloat("wfmax", v).apply()
    var peakThreshold: Float get() = p.getFloat("pkthr", 12f); set(v) = p.edit().putFloat("pkthr", v).apply()
    var peakCount: Int get() = p.getInt("pkn", 5); set(v) = p.edit().putInt("pkn", v).apply()
    var specStep: Int get() = p.getInt("step", 100_000); set(v) = p.edit().putInt("step", v).apply()
    var keepScreenOn: Boolean get() = p.getBoolean("screen", true); set(v) = p.edit().putBoolean("screen", v).apply()

    var recSqlOnly: Boolean get() = p.getBoolean("recsql", true); set(v) = p.edit().putBoolean("recsql", v).apply()

    var bookmarks: List<Favorite>
        get() = (p.getString("bm", null) ?: DEFAULT_BOOKMARKS).split('\n').filter { it.contains('|') }.map {
            val (f, n) = it.split('|', limit = 2); Favorite(f.toLong(), n)
        }
        set(v) = p.edit().putString("bm", v.joinToString("\n") { "${it.hz}|${it.name.replace("\n", " ")}" }).apply()

    companion object {
        val DEFAULT_BOOKMARKS = listOf(
            "27185000|CB canale 19", "88000000|Inizio banda FM", "121500000|Aereo emergenza 121,5",
            "118650000|Verona TWR 118,650", "137100000|Meteor-M N2-4 (137,1)", "137900000|Meteor-M N2-3 (137,9)",
            "144800000|APRS 144,800", "145500000|Chiamata 2 m", "145800000|ISS voce", "145825000|ISS APRS",
            "156800000|Nautica CH16", "227360000|DAB blocco 12C", "403000000|Radiosonde 400-406",
            "433920000|ISM 433,92 (sensori)", "446100000|PMR446", "868300000|ISM 868,3 (sensori)",
            "1090000000|ADS-B 1090"
        ).joinToString("\n")
    }

    var favorites: List<Favorite>
        get() = (p.getString("fav", null) ?: "").split('\n').filter { it.contains('|') }.map {
            val (f, n) = it.split('|', limit = 2); Favorite(f.toLong(), n)
        }
        set(v) = p.edit().putString("fav", v.joinToString("\n") { "${it.hz}|${it.name.replace("\n", " ")}" }).apply()
}
