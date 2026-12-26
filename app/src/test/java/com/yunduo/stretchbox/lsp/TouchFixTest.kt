package com.yunduo.stretchbox.lsp

import android.view.InputDevice
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TouchFixTest {
    private fun Fixture.fullscreen(width: Int = 1440, height: Int = 1080) {
        surface.rootView.layout(0, 0, 2400, 1080)
        surface.layout(0, 0, 2400, 1080)
        val offset = IntArray(2).also { surface.getLocationInWindow(it) }
        surface.offsetLeftAndRight(-offset[0])
        surface.offsetTopAndBottom(-offset[1])
        surface.holder.surfaceFrame.set(0, 0, width, height)
    }

    private fun contact(action: Int, x: Float, y: Float, time: Long = 10) =
        MotionEvent.obtain(time, time + 1, action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }

    @Test
    @Config(sdk = [34, 35], manifest = Config.NONE)
    fun windowInputReachesGameBeforeDispatchAndSkipsNestedScaling() = with(fixture()) {
        fullscreen()
        val cfg = config()
        StretchHooker.config = cfg
        val hook = TouchFix.WindowInput(requireNotNull(javaClass.classLoader))
        val stage = ReflectionHelpers.getField<Any>(surface.rootView.parent, "mFirstPostImeInputStage")
        assertTrue(hook.stage.isInstance(stage))
        val queued = ReflectionHelpers.callConstructor(hook.queued)
        val param = de.robv.android.xposed.XC_MethodHook.MethodHookParam().apply {
            thisObject = stage
            args = arrayOf(queued)
        }
        val after = hook.javaClass.getDeclaredMethod("afterHookedMethod", param.javaClass).apply { isAccessible = true }
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) {
            val event = contact(action, 2000f, 900f)
            try {
                ReflectionHelpers.setField(queued, "mEvent", event)
                after.invoke(hook, param)
                assertEquals(1200f, event.x, 0.001f)
                assertEquals(900f, event.y, 0.001f)
                for (receiver in listOf(queue, activity, surface)) assertNull(target.map(receiver, event, cfg))
            } finally { event.recycle() }
        }
    }

    @Test fun expandingAndInsetSurfacesKeepPhysicalHitTesting() = with(fixture()) {
        val cfg = config()
        val inset = contact(MotionEvent.ACTION_DOWN, origin[0] + 100f, origin[1] + 50f)
        try {
            target.mapBeforeDispatch(inset, cfg)
            assertEquals(origin[0] + 100f, inset.x, 0.001f)
            val mapped = requireNotNull(target.map(queue, inset, cfg))
            try { assertEquals(75f, mapped.x, 0.001f) } finally { mapped.recycle() }
        } finally { inset.recycle() }

        fullscreen(2400, 1800)
        val edge = contact(MotionEvent.ACTION_DOWN, 2399f, 1077f, 100)
        try {
            target.mapBeforeDispatch(edge, cfg)
            assertEquals(1077f, edge.y, 0.001f)
            val mapped = requireNotNull(target.map(surface, edge, cfg))
            try { assertEquals(1795f, mapped.y, 0.001f) } finally { mapped.recycle() }
        } finally { edge.recycle() }
    }

    @Test fun preservesHistoryMultiplePointersAndLocalCoordinates() {
        val props = arrayOf(3, 7).map { id -> MotionEvent.PointerProperties().apply { this.id = id; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
        fun coords(x: Float, y: Float) = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 0.7f; size = 0.4f }
        val event = MotionEvent.obtain(100L, 110L, MotionEvent.ACTION_MOVE, 2, props,
            arrayOf(coords(10f, 20f), coords(40f, 60f)), 0, 0, 1f, 1f, 2, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0)
        event.addBatch(120L, arrayOf(coords(15f, 25f), coords(45f, 65f)), 0)
        event.offsetLocation(20f, -10f) // 模拟非零窗口边距，raw 与 local 不同。
        // Robolectric 的 obtain 浅复制历史坐标，不能把转换后的原事件当测试预期。
        // 使用独立的固定预期，仍逐项验证多指、当前与历史坐标。
        val expectedX = floatArrayOf(75f, 135f)
        val expectedY = floatArrayOf(4.5f, 24.5f)
        val expectedHistoryX = floatArrayOf(65f, 125f)
        val expectedHistoryY = floatArrayOf(2f, 22f)
        val mapping = TouchMapping.create(2f, 0.5f, 5f, -3f)
        val mapped = requireNotNull(mapping.transformEvent(event))
        try {
            assertEquals(1, mapped.historySize)
            assertEquals(2, mapped.pointerCount)
            for (i in 0..1) {
                assertEquals(event.getPointerId(i), mapped.getPointerId(i))
                assertEquals(expectedX[i], mapped.getX(i), 0.001f)
                assertEquals(expectedY[i], mapped.getY(i), 0.001f)
                assertEquals(expectedHistoryX[i], mapped.getHistoricalX(i, 0), 0.001f)
                assertEquals(expectedHistoryY[i], mapped.getHistoricalY(i, 0), 0.001f)
                assertEquals(event.getPressure(i), mapped.getPressure(i), 0.001f)
            }
            assertEquals(35f, event.x, 0.001f)
            assertEquals(15f, event.y, 0.001f)
            assertEquals(event.action, mapped.action)
            assertEquals(event.eventTime, mapped.eventTime)
            assertEquals(event.downTime, mapped.downTime)
            assertEquals(event.source, mapped.source)
        } finally { mapped.recycle(); event.recycle() }
    }

    @Test fun identityAndInvalidMappingsLeaveEventUnchanged() {
        val event = MotionEvent.obtain(1, 2, MotionEvent.ACTION_DOWN, 8f, 9f, 0)
        try {
            val mapping = TouchMapping.create(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, Float.NEGATIVE_INFINITY)
            assertNull(mapping.transformEvent(event))
        } finally { event.recycle() }
    }
    private class Hooks {
        val field = TouchFix::class.java.getDeclaredField("callback").apply { isAccessible = true }
        val hook = field.get(null)
        val paramType = de.robv.android.xposed.XC_MethodHook.MethodHookParam::class.java
        val before = hook.javaClass.getDeclaredMethod("beforeHookedMethod", paramType).apply { isAccessible = true }
        val after = hook.javaClass.getDeclaredMethod("afterHookedMethod", paramType).apply { isAccessible = true }
        init {
            StretchHooker.config = config()
        }
    }

    @Test fun nativeCopyDoesNotRescaleTheJavaFallback() = with(Hooks()) {
        val game = fixture()
        val original = MotionEvent.obtain(1, 2, MotionEvent.ACTION_DOWN,
            game.origin[0] + 100f, game.origin[1] + 50f, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        val initialX = original.x
        val initialY = original.y
        try {
            val token = Any()
            for (receiver in listOf(game.queue, game.activity)) {
                val param = de.robv.android.xposed.XC_MethodHook.MethodHookParam().apply {
                    thisObject = receiver
                    args = if (receiver === game.queue) arrayOf(original, token, false, null) else arrayOf(original)
                }
                before.invoke(hook, param)
                val mapped = param.args[0] as MotionEvent
                assertNotSame(original, mapped)
                assertEquals(75f, mapped.x, 0.001f)
                assertEquals(60f, mapped.y, 0.001f)
                after.invoke(hook, param)
                assertSame(original, param.args[0])
                if (receiver === game.queue) assertSame(token, param.args[1])
                assertEquals(initialX, original.x, 0.001f)
                assertEquals(initialY, original.y, 0.001f)
            }
        } finally { original.recycle() }
    }

    @Test fun repeatedNestedAndUnmappedEventsDoNotLeakDispatchState() = with(Hooks()) {
        val sv = fixture().surface
        sv.holder.surfaceFrame.set(0, 0, sv.width * 2, sv.height * 2)
        fun param(input: Any) = de.robv.android.xposed.XC_MethodHook.MethodHookParam().apply {
            thisObject = sv
            args = arrayOf(input)
        }
        val key = android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_A)
        repeat(240) { i ->
            val motion = MotionEvent.obtain(1, i + 1L,
                if (i == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE, 8f, 9f, 0
            ).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try {
                // 原生队列也会收到按键。它的嵌套分发不应改写参数或污染下一次独立触摸。
                val other = param(key)
                val outer = param(motion)
                before.invoke(hook, other)
                before.invoke(hook, outer)
                after.invoke(hook, outer)
                after.invoke(hook, other)
                assertSame(key, other.args[0])
                assertSame(motion, outer.args[0])
                before.invoke(hook, outer)
                val mapped = outer.args[0] as MotionEvent
                val children = List(3) { param(mapped) }
                children.forEach { before.invoke(hook, it) }
                children.asReversed().forEach { after.invoke(hook, it) }
                assertEquals(16f, mapped.x, 0.001f)
                after.invoke(hook, outer)
                assertSame(motion, outer.args[0])
                assertEquals(8f, motion.x, 0.001f)
            } finally { motion.recycle() }
        }
    }

    @Test fun nestedDispatchIsMappedOnceAndRestoresOriginalEvent() = with(Hooks()) {
        val sv = fixture().surface
        sv.holder.surfaceFrame.set(0, 0, sv.width * 2, sv.height * 2)
        val original = MotionEvent.obtain(1, 2, MotionEvent.ACTION_DOWN, 8f, 9f, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        val outer = de.robv.android.xposed.XC_MethodHook.MethodHookParam().apply { thisObject = sv; args = arrayOf(original) }
        before.invoke(hook, outer)
        val mapped = outer.args[0] as MotionEvent
        assertNotSame(original, mapped)
        assertEquals(16f, mapped.x, 0.001f)
        val child = de.robv.android.xposed.XC_MethodHook.MethodHookParam().apply { thisObject = sv; args = arrayOf(mapped) }
        before.invoke(hook, child)
        assertSame(mapped, child.args[0])
        after.invoke(hook, child)
        assertEquals(16f, mapped.x, 0.001f)
        after.invoke(hook, outer)
        assertSame(original, outer.args[0])
        assertEquals(8f, original.x, 0.001f)
        original.recycle()
    }

}
