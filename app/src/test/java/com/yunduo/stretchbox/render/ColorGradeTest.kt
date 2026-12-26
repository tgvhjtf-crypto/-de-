package com.yunduo.stretchbox.render

import com.yunduo.stretchbox.data.COLOR_FILTERS
import org.junit.Assert.*
import org.junit.Test

class ColorGradeTest {
    private val ramp = IntArray(256) { -0x1000000 or (it * 0x010101) }
    private fun grade(y: Int, g: ColorGrade) = g.previewPixel(ramp, ramp.size, y) and 255

    @Test fun disabledAndFlatFieldsAreUnchanged() {
        val colors = intArrayOf(0xff0a7ace.toInt(), -1, 0xff010202.toInt(), 0xff000000.toInt())
        for (i in colors.indices) {
            assertEquals(colors[i], ColorGrade().previewPixel(colors, colors.size, i))
            val flat = IntArray(9) { colors[i] }
            assertEquals(colors[i], ColorGrade(sharp = 1f).previewPixel(flat, 3, 4))
        }
    }

    @Test fun independentShadowAndHighlightControlsKeepWhiteAndBlack() {
        val shadows = ColorGrade(shadows = .8f)
        val highlights = ColorGrade(highlights = .8f)
        assertTrue(grade(44, shadows) > 64)
        assertTrue(grade(210, highlights) < 190)
        assertTrue(grade(44, highlights) >= 41)
        assertTrue(grade(210, shadows) <= 213)
        for (g in listOf(shadows, highlights, ColorGrade(shadows = 1f, highlights = 1f))) {
            assertEquals(0, grade(0, g))
            assertEquals(255, grade(255, g))
            val curve = ramp.indices.map { grade(it, g) }
            assertTrue(curve.zipWithNext().all { (a, b) -> a <= b })
        }
    }

    @Test fun everyPresetKeepsMonotonicLuminanceAndTransparentOriginal() {
        for (preset in COLOR_FILTERS) {
            val p = preset.values.copyOf(7)
            val g = ColorGrade(p[0], p[1], p[2], p[3], p[4], p[5], 0f, p[6])
            assertEquals(preset == COLOR_FILTERS.first(), g.neutral)
            assertEquals(0, grade(0, g))
            assertEquals(255, grade(255, g))
            val luma = ramp.indices.map {
                val color = g.previewPixel(ramp, ramp.size, it)
                0.2126 * ((color ushr 16) and 255) + .7152 * ((color ushr 8) and 255) + .0722 * (color and 255)
            }
            assertTrue(preset.name, luma.zipWithNext().all { (a, b) -> a <= b + 1.0 })
        }
    }

    @Test fun vibranceFavorsMutedColorsAndGrayscaleStaysNeutral() {
        val pixels = intArrayOf(0xff938777.toInt(), 0xff00ff00.toInt())
        val vibrant = ColorGrade(vibrance = 1f)
        val muted = vibrant.previewPixel(pixels, 2, 0)
        assertTrue((muted and 255) < (pixels[0] and 255))
        assertEquals(pixels[1], vibrant.previewPixel(pixels, 2, 1))
        val gray = ColorGrade(saturationAmount = -1f).previewPixel(pixels, 2, 1)
        assertEquals(gray and 255, gray ushr 8 and 255)
        assertEquals(gray and 255, gray ushr 16 and 255)
    }
}
