package it.radiosdr.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.radiosdr.dec.Aprs
import it.radiosdr.dec.DecMode
import it.radiosdr.dec.Rtl433
import it.radiosdr.dec.SensorCat
import it.radiosdr.dec.SATELLITES
import it.radiosdr.dec.distKm
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Muted = Color(0xFF90A4AE)
private fun hhmmss(t: Long) = SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date(t))
private fun ago(t: Long): String { val s = (System.currentTimeMillis() - t) / 1000; return if (s < 60) "${s}s fa" else "${s / 60} min fa" }

@Composable
fun DecoderScreen(vm: RadioViewModel) {
    val dec = vm.dec
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { dec.loc.start() }
    LaunchedEffect(Unit) {
        if (dec.loc.hasPermission()) dec.loc.start()
        else perm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    Column(Modifier.fillMaxSize()) {
        ConnectionBar(vm)
        TabRow(tab) {
            listOf("ADS-B", "APRS", "Sensori", "Satelliti").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        (dec.message ?: vm.message?.takeIf { vm.conn == Conn.CONNECTED })?.let {
            Text(it, color = Color(0xFFFFAB91), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        }
        when (tab) {
            0 -> AdsbTab(vm)
            1 -> AprsTab(vm)
            2 -> SensorTab(vm)
            3 -> SatTab(vm)
        }
    }
}

@Composable
private fun StartRow(vm: RadioViewModel, m: DecMode, extra: @Composable () -> Unit = {}) {
    val dec = vm.dec
    val on = dec.mode == m
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            { if (on) dec.stop() else dec.start(m) }, enabled = vm.conn == Conn.CONNECTED,
            colors = if (on) ButtonDefaults.buttonColors(containerColor = Color(0xFFEF5350)) else ButtonDefaults.buttonColors()
        ) { Text(if (on) "Ferma" else "Avvia ${m.title}") }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) { extra() }
    }
}

enum class MapLayout(val title: String) { MAPPA("Mappa"), DIVISA("Mappa + elenco"), ELENCO("Elenco") }

private fun bearing(la1: Double, lo1: Double, la2: Double, lo2: Double): Double {
    val p1 = Math.toRadians(la1); val p2 = Math.toRadians(la2); val dl = Math.toRadians(lo2 - lo1)
    val y = Math.sin(dl) * Math.cos(p2); val x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl)
    return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360
}
private fun compass(deg: Double) = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[(((deg + 22.5) % 360) / 45).toInt()]

@Composable
private fun LayoutChips(layout: MapLayout, onLayout: (MapLayout) -> Unit, onCenter: () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MapLayout.entries.forEach { l -> FilterChip(layout == l, { onLayout(l) }, { Text(l.title) }) }
        TextButton(onCenter) { Text("Centra su di me") }
    }
}

@Composable
private fun DetailCard(title: String, onClose: () -> Unit, extra: @Composable () -> Unit = {}, lines: List<Pair<String, String>>) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF16314A))) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFE082), modifier = Modifier.weight(1f))
                extra()
                TextButton(onClose) { Text("Chiudi") }
            }
            // due colonne di coppie etichetta/valore
            lines.chunked(2).forEach { row ->
                Row {
                    row.forEach { (k, v) ->
                        Row(Modifier.weight(1f)) {
                            Text("$k ", fontSize = 12.sp, color = Muted)
                            Text(v, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AdsbTab(vm: RadioViewModel) {
    val dec = vm.dec
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var layout by rememberSaveable { mutableStateOf(MapLayout.DIVISA) }
    var sel by rememberSaveable { mutableStateOf<Int?>(null) }
    var centerReq by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf(doubleArrayOf(dec.loc.lat, dec.loc.lon)) }
    val selA = sel?.let { id -> dec.aircraft.firstOrNull { it.icao == id } }
    Column(Modifier.fillMaxSize()) {
        StartRow(vm, DecMode.ADSB) {
            Text("${dec.aircraft.size} aerei · ${String.format(Locale.ITALY, "%.0f", dec.adsbRate)} msg/s", fontSize = 13.sp)
            Text(if (dec.loc.fromGps) "Posizione: GPS" else "Posizione: Verona (predefinita)", fontSize = 11.sp, color = Muted)
        }
        LayoutChips(layout, { layout = it }) { target = doubleArrayOf(dec.loc.lat, dec.loc.lon); centerReq++ }
        if (selA != null) {
            val la = selA.lat; val lo = selA.lon
            val dist = if (la != null && lo != null) distKm(la, lo, dec.loc.lat, dec.loc.lon) else null
            val brg = if (la != null && lo != null) bearing(dec.loc.lat, dec.loc.lon, la, lo) else null
            DetailCard(
                selA.callsign.ifEmpty { selA.icaoHex }, { sel = null },
                extra = {
                    TextButton({
                        try {
                            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://globe.adsbexchange.com/?icao=${selA.icaoHex.lowercase()}")))
                        } catch (_: Exception) {}
                    }) { Text("Info volo") }
                },
                lines = listOf(
                    "Quota" to (selA.altFt?.let { String.format(Locale.ITALY, "%,d m (%,d ft)", (it * 0.3048).toInt(), it) } ?: "—"),
                    "Velocità" to (selA.speedKt?.let { String.format(Locale.ITALY, "%.0f km/h (%.0f kt)", it * 1.852, it) } ?: "—"),
                    "Rotta" to (selA.track?.let { String.format(Locale.ITALY, "%.0f° %s", it, compass(it)) } ?: "—"),
                    "Variometro" to (selA.vrate?.let { (if (it > 0) "sale " else if (it < 0) "scende " else "livellato ") + String.format(Locale.ITALY, "%.1f m/s", it * 0.00508) } ?: "—"),
                    "Distanza" to (dist?.let { String.format(Locale.ITALY, "%.0f km verso %s", it, compass(brg!!)) } ?: "posizione n.d."),
                    "Squawk" to (selA.squawk ?: "—"),
                    "ICAO" to selA.icaoHex,
                    "Messaggi" to "${selA.msgs} · ${ago(selA.lastSeen)}",
                )
            )
        }
        val items = dec.aircraft.filter { it.lat != null }.map {
            MapItem(it.icao.toString(), it.lat!!, it.lon!!, it.callsign.ifEmpty { it.icaoHex },
                listOfNotNull(it.altFt?.let { a -> "FL" + "${a / 100}".padStart(3, '0') }, it.speedKt?.let { s -> "${s.toInt()} kt" }).joinToString(" "),
                it.track, 0, if (it.icao == sel) it.trail else it.trail.takeLast(30), selected = it.icao == sel)
        } + MapItem("rx", dec.loc.lat, dec.loc.lon, "", kind = 2)
        if (layout != MapLayout.ELENCO) {
            OsmMap(items, dec.loc.lat, dec.loc.lon, 8.0, dec.aircraft.hashCode() + dec.locVersion + (sel ?: 0),
                Modifier.fillMaxWidth().weight(if (layout == MapLayout.MAPPA) 1f else 0.45f),
                onSelect = { id -> sel = id.toIntOrNull() }, centerReq = centerReq, targetLat = target[0], targetLon = target[1])
        }
        if (layout != MapLayout.MAPPA) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                listOf("Volo" to 1.2f, "Quota" to 1f, "Vel." to 0.8f, "Dist." to 0.9f, "Visto" to 0.9f).forEach { (t, w) ->
                    Text(t, fontSize = 12.sp, color = Muted, modifier = Modifier.weight(w))
                }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(if (layout == MapLayout.ELENCO) 1f else 0.55f)) {
                items(dec.aircraft, key = { it.icao }) { a ->
                    Row(Modifier.fillMaxWidth()
                        .background(if (a.icao == sel) Color(0xFF16314A) else Color.Transparent)
                        .clickable {
                            sel = a.icao
                            if (a.lat != null) { target = doubleArrayOf(a.lat!!, a.lon!!); centerReq++ }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Column(Modifier.weight(1.2f)) {
                            Text(a.callsign.ifEmpty { "—" }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(a.icaoHex + (a.squawk?.let { " · $it" } ?: ""), fontSize = 11.sp, color = Muted, fontFamily = FontFamily.Monospace)
                        }
                        Text(a.altFt?.let { String.format(Locale.ITALY, "%,d m", (it * 0.3048).toInt()) } ?: "—", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(a.speedKt?.let { "${(it * 1.852).toInt()} km/h" } ?: "—", fontSize = 13.sp, modifier = Modifier.weight(0.8f))
                        val d = if (a.lat != null) distKm(a.lat!!, a.lon!!, dec.loc.lat, dec.loc.lon) else null
                        Text(d?.let { "${it.toInt()} km" } ?: "—", fontSize = 13.sp, modifier = Modifier.weight(0.9f))
                        Text(ago(a.lastSeen), fontSize = 12.sp, color = Muted, modifier = Modifier.weight(0.9f))
                    }
                    HorizontalDivider(color = Color(0xFF1E2A36))
                }
            }
        }
    }
}

@Composable
private fun AprsTab(vm: RadioViewModel) {
    val dec = vm.dec
    var layout by rememberSaveable { mutableStateOf(MapLayout.DIVISA) }
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    var centerReq by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf(doubleArrayOf(dec.loc.lat, dec.loc.lon)) }
    Column(Modifier.fillMaxSize()) {
        StartRow(vm, DecMode.APRS) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(dec.aprsFreq == 144_800_000L, { dec.setAprsFrequency(144_800_000L) }, { Text("144,800 Europa") })
                FilterChip(kotlin.math.abs(dec.aprsFreq - 145_825_000L) < 20_000, { dec.setAprsFrequency(145_825_000L) }, { Text("145,825 ISS") })
            }
            Text("${dec.aprsPackets.size} pacchetti · ${dec.aprsStations.size} stazioni", fontSize = 12.sp, color = Muted)
        }
        LayoutChips(layout, { layout = it }) { target = doubleArrayOf(dec.loc.lat, dec.loc.lon); centerReq++ }
        val selP = sel?.let { dec.aprsStations[it] ?: dec.aprsPackets.firstOrNull { p -> p.label == it } }
        if (selP != null) {
            val lines = mutableListOf<Pair<String, String>>()
            lines += "Tipo" to selP.type
            lines += "Ricevuto" to hhmmss(selP.time)
            if (selP.lat != null) {
                lines += "Posizione" to Aprs.fmtPos(selP.lat, selP.lon!!)
                val d = distKm(selP.lat, selP.lon, dec.loc.lat, dec.loc.lon)
                lines += "Distanza" to String.format(Locale.ITALY, "%.1f km verso %s", d, compass(bearing(dec.loc.lat, dec.loc.lon, selP.lat, selP.lon)))
            }
            selP.speedKmh?.let { lines += "Velocità" to "${it.toInt()} km/h" }
            selP.course?.let { lines += "Direzione" to "$it°" }
            if (selP.path.isNotEmpty()) lines += "Percorso" to selP.path.joinToString(",")
            if (selP.comment.isNotBlank()) lines += "Commento" to selP.comment
            DetailCard(selP.label, { sel = null }, lines = lines)
        }
        if (layout != MapLayout.ELENCO) {
            val items = dec.aprsStations.values.map {
                MapItem(it.label, it.lat!!, it.lon!!, it.label, it.comment.take(20), kind = 1, selected = it.label == sel)
            } + MapItem("rx", dec.loc.lat, dec.loc.lon, "", kind = 2)
            OsmMap(items, dec.loc.lat, dec.loc.lon, 9.0, dec.aprsPackets.size + dec.locVersion + (sel?.hashCode() ?: 0),
                Modifier.fillMaxWidth().weight(if (layout == MapLayout.MAPPA) 1f else 0.45f),
                onSelect = { sel = it }, centerReq = centerReq, targetLat = target[0], targetLon = target[1])
        }
        if (layout != MapLayout.MAPPA) {
            Row(Modifier.padding(horizontal = 10.dp)) {
                Text("Ultimi pacchetti · tocca per i dettagli", fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                TextButton({ dec.clearAprs() }) { Text("Svuota") }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(if (layout == MapLayout.ELENCO) 1f else 0.55f)) {
                items(dec.aprsPackets) { p ->
                    Column(Modifier.fillMaxWidth()
                        .background(if (p.label == sel) Color(0xFF16314A) else Color.Transparent)
                        .clickable { sel = p.label; if (p.lat != null) { target = doubleArrayOf(p.lat, p.lon!!); centerReq++ } }
                        .padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Row {
                            Text(p.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF4FC3F7))
                            Text("  ${p.type}  ${hhmmss(p.time)}", fontSize = 12.sp, color = Muted, modifier = Modifier.align(Alignment.CenterVertically))
                        }
                        if (p.lat != null) Text(
                            Aprs.fmtPos(p.lat, p.lon!!) + "  ·  ${distKm(p.lat, p.lon, dec.loc.lat, dec.loc.lon).toInt()} km" +
                                (p.speedKmh?.let { "  ·  ${it.toInt()} km/h" } ?: ""), fontSize = 12.sp)
                        if (p.comment.isNotBlank()) Text(p.comment, fontSize = 12.sp, maxLines = 2)
                        Text(p.text, fontSize = 10.sp, color = Color(0xFF607D8B), fontFamily = FontFamily.Monospace, maxLines = 2)
                    }
                    HorizontalDivider(color = Color(0xFF1E2A36))
                }
            }
        }
    }
}

@Composable
private fun SensorTab(vm: RadioViewModel) {
    val dec = vm.dec
    var raw by remember { mutableStateOf<String?>(null) }
    StartRow(vm, DecMode.SENSORI) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(433_920_000L to "433,92", 868_300_000L to "868,3", 868_000_000L to "868,0", 315_000_000L to "315").forEach { (f, l) ->
                FilterChip(dec.sensorFreq == f, { dec.setSensorFrequency(f) }, { Text(l) })
            }
        }
        Text("${dec.sensors.size} dispositivi · ${dec.sensorEvents} letture · decoder rtl_433", fontSize = 12.sp, color = Muted)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val all = dec.sensors.values
        FilterChip(dec.sensorFilter == null, { dec.sensorFilter = null }, { Text("Tutti ${all.size}") })
        SensorCat.entries.forEach { c ->
            FilterChip(dec.sensorFilter == c, { dec.sensorFilter = c }, { Text("${c.title} ${all.count { it.cat == c }}") })
        }
        TextButton({ dec.clearSensors() }) { Text("Svuota") }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Decoder aggiuntivi", fontSize = 14.sp)
            Text("Jansite TY02S e Jeep (TPMS), ELV WS 2000 (meteo): possibili falsi positivi", fontSize = 11.sp, color = Muted)
        }
        Switch(dec.sensorExtra, { dec.updateSensorExtra(it) })
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(dec.sensors.values.filter { dec.sensorFilter == null || it.cat == dec.sensorFilter }.sortedByDescending { it.time }, key = { it.key }) { s ->
            Card(Modifier.fillMaxWidth().clickable { raw = s.raw }, colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2A36))) {
                Column(Modifier.padding(10.dp)) {
                    Row {
                        if (s.cat != SensorCat.ALTRO) {
                            Badge(s.cat.title, true, if (s.cat == SensorCat.TPMS) Color(0xFFFFB300) else Color(0xFF4FC3F7))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(s.model, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text("${ago(s.time)} · ×${s.count}", fontSize = 11.sp, color = Muted)
                    }
                    Text(listOfNotNull(s.id.takeIf { it.isNotEmpty() }?.let { "ID $it" }, s.channel.takeIf { it.isNotEmpty() }?.let { "canale $it" }).joinToString(" · "),
                        fontSize = 12.sp, color = Muted)
                    Text(s.fields.entries.joinToString("   ") { (k, v) -> "${Rtl433.LABELS[k] ?: k}: ${Rtl433.format(k, v)}" }, fontSize = 13.sp)
                }
            }
        }
    }
    raw?.let { r -> androidx.compose.material3.AlertDialog(onDismissRequest = { raw = null }, confirmButton = { TextButton({ raw = null }) { Text("Chiudi") } },
        title = { Text("Dati grezzi (JSON)") }, text = { Text(r, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }) }
}

@Composable
private fun SatTab(vm: RadioViewModel) {
    val dec = vm.dec
    LaunchedEffect(dec.satIndex, dec.locVersion) { dec.loadPasses() }
    LaunchedEffect(dec.satIndex) { while (true) { dec.updateSatNow(); delay(1000) } }
    val s = SATELLITES[dec.satIndex]
    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SATELLITES.forEachIndexed { i, x -> FilterChip(dec.satIndex == i, { dec.satIndex = i }, { Text(x.name) }) }
        }
        Text(s.note, fontSize = 12.sp, color = Muted)
        dec.satNow?.let { n ->
            val vis = n[1] > 0
            Text(
                String.format(Locale.ITALY, "Ora: azimut %.0f°, elevazione %.0f°, distanza %.0f km", n[0], n[1], n[2]),
                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (vis) Color(0xFF66BB6A) else Color.White
            )
            Text(if (vis) "In vista! Doppler sulla prima frequenza: ${String.format(Locale.ITALY, "%+.1f kHz", (n[3] - s.downlinks.first().second) / 1000)}"
                 else "Sotto l'orizzonte", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(6.dp))
        s.downlinks.forEachIndexed { i, (label, f) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$label · ${fmtMHz(f, 3)} MHz", modifier = Modifier.weight(1f))
                OutlinedButton({ dec.listen(i) }, enabled = vm.conn == Conn.CONNECTED) { Text("Ascolta") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Correzione Doppler automatica" + if (dec.doppler && dec.dopplerHz != 0L) String.format(Locale.ITALY, " (%+.1f kHz)", dec.dopplerHz / 1000.0) else "",
                modifier = Modifier.weight(1f), fontSize = 14.sp)
            Switch(dec.doppler, { dec.toggleDoppler() })
        }
        dec.satMsg?.let { Text(it, color = Color(0xFFFFAB91), fontSize = 12.sp) }
        Text("Prossimi passaggi (48 ore) su ${if (dec.loc.fromGps) "posizione GPS" else "Verona"}", fontSize = 13.sp, color = Muted,
            modifier = Modifier.padding(top = 6.dp))
        val df = SimpleDateFormat("EEE d MMM HH:mm", Locale.ITALY)
        val tf = SimpleDateFormat("HH:mm", Locale.ITALY)
        LazyColumn {
            items(dec.passes) { p ->
                val good = p.maxEl >= 30
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${df.format(p.startTime)} → ${tf.format(p.endTime)}", fontSize = 15.sp, fontWeight = if (good) FontWeight.Bold else FontWeight.Normal)
                        Text("da ${p.aosAzimuth}° a ${p.losAzimuth}° · ${(p.endTime.time - p.startTime.time) / 60000} min", fontSize = 12.sp, color = Muted)
                    }
                    Text(String.format(Locale.ITALY, "%.0f°", p.maxEl), fontSize = 18.sp,
                        color = if (good) Color(0xFF66BB6A) else if (p.maxEl >= 15) Color(0xFFFFCA28) else Muted)
                }
                HorizontalDivider(color = Color(0xFF1E2A36))
            }
        }
    }
}
