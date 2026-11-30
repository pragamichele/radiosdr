package it.radiosdr.ui

import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

private val GridColor = Color(0x33FFFFFF)
private val TraceColor = Color(0xFF4FC3F7)
private val HoldColor = Color(0xFFFFB74D)
private val VfoColor = Color(0x40FF5252)
private val MarkerColors = listOf(Color(0xFF69F0AE), Color(0xFFEA80FC))

/**
 * Spettro + cascata.
 * Tocco: sintonizza. Pressione lunga: marker. Pizzico/trascinamento: zoom e spostamento.
 */
@Composable
fun SpectrumWaterfall(
    vm: RadioViewModel,
    view: ViewState,
    spectrumHeight: Dp,
    waterfallHeight: Dp,
    vfoBw: Int,
    snapHz: Int,
    showMarkers: Boolean,
    modifier: Modifier = Modifier,
) {
    val tm = rememberTextMeasurer()
    val label = TextStyle(color = Color(0xFFB0BEC5), fontSize = 10.sp)
    val peakStyle = TextStyle(color = Color(0xFFFFEB3B), fontSize = 10.sp)
    val bmpPaint = remember { Paint().apply { isFilterBitmap = true } }
    val src = remember { Rect() }
    val snap by rememberUpdatedState(snapHz)
    val markersOn by rememberUpdatedState(showMarkers)
    val dst = remember { Rect() }

    fun clampPan() {
        val span = vm.sampleRate / view.zoom
        val lim = ((vm.sampleRate - span) / 2).toLong()
        view.pan = view.pan.coerceIn(-lim, lim)
    }
    fun xToHz(x: Float, w: Float): Long {
        val span = vm.sampleRate / view.zoom
        val left = vm.centerHz + view.pan - span / 2
        return (left + x / w * span).roundToLong()
    }

    val gestures = Modifier
        .pointerInput(view) {
            detectTapGestures(
                onTap = { o ->
                    var hz = xToHz(o.x, size.width.toFloat())
                    if (snap > 0) hz = Math.round(hz.toDouble() / snap) * snap
                    vm.tuneFromSpectrum(hz)
                },
                onLongPress = { o -> if (markersOn) vm.addMarker(xToHz(o.x, size.width.toFloat())) },
                onDoubleTap = { view.zoom = 1f; view.pan = 0 }
            )
        }
        .pointerInput(view) {
            detectTransformGestures { centroid, pan, zoom, _ ->
                val w = size.width.toFloat()
                val hzAt = xToHz(centroid.x, w)
                val newZoom = (view.zoom * zoom).coerceIn(1f, 64f)
                view.zoom = newZoom
                // mantiene fissa la frequenza sotto le dita
                val span = vm.sampleRate / newZoom
                val left = hzAt - centroid.x / w * span
                view.pan = (left + span / 2 - vm.centerHz).toLong() - (pan.x / w * span).toLong()
                clampPan()
            }
        }

    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(spectrumHeight).then(gestures)) {
            @Suppress("UNUSED_VARIABLE") val f = vm.frame
            drawSpectrum(vm, view, vfoBw, showMarkers, tm, label, peakStyle)
        }
        if (waterfallHeight > 0.dp) {
            Canvas(Modifier.fillMaxWidth().height(waterfallHeight).then(gestures)) {
                @Suppress("UNUSED_VARIABLE") val f = vm.frame
                val wf = vm.waterfall
                val bmp = wf.bitmap ?: return@Canvas
                val n = vm.spectrum.size
                val span = vm.sampleRate / view.zoom
                val left = vm.centerHz + view.pan - span / 2 - (vm.centerHz - vm.sampleRate / 2)
                val c0 = (left / vm.sampleRate * wf.width).toInt().coerceIn(0, wf.width - 1)
                val c1 = ((left + span) / vm.sampleRate * wf.width).toInt().coerceIn(c0 + 1, wf.width)
                val h = wf.height
                val r = wf.row
                val H = size.height.toInt()
                val W = size.width.toInt()
                val split = ((h - r).toFloat() / h * H).toInt()
                drawIntoCanvas { cv ->
                    src.set(c0, r, c1, h); dst.set(0, 0, W, split)
                    cv.nativeCanvas.drawBitmap(bmp, src, dst, bmpPaint)
                    if (r > 0) {
                        src.set(c0, 0, c1, r); dst.set(0, split, W, H)
                        cv.nativeCanvas.drawBitmap(bmp, src, dst, bmpPaint)
                    }
                }
                // linea del VFO
                val x = ((vm.vfoHz - (vm.centerHz + view.pan - span / 2)) / span * size.width).toFloat()
                drawLine(Color(0x80FF5252), Offset(x, 0f), Offset(x, size.height), 1.5f)
                if (n == 0) return@Canvas
            }
        }
    }
}

private fun niceStep(span: Double, target: Int): Double {
    val raw = span / target
    val p = 10.0.pow(floor(log10(raw)))
    val m = raw / p
    return p * when { m < 1.5 -> 1.0; m < 3.5 -> 2.0; m < 7.5 -> 5.0; else -> 10.0 }
}

private fun DrawScope.drawSpectrum(
    vm: RadioViewModel, view: ViewState, vfoBw: Int, showMarkers: Boolean,
    tm: androidx.compose.ui.text.TextMeasurer, label: TextStyle, peakStyle: TextStyle,
) {
    val w = size.width; val h = size.height
    drawRect(Color(0xFF0B0F14), size = size)
    val spec = vm.spectrum
    val n = spec.size
    val sr = vm.sampleRate.toDouble()
    val span = sr / view.zoom
    val left = vm.centerHz + view.pan - span / 2
    val hwLeft = vm.centerHz - sr / 2
    // scala verticale
    val top = ceil((vm.floorDb + 65) / 10) * 10
    val bottom = top - 80
    fun yOf(db: Float) = ((top - db) / (top - bottom) * h).toFloat().coerceIn(0f, h)
    fun xOf(hz: Double) = ((hz - left) / span * w).toFloat()

    // griglia orizzontale
    var d = bottom
    while (d <= top) {
        val y = yOf(d.toFloat())
        drawLine(GridColor, Offset(0f, y), Offset(w, y), 1f)
        if (d > bottom) drawText(tm, "${d.toInt()}", Offset(2f, y + 1), label)
        d += 10
    }
    // griglia verticale con frequenze
    val st = niceStep(span, 5)
    var fx = ceil(left / st) * st
    while (fx < left + span) {
        val x = xOf(fx)
        drawLine(GridColor, Offset(x, 0f), Offset(x, h), 1f)
        val dec = when { st >= 1e6 -> 1; st >= 1e5 -> 1; st >= 1e4 -> 2; st >= 1e3 -> 3; else -> 4 }
        drawText(tm, String.format(Locale.ITALY, "%.${dec}f", fx / 1e6), Offset(x + 2, h - 14), label)
        fx += st
    }
    // banda del VFO
    val vx0 = xOf(vm.vfoHz - vfoBw / 2.0); val vx1 = xOf(vm.vfoHz + vfoBw / 2.0)
    drawRect(VfoColor, Offset(vx0, 0f), Size(max(2f, vx1 - vx0), h))
    drawLine(Color(0xFFFF5252), Offset(xOf(vm.vfoHz.toDouble()), 0f), Offset(xOf(vm.vfoHz.toDouble()), h), 1.5f)
    if (n == 0) return

    // traccia: massimo dei bin per ogni colonna di pixel
    fun trace(data: FloatArray, color: Color, fill: Boolean) {
        val cols = w.toInt().coerceAtLeast(2)
        val path = Path()
        val binsPerHz = n / sr
        for (c in 0 until cols) {
            val h0 = left + span * c / cols - hwLeft
            val h1 = left + span * (c + 1) / cols - hwLeft
            var b0 = (h0 * binsPerHz).toInt(); var b1 = (h1 * binsPerHz).toInt()
            b0 = b0.coerceIn(0, n - 1); b1 = b1.coerceIn(b0, n - 1)
            var v = -300f
            for (b in b0..b1) if (data[b] > v) v = data[b]
            val y = yOf(v)
            if (c == 0) path.moveTo(0f, y) else path.lineTo(c.toFloat(), y)
        }
        if (fill) {
            val fp = Path().apply { addPath(path); lineTo(w, h); lineTo(0f, h); close() }
            drawPath(fp, color.copy(alpha = 0.18f))
        }
        drawPath(path, color, style = Stroke(1.5f))
    }
    if (vm.maxHoldOn) trace(vm.maxHold, HoldColor, false)
    trace(spec, TraceColor, true)

    // picchi
    if (vm.peaksOn) {
        for (p in vm.peaks) {
            val x = xOf(p.hz.toDouble()); val y = yOf(p.db)
            val tri = Path().apply { moveTo(x, y - 3); lineTo(x - 5, y - 12); lineTo(x + 5, y - 12); close() }
            drawPath(tri, Color(0xFFFFEB3B))
            drawText(tm, fmtMHz(p.hz, 3), Offset((x - 24).coerceIn(0f, w - 60), (y - 26).coerceAtLeast(0f)), peakStyle)
        }
    }
    // marker
    if (showMarkers) {
        vm.markers.forEachIndexed { i, m ->
            val x = xOf(m.toDouble())
            val col = MarkerColors[i % 2]
            drawLine(col, Offset(x, 0f), Offset(x, h), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            val lv = vm.levelAtHz(m)
            drawText(tm, "M${i + 1}", Offset(x + 3, 2f + 12 * i), TextStyle(color = col, fontSize = 11.sp))
            drawCircle(col, 4f, Offset(x, yOf(lv)))
        }
    }
    if (abs(view.zoom - 1f) > 0.01f) drawText(tm, String.format(Locale.ITALY, "×%.1f", view.zoom), Offset(w - 40, 2f), label)
}

@Suppress("unused")
private fun minOf3(a: Float, b: Float, c: Float) = min(a, min(b, c))
