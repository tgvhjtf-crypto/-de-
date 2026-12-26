package com.yunduo.stretchbox.ui.appearance

import org.junit.Assert.*
import org.junit.Test

class CrosshairGeometryTest {
    @Test fun previewMatchesGamePositionAtDifferentSizes() {
        for (scale in listOf(0.2f, 0.5f, 1f)) {
            val config = CrosshairConfig(sizeDp = 40f, offsetXDp = -75f, offsetYDp = 42f)
            val p = config.forPreview(scale)
            assertEquals((400f + config.offsetXDp) * scale, 400f * scale + p.offsetXDp, 0.001f)
            assertEquals((240f + config.offsetYDp) * scale, 240f * scale + p.offsetYDp, 0.001f)
            assertEquals(config.sizeDp * scale, p.sizeDp, 0.001f)
            assertEquals(config.enabled, p.enabled)
        }
    }
    @Test fun clampsPositionsToVisibleAreaWithoutChangingStyle() {
        val p = CrosshairConfig(sizeDp = 60f, offsetXDp = 500f, offsetYDp = -500f, style = Reticle.PLUS).constrained(800f, 480f)
        assertEquals(370f, p.offsetXDp, 0.001f)
        assertEquals(-210f, p.offsetYDp, 0.001f)
        assertEquals(Reticle.PLUS, p.style)
    }
}
