package com.yunduo.stretchbox.util

import org.junit.Assert.*
import org.junit.Test

class GameMemoryTest {
    @Test fun lowRamAndPressureAreIndependentOfTheMarketingCapacity() {
        val gb = 1L shl 30
        assertTrue(GameMemory.needsTrim(false, false, 8 * gb, 3 * gb, gb))
        assertTrue(GameMemory.needsTrim(true, false, 12 * gb, 5 * gb, gb))
        assertTrue(GameMemory.needsTrim(false, true, 16 * gb, 3 * gb, gb))
        assertTrue(GameMemory.needsTrim(false, false, 16 * gb, gb, gb))
        assertFalse(GameMemory.needsTrim(false, false, 12 * gb, 3 * gb, gb))
        assertFalse(GameMemory.needsTrim(false, false, 0, 0, 0))
    }
}
