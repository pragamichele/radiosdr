package it.radiosdr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

val PTY_NAMES = listOf(
    "Nessun tipo", "Notizie", "Attualità", "Informazione", "Sport", "Educazione", "Teatro", "Cultura",
    "Scienza", "Varie", "Musica pop", "Musica rock", "Musica leggera", "Classica leggera", "Classica seria",
    "Altra musica", "Meteo", "Finanza", "Bambini", "Sociale", "Religione", "Telefono in diretta", "Viaggi",
    "Tempo libero", "Jazz", "Country", "Musica nazionale", "Oldies", "Folk", "Documentari", "Test allarme", "Allarme"
)

@Composable
fun ConnectionBar(vm: RadioViewModel) {
    when (vm.conn) {
        Conn.CONNECTED -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF66BB6A)))
            Spacer(Modifier.width(8.dp))
            Text(
                "RTL-SDR · ${vm.tuner} · ${String.format(Locale.ITALY, "%.2f", vm.sampleRate / 1e6)} MS/s" +
                        if (vm.dropped > 0) " · persi ${vm.dropped / 1000}k" else "",
                fontSize = 12.sp, color = Color(0xFFB0BEC5), modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { vm.disconnect() }) { Text("Disconnetti") }
        }
        else -> Card(
            Modifier.fillMaxWidth().padding(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2A36))
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Chiavetta RTL-SDR non connessa", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                vm.message?.let { Text(it, color = Color(0xFFFFAB91), modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.connect() }, enabled = vm.conn != Conn.WAITING) { Text("Connetti", fontSize = 18.sp) }
                    if (vm.conn == Conn.WAITING) {
                        Spacer(Modifier.width(12.dp)); CircularProgressIndicator(Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp)); Text("In attesa del permesso USB…")
                    }
                }
            }
        }
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, highlight: Boolean = false,
              fontSize: Int = 20, height: Int = 64, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.height(height.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        colors = if (highlight) ButtonDefaults.buttonColors(containerColor = Color(0xFFFFA000), contentColor = Color.Black)
        else ButtonDefaults.buttonColors(containerColor = Color(0xFF263544), contentColor = Color.White)
    ) { Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
fun RowScope.ToggleButton(text: String, on: Boolean, onClick: () -> Unit) {
    if (on) Button(onClick, Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(text, maxLines = 1) }
    else OutlinedButton(onClick, Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(text, maxLines = 1) }
}

@Composable
fun Badge(text: String, on: Boolean, color: Color = Color(0xFF66BB6A)) {
    Text(
        text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        color = if (on) Color.Black else Color(0xFF607D8B),
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (on) color else Color(0xFF1C2630))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun SignalBar(db: Float, floor: Float, modifier: Modifier = Modifier) {
    val snr = (db - floor).coerceIn(0f, 50f)
    Box(modifier.height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1C2630))) {
        Box(
            Modifier.fillMaxWidth(snr / 50f).height(8.dp)
                .background(if (snr > 25) Color(0xFF66BB6A) else if (snr > 10) Color(0xFFFFCA28) else Color(0xFFEF5350))
        )
    }
}

@Composable
fun FreqDialog(title: String, initialHz: Long, onDismiss: () -> Unit, onOk: (Long) -> Unit) {
    var text by remember { mutableStateOf(fmtMHz(initialHz, 3)) }
    var err by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it; err = false },
                label = { Text("Frequenza in MHz") }, singleLine = true, isError = err,
                textStyle = MaterialTheme.typography.headlineMedium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val v = text.trim().replace(',', '.').toDoubleOrNull()
                if (v == null || v < 24 || v > 1766) err = true else onOk(Math.round(v * 1e6))
            }) { Text("Sintonizza") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } }
    )
}

val SpaceRow = Arrangement.spacedBy(8.dp)

@Composable
fun RecButtons(vm: RadioViewModel) {
    Row(horizontalArrangement = SpaceRow) {
        ToggleButton(if (vm.recAudio) String.format(Locale.ITALY, "■ Audio %.1f MB", vm.recAudioBytes / 1e6) else "● REC audio", vm.recAudio) { vm.toggleAudioRec() }
        ToggleButton(if (vm.recIq) String.format(Locale.ITALY, "■ IQ %.0f MB", vm.recIqBytes / 1e6) else "● REC IQ", vm.recIq) { vm.toggleIqRec() }
    }
}
