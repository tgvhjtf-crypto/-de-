package com.yunduo.stretchbox.lsp

import android.app.Activity
import android.graphics.Rect
import android.view.SurfaceHolder
import android.view.InputDevice
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSurfaceView
import org.robolectric.util.ReflectionHelpers

internal fun config(enabled: Boolean = true, touch: Boolean = true, dx: Float = 0f, dy: Float = 0f, scale: Float = 1f) =
    ModuleConfig(enabled, 0, 4f / 3f, 1440, 1080, touch, dx, dy, scale, false)

internal class Fixture(val activity: Activity, val parent: FrameLayout, val surface: SurfaceView) {
    val queue = Any()
    val target = requireNotNull(GameSurfaces.select(surface) { queue })
    val origin = IntArray(2).also { surface.getLocationInWindow(it) }

    fun map(
        receiver: Any, x: Float, y: Float, action: Int = MotionEvent.ACTION_DOWN,
        cfg: ModuleConfig = config(), downTime: Long = 10L
    ): MotionEvent? {
        val event = MotionEvent.obtain(downTime, downTime + 3, action, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        return try { GameSurfaces.forReceiver(receiver)?.map(receiver, event, cfg) }
        finally { event.recycle() }
    }
}

internal fun fixture(): Fixture {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val parent = FrameLayout(activity)
    // Robolectric 默认的 FakeSurfaceHolder.getSurfaceFrame() 总是返回 null。
    val view = object : SurfaceView(activity) {
        private val testHolder = object : ShadowSurfaceView.FakeSurfaceHolder() {
            val frame = Rect()
            override fun getSurfaceFrame(): Rect = frame
        }
        override fun getHolder(): SurfaceHolder = testHolder
    }
    activity.setContentView(parent)
    parent.addView(view)
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    // Robolectric 附着了 View，但没有系统窗口管理器来更新窗口可见状态。
    val info = ReflectionHelpers.getField<Any>(parent, "mAttachInfo")
    ReflectionHelpers.setField(info, "mWindowVisibility", View.VISIBLE)
    parent.layout(0, 0, 320, 240)
    view.layout(30, 20, 230, 120)
    view.holder.surfaceFrame.set(0, 0, 150, 120)
    check(view.visibleForInput()) {
        "shown=" + view.isShown + " window=" + view.windowVisibility + " opacity=" + view.alpha +
            " attached=" + view.isAttachedToWindow + " size=" + view.width + "x" + view.height
    }
    return Fixture(activity, parent, view)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class GameSurfaceTest {
    private fun assertPoint(x: Float, y: Float, event: MotionEvent?) {
        val result = requireNotNull(event)
        try {
            assertEquals(x, result.x, 0.001f)
            assertEquals(y, result.y, 0.001f)
        } finally { result.recycle() }
    }

    @Test fun windowAndLocalInputsAgreeAtCenterAndNearAllFourCorners() = with(fixture()) {
        assertTrue(origin[0] > 0 && origin[1] > 0)
        for ((x, y) in listOf(0f to 0f, 199f to 0f, 0f to 99f, 199f to 99f, 100f to 50f)) {
            // 实际画面 200×100 → 150×120，与设置中请求的标准 4:3 不同。
            for (receiver in listOf(queue, activity)) {
                assertPoint(x * 0.75f, y * 1.2f, map(receiver, x + origin[0], y + origin[1]))
            }
            assertPoint(x * 0.75f, y * 1.2f, map(parent, x + surface.left, y + surface.top))
            assertPoint(x * 0.75f, y * 1.2f, map(surface, x, y))
        }
    }

    @Test fun screenOriginDoesNotShiftWindowTouches() = with(fixture()) {
        val info = ReflectionHelpers.getField<Any>(surface, "mAttachInfo")
        ReflectionHelpers.setField(info, "mWindowLeft", 96)
        ReflectionHelpers.setField(info, "mWindowTop", 72)
        val screen = IntArray(2).also { surface.getLocationOnScreen(it) }
        assertEquals(origin[0] + 96, screen[0])
        assertEquals(origin[1] + 72, screen[1])
        assertPoint(75f, 60f, map(queue, origin[0] + 100f, origin[1] + 50f))
        assertPoint(75f, 60f, map(surface, 100f, 50f))
    }

    @Test fun ignoreUnappliedSizeAndUseActualFrameOnNextDown() = with(fixture()) {
        surface.holder.surfaceFrame.set(0, 0, 200, 100)
        assertNull(map(surface, 100f, 50f))
        surface.holder.surfaceFrame.set(0, 0, 134, 100)
        assertPoint(67f, 50f, map(surface, 100f, 50f))
        surface.holder.surfaceFrame.set(0, 0, 200, 150)
        assertPoint(67f, 50f, map(surface, 100f, 50f, MotionEvent.ACTION_MOVE, config(dx = 30f)))
        assertPoint(100f, 75f, map(surface, 100f, 50f, downTime = 30))
        surface.holder.surfaceFrame.setEmpty()
        assertNull(map(surface, 100f, 50f))
    }

    @Test fun rejectOutsideDownButContinueActiveDragAndCancel() = with(fixture()) {
        val x = origin[0].toFloat()
        val y = origin[1].toFloat()
        assertNull(map(queue, x - 1, y + 50))
        assertNull(map(queue, x + 100, y + 50, MotionEvent.ACTION_MOVE))
        assertNull(map(queue, x + 200, y + 100))
        assertPoint(75f, 60f, map(queue, x + 100, y + 50))
        assertPoint(165f, 144f, map(queue, x + 220, y + 120, MotionEvent.ACTION_MOVE))
        assertPoint(-3f, 0f, map(queue, x - 4, y, MotionEvent.ACTION_CANCEL))
    }

    @Test fun childVideoAndOtherWindowsCannotReplaceGameCoordinates() = with(fixture()) {
        val video = SurfaceView(activity)
        parent.addView(video)
        video.layout(0, 0, 40, 40)
        assertNull(GameSurfaces.select(video) { null })
        assertNull(GameSurfaces.forHolder(video.holder))
        assertNull(map(video, 10f, 10f))
        assertNull(map(Any(), 10f, 10f))
        val other = fixture()
        assertSame(other.target, GameSurfaces.forReceiver(other.queue))
        assertSame(target, GameSurfaces.forReceiver(queue))
        assertSame(target, GameSurfaces.forHolder(surface.holder))
        surface.visibility = View.GONE
        assertNull(map(surface, 10f, 10f))
        assertNotNull(GameSurfaces.select(video) { null })
        assertNull(GameSurfaces.forReceiver(queue))
    }

    @Test fun orientationChangeAndManualOffsetsUseBufferPixels() = with(fixture()) {
        surface.layout(30, 20, 130, 220)
        surface.holder.surfaceFrame.set(0, 0, 120, 150)
        assertSame(target, GameSurfaces.select(surface) { null })
        assertEquals(GameSurface.Size(100, 200), target.size)
        assertPoint(35f, 72f, map(surface, 50f, 100f, cfg = config(dx = 5f, dy = -3f, scale = 0.5f)))
        assertNull(map(surface, 50f, 100f, cfg = config(enabled = false)))
        assertNull(map(surface, 50f, 100f, cfg = config(touch = false)))
    }

    @Test fun equalSizedOverlayDoesNotReplaceGameUntilSurfaceDestroyed() = with(fixture()) {
        val overlay = SurfaceView(activity)
        parent.addView(overlay)
        overlay.layout(0, 0, surface.width, surface.height)
        assertNull(GameSurfaces.select(overlay) { null })
        assertSame(target, GameSurfaces.forReceiver(queue))
        GameSurfaces.release(surface)
        assertNull(GameSurfaces.forHolder(surface.holder))
        assertNull(GameSurfaces.forReceiver(queue))
        assertNotNull(GameSurfaces.select(overlay) { null })
    }
}
