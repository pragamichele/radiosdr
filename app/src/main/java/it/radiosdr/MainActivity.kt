package it.radiosdr

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import it.radiosdr.sdr.UsbSdr
import it.radiosdr.ui.FmScreen
import it.radiosdr.ui.RadioViewModel
import it.radiosdr.ui.Screen
import it.radiosdr.ui.SettingsScreen
import it.radiosdr.ui.SpectrumScreen

class MainActivity : ComponentActivity() {
    private val vm: RadioViewModel by viewModels()

    private val detachReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                val d = usbDevice(i)
                if (d == null || UsbSdr.isRtl(d)) vm.onDetached()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ContextCompat.registerReceiver(this, detachReceiver, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED), ContextCompat.RECEIVER_EXPORTED)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF4FC3F7), secondary = Color(0xFFFFB300),
                background = Color(0xFF101418), surface = Color(0xFF101418)
            )) {
                LaunchedEffect(vm.keepScreenOn) {
                    if (vm.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                Scaffold(
                    containerColor = Color(0xFF101418),
                    bottomBar = {
                        NavigationBar(containerColor = Color(0xFF162029)) {
                            NavigationBarItem(vm.screen == Screen.FM, { vm.screen = Screen.FM },
                                { Icon(Icons.Filled.Radio, null) }, label = { Text("Radio FM") })
                            NavigationBarItem(vm.screen == Screen.TRX, { vm.screen = Screen.TRX },
                                { Icon(Icons.Filled.SettingsInputAntenna, null) }, label = { Text("Palmare") })
                            NavigationBarItem(vm.screen == Screen.DECODER, { vm.screen = Screen.DECODER },
                                { Icon(Icons.Filled.Satellite, null) }, label = { Text("Decoder") })
                            NavigationBarItem(vm.screen == Screen.SPECTRUM, { vm.screen = Screen.SPECTRUM },
                                { Icon(Icons.Filled.GraphicEq, null) }, label = { Text("Spettro") })
                            NavigationBarItem(vm.screen == Screen.SETTINGS, { vm.screen = Screen.SETTINGS },
                                { Icon(Icons.Filled.Settings, null) }, label = { Text("Impost.") })
                        }
                    }
                ) { pad ->
                    Box(Modifier.fillMaxSize().padding(pad)) {
                        when (vm.screen) {
                            Screen.FM -> FmScreen(vm)
                            Screen.TRX -> it.radiosdr.ui.TrxScreen(vm)
                            Screen.DECODER -> it.radiosdr.ui.DecoderScreen(vm)
                            Screen.SPECTRUM -> SpectrumScreen(vm)
                            Screen.SETTINGS -> SettingsScreen(vm)
                        }
                    }
                }
            }
        }
        handleIntent(intent, startup = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, startup = false)
    }

    private fun usbDevice(i: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        else @Suppress("DEPRECATION") i.getParcelableExtra(UsbManager.EXTRA_DEVICE)

    private fun handleIntent(i: Intent?, startup: Boolean) {
        if (i?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            usbDevice(i)?.let { vm.connect(it); return }
        }
        if (startup) vm.connect()
    }

    override fun onDestroy() {
        try { unregisterReceiver(detachReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
