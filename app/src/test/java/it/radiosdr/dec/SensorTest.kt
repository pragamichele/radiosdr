package it.radiosdr.dec

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SensorTest {
    @Test fun tpms() {
        val raw = """{"time":"@1s","model":"Toyota","type":"TPMS","id":"f1d3a2b5","status":128,"pressure_kPa":235.0,"temperature_C":22,"mic":"CRC"}"""
        val r = Rtl433.reading(JSONObject(raw), raw, 0, 0)
        assertEquals(SensorCat.TPMS, r.cat)
        assertEquals("2,35 bar (235 kPa)", Rtl433.format("pressure_kPa", r.fields["pressure_kPa"]!!))
        assertEquals("2,41 bar (35,0 PSI)", Rtl433.format("pressure_PSI", "35.0"))
    }

    @Test fun barometro() {
        val raw = """{"model":"Fineoffset-WH25","id":12,"temperature_C":21.5,"humidity":45,"pressure_hPa":1013.4,"battery_ok":1}"""
        val r = Rtl433.reading(JSONObject(raw), raw, 0, 0)
        assertEquals(SensorCat.METEO, r.cat)
        assertEquals("1013,4 hPa", Rtl433.format("pressure_hPa", r.fields["pressure_hPa"]!!))
        assertEquals("Pressione atm.", Rtl433.LABELS["pressure_hPa"])
    }
}
