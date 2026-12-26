package com.yunduo.stretchbox

import android.graphics.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import java.util.concurrent.atomic.AtomicInteger

/** 只有同一手势中尚未发出的连续移动可以合并，任何指针变化都是不可跨越的边界。 */
internal fun replaceableMove(old: MotionEvent, next: MotionEvent): Boolean {
    if (old.actionMasked != MotionEvent.ACTION_MOVE || next.actionMasked != MotionEvent.ACTION_MOVE ||
        old.downTime != next.downTime || old.deviceId != next.deviceId ||
        old.pointerCount != next.pointerCount || old.source != next.source ||
        old.flags != next.flags || old.edgeFlags != next.edgeFlags || old.classification != next.classification ||
        old.buttonState != next.buttonState || old.metaState != next.metaState ||
        next.eventTime < old.eventTime) return false
    for (i in 0 until old.pointerCount) {
        if (old.getPointerId(i) != next.getPointerId(i) || old.getToolType(i) != next.getToolType(i)) return false
    }
    return true
}

/** 只在布局、目标尺寸或翻转变化时生成新矩阵。发给后台线程后不再改写它。 */
internal class TouchProjection {
    private var viewW = 0
    private var viewH = 0
    private var dstW = 0
    private var dstH = 0
    private var matrix: Matrix? = null

    fun forSize(width: Int, height: Int, w: Int, h: Int, flipX: Boolean, flipY: Boolean): Matrix? {
        val x = if (flipX) -w else w
        val y = if (flipY) -h else h
        if (viewW != width || viewH != height || dstW != x || dstH != y) {
            viewW = width
            viewH = height
            dstW = x
            dstH = y
            matrix = if (x == width && y == height) null else Matrix().apply {
                setScale(x.toFloat() / width, y.toFloat() / height)
                if (flipX || flipY) postTranslate(if (flipX) w.toFloat() else 0f, if (flipY) h.toFloat() else 0f)
            }
        }
        return matrix
    }
}

internal class TouchDispatcher {
    private val thread = HandlerThread("touch-inject", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()
    private var pending: Delivery? = null
    @Volatile private var maxWait = 0L
    @Volatile private var maxSubmit = 0L
    @Volatile private var sent = 0L
    @Volatile private var errors = 0L
    data class Summary(val queued: Long, val roundTrip: Long, val sent: Long, val errors: Long)
    fun summary() = Summary(maxWait, maxSubmit, sent, errors)
    private val peakWait = AtomicInteger()
    private val peakSubmit = AtomicInteger()
    private val peakAge = AtomicInteger()
    private val merged = AtomicInteger()
    private val failed = AtomicInteger()

    // 按最新实际发送的样本计时，区分排队和系统提交。两者都不包含游戏与屏幕耗时。
    fun stats() = "触摸队列峰值=" + peakWait.getAndSet(0) + "ms 服务往返峰值=" +
        peakSubmit.getAndSet(0) + "ms 采样到发出峰值=" + peakAge.getAndSet(0) +
        "ms 合并移动=" + merged.getAndSet(0) + " 提交失败=" + failed.getAndSet(0)

    private fun AtomicInteger.record(ms: Long) {
        if (ms > get()) set(ms.toInt())
    }

    // 单生产者（UI）。Binder 事务和日志绝不持有队列锁。
    fun send(service: IStretchService, id: Int, event: MotionEvent, transform: Matrix? = null) {
        val job = synchronized(lock) {
            val tail = pending
            if (tail != null && tail.service === service && tail.id == id &&
                tail.transform === transform && replaceableMove(tail.event, event)) {
                tail.event.recycle()
                tail.event = event
                tail.queuedAt = SystemClock.uptimeMillis()
                merged.incrementAndGet()
                return
            }
            Delivery(service, id, event, transform).also {
                pending = if (event.actionMasked == MotionEvent.ACTION_MOVE) it else null
            }
        }
        if (!handler.post(job)) {
            synchronized(lock) { if (pending === job) pending = null }
            event.recycle()
        }
    }

    private inner class Delivery(
        val service: IStretchService, val id: Int, var event: MotionEvent, val transform: Matrix?,
    ) : Runnable {
        var queuedAt = SystemClock.uptimeMillis()
        override fun run() {
            synchronized(lock) { if (pending === this) pending = null }
            try {
                val wait = SystemClock.uptimeMillis() - queuedAt
                if (wait > maxWait) maxWait = wait
                peakWait.record(wait)
                sent++
                // 被替换的 MOVE 无需变换。保留实际发出事件的历史、压力和所有触点。
                if (transform != null) event.transform(transform)
                val start = SystemClock.uptimeMillis()
                peakAge.record(start - event.eventTime)
                // 只有此线程等待提交回执。服务忙时允许 UI 继续替换下一条 MOVE，
                // 不把不可撤回的旧坐标不断塞进单向 Binder 队列。
                val accepted = service.submitTouch(id, event)
                val elapsed = SystemClock.uptimeMillis() - start
                if (elapsed > maxSubmit) maxSubmit = elapsed
                peakSubmit.record(elapsed)
                if (!accepted) { errors++; failed.incrementAndGet() }
            } catch (_: Exception) {
                // 由状态采样线程汇总失败次数，输入线程不碰日志文件。
                errors++
                failed.incrementAndGet()
            } finally {
                event.recycle()
            }
        }
    }
    fun close() { thread.quitSafely() }
}
