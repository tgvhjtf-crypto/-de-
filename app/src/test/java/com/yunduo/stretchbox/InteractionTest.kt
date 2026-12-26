package com.yunduo.stretchbox

import android.view.MotionEvent
import androidx.compose.ui.unit.*
import com.yunduo.stretchbox.lsp.ResizeBudget
import com.yunduo.stretchbox.ui.components.ChoiceAnchor
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class InteractionTest {
    @Test fun resizeBacksOffAndRecoversAfterStablePlay() {
        val budget = ResizeBudget()
        assertEquals(0L, budget.delay(0))
        assertEquals(88L, budget.delay(32))
        assertEquals(0L, budget.delay(120))
        assertEquals(220L, budget.delay(140))
        assertEquals(0L, budget.delay(360))
        assertEquals(-1L, budget.delay(999))
        assertEquals(0L, budget.delay(11000))
        budget.reset()
        assertEquals(0L, budget.delay(11001))
    }

    @Test fun neverCoalescePointerBoundariesOrSeparateGestures() {
        fun event(action: Int, time: Long = 10) = MotionEvent.obtain(time, time+1, action, 2f, 3f, 0)
        val move = event(MotionEvent.ACTION_MOVE)
        try {
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP,
                MotionEvent.ACTION_MOVE)) {
                val next = event(action)
                try {
                    assertEquals(action == MotionEvent.ACTION_MOVE, replaceableMove(move, next))
                    assertEquals(action == MotionEvent.ACTION_MOVE, replaceableMove(next, move))
                } finally { next.recycle() }
            }
            val other = event(MotionEvent.ACTION_MOVE, 20)
            try { assertFalse(replaceableMove(move, other)) } finally { other.recycle() }
        } finally { move.recycle() }
    }

    @Test fun menuStaysOnScreenNearTabletAndPhoneEdges() {
        val position = ChoiceAnchor(14)
        for (window in listOf(IntSize(360, 780), IntSize(1024, 440), IntSize(240, 300))) {
            for (direction in LayoutDirection.entries) {
                val menu = IntSize(230, 288)
                val anchor = IntRect(6, window.height - 48, window.width - 6, window.height)
                val result = position.calculatePosition(anchor, window, direction, menu)
                assertTrue(result.x >= 0 && result.x + menu.width <= window.width)
                assertTrue(result.y >= 0 && result.y + menu.height <= window.height)
            }
        }
    }
}
