package it.radiosdr.dec

import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    @Test fun adsbCallsign() {
        val d = AdsbDecoder()
        d.decode(hex("8D4840D6202CC371C32CE0576098"), 14, 0f, 1000)
        assertEquals("KLM1023", d.aircraft[0x4840D6]!!.callsign)
    }

    @Test fun adsbPositionGlobal() {
        val d = AdsbDecoder(); d.refLat = 52.0; d.refLon = 4.0
        d.decode(hex("8D40621D58C386435CC412692AD6"), 14, 0f, 1000)   // dispari
        d.aircraft[0x40621D]!!.lat = null                          // forza la decodifica globale
        d.decode(hex("8D40621D58C382D690C8AC2863A7"), 14, 0f, 2000)   // pari (più recente)
        val a = d.aircraft[0x40621D]!!
        assertEquals(52.2572, a.lat!!, 0.0005)
        assertEquals(3.9194, a.lon!!, 0.0005)
        assertEquals(38000, a.altFt)
    }

    @Test fun adsbPositionLocal() {
        val d = AdsbDecoder(); d.refLat = 52.258; d.refLon = 3.918
        d.decode(hex("8D40621D58C382D690C8AC2863A7"), 14, 0f, 1000)
        val a = d.aircraft[0x40621D]!!
        assertEquals(52.2572, a.lat!!, 0.0005)
        assertEquals(3.9194, a.lon!!, 0.001)
    }

    @Test fun adsbVelocity() {
        val d = AdsbDecoder()
        d.decode(hex("8D485020994409940838175B284F"), 14, 0f, 1000)
        val a = d.aircraft[0x485020]!!
        assertEquals(159.20, a.speedKt!!, 0.05)
        assertEquals(182.88, a.track!!, 0.05)
        assertEquals(-832, a.vrate)
    }

    @Test fun aprsUncompressed() {
        val p = Aprs.parseInfo(0, "IZ3ABC-9", "APRS", emptyList(), "!4526.40N/01059.40E>Test RadioSDR")
        assertEquals(45.44, p.lat!!, 1e-4)
        assertEquals(10.99, p.lon!!, 1e-4)
        assertEquals("/>", p.symbol)
        assertEquals("Test RadioSDR", p.comment)
    }

    @Test fun aprsCompressed() {   // esempio della specifica APRS 1.0.1
        val p = Aprs.parseInfo(0, "X", "APRS", emptyList(), "=/5L!!<*e7>7P[")
        assertEquals(49.5, p.lat!!, 1e-3)
        assertEquals(-72.75, p.lon!!, 1e-3)
    }

    @Test fun ax25Frame() {
        fun addr(c: String, ssid: Int, last: Boolean) = c.padEnd(6).map { (it.code shl 1).toByte() } + ((0x60 or (ssid shl 1) or (if (last) 1 else 0)).toByte())
        val f = (addr("APRS", 0, false) + addr("IZ3ABC", 9, false) + addr("WIDE1", 1, true) + listOf(3.toByte(), 0xF0.toByte()) +
            "!4526.40N/01059.40E>x".toByteArray().toList()).toByteArray()
        val p = Aprs.parseFrame(f)!!
        assertEquals("IZ3ABC-9", p.src)
        assertEquals("WIDE1-1", p.path[0])
        assertEquals(45.44, p.lat!!, 1e-4)
    }
}
