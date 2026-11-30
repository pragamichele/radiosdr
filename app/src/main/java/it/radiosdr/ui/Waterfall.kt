package it.radiosdr.ui

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/** Cascata (waterfall) a buffer circolare su Bitmap. */
class Waterfall(val height: Int = 360) {
    var bitmap: Bitmap? = null
        private set
    var width = 0
        private set
    var row = 0
        private set
    private var pixels = IntArray(0)

    companion object {
        val palette: IntArray = IntArray(256).also { p ->
            // nero -> blu -> ciano -> verde -> giallo -> rosso -> bianco
            val stops = arrayOf(
                0f to intArrayOf(0, 0, 0), 0.15f to intArrayOf(0, 0, 120), 0.35f to intArrayOf(0, 120, 220),
                0.5f to intArrayOf(0, 200, 120), 0.65f to intArrayOf(240, 230, 0), 0.82f to intArrayOf(255, 60, 0),
                1f to intArrayOf(255, 255, 255)
            )
            for (i in 0 until 256) {
                val t = i / 255f
                var k = 0
                while (k < stops.size - 2 && t > stops[k + 1].first) k++
                val (t0, c0) = stops[k]; val (t1, c1) = stops[k + 1]
                val f = ((t - t0) / (t1 - t0)).coerceIn(0f, 1f)
                p[i] = Color.rgb(
                    (c0[0] + (c1[0] - c0[0]) * f).toInt(),
                    (c0[1] + (c1[1] - c0[1]) * f).toInt(),
                    (c0[2] + (c1[2] - c0[2]) * f).toInt()
                )
            }
        }
    }

    fun clear() { bitmap?.eraseColor(Color.BLACK) }

    fun push(spec: FloatArray, minDb: Float, maxDb: Float) {
        val n = spec.size
        val w = min(n, 2048)
        if (bitmap == null || width != w) {
            width = w
            bitmap = Bitmap.createBitmap(w, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
            pixels = IntArray(w)
            row = 0
        }
        val ratio = n / w
        val range = max(1f, maxDb - minDb)
        for (x in 0 until w) {
            var v = -1000f
            val b = x * ratio
            for (j in 0 until ratio) v = max(v, spec[b + j])
            val idx = (((v - minDb) / range) * 255f).toInt().coerceIn(0, 255)
            pixels[x] = palette[idx]
        }
        row = (row - 1 + height) % height
        bitmap!!.setPixels(pixels, 0, w, 0, row, w, 1)
    }
}
