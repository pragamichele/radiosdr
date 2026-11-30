package it.radiosdr

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import it.radiosdr.dec.Aircraft
import it.radiosdr.dec.Aprs
import it.radiosdr.dec.Rtl433
import it.radiosdr.trx.Bank
import it.radiosdr.trx.ChanStat
import it.radiosdr.trx.TONE_CTCSS
import it.radiosdr.trx.TrxModel
import it.radiosdr.ui.Conn
import it.radiosdr.ui.RadioViewModel
import it.radiosdr.ui.Screen
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * Genera screenshot reali dell'interfaccia con dati dimostrativi (nessuna chiavetta):
 * la libreria nativa è sostituita da app/src/test/native/demo_stub.cpp. Uso: docs/screenshot.sh
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun newVm(): RadioViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val vm = RadioViewModel(app)
        vm.tuner = "Rafael Micro R820T/2"
        vm.conn = Conn.CONNECTED
        return vm
    }

    private fun run(ms: Long) {
        var t = 0L
        while (t < ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); compose.mainClock.advanceTimeBy(16); t += 16 }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val v = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        v.draw(cv)
        // le finestre di dialogo sono finestre separate: si disegnano sopra
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { dv ->
            val loc = IntArray(2); dv.getLocationOnScreen(loc)
            cv.save(); cv.translate(loc[0].toFloat(), loc[1].toFloat()); dv.draw(cv); cv.restore()
        }
        val dir = File(System.getProperty("radiosdr.shots") ?: "build/screens").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(vm: RadioViewModel, screen: Screen, ms: Long = 3500) {
        vm.screen = screen
        compose.mainClock.autoAdvance = false
        compose.setContent { RadioApp(vm) }
        run(ms)
    }

    /** stato dei due canali del palmare: [livello, -S/N, portante, aperto, attivo, ctcss, dcs] x 2 */
    private fun chans(aOpen: Boolean, aSn: Float, ctcss: Float = 0f, bCarrier: Boolean = false, bSn: Float = 2f) {
        val a = if (aOpen) floatArrayOf(-48f, -aSn, 1f, 1f, 1f, ctcss, -1f) else floatArrayOf(-95f, -1f, 0f, 0f, 0f, 0f, -1f)
        val b = floatArrayOf(if (bCarrier) -70f else -96f, -bSn, if (bCarrier) 1f else 0f, 0f, 0f, 0f, -1f)
        DemoNative.setChannels(a + b)
    }

    /** picco nello spettro alla frequenza hz (rispetto al centro e alla banda acquisita) */
    private fun peakAt(vm: RadioViewModel, hz: Long, h: Float, w: Float) =
        floatArrayOf(0.5f + (hz - vm.centerHz).toFloat() / vm.sampleRate, h, w)

    private fun setPrivate(target: Any, name: String, value: Any) {
        val m = target.javaClass.declaredMethods.first { it.name == name }
        m.isAccessible = true; m.invoke(target, value)
    }

    private fun trxSetup(vm: RadioViewModel, a: Pair<Bank, Int>?, b: Pair<Bank, Int>?, dw: Boolean = false) {
        val t = vm.trx
        a?.let { t.sides[0].memMode = true; t.sides[0].bank = it.first.ordinal; t.sides[0].ch = it.second }
        b?.let { t.sides[1].memMode = true; t.sides[1].bank = it.first.ordinal; t.sides[1].ch = it.second }
        t.dw = dw
        t.sel = 0
    }

    // ------------------------------------------------------------------ schermate

    @Test fun s01_fm() {
        DemoNative.setStatus(floatArrayOf(-28f, 0.5f, 1f, 1f, 0f, 0f, 120f, 1f, 0x5201.toFloat(), 10f, 1f, 0f, 400f, 2f, 90f))
        DemoNative.setRds("RADIO IT", "Ora in onda: i successi di oggi", "30/11/2026 17:05")
        val vm = newVm()
        vm.prefs.fmFreq = 101_300_000
        vm.favorites.clear()
        listOf(88_400_000L to "CLASSICA", 95_100_000L to "NEWS 24", 101_300_000L to "RADIO IT", 104_750_000L to "MUSICA 1", 106_600_000L to "ROCK FM")
            .forEach { (f, n) -> vm.favorites.add(Favorite(f, n)) }
        vm.centerHz = 101_000_000; vm.vfoHz = 101_300_000
        DemoNative.setPeaks(floatArrayOf(0.125f, 48f, 24f, 0.354f, 40f, 22f, 0.625f, 62f, 26f, 0.79f, 44f, 22f, 0.94f, 36f, 18f))
        show(vm, Screen.FM, 5000)
        shot("01_fm")
    }

    @Test fun s02_aereo() {
        val vm = newVm()
        trxSetup(vm, Bank.AEREO to 1, Bank.AEREO to 3)
        chans(true, 24f)
        vm.centerHz = 118_850_000
        DemoNative.setPeaks(floatArrayOf(peakAt(vm, 118_650_000, 52f, 3f)[0], 52f, 3f, 0.86f, 30f, 2f, 0.18f, 22f, 2f))
        show(vm, Screen.TRX)
        shot("02_aereo")
    }

    @Test fun s03_pmr() {
        val vm = newVm()
        val t = vm.trx
        t.mem(Bank.PMR.ordinal)[2]?.let { t.mem(Bank.PMR.ordinal)[2] = it.copy(name = "PMR 3 SCI", toneType = TONE_CTCSS, toneVal = 885) }
        trxSetup(vm, Bank.PMR to 3, Bank.PMR to 1, dw = true)
        chans(true, 31f, ctcss = 88.5f, bCarrier = false)
        vm.centerHz = 446_206_250
        DemoNative.setPeaks(floatArrayOf(0.5f + (446_031_250 - 446_206_250) / 2.4e6f, 58f, 4f))
        show(vm, Screen.TRX)
        shot("03_pmr")
    }

    @Test fun s04_nautica() {
        val vm = newVm()
        trxSetup(vm, Bank.NAUTICA to 1, Bank.NAUTICA to 7)
        chans(true, 27f)
        vm.centerHz = 157_000_000
        DemoNative.setPeaks(floatArrayOf(0.5f + (156_800_000 - 157_000_000) / 2.4e6f, 50f, 5f, 0.5f + (156_600_000 - 157_000_000) / 2.4e6f, 30f, 5f))
        show(vm, Screen.TRX)
        shot("04_nautica")
    }

    @Test fun s05_cb() {
        val vm = newVm()
        trxSetup(vm, Bank.CB to 19, Bank.CB to 9)
        chans(true, 18f)
        vm.centerHz = 27_385_000
        DemoNative.setPeaks(floatArrayOf(0.5f + (27_185_000 - 27_385_000) / 2.4e6f, 40f, 3f, 0.5f + (27_205_000 - 27_385_000) / 2.4e6f, 24f, 3f))
        show(vm, Screen.TRX)
        shot("05_cb")
    }

    @Test fun s06_radioamatori() {
        val vm = newVm()
        val t = vm.trx
        t.sides[0].memMode = false; t.sides[0].vfoHz = 145_500_000; t.sides[0].vfoStep = 12_500
        t.sides[1].memMode = false; t.sides[1].vfoHz = 145_637_500; t.sides[1].vfoStep = 12_500
        t.dw = true; t.sel = 0
        chans(true, 22f, bCarrier = true, bSn = 9f)
        vm.centerHz = 145_568_750
        DemoNative.setPeaks(floatArrayOf(0.5f + (145_500_000 - 145_568_750) / 2.4e6f, 50f, 5f, 0.5f + (145_637_500 - 145_568_750) / 2.4e6f, 34f, 5f,
            0.5f + (144_800_000 - 145_568_750) / 2.4e6f, 30f, 6f))
        show(vm, Screen.TRX)
        setPrivate(t, "setStat", listOf(ChanStat(-48f, -22f, true, true, true), ChanStat(-70f, -9f, true, false, false)))
        t.scanHold = false
        run(200)
        shot("06_radioamatori")
    }

    @Test fun s07_memorie() {
        val vm = newVm()
        trxSetup(vm, Bank.AEREO to 1, null)
        chans(false, 0f)
        vm.centerHz = 118_850_000
        show(vm, Screen.TRX, 1500)
        compose.onNodeWithText("MEMORIE").performClick()
        run(600)
        compose.onAllNodesWithText("Aereo").onLast().performClick()
        run(800)
        shot("07_memorie")
    }

    @Test fun s08_spettro() {
        val vm = newVm()
        vm.peaksOn = true; vm.maxHoldOn = true
        vm.centerHz = 434_200_000; vm.vfoHz = 433_920_000
        DemoNative.setPeaks(floatArrayOf(0.383f, 55f, 3f, 0.30f, 38f, 2f, 0.62f, 46f, 4f, 0.75f, 30f, 3f, 0.86f, 40f, 6f, 0.15f, 28f, 2f))
        DemoNative.setStatus(floatArrayOf(-52f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, -1f, -1f, 0f, 0f, 0f, 0f, 0f))
        vm.addMarker(433_920_000); vm.addMarker(434_680_000)
        show(vm, Screen.SPECTRUM, 5000)
        shot("08_spettro")
    }

    private fun plane(icao: Int, cs: String, alt: Int, kt: Double, trk: Double, lat: Double, lon: Double, sq: String): Aircraft =
        Aircraft(icao).apply {
            callsign = cs; altFt = alt; speedKt = kt; track = trk; this.lat = lat; this.lon = lon; squawk = sq
            vrate = if (alt < 12000) 1800 else 0; msgs = 120 + icao % 300; lastSeen = System.currentTimeMillis(); posTime = lastSeen
            for (k in 10 downTo 1) trail.add(doubleArrayOf(lat - Math.cos(Math.toRadians(trk)) * k * 0.02, lon - Math.sin(Math.toRadians(trk)) * k * 0.03))
        }

    @Test fun s09_adsb() {
        val vm = newVm()
        val list = listOf(
            plane(0x4CA123, "RSD101", 35000, 465.0, 75.0, 45.62, 11.30, "2341"),
            plane(0x3C6542, "RSD202", 12400, 310.0, 220.0, 45.36, 10.80, "1000"),
            plane(0x40621D, "RSD303", 38000, 480.0, 300.0, 45.80, 10.55, "6612"),
            plane(0x4B1805, "RSD404", 5600, 190.0, 40.0, 45.47, 10.93, "7001"),
            plane(0x471F87, "RSD505", 24000, 400.0, 160.0, 45.15, 11.25, "5201"),
            plane(0x502CB2, "", 31000, 450.0, 130.0, 45.95, 11.65, "3311"))
        list.forEach { vm.dec.adsb.aircraft[it.icao] = it }
        setPrivate(vm.dec, "setAircraft", list.sortedBy { it_dec(it) })
        vm.dec.adsbRate = 186f
        show(vm, Screen.DECODER, 2500)
        compose.onNodeWithText("Elenco").performClick()
        run(500)
        compose.onAllNodesWithText("RSD101").onLast().performClick()
        run(1500)
        shot("09_adsb")
    }
    private fun it_dec(a: Aircraft) = it.radiosdr.dec.distKm(a.lat!!, a.lon!!, 45.4384, 10.9916)

    @Test fun s10_aprs() {
        val vm = newVm()
        val now = System.currentTimeMillis()
        val pk = listOf(
            Aprs.parseInfo(now - 5_000, "IZ3ABC-9", "APRS", listOf("WIDE1-1"), "!4527.10N/01102.30E>In auto verso Verona"),
            Aprs.parseInfo(now - 40_000, "IK3XYZ-13", "APRS", listOf("WIDE2-1"), "=4524.00N/01054.20E_Stazione meteo Villafranca"),
            Aprs.parseInfo(now - 90_000, "IR3DV", "APRS", emptyList(), "!4533.20N/01059.80E#Digipeater Monte Baldo"),
            Aprs.parseInfo(now - 150_000, "IW3QRS-7", "APRS", listOf("WIDE1-1", "WIDE2-1"), "!4520.50N/01112.40E[A piedi sul Garda"),
            Aprs.parseInfo(now - 300_000, "RS0ISS", "CQ", listOf("ARISS"), ">ARISS - International Space Station"))
        pk.forEach { vm.dec.aprsPackets.add(it); if (it.lat != null) vm.dec.aprsStations[it.label] = it }
        show(vm, Screen.DECODER, 1500)
        compose.onAllNodesWithText("APRS").onLast().performClick()
        run(800)
        compose.onNodeWithText("Elenco").performClick()
        run(500)
        compose.onAllNodesWithText("IZ3ABC-9").onLast().performClick()
        run(1200)
        shot("10_aprs")
    }

    @Test fun s11_sensori() {
        val vm = newVm()
        val now = System.currentTimeMillis()
        val raws = listOf(
            """{"model":"Toyota","type":"TPMS","id":"f1d3a2b5","status":128,"pressure_kPa":235.0,"temperature_C":22,"rssi":-8.1}""",
            """{"model":"Renault","type":"TPMS","id":"a0c4e1","flags":"7c","pressure_kPa":190.0,"temperature_C":25,"rssi":-11.4}""",
            """{"model":"Fineoffset-WH25","id":12,"temperature_C":21.5,"humidity":45,"pressure_hPa":1013.4,"battery_ok":1,"rssi":-6.2}""",
            """{"model":"Bresser-6in1","id":3421,"channel":0,"temperature_C":8.3,"humidity":81,"wind_avg_km_h":12.6,"wind_dir_deg":45,"rain_mm":0.4,"battery_ok":1,"rssi":-9.5}""",
            """{"model":"Nexus-TH","id":88,"channel":2,"temperature_C":4.1,"humidity":76,"battery_ok":1,"rssi":-14.0}""",
            """{"model":"Generic-Remote","id":4567,"cmd":12,"tristate":"ZZ0F","rssi":-12.0}""")
        raws.forEachIndexed { i, r -> val s = Rtl433.reading(JSONObject(r), r, i * 3, now - i * 20_000); vm.dec.sensors[s.key] = s }
        vm.dec.sensorEvents = 57
        show(vm, Screen.DECODER, 1500)
        compose.onNodeWithText("Sensori").performClick()
        run(1500)
        shot("11_sensori")
    }

    @Test fun s12_satelliti() {
        val vm = newVm()
        val app = ApplicationProvider.getApplicationContext<Application>()
        // orbita dimostrativa tipo ISS (TLE sintetico con epoca 30/11/2026)
        app.getSharedPreferences("tle", 0).edit()
            .putString("t25544", "ISS (ZARYA)\n1 25544U 98067A   26334.50000000  .00016717  00000-0  30000-3 0  9991\n2 25544  51.6400 120.0000 0005000  90.0000 270.0000 15.50000000 99991")
            .putLong("d25544", System.currentTimeMillis()).commit()
        show(vm, Screen.DECODER, 1500)
        compose.onNodeWithText("Satelliti").performClick()
        run(4000)
        shot("12_satelliti")
    }

    @Test fun s13_impostazioni() {
        val vm = newVm()
        vm.gains = intArrayOf(0, 9, 14, 27, 37, 77, 87, 125, 144, 157, 166, 197, 207, 229, 254, 280, 297, 328, 338, 364, 372, 386, 402, 421, 434, 439, 445, 480, 496)
        vm.autoGain = false; vm.gain = 402; vm.ppm = 1
        show(vm, Screen.SETTINGS, 1500)
        shot("13_impostazioni")
    }
}

@Suppress("unused") private val keepTrx: Class<*> = TrxModel::class.java
