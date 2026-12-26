package com.yunduo.stretchbox.render

import kotlin.math.abs
import kotlin.math.roundToInt

/** 不变参数同时供 GL 和设置预览使用。仅预览在后台线程做逐像素计算。 */
internal data class ColorGrade(
    val brightness: Float = 0f, val contrastAmount: Float = 0f,
    val saturationAmount: Float = 0f, val temperature: Float = 0f,
    val vibrance: Float = 0f, val shadows: Float = 0f,
    val sharp: Float = 0f, val highlights: Float = 0f,
) {
    val exposure = brightness * .95f
    val contrast = contrastAmount * .9f
    val saturation = 1f + saturationAmount
    val warm = temperature * .48f
    val neutral = brightness == 0f && contrastAmount == 0f && saturationAmount == 0f &&
        temperature == 0f && vibrance == 0f && shadows == 0f && highlights == 0f && sharp <= .01f

    private fun channel(pixel: Int, shift: Int) = ((pixel ushr shift) and 255) / 255f
    private fun byte(value: Float) = (value * 255f).roundToInt().coerceIn(0, 255)
    private fun luma(r: Float, g: Float, b: Float) = r * .2126f + g * .7152f + b * .0722f
    private fun luma(pixel: Int) = luma(channel(pixel, 16), channel(pixel, 8), channel(pixel, 0))

    fun previewPixel(source: IntArray, width: Int, i: Int): Int {
        val pixel = source[i]
        if (neutral) return pixel
        var r = channel(pixel, 16)
        var g = channel(pixel, 8)
        var b = channel(pixel, 0)
        if (sharp > .01f) {
            val n = if (i >= width) source[i - width] else pixel
            val s = if (i + width < source.size) source[i + width] else pixel
            val w = if (i % width != 0) source[i - 1] else pixel
            val e = if (i % width != width - 1) source[i + 1] else pixel
            val d = luma(r, g, b) - .25f * (luma(n) + luma(s) + luma(e) + luma(w))
            val edge = ((abs(d) - .008f) / .047f).coerceIn(0f, 1f)
            val delta = (d * sharp * edge * edge * (3f - 2f * edge)).coerceIn(-.085f, .085f)
            fun sharpen(value: Float, shift: Int): Float {
                val a = channel(n, shift)
                val h = channel(s, shift)
                val l = channel(w, shift)
                val k = channel(e, shift)
                return (value + delta).coerceIn(minOf(value, minOf(a, h), minOf(l, k)),
                    maxOf(value, maxOf(a, h), maxOf(l, k)))
            }
            r = sharpen(r, 16)
            g = sharpen(g, 8)
            b = sharpen(b, 0)
        }
        val y = luma(r, g, b)
        var t = y + contrast * y * (1f - y) * (2f * y - 1f)
        t += exposure * t * (1f - t)
        val inv = 1f - t
        t += 1.85f * t * inv * (shadows * inv * inv - highlights * t * t)
        val muted = 1f - (maxOf(r, g, b) - minOf(r, g, b))
        val sat = saturation * (1f + vibrance * muted * muted)
        val shift = warm * t * (1f - t)
        r = (r - y) * sat + shift
        g = (g - y) * sat - .1963f * shift
        b = (b - y) * sat - shift
        val room = minOf(1f, (1f - t) / maxOf(.001f, maxOf(r, g, b)), t / maxOf(.001f, -minOf(r, g, b)))
        return (pixel and -0x1000000) or (byte(t + r * room) shl 16) or
            (byte(t + g * room) shl 8) or byte(t + b * room)
    }
}
