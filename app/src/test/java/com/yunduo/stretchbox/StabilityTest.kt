package com.yunduo.stretchbox

import com.yunduo.stretchbox.data.Announcement
import com.yunduo.stretchbox.service.DisplayOptions
import com.yunduo.stretchbox.render.FrameHealth
import com.yunduo.stretchbox.render.AdaptiveDetail
import com.yunduo.stretchbox.util.DiagReport
import org.junit.Assert.*
import org.junit.Test

class StabilityTest {
    @Test fun disablingOptionalChecksKeepsForcedUpdates() {
        assertTrue(Announcement.checkOnLaunch(true, 0))
        assertFalse(Announcement.checkOnLaunch(false, 2))
        assertFalse(Announcement.checkOnLaunch(false, 3))
        assertTrue(Announcement.checkOnLaunch(false, 4))
    }

    @Test fun incompatibleDisplayRetriesOnlyWithRequiredFlags() {
        val calls = mutableListOf<Int>()
        val result = DisplayOptions.create(35, true, {}) {
            calls.add(it)
            if (calls.size == 1) throw SecurityException("group not available")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(listOf(DisplayOptions.preferred(35, true), DisplayOptions.base(true)), calls)
        assertEquals(0, DisplayOptions.preferred(33, false) and (1 shl 14))
        assertEquals(DisplayOptions.base(false), DisplayOptions.preferred(32, false))
        assertThrows(IllegalStateException::class.java) {
            DisplayOptions.create<Any>(34, false, { fail() }) { error("dead service") }
        }
    }
    @Test fun frameHistogramUsesSlowestPercentAndExcludesIdle() {
        val health = FrameHealth()
        repeat(198) { health.interval(10_000_000) }
        health.interval(50_000_000)
        health.interval(150_000_000)
        health.interval(2_000_000_000)
        assertEquals(FrameHealth.Report(10, 2, 150f, 1), health.report())
    }
    @Test fun thermalGuardHasHysteresis() {
        val a = AdaptiveDetail()
        repeat(5) { assertFalse(a.sample(1, 30, 120)) }
        repeat(3) { assertFalse(a.sample(2, 50, 90)) }
        assertTrue(a.sample(2, 50, 90))
        repeat(14) { assertFalse(a.sample(0, 90, 90)) }
        assertTrue(a.reduced)
        assertTrue(a.sample(0, 90, 90))
        assertFalse(a.reduced)
    }
    @Test fun diagnosticExportOmitsUserSuppliedData() {
        assertEquals("01-12 00:05:25.000 E Adb", DiagReport.safeEvents(
            "01-12 00:05:25.000 E/Adb: 192.168.0.1:5555 secret 123456\npackage com.game"))
    }
}
