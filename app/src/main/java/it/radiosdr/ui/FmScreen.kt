package it.radiosdr.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.radiosdr.Favorite
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FmScreen(vm: RadioViewModel) {
    LaunchedEffect(vm.conn) { vm.activateFm() }
    var showDialog by remember { mutableStateOf(false) }
    var favEdit by remember { mutableStateOf<Favorite?>(null) }
    var autoAsk by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ConnectionBar(vm)
        // ---------------------------------------------------------- display (scorri a destra/sinistra = preferito)
        var drag by remember { mutableFloatStateOf(0f) }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (abs(drag) > 120) vm.nextFavorite(if (drag < 0) 1 else -1); drag = 0f },
                        onHorizontalDrag = { _, d -> drag += d })
                }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Badge(if (vm.stereo && vm.stereoEnabled) "STEREO" else "MONO", vm.stereo && vm.stereoEnabled)
                Spacer(Modifier.width(6.dp)); Badge("RDS", vm.rdsSync, Color(0xFF4FC3F7))
                Spacer(Modifier.width(6.dp)); Badge("TP", vm.tp, Color(0xFFFFCA28))
                Spacer(Modifier.width(6.dp)); Badge("TA", vm.ta, Color(0xFFFF7043))
                Spacer(Modifier.width(10.dp))
                SignalBar(vm.signalDb, vm.floorDb, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmtMHz(vm.vfoHz, 2), fontSize = 60.sp, fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace, color = Color(0xFFFFE082))
                Text(" MHz", fontSize = 22.sp, modifier = Modifier.padding(bottom = 12.dp))
                Spacer(Modifier.weight(1f))
                if (vm.seeking) Text("ricerca…", color = Color(0xFF4FC3F7), modifier = Modifier.padding(bottom = 14.dp))
            }
            Text(vm.ps.ifBlank { " " }, fontSize = 32.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White)
            Text(vm.rt.ifBlank { " " }, fontSize = 16.sp, maxLines = 1, color = Color(0xFFCFD8DC), modifier = Modifier.fillMaxWidth().basicMarquee())
            val info = buildList {
                if (vm.pty in PTY_NAMES.indices && vm.pty > 0) add(PTY_NAMES[vm.pty])
                if (vm.pi >= 0) add("PI " + String.format(Locale.ROOT, "%04X", vm.pi))
                if (vm.clock.isNotEmpty()) add(vm.clock)
            }.joinToString(" · ")
            Text(info.ifEmpty { " " }, fontSize = 13.sp, color = Color(0xFF90A4AE))
        }

        // ---------------------------------------------------------- preferiti: pulsanti grandi scorrevoli
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (vm.favorites.isEmpty()) "Nessun preferito: usa ★ Salva o la memorizzazione automatica"
                 else "Preferiti · tocca per ascoltare, tieni premuto per modificare", fontSize = 12.sp, color = Color(0xFF90A4AE),
                modifier = Modifier.weight(1f))
        }
        val listState = rememberLazyListState()
        val sorted = vm.favorites.sortedBy { it.hz }
        LaunchedEffect(vm.vfoHz, sorted.size) {
            val i = sorted.indexOfFirst { abs(it.hz - vm.vfoHz) < 1000 }
            if (i >= 0) listState.animateScrollToItem(maxOf(0, i - 1))
        }
        LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            items(sorted, key = { it.hz }) { f ->
                val sel = abs(f.hz - vm.vfoHz) < 1000
                Surface(
                    shape = RoundedCornerShape(14.dp), color = if (sel) Color(0xFF0277BD) else Color(0xFF263544),
                    modifier = Modifier.height(72.dp).widthIn(min = 104.dp).combinedClickable(onClick = { vm.tune(f.hz) }, onLongClick = { favEdit = f })
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                        Text(f.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
                        Text(fmtMHz(f.hz, 2), fontSize = 14.sp, color = Color(0xFFB0BEC5))
                    }
                }
            }
        }

        // ---------------------------------------------------------- scala di sintonia
        TuningDial(vm)

        SpectrumWaterfall(vm, vm.fmView, 110.dp, 70.dp, vfoBw = 200_000, snapHz = 50_000, showMarkers = false)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 12.dp)) {
            Row(horizontalArrangement = SpaceRow) {
                BigButton("◀ ★", Modifier.weight(1f), vm.favorites.isNotEmpty()) { vm.nextFavorite(-1) }
                BigButton("◀◀", Modifier.weight(1f), vm.conn == Conn.CONNECTED) { vm.seek(false) }
                BigButton("▶▶", Modifier.weight(1f), vm.conn == Conn.CONNECTED) { vm.seek(true) }
                BigButton("★ ▶", Modifier.weight(1f), vm.favorites.isNotEmpty()) { vm.nextFavorite(1) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = SpaceRow) {
                BigButton("−0,1", Modifier.weight(1f)) { vm.stepFm(-1) }
                BigButton("Freq.", Modifier.weight(1f)) { showDialog = true }
                BigButton("★ Salva", Modifier.weight(1f), highlight = true) { vm.addFavorite() }
                BigButton("+0,1", Modifier.weight(1f)) { vm.stepFm(1) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = SpaceRow) {
                ToggleButton("Stereo", vm.stereoEnabled) { vm.updateStereo(!vm.stereoEnabled) }
                ToggleButton(if (vm.audioOn) "Audio ON" else "Audio OFF", vm.audioOn) { vm.updateAudio(!vm.audioOn) }
            }
            Spacer(Modifier.height(8.dp))
            RecButtons(vm)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, null)
                Slider(vm.volume, { vm.updateVolume(it) }, Modifier.padding(start = 8.dp), valueRange = 0f..1.5f)
            }
            vm.autoStoreText?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, color = Color(0xFF4FC3F7), modifier = Modifier.weight(1f))
                    TextButton({ vm.cancelAutoStore() }) { Text("Annulla") }
                }
            } ?: OutlinedButton({ autoAsk = true }, Modifier.fillMaxWidth(), enabled = vm.conn == Conn.CONNECTED) {
                Text("Memorizzazione automatica stazioni (con nomi RDS)")
            }
            // errore di frequenza misurato sulla stazione: utile per calibrare la chiavetta
            if (vm.conn == Conn.CONNECTED && vm.signalDb - vm.floorDb > 15) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ppmErr = -vm.fmOffsetHz * 1e6 / vm.vfoHz
                    Text(String.format(Locale.ITALY, "Errore di frequenza chiavetta: %+.1f kHz (%+.0f ppm)", vm.fmOffsetHz / 1000, ppmErr),
                        fontSize = 12.sp, color = if (abs(ppmErr) > 3) Color(0xFFFFAB91) else Color(0xFF90A4AE), modifier = Modifier.weight(1f))
                    TextButton({ vm.calibratePpm() }, enabled = !vm.calibrating) { Text(if (vm.calibrating) "Calibro…" else "Calibra") }
                }
            }
            vm.message?.takeIf { vm.conn == Conn.CONNECTED }?.let { Text(it, fontSize = 12.sp, color = Color(0xFFFFAB91)) }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (showDialog) FreqDialog("Frequenza FM", vm.vfoHz, { showDialog = false }) { vm.tune(it); showDialog = false }
    favEdit?.let { f ->
        var name by remember(f) { mutableStateOf(f.name) }
        AlertDialog(
            onDismissRequest = { favEdit = null },
            title = { Text("${fmtMHz(f.hz, 2)} MHz") },
            text = { OutlinedTextField(name, { name = it.take(16) }, label = { Text("Nome") }, singleLine = true) },
            confirmButton = { TextButton({ vm.renameFavorite(f, name); favEdit = null }) { Text("Rinomina") } },
            dismissButton = {
                Row {
                    TextButton({ vm.removeFavorite(f); favEdit = null }) { Text("Elimina", color = Color(0xFFEF5350)) }
                    TextButton({ favEdit = null }) { Text("Annulla") }
                }
            }
        )
    }
    if (autoAsk) AlertDialog(
        onDismissRequest = { autoAsk = false },
        title = { Text("Memorizzazione automatica") },
        text = { Text("Cerca tutte le stazioni da 87,5 a 108 MHz e le salva con il nome RDS (circa 4 secondi per stazione).") },
        confirmButton = {
            Row {
                TextButton({ vm.startAutoStore(false); autoAsk = false }) { Text("Aggiungi") }
                TextButton({ vm.startAutoStore(true); autoAsk = false }) { Text("Sostituisci tutti") }
            }
        },
        dismissButton = { TextButton({ autoAsk = false }) { Text("Annulla") } }
    )
}

/** Scala di sintonia stile radio: trascina il cursore, i preferiti sono tacche gialle. */
@Composable
private fun TuningDial(vm: RadioViewModel) {
    val min = FM_MIN / 1e6f; val max = FM_MAX / 1e6f
    var dragging by remember { mutableStateOf(false) }
    var dragV by remember { mutableFloatStateOf(0f) }
    val v = if (dragging) dragV else (vm.vfoHz / 1e6f).coerceIn(min, max)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Box(Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 10.dp)) {
            // tacche dei preferiti
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                for (f in vm.favorites) {
                    val x = ((f.hz / 1e6f - min) / (max - min)) * size.width
                    drawRect(Color(0xFFFFC107), androidx.compose.ui.geometry.Offset(x - 2f, 0f), androidx.compose.ui.geometry.Size(4f, size.height))
                }
            }
        }
        Slider(
            value = v, valueRange = min..max,
            onValueChange = { nv ->
                dragging = true
                dragV = nv
                val hz = (nv * 1e6 / 50_000).roundToLong() * 50_000
                if (abs(hz - vm.vfoHz) >= 50_000) vm.tune(hz)
            },
            onValueChangeFinished = { dragging = false }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            listOf("88", "92", "96", "100", "104", "108").forEach {
                Text(it, fontSize = 10.sp, color = Color(0xFF78909C), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            }
        }
    }
}

@Suppress("unused")
private fun Modifier.roundBg() = this.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C2630))
