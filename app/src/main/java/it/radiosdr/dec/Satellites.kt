package it.radiosdr.dec

import android.content.Context
import com.github.amsacode.predict4java.GroundStationPosition
import com.github.amsacode.predict4java.PassPredictor
import com.github.amsacode.predict4java.SatPassTime
import com.github.amsacode.predict4java.TLE
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

/** Satellite ricevibile con le relative frequenze di discesa. */
data class SatInfo(val norad: Int, val name: String, val downlinks: List<Pair<String, Long>>, val note: String)

val SATELLITES = listOf(
    SatInfo(25544, "ISS (ARISS)", listOf("Voce / SSTV FM" to 145_800_000L, "APRS digipeater" to 145_825_000L),
        "Voce durante i collegamenti con le scuole (ARISS), SSTV durante eventi annunciati, APRS quasi sempre attivo."),
    SatInfo(57166, "Meteor-M N2-3", listOf("LRPT" to 137_900_000L), "Immagini meteo digitali LRPT (decoder in arrivo nella fase 6)."),
    SatInfo(59051, "Meteor-M N2-4", listOf("LRPT" to 137_100_000L), "Immagini meteo digitali LRPT (decoder in arrivo nella fase 6)."),
)

class SatTracker(ctx: Context) {
    private val sp = ctx.getSharedPreferences("tle", Context.MODE_PRIVATE)

    fun cachedTle(norad: Int): TLE? {
        val s = sp.getString("t$norad", null) ?: return null
        return try { TLE(s.split('\n').toTypedArray()) } catch (_: Exception) { null }
    }

    fun tleAgeHours(norad: Int): Double = (System.currentTimeMillis() - sp.getLong("d$norad", 0)) / 3.6e6

    /** Scarica i TLE aggiornati da CelesTrak (rete del telefono). */
    fun refresh(norad: Int): Boolean = try {
        val c = URL("https://celestrak.org/NORAD/elements/gp.php?CATNR=$norad&FORMAT=TLE").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "RadioSDR-Android")
        val lines = c.inputStream.bufferedReader().readLines().map { it.trimEnd() }.filter { it.isNotEmpty() }
        if (lines.size >= 3 && lines[1].startsWith("1 ") && lines[2].startsWith("2 ")) {
            TLE(lines.take(3).toTypedArray())
            sp.edit().putString("t$norad", lines.take(3).joinToString("\n")).putLong("d$norad", System.currentTimeMillis()).apply()
            true
        } else false
    } catch (_: Exception) { false }

    fun passes(tle: TLE, lat: Double, lon: Double, hours: Int = 48): List<SatPassTime> = try {
        PassPredictor(tle, GroundStationPosition(lat, lon, 100.0)).getPasses(Date(), hours, false)
    } catch (_: Exception) { emptyList() }

    /** Azimut, elevazione (gradi), distanza (km) e frequenza con Doppler. */
    fun now(tle: TLE, lat: Double, lon: Double, f0: Long): DoubleArray? = try {
        val pp = PassPredictor(tle, GroundStationPosition(lat, lon, 100.0))
        val d = Date()
        val p = pp.getSatPos(d)
        val f = pp.getDownlinkFreq(f0, d)
        doubleArrayOf(Math.toDegrees(p.azimuth), Math.toDegrees(p.elevation), p.range, f.toDouble(), Math.toDegrees(p.latitude), Math.toDegrees(p.longitude).let { if (it > 180) it - 360 else it })
    } catch (_: Exception) { null }
}
