package it.radiosdr.dec

import java.util.Locale

/** Pacchetto APRS decodificato. */
data class AprsPacket(
    val time: Long, val src: String, val dest: String, val path: List<String>, val info: String,
    val lat: Double? = null, val lon: Double? = null, val symbol: String = "", val comment: String = "",
    val type: String = "", val speedKmh: Double? = null, val course: Int? = null, val objName: String? = null,
) {
    val text: String get() = "$src>$dest${if (path.isNotEmpty()) "," + path.joinToString(",") else ""}:$info"
    val label: String get() = objName ?: src
}

object Aprs {
    /** Decodifica una trama AX.25 (senza FCS). Ritorna null se non è UI/APRS. */
    fun parseFrame(f: ByteArray, now: Long = System.currentTimeMillis()): AprsPacket? {
        if (f.size < 16) return null
        val calls = ArrayList<String>()
        var i = 0
        while (true) {
            if (i + 7 > f.size) return null
            val sb = StringBuilder()
            for (k in 0 until 6) {
                val c = ((f[i + k].toInt() and 0xFF) shr 1).toChar()
                if (c != ' ') sb.append(c)
            }
            val ssidB = f[i + 6].toInt() and 0xFF
            val ssid = (ssidB shr 1) and 0x0F
            var s = if (ssid != 0) "$sb-$ssid" else sb.toString()
            if (calls.size >= 2 && (ssidB and 0x80) != 0) s += "*"
            calls.add(s)
            i += 7
            if ((ssidB and 1) != 0) break
            if (calls.size > 10) return null
        }
        if (calls.size < 2 || i + 2 > f.size) return null
        if ((f[i].toInt() and 0xFF) != 0x03 || (f[i + 1].toInt() and 0xFF) != 0xF0) return null
        val info = String(f, i + 2, f.size - i - 2, Charsets.ISO_8859_1)
        val dest = calls[0]; val src = calls[1]; val path = calls.drop(2)
        return parseInfo(now, src, dest, path, info)
    }

    private fun num(s: String) = s.replace(' ', '0').toDoubleOrNull()

    private fun uncompressed(s: String, at: Int): Triple<Double, Double, String>? {
        if (s.length < at + 19) return null
        val la = s.substring(at, at + 8); val tbl = s[at + 8]; val lo = s.substring(at + 9, at + 18); val code = s[at + 18]
        val d = num(la.substring(0, 2)) ?: return null; val m = num(la.substring(2, 7)) ?: return null
        val ns = la[7]; if (ns != 'N' && ns != 'S') return null
        val dl = num(lo.substring(0, 3)) ?: return null; val ml = num(lo.substring(3, 8)) ?: return null
        val ew = lo[8]; if (ew != 'E' && ew != 'W') return null
        val lat = (d + m / 60) * (if (ns == 'S') -1 else 1)
        val lon = (dl + ml / 60) * (if (ew == 'W') -1 else 1)
        return Triple(lat, lon, "$tbl$code")
    }

    private fun compressed(s: String, at: Int): Triple<Double, Double, String>? {
        if (s.length < at + 13) return null
        fun b91(x: String): Long { var v = 0L; for (c in x) { val d = c.code - 33; if (d !in 0..90) return -1; v = v * 91 + d }; return v }
        val tbl = s[at]
        val y = b91(s.substring(at + 1, at + 5)); val x = b91(s.substring(at + 5, at + 9))
        if (y < 0 || x < 0) return null
        val lat = 90 - y / 380926.0; val lon = -180 + x / 190463.0
        return Triple(lat, lon, "$tbl${s[at + 9]}")
    }

    fun parseInfo(now: Long, src: String, dest: String, path: List<String>, info: String): AprsPacket {
        val base = AprsPacket(now, src, dest, path, info)
        if (info.isEmpty()) return base
        val t = info[0]
        try {
            when (t) {
                '!', '=', '/', '@' -> {
                    val at = if (t == '/' || t == '@') 8 else 1
                    if (info.length > at && info[at].isDigit()) {
                        val p = uncompressed(info, at) ?: return base.copy(type = "Posizione")
                        return base.copy(lat = p.first, lon = p.second, symbol = p.third, comment = info.substring(at + 19).trim(), type = "Posizione")
                    } else {
                        val p = compressed(info, at) ?: return base.copy(type = "Posizione")
                        return base.copy(lat = p.first, lon = p.second, symbol = p.third, comment = info.substring(minOf(info.length, at + 13)).trim(), type = "Posizione")
                    }
                }
                '`', '\'', '\u001c', '\u001d' -> return micE(base, dest, info)
                ';' -> {
                    if (info.length < 18) return base.copy(type = "Oggetto")
                    val name = info.substring(1, 10).trim()
                    val at = 18
                    val p = if (info.length > at && info[at].isDigit()) uncompressed(info, at) else compressed(info, at)
                    return base.copy(lat = p?.first, lon = p?.second, symbol = p?.third ?: "", objName = name, type = "Oggetto",
                        comment = if (p != null) info.substring(minOf(info.length, at + (if (info[at].isDigit()) 19 else 13))).trim() else "")
                }
                '>' -> return base.copy(type = "Stato", comment = info.substring(1))
                ':' -> return base.copy(type = "Messaggio", comment = info.substring(1))
                '_' -> return base.copy(type = "Meteo", comment = info.substring(1))
                'T' -> return base.copy(type = "Telemetria", comment = info)
                else -> return base.copy(type = "Altro", comment = info)
            }
        } catch (e: Exception) { return base.copy(type = "Errore", comment = info) }
    }

    /** Mic-E (APRS101 cap. 10): latitudine nel campo destinazione, longitudine nell'info. */
    private fun micE(base: AprsPacket, destRaw: String, info: String): AprsPacket {
        val dest = destRaw.substringBefore('-')
        if (dest.length < 6 || info.length < 9) return base.copy(type = "Mic-E")
        val dg = IntArray(6)
        for (k in 0 until 6) {
            val c = dest[k]
            dg[k] = when (c) {
                in '0'..'9' -> c - '0'
                in 'A'..'J' -> c - 'A'
                in 'P'..'Y' -> c - 'P'
                'K', 'L', 'Z' -> 0
                else -> return base.copy(type = "Mic-E")
            }
        }
        var lat = dg[0] * 10 + dg[1] + (dg[2] * 10 + dg[3] + (dg[4] * 10 + dg[5]) / 100.0) / 60
        val north = dest[3] in 'P'..'Z'
        val lonOff = dest[4] in 'P'..'Z'
        val west = dest[5] in 'P'..'Z'
        if (!north) lat = -lat
        var d = info[1].code - 28
        if (lonOff) d += 100
        if (d in 180..189) d -= 80 else if (d in 190..199) d -= 190
        var m = info[2].code - 28; if (m >= 60) m -= 60
        val h = info[3].code - 28
        var lon = d + (m + h / 100.0) / 60
        if (west) lon = -lon
        val sp = info[4].code - 28; val dc = info[5].code - 28; val se = info[6].code - 28
        var speed = sp * 10 + dc / 10; if (speed >= 800) speed -= 800
        var course = (dc % 10) * 100 + se; if (course >= 400) course -= 400
        val sym = "${info[8]}${info[7]}"
        return base.copy(lat = lat, lon = lon, symbol = sym, type = "Mic-E", speedKmh = speed * 1.852, course = course,
            comment = info.substring(9).trim())
    }

    fun fmtPos(lat: Double, lon: Double) = String.format(Locale.ITALY, "%.4f, %.4f", lat, lon)
}
