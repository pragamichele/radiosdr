package it.radiosdr.dec

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper

/** Posizione del ricevitore: GPS/rete se consentito, altrimenti Verona. */
class RxLocation(private val ctx: Context, private val onChange: (Double, Double) -> Unit) {
    var lat = 45.4384; var lon = 10.9916
    var fromGps = false
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val listener = LocationListener { l -> set(l) }
    private var started = false

    private fun set(l: Location) { lat = l.latitude; lon = l.longitude; fromGps = true; onChange(lat, lon) }

    fun hasPermission() = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (started || !hasPermission()) return
        started = true
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                lm.getLastKnownLocation(p)?.let { set(it) }
                lm.requestLocationUpdates(p, 60_000L, 200f, listener, Looper.getMainLooper())
            } catch (_: Exception) {}
        }
    }

    fun stop() { if (started) { lm.removeUpdates(listener); started = false } }
}
