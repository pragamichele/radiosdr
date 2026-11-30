package it.radiosdr.sdr

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Gestione del dongle RTL-SDR tramite UsbManager (nessun driver, nessun root). */
class UsbSdr(private val ctx: Context) {
    companion object {
        const val ACTION_PERMISSION = "it.radiosdr.USB_PERMISSION"
        private val KNOWN = setOf(
            0x0bda to 0x2838, 0x0bda to 0x2832, 0x0bda to 0x2834,
            0x0ccd to 0x00a9, 0x0ccd to 0x00b3, 0x0ccd to 0x00a8,
            0x1d19 to 0x1101, 0x1d19 to 0x1102, 0x1d19 to 0x1103,
            0x185b to 0x0620, 0x185b to 0x0650, 0x1f4d to 0xd308, 0x1004 to 0xd031
        )
        fun isRtl(d: UsbDevice) = (d.vendorId to d.productId) in KNOWN
    }

    private val usb = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    private var connection: UsbDeviceConnection? = null
    var device: UsbDevice? = null
        private set

    fun findDevice(): UsbDevice? = usb.deviceList.values.firstOrNull { isRtl(it) }

    fun hasPermission(d: UsbDevice) = usb.hasPermission(d)

    fun requestPermission(d: UsbDevice, onResult: (Boolean) -> Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != ACTION_PERMISSION) return
                try { ctx.unregisterReceiver(this) } catch (_: Exception) {}
                onResult(i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) || usb.hasPermission(d))
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(ACTION_PERMISSION), ContextCompat.RECEIVER_NOT_EXPORTED)
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ACTION_PERMISSION).setPackage(ctx.packageName), flags)
        usb.requestPermission(d, pi)
    }

    /** Apre il dispositivo e passa il file descriptor a librtlsdr. Ritorna null se ok, altrimenti un messaggio. */
    fun open(d: UsbDevice): String? {
        close()
        val c = usb.openDevice(d) ?: return "Impossibile aprire il dispositivo USB"
        val r = NativeSdr.openFd(c.fileDescriptor)
        if (r < 0) { c.close(); return "librtlsdr: errore di apertura ($r)" }
        connection = c
        device = d
        return null
    }

    fun close() {
        NativeSdr.close()
        connection?.close()
        connection = null
        device = null
    }
}
