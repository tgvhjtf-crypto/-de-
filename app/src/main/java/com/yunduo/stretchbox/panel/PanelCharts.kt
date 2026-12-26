package com.yunduo.stretchbox.panel

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
fun LineChart(
    series: List<Series>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    fixedMin: Float? = null,
    fixedMax: Float? = null,
    minSpan: Float = 4f,
) {
    val tmp = remember { FloatArray(series.maxOfOrNull { it.capacity } ?: 150) }
    Canvas(modifier) {
        series.forEach { it.version }

        val w = size.width
        val h = size.height
        val pad = 3f

        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (s in series) {
            val n = s.copyTo(tmp)
            for (i in 0 until n) {
                val v = tmp[i]
                if (v < lo) lo = v
                if (v > hi) hi = v
            }
        }
        if (lo == Float.MAX_VALUE) {
            lo = fixedMin ?: 0f
            hi = fixedMax ?: 1f
        }
        if (fixedMin != null) lo = fixedMin
        if (fixedMax != null) hi = fixedMax
        if (fixedMin == null || fixedMax == null) {
            val span = (hi - lo).coerceAtLeast(minSpan)
            if (fixedMin != null) hi = lo + span * 1.08f
            else if (fixedMax != null) lo = hi - span * 1.08f
            else {
                val mid = (hi + lo) / 2f
                lo = mid - span * 0.6f
                hi = mid + span * 0.6f
            }
        }
        val range = (hi - lo).coerceAtLeast(0.001f)

        for (i in 1..3) {
            val y = h * i / 4f
            drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        series.forEachIndexed { idx, s ->
            val n = s.copyTo(tmp)
            if (n < 2) return@forEachIndexed
            val color = colors.getOrElse(idx) { Color.White }
            val stepX = w / (n - 1).coerceAtLeast(14)
            val x0 = w - (n - 1) * stepX
            val path = Path()
            for (i in 0 until n) {
                val x = x0 + i * stepX
                val y = pad + (h - 2 * pad) * (1f - ((tmp[i] - lo) / range).coerceIn(0f, 1f))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (idx == 0) {
                val fill = Path().apply {
                    addPath(path)
                    lineTo(w, h)
                    lineTo(x0, h)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), Color.Transparent)))
            }
            drawPath(path, color, style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
