package com.yunduo.stretchbox.data

import org.junit.Assert.*
import org.junit.Test

class DisplayPolicyTest {
    @Test fun landscapeTabletsAndPortraitPhonesMapBothWays() {
        assertEquals(listOf(1, 1, 3, 3), (0..3).map { DisplayPolicy.landscapeRotation(it, false) })
        assertEquals(listOf(3, 3, 1, 1), (0..3).map { DisplayPolicy.landscapeRotation(it, true) })
    }

    @Test fun explicitRateAndAutoUseSameSupportedModes() {
        val modes = listOf(120, 0, 60, 90, 120)
        assertEquals(120, DisplayPolicy.targetHz(0, modes))
        assertEquals(60, DisplayPolicy.targetHz(60, modes))
        assertEquals(90, DisplayPolicy.targetHz(100, modes))
        assertEquals(60, DisplayPolicy.targetHz(75, modes))
        assertEquals(60, DisplayPolicy.targetHz(165, emptyList()))
    }

    @Test fun detailScalesPixelsAndDpiWithoutSharpening() {
        val r = ResBoost.apply(2560, 1600, 320, RenderPreset.DETAIL.scale)
        assertEquals(2816, r.w)
        assertEquals(1760, r.h)
        assertEquals(352, r.dpi)
        assertEquals(121, r.pixelPercent(2560, 1600))
        assertEquals(0f, RenderPreset.DETAIL.sharpness)
    }

    @Test fun largeInputsRespectBothCapsAndEvenAlignment() {
        for (size in listOf(3840 to 2160, 4096 to 4096, 3200 to 1440, 200 to 2400)) {
            for (k in listOf(0.5f, 1.1f, 1.25f, 4f, Float.NaN)) {
                val r = ResBoost.apply(size.first, size.second, 420, k)
                assertTrue(r.w * r.h <= ResBoost.MAX_PIXELS)
                assertTrue(maxOf(r.w, r.h) <= ResBoost.MAX_SIDE)
                assertEquals(0, (r.w or r.h) and 1)
            }
        }
    }
}
