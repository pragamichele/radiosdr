package it.radiosdr.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

/** Elemento da disegnare sulla mappa. kind: 0 aereo, 1 stazione APRS, 2 ricevitore, 3 satellite */
data class MapItem(val id: String, val lat: Double, val lon: Double, val label: String, val sub: String = "",
                   val heading: Double? = null, val kind: Int = 0, val trail: List<DoubleArray> = emptyList(),
                   val selected: Boolean = false)

fun initOsm(ctx: Context) {
    val c = Configuration.getInstance()
    c.userAgentValue = ctx.packageName
    c.osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
    c.osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
}

private fun iconFor(ctx: Context, it: MapItem): BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val w = (120 * d).toInt(); val h = (64 * d).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val cx = w / 2f; val cy = 18 * d
    if (it.selected) {
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x6600E5FF; style = Paint.Style.FILL }
        c.drawCircle(cx, cy, 17 * d, ring)
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = when (it.kind) { 0 -> 0xFFFFC107.toInt(); 1 -> 0xFF4FC3F7.toInt(); 2 -> 0xFF66BB6A.toInt(); else -> 0xFFEA80FC.toInt() }
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f * d }
    if (it.kind == 0) {
        c.save(); c.rotate((it.heading ?: 0.0).toFloat(), cx, cy)
        val s = d * 1.1f
        val p = Path().apply {
            moveTo(cx, cy - 12 * s); lineTo(cx + 2 * s, cy - 4 * s); lineTo(cx + 12 * s, cy + 2 * s); lineTo(cx + 12 * s, cy + 4 * s)
            lineTo(cx + 2 * s, cy + 1 * s); lineTo(cx + 1.5f * s, cy + 8 * s); lineTo(cx + 5 * s, cy + 11 * s); lineTo(cx + 5 * s, cy + 12.5f * s)
            lineTo(cx, cy + 11 * s); lineTo(cx - 5 * s, cy + 12.5f * s); lineTo(cx - 5 * s, cy + 11 * s); lineTo(cx - 1.5f * s, cy + 8 * s)
            lineTo(cx - 2 * s, cy + 1 * s); lineTo(cx - 12 * s, cy + 4 * s); lineTo(cx - 12 * s, cy + 2 * s); lineTo(cx - 2 * s, cy - 4 * s); close()
        }
        c.drawPath(p, fill); c.drawPath(p, stroke)
        c.restore()
    } else {
        c.drawCircle(cx, cy, 7 * d, fill); c.drawCircle(cx, cy, 7 * d, stroke)
    }
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * d; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    val bg = Paint(tp).apply { color = 0xCC000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 3 * d }
    tp.color = 0xFFFFFFFF.toInt()
    if (it.label.isNotEmpty()) { c.drawText(it.label, cx, cy + 26 * d, bg); c.drawText(it.label, cx, cy + 26 * d, tp) }
    if (it.sub.isNotEmpty()) {
        val sp = Paint(tp).apply { textSize = 10 * d; isFakeBoldText = false }; val sb = Paint(sp).apply { color = 0xCC000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 3 * d }
        c.drawText(it.sub, cx, cy + 39 * d, sb); c.drawText(it.sub, cx, cy + 39 * d, sp)
    }
    return BitmapDrawable(ctx.resources, bmp)
}

/** Mappa OpenStreetMap. centerReq: incrementalo per centrare su (targetLat, targetLon). */
@Composable
fun OsmMap(items: List<MapItem>, centerLat: Double, centerLon: Double, zoom: Double, version: Int, modifier: Modifier = Modifier,
           onSelect: (String) -> Unit = {}, centerReq: Int = 0, targetLat: Double = centerLat, targetLon: Double = centerLon) {
    val state = remember { object { var centered = false; var lastReq = 0 } }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            initOsm(ctx)
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(zoom)
                controller.setCenter(GeoPoint(centerLat, centerLon))
                isTilesScaledToDpi = true
            }
        },
        update = { mv ->
            @Suppress("UNUSED_VARIABLE") val v = version
            if (!state.centered) { mv.controller.setCenter(GeoPoint(centerLat, centerLon)); state.centered = true; state.lastReq = centerReq }
            if (centerReq != state.lastReq) { state.lastReq = centerReq; mv.controller.animateTo(GeoPoint(targetLat, targetLon)) }
            mv.overlays.clear()
            for (it in items) {
                if (it.trail.size > 1) {
                    val pl = Polyline(mv)
                    pl.setPoints(it.trail.map { p -> GeoPoint(p[0], p[1]) })
                    pl.outlinePaint.color = if (it.kind == 0) 0x99FFC107.toInt() else 0x994FC3F7.toInt()
                    pl.outlinePaint.strokeWidth = 4f
                    mv.overlays.add(pl)
                }
                val m = Marker(mv)
                m.position = GeoPoint(it.lat, it.lon)
                m.icon = iconFor(mv.context, it)
                m.setAnchor(Marker.ANCHOR_CENTER, 18f / 64f)
                m.title = it.label; m.snippet = it.sub
                m.setInfoWindow(null)
                if (it.kind != 2) m.setOnMarkerClickListener { _, _ -> onSelect(it.id); true }
                mv.overlays.add(m)
            }
            mv.overlays.add(org.osmdroid.views.overlay.CopyrightOverlay(mv.context))
            mv.invalidate()
        }
    )
}
