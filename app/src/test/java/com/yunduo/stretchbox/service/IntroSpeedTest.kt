package com.yunduo.stretchbox.service

import org.junit.Assert.*
import org.junit.Test

class IntroSpeedTest {
    @Test fun limitsPlaybackRequestsToTheSelectedGameAndOpeningSeconds() {
        fun accepts(owner: String = "game", ms: Long = 500, playing: Boolean = true,
                    adjustable: Boolean = true, rate: Float = 1f, position: Long = 200,
                    duration: Long = 6000) =
            IntroSpeed.eligible("game", owner, ms, playing, adjustable, rate, position, duration)

        assertTrue(accepts())
        assertFalse(accepts(owner = "music.player"))
        assertFalse(accepts(ms = 8001))
        assertFalse(accepts(playing = false))
        assertFalse(accepts(adjustable = false))
        assertFalse(accepts(rate = 1.5f))
        assertFalse(accepts(duration = 120000))
        assertFalse(accepts(duration = 0))
        assertFalse(accepts(position = -1))
        assertFalse(accepts(position = 4000))
    }
}
