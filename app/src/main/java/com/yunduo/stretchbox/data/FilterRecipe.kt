package com.yunduo.stretchbox.data

/** Text-only interchange, no file paths or identifiers. Accept a whole recipe or nothing. */
internal object FilterRecipe {
    fun encode(s: Settings) = "SB1:" + (s.adjust.take(4) +
        listOf(s.vibrance, s.shadows, s.highlights, s.sharpness)).joinToString(",")

    fun parse(text: String): FloatArray? {
        if (text.length > 192 || !text.startsWith("SB1:")) return null
        val values = text.removePrefix("SB1:").split(',')
        if (values.size != 8) return null
        val result = FloatArray(8)
        for ((i, item) in values.withIndex()) {
            val n = item.toFloatOrNull() ?: return null
            if (!n.isFinite() || n > 1f || n < (if (i < 5) -1f else 0f)) return null
            result[i] = n
        }
        return result
    }

    /** Suggest only. Use a bounded sample of a user-picked screenshot. */
    fun suggestion(pixels: IntArray): Int {
        var dark = 0
        var bright = 0
        for (pixel in pixels) {
            val y = (54 * (pixel ushr 16 and 255) + 183 * (pixel ushr 8 and 255) +
                19 * (pixel and 255)) shr 8
            if (y < 52) dark++
            if (y > 216) bright++
        }
        val name = when {
            bright > pixels.size * .28 -> "FPS·压高光（雪地沙漠）"
            dark > pixels.size * .42 -> "FPS·夜战提亮"
            else -> "通透均衡"
        }
        return COLOR_FILTERS.indexOfFirst { it.name == name }.coerceAtLeast(0)
    }
}
