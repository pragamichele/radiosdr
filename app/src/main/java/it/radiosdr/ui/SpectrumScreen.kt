package it.radiosdr.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import it.radiosdr.sdr.NativeSdr

val STEPS = listOf(1_000, 5_000, 6_250, 10_000, 12_500, 25_000, 50_000, 100_000, 200_000, 1_000_000)
fun stepLabel(s: Int) = if (s >= 1_000_000) "${s / 1_000_000} MHz" else if (s % 1000 == 0) "${s / 1000} kHz" else String.format(Locale.ITALY, "%.2f kHz", s / 1000.0)

@Composable
fun SpectrumScreen(vm: RadioViewModel) {
    var showDialog by remember { mutableStateOf(false) }
    var stepMenu by remember { mutableStateOf(false) }
    var bmDialog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ConnectionBar(vm)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    fmtMHz(vm.vfoHz, 4) + " MHz", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace, color = Color(0xFFFFE082)
                )
                Text(
                    "Centro ${fmtMHz(vm.centerHz, 3)} · Livello ${String.format(Locale.ITALY, "%.1f", vm.signalDb)} dBFS · Fondo ${vm.floorDb.toInt()} dB",
                    fontSize = 12.sp, color = Color(0xFF90A4AE)
                )
            }
            Column {
                OutlinedButton({ showDialog = true }) { Text("Frequenza") }
                OutlinedButton({ bmDialog = true }) { Text("Segnalibri") }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(vm.recIq, { vm.toggleIqRec() }, { Text(if (vm.recIq) String.format(Locale.ITALY, "■ IQ %.0f MB", vm.recIqBytes / 1e6) else "● REC IQ") })
            Spacer(Modifier.width(6.dp))
            FilterChip(vm.recAudio, { vm.toggleAudioRec() }, { Text(if (vm.recAudio) "■ Audio" else "● REC audio") })
            Spacer(Modifier.width(6.dp))
            FilterChip(vm.peaksOn, { vm.peaksOn = !vm.peaksOn }, { Text("Picchi") })
            Spacer(Modifier.width(6.dp))
            FilterChip(vm.maxHoldOn, { vm.maxHoldOn = !vm.maxHoldOn; if (vm.maxHoldOn) vm.resetMaxHold() }, { Text("Max hold") })
            TextButton({ vm.resetMaxHold() }) { Text("Azzera MH") }
            FilterChip(vm.audioOn, { vm.updateAudio(!vm.audioOn) }, { Text(if (vm.radioMode == NativeSdr.MODE_NARROW) "Audio NFM" else "Audio WFM") })
            TextButton({ vm.clearMarkers() }) { Text("Cancella marker") }
            Box0 {
                TextButton({ stepMenu = true }) { Text("Passo ${stepLabel(vm.step)}") }
                DropdownMenu(stepMenu, { stepMenu = false }) {
                    STEPS.forEach { s -> DropdownMenuItem({ Text(stepLabel(s)) }, { vm.updateStep(s); stepMenu = false }) }
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val sh = maxHeight * 0.45f
            val narrow = vm.radioMode == NativeSdr.MODE_NARROW
            SpectrumWaterfall(vm, vm.specView, sh, maxHeight - sh, vfoBw = vm.vfoBandwidth, snapHz = if (narrow) vm.trx.displayEff(0).step else vm.step, showMarkers = true)
        }
        // letture marker e picchi
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            val m = vm.markers.toList()
            @Suppress("UNUSED_VARIABLE") val f = vm.frame
            if (m.isNotEmpty()) {
                val txt = m.mapIndexed { i, hz ->
                    "M${i + 1} ${fmtMHz(hz, 4)} MHz ${String.format(Locale.ITALY, "%.1f", vm.levelAtHz(hz))} dB"
                }.joinToString("   ")
                Text(txt, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                if (m.size == 2) {
                    val df = (m[1] - m[0]) / 1000.0
                    val dd = vm.levelAtHz(m[1]) - vm.levelAtHz(m[0])
                    Text(String.format(Locale.ITALY, "Δ %.3f kHz   Δ %.1f dB", df, dd), fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF69F0AE))
                }
            } else Text("Tocca: sintonizza · Pressione lunga: marker · Pizzica: zoom · Doppio tocco: reset zoom", fontSize = 11.sp, color = Color(0xFF78909C))
            if (vm.peaksOn && vm.peaks.isNotEmpty()) {
                Text(
                    "Picchi: " + vm.peaks.joinToString("  ") { "${fmtMHz(it.hz, 3)} (${it.db.toInt()})" },
                    fontSize = 12.sp, color = Color(0xFFFFEB3B), maxLines = 2
                )
            }
        }
    }
    if (bmDialog) BookmarksDialog(vm) { bmDialog = false }
    if (showDialog) FreqDialog("Frequenza", vm.vfoHz, { showDialog = false }) { if (vm.radioMode == NativeSdr.MODE_NARROW) vm.trx.setVfoFreq(it) else vm.tune(it, recenter = true); showDialog = false }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BookmarksDialog(vm: RadioViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var del by remember { mutableStateOf<it.radiosdr.Favorite?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Segnalibri") },
        text = {
            Column {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(vm.bookmarks.size) { i ->
                        val b = vm.bookmarks[i]
                        Row(
                            Modifier.fillMaxWidth().combinedClickable(onClick = { vm.goBookmark(b); onDismiss() }, onLongClick = { del = b })
                                .padding(vertical = 8.dp)
                        ) {
                            Text(fmtMHz(b.hz, 4), fontFamily = FontFamily.Monospace, modifier = Modifier.width(110.dp), color = Color(0xFFFFE082))
                            Text(b.name)
                        }
                    }
                }
                Text("Pressione lunga per eliminare", fontSize = 11.sp, color = Color(0xFF78909C))
                androidx.compose.material3.OutlinedTextField(name, { name = it.take(24) }, singleLine = true,
                    label = { Text("Nome per ${fmtMHz(vm.vfoHz, 4)} MHz") })
            }
        },
        confirmButton = { TextButton({ vm.addBookmark(name); name = "" }) { Text("Aggiungi attuale") } },
        dismissButton = {
            Row {
                TextButton({ vm.resetBookmarks() }) { Text("Predefiniti") }
                TextButton(onDismiss) { Text("Chiudi") }
            }
        }
    )
    del?.let { b ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { del = null }, title = { Text("Eliminare ${b.name}?") },
            confirmButton = { TextButton({ vm.removeBookmark(b); del = null }) { Text("Elimina") } },
            dismissButton = { TextButton({ del = null }) { Text("Annulla") } })
    }
}

@Composable
private fun Box0(content: @Composable () -> Unit) = androidx.compose.foundation.layout.Box { content() }
