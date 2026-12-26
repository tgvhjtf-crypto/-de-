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

    @Test fun highRefreshOptionsPreserveRealModes() {
        val available = DisplayPolicy.highRates(listOf(59.94f, 89.91f, 120f, 143.96f, 144f, 164.99f, Float.NaN))
        assertEquals(listOf(90, 120, 144, 165), available)
        assertEquals(165, DisplayPolicy.targetHz(0, available))
        assertEquals(144, DisplayPolicy.targetHz(144, available))
    }

    @Test fun fullscreenAndLaunchFailuresAreNotSuccessfulStarts() {
        for (out in listOf("Starting: Intent {}\nError type 3", "ERR: am timeout",
                "找不到启动 Activity", "Permission Denial: denied", "java.lang.SecurityException: rejected",
                "Exception occurred while executing 'start':", "Error: Activity not started")) {
            assertTrue(out, DisplayPolicy.launchFailed(out))
        }
        assertFalse(DisplayPolicy.launchFailed("Starting: Intent { cmp=com.game/.ErrorActivity }"))
        assertTrue(DisplayPolicy.unsupportedFullscreen("ERR: Unknown option: --windowingMode"))
        assertFalse(DisplayPolicy.unsupportedFullscreen("ERR: am timeout"))
    }

    @Test fun portraitAndTransientRotationCannotStartLandscapeGame() {
        assertFalse(DisplayPolicy.matchesLandscape(1, 1080, 1920, 1))
        assertFalse(DisplayPolicy.matchesLandscape(0, 1920, 1080, 1))
        assertFalse(DisplayPolicy.matchesLandscape(1, 0, 0, 1))
        assertTrue(DisplayPolicy.matchesLandscape(3, 1920, 1080, 3))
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
