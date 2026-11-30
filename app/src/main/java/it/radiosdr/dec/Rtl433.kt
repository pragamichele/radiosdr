package it.radiosdr.dec

import android.content.Context
import android.system.Os
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Lettura di un sensore (raggruppata per modello + id + canale). */
enum class SensorCat(val title: String) { TPMS("TPMS"), METEO("Meteo"), ALTRO("Altro") }

data class SensorReading(val key: String, val model: String, val id: String, val channel: String,
                         val fields: Map<String, String>, val time: Long, val count: Int, val raw: String,
                         val cat: SensorCat = SensorCat.ALTRO)

/**
 * Esegue rtl_433 (GPL-2, programma separato incluso nell'APK) leggendo IQ cs16 a 240 kHz da una FIFO
 * alimentata dal motore nativo. L'uscita JSON viene letta riga per riga.
 */
class Rtl433(private val ctx: Context) {
    private var proc: Process? = null
    private var job: Job? = null
    val fifo: File get() = File(ctx.cacheDir, "rtl433_iq.fifo")
    var lastError: String? = null

    /** extra = abilita anche decoder disattivati di default (ELV WS 2000, Jansite TY02S, Jeep TPMS). */
    fun start(scope: CoroutineScope, freqHz: Long, extra: Boolean, onJson: (JSONObject, String) -> Unit): Boolean {
        stop()
        try {
            fifo.delete()
            Os.mkfifo(fifo.absolutePath, 0x180)   // 0600
            val bin = File(ctx.applicationInfo.nativeLibraryDir, "librtl_433.so").absolutePath
            val args = mutableListOf(bin, "-r", "cs16:${fifo.absolutePath}", "-s", "240k", "-f", freqHz.toString(),
                "-F", "json", "-M", "level", "-M", "protocol", "-C", "si")
            // un -R negativo carica i decoder predefiniti, i -R positivi aggiungono quelli disattivati
            if (extra) args += listOf("-R", "-13", "-R", "7", "-R", "123", "-R", "380")
            val pb = ProcessBuilder(args)
            pb.redirectErrorStream(false)
            val p = pb.start()
            proc = p
            job = scope.launch(Dispatchers.IO) {
                launch { try { p.errorStream.bufferedReader().forEachLine { } } catch (_: Exception) {} }
                try {
                    p.inputStream.bufferedReader().forEachLine { line ->
                        val t = line.trim()
                        if (t.startsWith("{")) try {
                            val o = JSONObject(t)
                            scope.launch(Dispatchers.Main) { onJson(o, t) }
                        } catch (_: Exception) {}
                    }
                } catch (_: Exception) {}
            }
            lastError = null
            return true
        } catch (e: Exception) {
            lastError = e.message
            return false
        }
    }

    fun stop() {
        job?.cancel(); job = null
        proc?.destroy(); proc = null
        fifo.delete()
    }

    companion object {
        private val SKIP = setOf("time", "model", "id", "channel", "mic", "mod", "freq", "freq1", "freq2", "rssi", "snr", "noise", "protocol", "type")
        val LABELS = mapOf(
            "temperature_C" to "Temperatura", "temperature_F" to "Temperatura °F", "humidity" to "Umidità",
            "battery_ok" to "Batteria", "pressure_hPa" to "Pressione atm.", "pressure_kPa" to "Pressione", "pressure_PSI" to "Pressione",
            "pressure_alert" to "Allarme pressione", "flags" to "Flag", "status" to "Stato", "alarm" to "Allarme",
            "wind_avg_km_h" to "Vento medio", "wind_max_km_h" to "Raffica", "wind_dir_deg" to "Direzione vento",
            "rain_mm" to "Pioggia", "uv" to "UV", "light_lux" to "Luce", "moisture" to "Umidità suolo",
            "button" to "Pulsante", "state" to "Stato", "code" to "Codice", "subtype" to "Sottotipo"
        )
        fun format(k: String, v: String): String = when (k) {
            "temperature_C" -> "${v.toDoubleOrNull()?.let { String.format(java.util.Locale.ITALY, "%.1f", it) } ?: v} °C"
            "humidity" -> "$v %"
            "battery_ok" -> if (v == "1") "OK" else "scarica"
            "pressure_hPa" -> "${v.toDoubleOrNull()?.let { String.format(java.util.Locale.ITALY, "%.1f", it) } ?: v} hPa"
            "pressure_kPa" -> v.toDoubleOrNull()?.let { String.format(java.util.Locale.ITALY, "%.2f bar (%.0f kPa)", it / 100, it) } ?: v
            "pressure_PSI" -> v.toDoubleOrNull()?.let { String.format(java.util.Locale.ITALY, "%.2f bar (%.1f PSI)", it * 0.0689476, it) } ?: v
            "wind_avg_km_h", "wind_max_km_h" -> "$v km/h"
            "rain_mm" -> "$v mm"
            else -> v
        }
        fun reading(o: JSONObject, raw: String, prevCount: Int, now: Long): SensorReading {
            val model = o.optString("model", "?"); val id = o.opt("id")?.toString() ?: ""; val ch = o.opt("channel")?.toString() ?: ""
            val f = LinkedHashMap<String, String>()
            for (k in o.keys()) if (k !in SKIP) f[k] = o.get(k).toString()
            o.opt("rssi")?.let { f["rssi"] = "$it dB" }
            val meteoKeys = listOf("temperature_C", "temperature_F", "humidity", "pressure_hPa", "rain_mm", "wind_avg_km_h", "wind_avg_m_s", "uv")
            val cat = when {
                o.optString("type") == "TPMS" || model.contains("TPMS", true) -> SensorCat.TPMS
                meteoKeys.any { o.has(it) } -> SensorCat.METEO
                else -> SensorCat.ALTRO
            }
            return SensorReading("$model|$id|$ch", model, id, ch, f, now, prevCount + 1, raw, cat)
        }
    }
}

suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
