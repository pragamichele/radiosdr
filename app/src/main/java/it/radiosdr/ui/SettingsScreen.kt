package it.radiosdr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

val SAMPLE_RATES = listOf(960_000, 1_200_000, 1_440_000, 1_920_000, 2_400_000, 2_880_000)
val FFT_SIZES = listOf(512, 1024, 2048, 4096, 8192, 16384)

@Composable
private fun Section(t: String) {
    Spacer(Modifier.height(14.dp))
    Text(t, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF4FC3F7))
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
}

@Composable
private fun SwitchRow(t: String, sub: String? = null, v: Boolean, on: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t, fontSize = 16.sp)
            sub?.let { Text(it, fontSize = 12.sp, color = Color(0xFF90A4AE)) }
        }
        Switch(v, on)
    }
}

@Composable
private fun <T> Chooser(t: String, value: T, items: List<T>, label: (T) -> String, on: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t, fontSize = 16.sp, modifier = Modifier.weight(1f))
        androidx.compose.foundation.layout.Box {
            OutlinedButton({ open = true }) { Text(label(value)) }
            DropdownMenu(open, { open = false }) {
                items.forEach { DropdownMenuItem({ Text(label(it)) }, { on(it); open = false }) }
            }
        }
    }
}

/** Consigli in base al sintonizzatore rilevato. */
@Composable
private fun TunerCard(vm: RadioViewModel) {
    val t = vm.tuner
    val maxG = vm.gains.maxOrNull() ?: 0
    val fiti = t.contains("Fitipower", true)
    val r82 = t.contains("R82", true)
    val (advice, target) = when {
        fiti -> "Sintonizzatore economico di vecchia generazione (chiavette TV DVB-T): guadagno massimo ${String.format(Locale.ITALY, "%.1f", maxG / 10.0)} dB e sensibilità " +
            "molto inferiore all'R820T. Usa il guadagno manuale al massimo, un'antenna esterna e, se puoi, un preamplificatore LNA. " +
            "Radio FM e segnali forti vanno bene; aerei, satelliti e segnali deboli sono difficili. Copertura circa 22-1100 MHz." to maxG
        r82 -> "Ottimo sintonizzatore. Guadagno consigliato 35-45 dB (fino a 49,6); abbassalo se la radio FM distorce o vedi stazioni fantasma." to 402
        else -> "Sintonizzatore meno comune: prova il guadagno manuale a metà scala e regolalo guardando lo spettro." to (vm.gains.getOrNull(vm.gains.size / 2) ?: 0)
    }
    androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = if (fiti) Color(0xFF3A2A12) else Color(0xFF1E2A36))) {
        Column(Modifier.padding(12.dp)) {
            Text("La tua chiavetta: $t", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(advice, fontSize = 12.sp, color = Color(0xFFCFD8DC))
            if (vm.gains.isNotEmpty()) TextButton({ vm.updateGain(false, target) }) {
                Text(String.format(Locale.ITALY, "Applica guadagno consigliato (%.1f dB)", target / 10.0))
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: RadioViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ConnectionBar(vm)
        Section("Ricevitore")
        if (vm.conn == Conn.CONNECTED) TunerCard(vm)
        Chooser("Frequenza di campionamento", vm.sampleRate, SAMPLE_RATES, { String.format(Locale.ITALY, "%.2f MS/s", it / 1e6) }) { vm.updateSampleRate(it) }
        Text("2,4 MS/s consigliato. 2,88 MS/s può perdere campioni.", fontSize = 12.sp, color = Color(0xFF90A4AE))
        SwitchRow("Guadagno automatico (tuner)", null, vm.autoGain) { vm.updateGain(it, vm.gain) }
        if (!vm.autoGain) {
            val g = vm.gains
            if (g.isNotEmpty()) {
                val idx = g.indexOfFirst { it >= vm.gain }.let { if (it < 0) g.size - 1 else it }
                Text(String.format(Locale.ITALY, "Guadagno: %.1f dB (massimo %.1f dB)", g[idx] / 10.0, g.last() / 10.0))
                Slider(idx.toFloat(), { vm.updateGain(false, g[it.roundToInt().coerceIn(0, g.size - 1)]) },
                    valueRange = 0f..(g.size - 1).toFloat(), steps = (g.size - 2).coerceAtLeast(0))
            } else Text("Collega la chiavetta per regolare il guadagno.", color = Color(0xFF90A4AE))
        }
        SwitchRow("AGC digitale RTL2832U", "Di solito da lasciare spento", vm.rtlAgc) { vm.updateRtlAgc(it) }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Correzione frequenza: ${vm.ppm} ppm", fontSize = 16.sp, modifier = Modifier.weight(1f))
            OutlinedButton({ vm.updatePpm(vm.ppm - 1) }) { Text("−") }
            Spacer(Modifier.width(6.dp))
            OutlinedButton({ vm.updatePpm(vm.ppm + 1) }) { Text("+") }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Calibrazione automatica", fontSize = 16.sp)
                Text("Un tocco: l'app cerca da sola la stazione FM più forte, misura l'errore del quarzo e lo corregge (indispensabile per aerei, PMR e 2 m con chiavette economiche). Dura circa 15 secondi.",
                    fontSize = 12.sp, color = Color(0xFF90A4AE))
            }
            OutlinedButton({ vm.autoCalibrate() }, enabled = !vm.calibrating && vm.conn == Conn.CONNECTED) { Text(if (vm.calibrating) "…" else "Calibra") }
        }
        vm.message?.takeIf { vm.conn == Conn.CONNECTED }?.let { Text(it, fontSize = 12.sp, color = Color(0xFFFFAB91)) }
        SwitchRow("Bias-T (alimentazione antenna)", "Solo con LNA/antenne attive: può danneggiare altri dispositivi", vm.biasTee) { vm.updateBiasTee(it) }

        Section("Spettro e cascata")
        Chooser("Dimensione FFT", vm.fftSize, FFT_SIZES, { "$it punti" }) { vm.updateFftSize(it) }
        Text(String.format(Locale.ITALY, "Media spettro: %.0f%%", vm.averaging * 100))
        Slider(vm.averaging, { vm.updateAveraging(it) }, valueRange = 0f..0.95f)
        SwitchRow("Livelli cascata automatici", null, vm.wfAuto) { vm.updateWaterfall(it, vm.wfMin, vm.wfMax) }
        if (!vm.wfAuto) {
            Text("Minimo: ${vm.wfMin.toInt()} dB")
            Slider(vm.wfMin, { vm.updateWaterfall(false, it.coerceAtMost(vm.wfMax - 10), vm.wfMax) }, valueRange = -140f..0f)
            Text("Massimo: ${vm.wfMax.toInt()} dB")
            Slider(vm.wfMax, { vm.updateWaterfall(false, vm.wfMin, it.coerceAtLeast(vm.wfMin + 10)) }, valueRange = -140f..0f)
        }
        Text("Soglia picchi: ${vm.peakThreshold.toInt()} dB sopra il rumore")
        Slider(vm.peakThreshold, { vm.updatePeaks(it, vm.peakCount) }, valueRange = 3f..40f)
        Chooser("Numero di picchi", vm.peakCount, listOf(1, 3, 5, 8, 10), { "$it" }) { vm.updatePeaks(vm.peakThreshold, it) }

        Section("Registrazione")
        SwitchRow("Audio palmare: registra solo con squelch aperto", "Elimina i silenzi (utile per banda aerea)", vm.recSqlOnly) { vm.updateRecSqlOnly(it) }
        Text("Audio: Musica/RadioSDR (WAV 48 kHz). IQ: Download/RadioSDR (WAV 8 bit, compatibile SDR#/SDR++/GQRX).",
            fontSize = 12.sp, color = Color(0xFF90A4AE))

        Section("Generale")
        SwitchRow("Schermo sempre acceso", null, vm.keepScreenOn) { vm.updateKeepScreen(it) }

        Section("Informazioni")
        Text(
            "RadioSDR 4.0 – fase 4\n" +
                "Software libero (GPL-2.0-or-later). Componenti open source:\n" +
                "• librtlsdr (osmocom) – GPL-2.0\n• libusb 1.0.27 – LGPL-2.1\n• KissFFT – BSD-3-Clause\n" +
                "• Parità DCS da onfreq.com/syntorx (via SDRangel, GPL)\n• Oboe (Google) – Apache-2.0\n• Jetpack Compose – Apache-2.0",
            fontSize = 13.sp, color = Color(0xFFB0BEC5)
        )
        Spacer(Modifier.height(24.dp))
    }
}
