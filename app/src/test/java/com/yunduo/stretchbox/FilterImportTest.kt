package com.yunduo.stretchbox

import com.yunduo.stretchbox.data.COLOR_FILTERS
import com.yunduo.stretchbox.data.FilterRecipe
import com.yunduo.stretchbox.render.CubeLut
import org.junit.Assert.*
import org.junit.Test

class FilterImportTest {
    private val identity = buildString {
        appendLine("TITLE \"Test\"")
        appendLine("LUT_3D_SIZE 2")
        for (b in 0..1) for (g in 0..1) for (r in 0..1) appendLine("$r $g $b")
    }
    @Test fun redFastestAndTrilinearInterpolation() {
        val lut = CubeLut.parse(identity.byteInputStream())
        for (color in listOf(0x7fff0000,0x00ffffff,0x66aa91fd,0,0x12345678))
            assertEquals(color, lut.map(color))
        assertEquals(0x00112233,CubeLut.parse(identity.byteInputStream()).map(0x112233))
    }
    @Test fun rejectsMalformedAndOversizeInput() {
        for (bad in listOf("LUT_3D_SIZE 10000",identity.take(45),identity+"0 0 0",identity.replace("1 1 1","NaN 1 1"),
                "DOMAIN_MIN -1 -1 -1\n"+identity,"x".repeat(2097153))) {
            assertThrows(IllegalArgumentException::class.java) { CubeLut.parse(bad.byteInputStream()) }
        }
    }
    @Test fun recipeAndHints() {
        assertNotNull(FilterRecipe.parse("SB1:-1,0,1,0,0,0,0,1"))
        for (x in listOf("SB1:1","SB1:0,0,0,0,0,0,-1,0","SB1:0,NaN,0,0,0,0,0,1","SB1:0,0,0,2,0,0,0,0"))
            assertNull(FilterRecipe.parse(x))
        assertTrue(COLOR_FILTERS[FilterRecipe.suggestion(intArrayOf(0))].name.contains("夜战"))
        assertTrue(COLOR_FILTERS[FilterRecipe.suggestion(intArrayOf(-1))].name.contains("压高光"))
    }
}
