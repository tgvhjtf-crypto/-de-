package com.yunduo.stretchbox

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import com.yunduo.stretchbox.util.AppLog
import java.util.concurrent.atomic.AtomicInteger

/** 只有同一手势中尚未发出的连续移动可以合并，任何指针变化都是不可跨越的边界。 */
internal fun replaceableMove(old: MotionEvent, next: MotionEvent): Boolean {
    if (old.actionMasked != MotionEvent.ACTION_MOVE || next.actionMasked != MotionEvent.ACTION_MOVE ||
        old.downTime != next.downTime || old.deviceId != next.deviceId ||
        old.pointerCount != next.pointerCount || old.source != next.source ||
        old.buttonState != next.buttonState || old.metaState != next.metaState ||
        next.eventTime < old.eventTime) return false
    for (i in 0 until old.pointerCount) {
        if (old.getPointerId(i) != next.getPointerId(i) || old.getToolType(i) != next.getToolType(i)) return false
    }
    return true
}

internal class TouchDispatcher {
    private val thread = HandlerThread("touch-inject", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()
    private var pending: Delivery? = null
    private val peakWait = AtomicInteger()
    private val merged = AtomicInteger()
    private val failed = AtomicInteger()

    fun stats() = "触摸队列峰值=" + peakWait.getAndSet(0) + "ms 合并移动=" +
        merged.getAndSet(0) + " 提交失败=" + failed.getAndSet(0)

    // 单生产者（UI）。Binder 事务和日志绝不持有队列锁。
    fun send(service: IStretchService, id: Int, event: MotionEvent) {
        val job = synchronized(lock) {
            val tail = pending
            if (tail != null && tail.service === service && tail.id == id && replaceableMove(tail.event, event)) {
                tail.event.recycle()
                tail.event = event
                merged.incrementAndGet()
                return
            }
            Delivery(service, id, event).also {
                pending = if (event.actionMasked == MotionEvent.ACTION_MOVE) it else null
            }
        }
        if (!handler.post(job)) {
            synchronized(lock) { if (pending === job) pending = null }
            event.recycle()
        }
    }

    private inner class Delivery(val service: IStretchService, val id: Int, var event: MotionEvent) : Runnable {
        private val queuedAt = SystemClock.uptimeMillis()
        override fun run() {
            synchronized(lock) { if (pending === this) pending = null }
            try {
                val wait = (SystemClock.uptimeMillis() - queuedAt).toInt()
                if (wait > peakWait.get()) peakWait.set(wait)
                service.injectTouch(id, event)
            } catch (e: Exception) {
                if (failed.incrementAndGet() == 1) AppLog.w("Touch", "触摸提交失败：${e.javaClass.simpleName}")
            } finally {
                event.recycle()
            }
        }
    }
    fun close() { thread.quitSafely() }
}
