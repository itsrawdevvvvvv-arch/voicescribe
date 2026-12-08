package com.voicescribe.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

private class DotSpec(
    val w: Float,
    val h: Float,
    val xs: FloatArray,
    val ys: FloatArray,
    val rs: FloatArray,
    val alphas: FloatArray
)

private fun hash(x: Int, y: Int): Float {
    val v = sin(x * 12.9898 + y * 78.233) * 43758.5453
    return (v - floor(v)).toFloat()
}

/** Rasterises text once, then samples it into a dot grid (cheap to redraw). */
private fun buildSpec(text: String, sizePx: Float, gap: Float, radius: Float): DotSpec {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = sizePx
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = android.graphics.Color.WHITE
    }
    val w = max(1, ceil(paint.measureText(text)).toInt() + 10)
    val h = max(1, ceil(sizePx * 1.14f).toInt() + 4)

    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(bmp).drawText(text, 5f, h * 0.76f, paint)
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    bmp.recycle()

    val xs = ArrayList<Float>(256)
    val ys = ArrayList<Float>(256)
    val rs = ArrayList<Float>(256)
    val as_ = ArrayList<Float>(256)

    var y = gap / 2f
    while (y < h) {
        var x = gap / 2f
        while (x < w) {
            val alpha = (pixels[y.toInt() * w + x.toInt()] ushr 24) and 0xFF
            if (alpha > 100) {
                val n = hash(x.toInt(), y.toInt())
                xs.add(x)
                ys.add(y)
                rs.add(radius * (0.85f + n * 0.30f))
                as_.add(0.55f + n * 0.45f)
            }
            x += gap
        }
        y += gap
    }
    return DotSpec(
        w.toFloat(), h.toFloat(),
        xs.toFloatArray(), ys.toFloatArray(),
        rs.toFloatArray(), as_.toFloatArray()
    )
}

/**
 * Dot-matrix text. [size] is the glyph size in sp; the composable measures
 * itself from the generated dot grid.
 */
@Composable
fun DotText(
    text: String,
    size: TextUnit,
    color: Color = Color.White,
    gap: Float = 5.6f,
    radius: Float = 1.3f,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val px = with(density) { size.toPx() }
    val spec = remember(text, px, gap, radius) { buildSpec(text, px, gap, radius) }
    val wDp = with(density) { spec.w.toDp() }
    val hDp = with(density) { spec.h.toDp() }

    Canvas(modifier.size(wDp, hDp)) {
        val scale = this.size.width / spec.w
        for (i in spec.xs.indices) {
            drawCircle(
                color = color.copy(alpha = spec.alphas[i]),
                radius = spec.rs[i] * scale,
                center = Offset(spec.xs[i] * scale, spec.ys[i] * scale)
            )
        }
    }
}

/** Dot waveform. [phase] advances slowly; callers cap the frame rate. */
@Composable
fun DotWave(
    phase: Float,
    modifier: Modifier = Modifier,
    bars: Int = 30,
    color: Color = Color.White,
    alphaScale: Float = 1f
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val stepX = w / bars
        val mid = h / 2f
        val dotGap = 6f * (h / 40f).coerceIn(0.7f, 1.4f)

        for (i in 0 until bars) {
            val n = hash(i, 7)
            val wave = abs(sin(i * 0.42f + phase * 2.1f))
            val amp = (0.22f + 0.78f * wave) * (0.35f + 0.65f * n) * h * 0.42f
            val dots = max(1, (amp / dotGap).toInt())
            for (d in -dots..dots) {
                val yy = mid + d * dotGap
                if (yy < 1f || yy > h - 1f) continue
                val falloff = 1f - abs(d).toFloat() / (dots + 1f)
                drawCircle(
                    color = color.copy(alpha = (0.16f + 0.52f * falloff) * alphaScale),
                    radius = 1.15f,
                    center = Offset(stepX * i + stepX / 2f, yy)
                )
            }
        }
    }
}
