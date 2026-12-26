package com.yunduo.stretchbox.data

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 预览和启动共用同一套缩放，DPI 跟随实际倍率。 */
object ResBoost {
    const val MAX_SIDE = 4096
    const val MAX_PIXELS = 8_300_000

    class Result(val w: Int, val h: Int, val dpi: Int, val k: Float) {
        fun pixelPercent(baseW: Int, baseH: Int): Int =
            (100.0 * w * h / (baseW.toDouble() * baseH).coerceAtLeast(1.0)).roundToInt()
    }

    fun apply(w: Int, h: Int, dpi: Int, k: Float): Result {
        val width = w.coerceAtLeast(1)
        val height = h.coerceAtLeast(1)
        // 消除滑块的浮点误差，例如 0.7f 乘 2400 后向下取整可能少两列。
        val requested = ((if (k.isFinite()) k else 1f).coerceIn(0.5f, 4f) * 1000).roundToInt() / 1000.0
        val scale = minOf(
            requested,
            MAX_SIDE.toDouble() / maxOf(width, height),
            sqrt(MAX_PIXELS.toDouble() / (width.toDouble() * height)),
        )
        // 向下对齐偶数，避免四舍五入后超出像素预算。
        fun even(side: Int) = ((side * scale + 1e-8).toInt() / 2 * 2).coerceAtLeast(2)
        val density = Math.round(dpi * scale).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        return Result(even(width), even(height), density, scale.toFloat())
    }

    val SCALES = listOf(0.8f to "0.8×", 1f to "1×", 1.25f to "1.25×", 1.5f to "1.5×", 2f to "2×")
}
