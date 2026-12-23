package com.yunduo.stretchbox

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.view.InputDevice
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TouchDispatcherTest {
    // 走真实 AIDL Proxy 和 Parcel，用门闩模拟服务尚未提交 DOWN，不依赖 sleep 或设备速度。
    private class SlowService(private val rejectMoves: Boolean = false) : Binder() {
        val entered = CountDownLatch(1)
        val delivered = java.util.concurrent.Semaphore(0)
        val proceed = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val actions = mutableListOf<Pair<Int, Int>>()
        var oneWay = false
        var lastTx = 0
        var lastId = -1
        var secondX = Float.NaN
        var lastY = Float.NaN
        val proxy: IStretchService = IStretchService.Stub.asInterface(this)

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface(IStretchService.DESCRIPTOR)
            lastTx = code
            lastId = data.readInt()
            check(data.readInt() == 1)
            val event = MotionEvent.CREATOR.createFromParcel(data)
            try {
                oneWay = (flags and IBinder.FLAG_ONEWAY) != 0
                actions.add(event.action to event.x.toInt())
                delivered.release()
                lastY = event.y
                if (event.pointerCount > 1) secondX = event.getX(1)
                if (event.action == MotionEvent.ACTION_DOWN) {
                    entered.countDown()
                    if (!oneWay) check(proceed.await(10, TimeUnit.SECONDS))
                }
                reply?.writeNoException()
                reply?.writeInt(if (rejectMoves && event.actionMasked == MotionEvent.ACTION_MOVE) 0 else 1)
                if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                    finished.countDown()
                }
                return true
            } finally {
                event.recycle()
            }
        }
    }

    @Test fun readyServiceKeepsEverySampleWithoutFrameRateThrottling() {
        val live = SlowService()
        val dispatcher = TouchDispatcher()
        try {
            live.proceed.countDown()
            for (i in 0..241) {
                val action = when (i) {
                    0 -> MotionEvent.ACTION_DOWN
                    241 -> MotionEvent.ACTION_UP
                    else -> MotionEvent.ACTION_MOVE
                }
                dispatcher.send(live.proxy, 9, MotionEvent.obtain(0, i.toLong(), action, i.toFloat(), 0f, 0))
                assertTrue(live.delivered.tryAcquire(5, TimeUnit.SECONDS))
            }
            assertEquals((0..241).toList(), live.actions.map { it.second })
            assertTrue(dispatcher.stats().contains("合并移动=0"))
        } finally { dispatcher.close() }
    }

    @Test fun serviceBackpressureKeepsOnlyLatestConsecutiveMove() {
        val slow = SlowService()
        val dispatcher = TouchDispatcher()
        fun send(a: Int, x: Int) {
            val ev = MotionEvent.obtain(10L, 10L + x, a, x.toFloat(), 15f, 0)
            ev.source = InputDevice.SOURCE_TOUCHSCREEN
            dispatcher.send(slow.proxy, 9, ev)
        }
        try {
            send(MotionEvent.ACTION_DOWN, 0)
            assertTrue(slow.entered.await(5, TimeUnit.SECONDS))
            for (i in 1..240) send(MotionEvent.ACTION_MOVE, i)
            send(MotionEvent.ACTION_UP, 241)
            slow.proceed.countDown()
            assertTrue(slow.finished.await(5, TimeUnit.SECONDS))
            assertFalse("单向发送无法感知服务积压，提交了 " + slow.actions.size + " 个事件", slow.oneWay)
            assertEquals(9, slow.lastId)
            assertEquals(IBinder.FIRST_CALL_TRANSACTION + 16, slow.lastTx)
            assertTrue(dispatcher.stats().contains("合并移动=239"))
            assertEquals(listOf(MotionEvent.ACTION_DOWN to 0, MotionEvent.ACTION_MOVE to 240,
                MotionEvent.ACTION_UP to 241), slow.actions)
        } finally {
            slow.proceed.countDown()
            dispatcher.close()
        }
    }

    @Test fun projectionChangesKeepOldEventsAndPreservePointerBoundaries() {
        val slow = SlowService()
        val dispatcher = TouchDispatcher()
        val projection = TouchProjection()
        assertNull(projection.forSize(200, 100, 200, 100, false, false))
        val first = projection.forSize(200, 100, 400, 50, false, false)
        assertSame(first, projection.forSize(200, 100, 400, 50, false, false))
        var transform = first
        var time = 10L
        fun send(action: Int, x: Int, count: Int = 1) {
            val props = Array(count) { i -> MotionEvent.PointerProperties().apply {
                id = 3 + 2 * i
                toolType = MotionEvent.TOOL_TYPE_FINGER
            } }
            val coords = Array(count) { i -> MotionEvent.PointerCoords().apply {
                this.x = x + 12f * i
                y = 20f
                pressure = .75f
            } }
            dispatcher.send(slow.proxy, 9, MotionEvent.obtain(10L, time++, action, count, props,
                coords, 0, 0, 1f, 1f, 3, 0, InputDevice.SOURCE_TOUCHSCREEN, 0), transform)
        }
        val down2 = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val up2 = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        try {
            send(MotionEvent.ACTION_DOWN, 1)
            assertTrue(slow.entered.await(5, TimeUnit.SECONDS))
            send(MotionEvent.ACTION_MOVE, 2)
            send(MotionEvent.ACTION_MOVE, 3)
            transform = projection.forSize(200, 100, 400, 50, true, true)
            send(MotionEvent.ACTION_MOVE, 4)
            send(down2, 5, 2)
            send(MotionEvent.ACTION_MOVE, 6, 2)
            send(MotionEvent.ACTION_MOVE, 7, 2)
            send(up2, 8, 2)
            send(MotionEvent.ACTION_MOVE, 9)
            send(MotionEvent.ACTION_CANCEL, 10)
            slow.proceed.countDown()
            assertTrue(slow.finished.await(5, TimeUnit.SECONDS))
            assertEquals(listOf(MotionEvent.ACTION_DOWN to 2, MotionEvent.ACTION_MOVE to 6,
                MotionEvent.ACTION_MOVE to 392, down2 to 390, MotionEvent.ACTION_MOVE to 386,
                up2 to 384, MotionEvent.ACTION_MOVE to 382, MotionEvent.ACTION_CANCEL to 380), slow.actions)
            assertEquals(360f, slow.secondX, .01f)
            assertEquals(40f, slow.lastY, .01f)
        } finally {
            slow.proceed.countDown()
            dispatcher.close()
        }
    }

    @Test fun rejectionIsReportedAndDoesNotReplayOrLoseUp() {
        val slow = SlowService(rejectMoves = true)
        val dispatcher = TouchDispatcher()
        try {
            slow.proceed.countDown()
            for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) {
                dispatcher.send(slow.proxy, 9, MotionEvent.obtain(1L, 2L, a, 3f, 5f, 0))
            }
            assertTrue(slow.finished.await(5, TimeUnit.SECONDS))
            assertEquals(3, slow.actions.size)
            assertTrue(dispatcher.stats().contains("提交失败=1"))
            assertTrue(dispatcher.stats().contains("提交失败=0"))
        } finally { dispatcher.close() }
    }

    @Test fun alreadyRunningV4AdbKeepsItsOriginalTransaction() {
        val service = com.yunduo.stretchbox.shizuku.ServiceClient
        val slow = SlowService()
        val ev = MotionEvent.obtain(1L, 2L, MotionEvent.ACTION_MOVE, 1f, 2f, 0)
        try {
            service.selectMode(0)
            assertTrue(service.onServiceBinder(slow, 4, false))
            assertTrue(requireNotNull(service.service).submitTouch(9, ev))
            assertTrue(slow.oneWay)
            assertEquals(IBinder.FIRST_CALL_TRANSACTION + 6, slow.lastTx)
            assertEquals(listOf(MotionEvent.ACTION_MOVE to 1), slow.actions)
        } finally {
            ev.recycle()
            service.selectMode(1)
        }
    }
}
