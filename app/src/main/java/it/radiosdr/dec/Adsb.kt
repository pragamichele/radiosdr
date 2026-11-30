package it.radiosdr.dec

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

/** Stato di un aereo ricavato dai messaggi Mode S / ADS-B. */
class Aircraft(val icao: Int) {
    var callsign = ""
    var altFt: Int? = null
    var lat: Double? = null
    var lon: Double? = null
    var speedKt: Double? = null
    var track: Double? = null
    var vrate: Int? = null
    var squawk: String? = null
    var lastSeen = 0L
    var posTime = 0L
    var msgs = 0
    var level = 0f
    var cprEven: DoubleArray? = null; var cprEvenT = 0L
    var cprOdd: DoubleArray? = null; var cprOddT = 0L
    val trail = ArrayList<DoubleArray>()
    val icaoHex get() = String.format("%06X", icao)
}

object Cpr {
    private const val NZ = 15.0
    fun nl(lat: Double): Int {
        if (lat == 0.0) return 59
        if (abs(lat) >= 87.0) return 1
        val a = 1 - cos(PI / (2 * NZ))
        val b = cos(PI / 180 * abs(lat)).let { it * it }
        return floor(2 * PI / acos(1 - a / b)).toInt()
    }
    private fun mod(a: Double, b: Double) = a - b * floor(a / b)

    /** Decodifica globale con una coppia pari/dispari. latE ecc. già divisi per 2^17. */
    fun global(latE: Double, lonE: Double, latO: Double, lonO: Double, evenNewest: Boolean): DoubleArray? {
        val dLatE = 360.0 / 60; val dLatO = 360.0 / 59
        val j = floor(59 * latE - 60 * latO + 0.5)
        var le = dLatE * (mod(j, 60.0) + latE); if (le >= 270) le -= 360
        var lo = dLatO * (mod(j, 59.0) + latO); if (lo >= 270) lo -= 360
        if (nl(le) != nl(lo)) return null
        val lat = if (evenNewest) le else lo
        val n = nl(lat)
        val m = floor(lonE * (n - 1) - lonO * n + 0.5)
        var lon = if (evenNewest) {
            val ni = maxOf(n, 1).toDouble(); (360.0 / ni) * (mod(m, ni) + lonE)
        } else {
            val ni = maxOf(n - 1, 1).toDouble(); (360.0 / ni) * (mod(m, ni) + lonO)
        }
        if (lon >= 180) lon -= 360
        return doubleArrayOf(lat, lon)
    }

    /** Decodifica locale rispetto a una posizione di riferimento (entro ~180 NM). */
    fun local(latC: Double, lonC: Double, odd: Boolean, refLat: Double, refLon: Double): DoubleArray {
        val i = if (odd) 1 else 0
        val dLat = 360.0 / (60 - i)
        val j = floor(refLat / dLat) + floor(0.5 + mod(refLat, dLat) / dLat - latC)
        val lat = dLat * (j + latC)
        val ni = maxOf(nl(lat) - i, 1)
        val dLon = 360.0 / ni
        val m = floor(refLon / dLon) + floor(0.5 + mod(refLon, dLon) / dLon - lonC)
        var lon = dLon * (m + lonC)
        if (lon >= 180) lon -= 360
        return doubleArrayOf(lat, lon)
    }
}

fun distKm(la1: Double, lo1: Double, la2: Double, lo2: Double): Double {
    val r = 6371.0
    val dLa = Math.toRadians(la2 - la1); val dLo = Math.toRadians(lo2 - lo1)
    val a = Math.sin(dLa / 2).let { it * it } + cos(Math.toRadians(la1)) * cos(Math.toRadians(la2)) * Math.sin(dLo / 2).let { it * it }
    return 2 * r * Math.asin(sqrt(a))
}

class AdsbDecoder {
    val aircraft = HashMap<Int, Aircraft>()
    var refLat = 45.4384; var refLon = 10.9916
    var total = 0L

    private fun bits(m: ByteArray, start: Int, len: Int): Int {   // start 1-based
        var v = 0
        for (k in 0 until len) {
            val b = start - 1 + k
            v = (v shl 1) or ((m[b / 8].toInt() shr (7 - b % 8)) and 1)
        }
        return v
    }

    private val chars = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ##### ###############0123456789######"

    fun decode(m: ByteArray, len: Int, level: Float, now: Long) {
        total++
        val df = bits(m, 1, 5)
        val icao = when (df) {
            11, 17, 18 -> bits(m, 9, 24)
            else -> ((m[len - 3].toInt() and 0xFF) shl 16) or ((m[len - 2].toInt() and 0xFF) shl 8) or (m[len - 1].toInt() and 0xFF)
        }
        val a = aircraft.getOrPut(icao) { Aircraft(icao) }
        a.lastSeen = now; a.msgs++; a.level = level
        when (df) {
            4, 20 -> ac13(bits(m, 20, 13))?.let { a.altFt = it }
            5, 21 -> a.squawk = squawk(bits(m, 20, 13))
            17, 18 -> extended(m, a, now)
        }
    }

    private fun ac13(f: Int): Int? {
        val mBit = (f shr 6) and 1; val q = (f shr 4) and 1
        if (mBit == 0 && q == 1) {
            val n = ((f and 0x1F80) shr 2) or ((f and 0x0020) shr 1) or (f and 0x000F)
            return n * 25 - 1000
        }
        return null
    }

    private fun squawk(f: Int): String {
        fun b(i: Int) = (f shr (12 - i)) and 1   // i = indice da sinistra
        val c1 = b(0); val a1 = b(1); val c2 = b(2); val a2 = b(3); val c4 = b(4); val a4 = b(5)
        val b1 = b(7); val d1 = b(8); val b2 = b(9); val d2 = b(10); val b4 = b(11); val d4 = b(12)
        val av = a4 * 4 + a2 * 2 + a1; val bv = b4 * 4 + b2 * 2 + b1
        val cv = c4 * 4 + c2 * 2 + c1; val dv = d4 * 4 + d2 * 2 + d1
        return "$av$bv$cv$dv"
    }

    private fun extended(m: ByteArray, a: Aircraft, now: Long) {
        val tc = bits(m, 33, 5)
        when (tc) {
            in 1..4 -> {
                val sb = StringBuilder()
                for (i in 0 until 8) sb.append(chars[bits(m, 41 + 6 * i, 6)])
                a.callsign = sb.toString().replace("#", "").trim()
            }
            in 9..18, in 20..22 -> {
                val alt = bits(m, 41, 12)
                if (tc in 9..18 && (alt shr 4) and 1 == 1) {
                    val n = ((alt and 0xFE0) shr 1) or (alt and 0xF)
                    a.altFt = n * 25 - 1000
                }
                val odd = bits(m, 54, 1) == 1
                val latC = bits(m, 55, 17) / 131072.0
                val lonC = bits(m, 72, 17) / 131072.0
                if (odd) { a.cprOdd = doubleArrayOf(latC, lonC); a.cprOddT = now } else { a.cprEven = doubleArrayOf(latC, lonC); a.cprEvenT = now }
                var pos: DoubleArray? = null
                val la = a.lat; val lo = a.lon
                if (la != null && lo != null && now - a.posTime < 60_000) {
                    pos = Cpr.local(latC, lonC, odd, la, lo)
                } else {
                    val e = a.cprEven; val o = a.cprOdd
                    if (e != null && o != null && abs(a.cprEvenT - a.cprOddT) < 10_000)
                        pos = Cpr.global(e[0], e[1], o[0], o[1], a.cprEvenT >= a.cprOddT)
                    if (pos == null) pos = Cpr.local(latC, lonC, odd, refLat, refLon)
                }
                if (pos != null && distKm(pos[0], pos[1], refLat, refLon) < 700) {
                    a.lat = pos[0]; a.lon = pos[1]; a.posTime = now
                    if (a.trail.isEmpty() || distKm(a.trail.last()[0], a.trail.last()[1], pos[0], pos[1]) > 0.3) {
                        a.trail.add(pos); if (a.trail.size > 120) a.trail.removeAt(0)
                    }
                }
            }
            19 -> {
                val st = bits(m, 38, 3)
                if (st == 1 || st == 2) {
                    val k = if (st == 2) 4 else 1
                    val vew = bits(m, 47, 10); val vns = bits(m, 58, 10)
                    if (vew != 0 && vns != 0) {
                        val vx = (if (bits(m, 46, 1) == 1) -(vew - 1) else vew - 1) * k.toDouble()
                        val vy = (if (bits(m, 57, 1) == 1) -(vns - 1) else vns - 1) * k.toDouble()
                        a.speedKt = sqrt(vx * vx + vy * vy)
                        a.track = (Math.toDegrees(atan2(vx, vy)) + 360) % 360
                    }
                } else if (st == 3 || st == 4) {
                    if (bits(m, 46, 1) == 1) a.track = bits(m, 47, 10) * 360.0 / 1024
                    val asp = bits(m, 58, 10)
                    if (asp != 0) a.speedKt = (asp - 1).toDouble() * (if (st == 4) 4 else 1)
                }
                val vr = bits(m, 70, 9)
                if (vr != 0) a.vrate = (vr - 1) * 64 * (if (bits(m, 69, 1) == 1) -1 else 1)
            }
        }
    }

    fun prune(now: Long, maxAgeMs: Long = 120_000) {
        aircraft.values.removeAll { now - it.lastSeen > maxAgeMs }
    }
}
