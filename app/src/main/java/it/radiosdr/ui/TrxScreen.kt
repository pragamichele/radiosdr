package it.radiosdr.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.radiosdr.trx.BANDS
import it.radiosdr.trx.Bank
import it.radiosdr.trx.MOD_AM
import it.radiosdr.trx.MOD_NFM
import it.radiosdr.trx.modeName
import it.radiosdr.trx.stepName
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import it.radiosdr.trx.Eff
import it.radiosdr.trx.Memory
import it.radiosdr.trx.TONE_CTCSS
import it.radiosdr.trx.TONE_DCS
import it.radiosdr.trx.TONE_NONE
import it.radiosdr.trx.Tones
import it.radiosdr.trx.TrxModel
import java.util.Locale

private val Lcd = Color(0xFF0E2A1E)
private val LcdText = Color(0xFFB9F6CA)

fun fmtTrx(hz: Long): String = when {
    hz % 5000L == 0L -> fmtMHz(hz, 3)
    hz % 50L == 0L -> fmtMHz(hz, 4)
    else -> fmtMHz(hz, 5)
}

@Composable
private fun SideDisplay(trx: TrxModel, i: Int) {
    val e = trx.displayEff(i)
    val st = trx.stat[i]
    val sel = trx.sel == i
    val inUse = i == 0 || trx.dw
    val alpha = if (inUse) 1f else 0.45f
    Surface(
        color = Lcd, shape = RoundedCornerShape(12.dp),
        border = if (sel) BorderStroke(2.dp, Color(0xFFFFC107)) else null,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp).clickable { trx.select(i) }
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(34.dp)) {
                Text(if (i == 0) "A" else "B", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = LcdText.copy(alpha = alpha))
                Box(Modifier.size(12.dp).clip(CircleShape).background(
                    if (st.open && inUse) Color(0xFF00E676) else if (st.carrier && inUse) Color(0xFFFFC107) else Color(0xFF1B3B2C)))
                if (st.active && inUse) Text("RX", fontSize = 11.sp, color = Color(0xFF00E676), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                val tags = buildList {
                    add(if (e.ch > 0) (trx.banks.getOrNull(e.bank)?.bank?.title?.uppercase() ?: "") + String.format(Locale.ROOT, " CH-%03d", e.ch) else "VFO")
                    add(modeName(e.mode) + if (e.mode == MOD_NFM) (if (e.step >= 25_000) " W" else " N") else "")
                    add("SQL ${if (trx.monitor && i == 0) "M" else e.sql}")
                    if (e.mode == MOD_NFM) Tones.label(e.tt, e.tv).takeIf { it.isNotEmpty() }?.let { add(it) }
                    if (i == 0 && trx.override != null) add("PRI")
                    if (i == 0 && trx.scanning && trx.sel == 0) add(if (trx.scanHold) "SCAN ‖" else "SCAN")
                    if (i == 1 && trx.scanning && trx.sel == 1) add("SCAN")
                }
                Text(tags.joinToString("  "), fontSize = 12.sp, color = LcdText.copy(alpha = 0.8f * alpha), maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(fmtTrx(e.hz), fontSize = 38.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                        color = LcdText.copy(alpha = alpha), maxLines = 1)
                    if (e.name.isNotEmpty()) Text("  " + e.name, fontSize = 18.sp, color = LcdText.copy(alpha = alpha),
                        modifier = Modifier.padding(bottom = 6.dp), maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // S-meter: livello sul fondo di rumore dello spettro
                    val snr = (st.level - (trx.floorRef() + 5)).coerceIn(0f, 60f)
                    Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF1B3B2C))) {
                        Box(Modifier.fillMaxWidth(snr / 60f).height(7.dp).background(LcdText.copy(alpha = alpha)))
                    }
                    val rx = when {
                        !inUse -> ""
                        st.dcs >= 0 -> "DCS " + Tones.dcsLabel(st.dcs) + if (st.dcs and 0x1000 != 0) "I" else "N"
                        st.ctcss > 0 -> "CT " + String.format(Locale.ITALY, "%.1f", st.ctcss)
                        else -> ""
                    }
                    // rapporto segnale/rumore misurato nel canale: aiuta a capire se il segnale c'è
                    val sn = -st.noise
                    Text(if (inUse) String.format(Locale.ITALY, "  S/N %.0f dB", sn) else "", fontSize = 11.sp,
                        color = if (sn > 10) Color(0xFF00E676) else LcdText.copy(alpha = alpha), modifier = Modifier.width(78.dp), maxLines = 1)
                    Text(rx, fontSize = 11.sp, color = LcdText.copy(alpha = alpha), modifier = Modifier.width(96.dp), maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun TrxScreen(vm: RadioViewModel) {
    val trx = vm.trx
    LaunchedEffect(vm.conn) { vm.dec.stop(); trx.activate() }
    var freqDialog by remember { mutableStateOf(false) }
    var toneDialog by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var memList by remember { mutableStateOf(false) }
    var stepDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ConnectionBar(vm)
        vm.message?.takeIf { vm.conn == Conn.CONNECTED }?.let {
            Text(it, color = Color(0xFFFFAB91), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp).clickable { vm.message = null })
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val s = trx.sides[trx.sel]
            Bank.entries.forEachIndexed { i, b ->
                FilterChip(s.memMode && s.bank == i, { trx.selectBank(i) }, { Text(b.title) })
            }
            Text("VFO:", modifier = Modifier.align(Alignment.CenterVertically).padding(start = 6.dp), color = Color(0xFF90A4AE))
            BANDS.forEachIndexed { i, b ->
                FilterChip(!s.memMode && trx.bandOf(s.vfoHz) == i, { trx.setBand(i) }, { Text(b.name) })
            }
        }
        SideDisplay(trx, 0)
        SideDisplay(trx, 1)
        if (trx.dwBlocked) Text("Doppio ascolto: A e B devono stare entro ${String.format(Locale.ITALY, "%.1f", (vm.sampleRate - 170_000) / 1e6)} MHz",
            color = Color(0xFFFFAB91), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        if (trx.priRx) Text("Ricezione sul canale prioritario", color = Color(0xFF00E676), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        Spacer(Modifier.height(4.dp))
        SpectrumWaterfall(vm, vm.fmView, 100.dp, 60.dp, vfoBw = trx.displayEff(0).step, snapHz = trx.displayEff(0).step, showMarkers = false)
        Spacer(Modifier.height(8.dp))
        val on = vm.conn == Conn.CONNECTED
        Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = SpaceRow) {
                BigButton("▲", Modifier.weight(1f), fontSize = 26) { trx.step(1) }
                BigButton("▼", Modifier.weight(1f), fontSize = 26) { trx.step(-1) }
                BigButton("A/B", Modifier.weight(1f)) { trx.swapSide() }
                BigButton(if (trx.sides[trx.sel].memMode) "MR" else "VFO", Modifier.weight(1f), highlight = trx.sides[trx.sel].memMode) { trx.toggleMode() }
            }
            Row(horizontalArrangement = SpaceRow) {
                BigButton("SCAN", Modifier.weight(1f), on, highlight = trx.scanning) { trx.toggleScan() }
                BigButton("DW", Modifier.weight(1f), highlight = trx.dw) { trx.toggleDw() }
                BigButton("PRI", Modifier.weight(1f), highlight = trx.priOn) { trx.togglePri() }
                BigButton(if (trx.sides[trx.sel].memMode) "BANCO" else "BANDA", Modifier.weight(1f), fontSize = 17) { trx.nextBandOrBank() }
            }
            Row(horizontalArrangement = SpaceRow) {
                BigButton("SQL−", Modifier.weight(1f), fontSize = 18) { trx.changeSql(-1) }
                BigButton("SQL+", Modifier.weight(1f), fontSize = 18) { trx.changeSql(1) }
                BigButton("TONO", Modifier.weight(1f), fontSize = 18) { toneDialog = true }
                BigButton("MONI", Modifier.weight(1f), fontSize = 18, highlight = trx.monitor) { trx.toggleMonitor() }
            }
            Row(horizontalArrangement = SpaceRow) {
                BigButton("FREQ", Modifier.weight(1f), fontSize = 18) { freqDialog = true }
                BigButton("PASSO", Modifier.weight(1f), fontSize = 18) { stepDialog = true }
                BigButton("SALVA", Modifier.weight(1f), fontSize = 18) { saveDialog = true }
                BigButton("MEMORIE", Modifier.weight(1f), fontSize = 15) { memList = true }
            }
            RecButtons(vm)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, null)
                Slider(vm.volume, { vm.updateVolume(it) }, Modifier.padding(start = 8.dp), valueRange = 0f..1.5f)
            }
            val b = trx.bandOf(trx.displayEff(trx.sel).hz)
            Text(
                "Lato ${if (trx.sel == 0) "A" else "B"} selezionato" + (if (b >= 0) " · banda ${BANDS[b].name}" else "") +
                    (if (trx.priCh > 0) " · prioritario ${trx.banks[trx.priBank].bank.title} CH-${trx.priCh}" else ""),
                fontSize = 12.sp, color = Color(0xFF90A4AE)
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (freqDialog) FreqDialog("Frequenza VFO ${if (trx.sel == 0) "A" else "B"}", trx.displayEff(trx.sel).hz, { freqDialog = false }) {
        trx.setVfoFreq(it); freqDialog = false
    }
    if (toneDialog) {
        val e = trx.eff(trx.sel)
        ToneDialog(e.tt, e.tv, { toneDialog = false }) { t, v -> trx.setTone(t, v); toneDialog = false }
    }
    if (stepDialog) {
        val e = trx.eff(trx.sel)
        StepModeDialog(e.step, e.mode, { stepDialog = false }) { st, md -> trx.setStepMode(st, md); stepDialog = false }
    }
    if (saveDialog) SaveDialog(trx, { saveDialog = false })
    if (memList) MemoryListDialog(vm, trx) { memList = false }
}

val STEP_OPTIONS = listOf(8333, 10_000, 12_500, 25_000)

@Composable
fun StepModeDialog(st0: Int, md0: Int, onDismiss: () -> Unit, onOk: (Int, Int) -> Unit) {
    var st by remember { mutableIntStateOf(st0) }
    var md by remember { mutableIntStateOf(md0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modulazione e passo") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(md == MOD_NFM, { md = MOD_NFM }, { Text("NFM") })
                    FilterChip(md == MOD_AM, { md = MOD_AM }, { Text("AM") })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    STEP_OPTIONS.forEach { v -> FilterChip(st == v, { st = v }, { Text(stepName(v), fontSize = 12.sp) }) }
                }
                Spacer(Modifier.height(6.dp))
                Text("NFM: 12,5 kHz = filtro stretto, 25 kHz = largo. AM: 8,33 kHz = filtro stretto (aereo), altrimenti ±4,7 kHz.",
                    fontSize = 12.sp, color = Color(0xFF90A4AE))
            }
        },
        confirmButton = { TextButton({ onOk(st, md) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } }
    )
}

@Composable
fun ToneDialog(tt0: Int, tv0: Int, onDismiss: () -> Unit, onOk: (Int, Int) -> Unit) {
    var tt by remember { mutableIntStateOf(tt0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tono di squelch (ricezione)") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(tt == TONE_NONE, { tt = TONE_NONE }, { Text("Nessuno") })
                    FilterChip(tt == TONE_CTCSS, { tt = TONE_CTCSS }, { Text("CTCSS") })
                    FilterChip(tt == TONE_DCS, { tt = TONE_DCS }, { Text("DCS") })
                }
                Spacer(Modifier.height(8.dp))
                when (tt) {
                    TONE_CTCSS -> LazyVerticalGrid(GridCells.Fixed(4), Modifier.heightIn(max = 360.dp)) {
                        items(Tones.CTCSS) { v ->
                            val s = tt0 == TONE_CTCSS && tv0 == v
                            TextButton({ onOk(TONE_CTCSS, v) }) {
                                Text(Tones.ctcssLabel(v), fontWeight = if (s) FontWeight.Bold else FontWeight.Normal,
                                    color = if (s) Color(0xFFFFC107) else Color.Unspecified)
                            }
                        }
                    }
                    TONE_DCS -> LazyVerticalGrid(GridCells.Fixed(4), Modifier.heightIn(max = 360.dp)) {
                        items(Tones.DCS) { v ->
                            val s = tt0 == TONE_DCS && tv0 == v
                            TextButton({ onOk(TONE_DCS, v) }) {
                                Text(Tones.dcsLabel(v), fontWeight = if (s) FontWeight.Bold else FontWeight.Normal,
                                    color = if (s) Color(0xFFFFC107) else Color.Unspecified)
                            }
                        }
                    }
                    else -> Text("Lo squelch si apre con qualsiasi segnale.")
                }
                if (tt == TONE_DCS) Text("DCS: vengono accettate entrambe le polarità (N e I).", fontSize = 12.sp, color = Color(0xFF90A4AE))
            }
        },
        confirmButton = { if (tt == TONE_NONE) TextButton({ onOk(TONE_NONE, tv0) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } }
    )
}

@Composable
private fun SaveDialog(trx: TrxModel, onDismiss: () -> Unit) {
    val s0 = trx.sides[trx.sel]
    var bank by remember { mutableIntStateOf(if (s0.memMode) s0.bank else 0) }
    var chText by remember { mutableStateOf(trx.firstFree(bank).toString()) }
    var name by remember { mutableStateOf("") }
    val size = trx.banks[bank].bank.size
    val ch = chText.toIntOrNull()
    val ok = ch != null && ch in 1..size
    val existing = if (ok) trx.mem(bank).getOrNull(ch!! - 1) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salva in memoria") },
        text = {
            Column {
                val e = trx.eff(trx.sel)
                Text("${fmtTrx(e.hz)} MHz · ${modeName(e.mode)} · ${stepName(e.step)}")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Bank.entries.forEachIndexed { i, b -> FilterChip(bank == i, { bank = i; chText = trx.firstFree(i).toString() }, { Text(b.title) }) }
                }
                OutlinedTextField(chText, { chText = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("Canale (1-$size)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(name, { name = it.take(12).uppercase() }, label = { Text("Nome (max 12)") }, singleLine = true)
                if (existing != null) Text("Sovrascrive: ${existing.name} ${fmtTrx(existing.hz)}", color = Color(0xFFFFAB91), fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton({ if (ok) { trx.saveCurrent(bank, ch!!, name); onDismiss() } }, enabled = ok) { Text("Salva") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } }
    )
}

@Composable
private fun MemoryListDialog(vm: RadioViewModel, trx: TrxModel, onDismiss: () -> Unit) {
    val s0 = trx.sides[trx.sel]
    var bank by remember { mutableIntStateOf(if (s0.memMode) s0.bank else 0) }
    var edit by remember { mutableStateOf<Memory?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().readText()
            val n = trx.importCsv(bank, text)
            vm.message = "Importate $n memorie nel banco ${trx.banks[bank].bank.title}."
        } catch (e: Exception) { vm.message = "Importazione non riuscita: ${e.message}" }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(trx.exportCsv(bank).toByteArray()) }
            vm.message = "Memorie esportate."
        } catch (e: Exception) { vm.message = "Esportazione non riuscita: ${e.message}" }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF101418)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Memorie", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    TextButton(onDismiss) { Text("Chiudi") }
                }
                ScrollableTabRow(bank, edgePadding = 8.dp) {
                    Bank.entries.forEachIndexed { i, b -> Tab(bank == i, { bank = i }, text = { Text(b.title) }) }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                    TextButton({ importer.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }) { Text("Importa CSV") }
                    TextButton({ exporter.launch("radiosdr_${trx.banks[bank].bank.key}.csv") }) { Text("Esporta CSV") }
                    TextButton({ confirmReset = true }) { Text("Ripristina preset") }
                }
                vm.message?.let { Text(it, fontSize = 12.sp, color = Color(0xFFFFAB91), modifier = Modifier.padding(horizontal = 16.dp)) }
                Text("Tocca per selezionare sul lato ${if (trx.sel == 0) "A" else "B"} · matita per modificare · CSV compatibile CHIRP",
                    fontSize = 12.sp, color = Color(0xFF90A4AE), modifier = Modifier.padding(horizontal = 16.dp))
                val mem = trx.mem(bank)
                LazyColumn(Modifier.fillMaxSize()) {
                    items((1..trx.banks[bank].bank.size).toList()) { ch ->
                        val m = mem.getOrNull(ch - 1)
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = m != null) { trx.selectMemory(bank, ch); onDismiss() }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(String.format(Locale.ROOT, "%03d", ch), fontFamily = FontFamily.Monospace, color = Color(0xFF90A4AE), modifier = Modifier.width(44.dp))
                            if (m != null) {
                                Column(Modifier.weight(1f)) {
                                    Text("${m.name.ifEmpty { "—" }}   ${fmtTrx(m.hz)}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        listOfNotNull(modeName(m.mode), stepName(m.step), "SQL ${m.sql}",
                                            if (m.mode == MOD_NFM) Tones.label(m.toneType, m.toneVal).ifEmpty { null } else null,
                                            if (!m.scan) "esclusa scan" else null,
                                            if (trx.priCh == ch && trx.priBank == bank) "PRIORITARIO" else null).joinToString(" · "),
                                        fontSize = 12.sp, color = Color(0xFF90A4AE)
                                    )
                                }
                            } else Text("vuota", color = Color(0xFF546E7A), modifier = Modifier.weight(1f))
                            IconButton({
                                val e = trx.eff(trx.sel)
                                edit = m ?: Memory(ch, "", e.hz, e.step, e.sql, mode = e.mode)
                            }) { Icon(Icons.Filled.Edit, "Modifica") }
                        }
                    }
                }
            }
        }
    }
    edit?.let { m -> EditMemoryDialog(trx, bank, m) { edit = null } }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Ripristinare i preset di ${trx.banks[bank].bank.title}?") },
        text = { Text("Le modifiche a questo banco andranno perse.") },
        confirmButton = { TextButton({ trx.resetPresets(bank); confirmReset = false }) { Text("Ripristina") } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Annulla") } }
    )
}

@Composable
private fun EditMemoryDialog(trx: TrxModel, bank: Int, m0: Memory, onDismiss: () -> Unit) {
    var mode by remember { mutableIntStateOf(m0.mode) }
    var name by remember { mutableStateOf(m0.name) }
    var freq by remember { mutableStateOf(fmtMHz(m0.hz, 5)) }
    var step by remember { mutableIntStateOf(m0.step) }
    var sql by remember { mutableFloatStateOf(m0.sql.toFloat()) }
    var tt by remember { mutableIntStateOf(m0.toneType) }
    var tv by remember { mutableIntStateOf(m0.toneVal) }
    var scan by remember { mutableStateOf(m0.scan) }
    var pri by remember { mutableStateOf(trx.priCh == m0.ch && trx.priBank == bank) }
    var toneDlg by remember { mutableStateOf(false) }
    val hz = freq.trim().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 1e6) }
    val valid = hz != null && hz in 24_000_000L..1_766_000_000L
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${trx.banks[bank].bank.title} – canale ${m0.ch}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it.take(12).uppercase() }, label = { Text("Nome") }, singleLine = true)
                OutlinedTextField(freq, { freq = it }, label = { Text("Frequenza MHz") }, singleLine = true, isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Modulazione")
                    FilterChip(mode == MOD_NFM, { mode = MOD_NFM }, { Text("NFM") })
                    FilterChip(mode == MOD_AM, { mode = MOD_AM }, { Text("AM") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    STEP_OPTIONS.forEach { v -> FilterChip(step == v, { step = v }, { Text(stepName(v), fontSize = 12.sp) }) }
                }
                Text("Squelch: ${sql.toInt()}")
                Slider(sql, { sql = it }, valueRange = 0f..9f, steps = 8)
                if (mode == MOD_NFM) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tono: " + Tones.label(tt, tv).ifEmpty { "nessuno" }, modifier = Modifier.weight(1f))
                    OutlinedButton({ toneDlg = true }) { Text("Cambia") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Includi in scansione", Modifier.weight(1f)); Switch(scan, { scan = it }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Canale prioritario", Modifier.weight(1f)); Switch(pri, { pri = it }) }
                if (trx.mem(bank).getOrNull(m0.ch - 1) != null)
                    TextButton({ trx.deleteMemory(bank, m0.ch); onDismiss() }) { Text("Elimina canale", color = Color(0xFFEF5350)) }
            }
        },
        confirmButton = {
            TextButton({
                trx.updateMemory(bank, Memory(m0.ch, name, hz!!, step, sql.toInt(), tt, tv, scan, mode))
                if (pri) trx.setPriority(bank, m0.ch) else if (trx.priCh == m0.ch && trx.priBank == bank) trx.setPriority(bank, 0)
                onDismiss()
            }, enabled = valid) { Text("Salva") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } }
    )
    if (toneDlg) ToneDialog(tt, tv, { toneDlg = false }) { t, v -> tt = t; tv = v; toneDlg = false }
}

@Suppress("unused")
private fun effLabel(e: Eff) = "${fmtTrx(e.hz)} ${e.name}"
@Suppress("unused")
private val unusedButton: @Composable () -> Unit = { Button({}) {} }
