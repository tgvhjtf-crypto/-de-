package com.yunduo.stretchbox.lsp

import android.app.Activity
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** 一个窗口只跟踪一块主画面。Holder 回调可能来自渲染线程，不在那里访问 View 的布局。 */
internal class GameSurface(view: SurfaceView, queue: Any?) {
    val view = WeakReference(view)
    val queue = WeakReference(queue)
    @Volatile var size = Size(view.width, view.height)
    data class Size(val width: Int, val height: Int)

    fun updateSize(w: Int, h: Int) {
        val old = size
        if (old.width != w || old.height != h) size = Size(w, h)
    }

    // 原生队列、控件和 Activity 可能依次看到同一事件，它们的坐标原点不同。
    private val gestures = WeakHashMap<Any, Gesture>()

    fun map(receiver: Any, event: MotionEvent, config: ModuleConfig): MotionEvent? {
        val sv = view.get() ?: return null
        if (!config.enabled || !config.touchFix || !sv.visibleForInput()) return null
        val gesture = gestures.getOrPut(receiver) {
            val path = when (receiver) {
                is View -> "view"
                is Activity -> "activity"
                else -> "native"
            }
            val frame = sv.holder.surfaceFrame
            de.robv.android.xposed.XposedBridge.log(
                "StretchBox: touch path=" + path + " view=" + sv.width + "x" + sv.height +
                    " frame=" + frame?.width() + "x" + frame?.height()
            )
            Gesture()
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN || gesture.downTime != event.downTime) {
            gesture.downTime = event.downTime
            gesture.mapping = null
            gesture.mapping = TouchMapping.forSurface(sv, receiver, event, config)
        }
        return gesture.mapping?.transformEvent(event)
    }

    private class Gesture {
        var downTime = Long.MIN_VALUE
        var mapping: TouchMapping? = null
    }
}

internal fun SurfaceView.visibleForInput() =
    isShown && windowVisibility == View.VISIBLE && alpha > 0f && width > 0 && height > 0

/** 先由接收者坐标转回画面局部坐标，再按已经生效的缓冲区换算。 */
internal class TouchMapping private constructor(private val matrix: Matrix) {
    // 手势期间矩阵不变，避开每个触摸样本的一次 JNI 查询。
    private val identity = matrix.isIdentity

    fun transformEvent(event: MotionEvent): MotionEvent? {
        if (identity) return null
        val copy = MotionEvent.obtain(event)
        try {
            copy.transform(matrix)
            return copy
        } catch (e: Exception) {
            copy.recycle()
            throw e
        }
    }

    companion object {
        fun forSurface(sv: SurfaceView, receiver: Any, event: MotionEvent, config: ModuleConfig): TouchMapping? {
            val frame = sv.holder.surfaceFrame ?: return null
            val w = sv.width
            val h = sv.height
            if (w <= 0 || h <= 0 || frame.isEmpty) return null
            val matrix = Matrix()
            if (receiver !== sv) {
                if (receiver is View) {
                    receiver.transformMatrixToGlobal(matrix)
                } else {
                    // InputQueue 和 Activity 已经是窗口坐标，不能再加屏幕上的分屏或系统栏偏移。
                    val screen = IntArray(2)
                    val window = IntArray(2)
                    sv.getLocationOnScreen(screen)
                    sv.getLocationInWindow(window)
                    matrix.setTranslate((screen[0] - window[0]).toFloat(), (screen[1] - window[1]).toFloat())
                }
                sv.transformMatrixToLocal(matrix)
            }
            val point = floatArrayOf(event.x, event.y)
            matrix.mapPoints(point)
            // 只在手势开始时检查边界。拖出画面后仍须发送 MOVE、UP 和 CANCEL。
            if (point[0] < 0f || point[0] >= w || point[1] < 0f || point[1] >= h) return null
            return create(frame.width().toFloat() / w * config.touchScale,
                frame.height().toFloat() / h, config.offX, config.offY, matrix)
        }

        fun create(sx: Float, sy: Float, ox: Float, oy: Float, matrix: Matrix = Matrix()): TouchMapping {
            val x = sx.takeIf { it.isFinite() && it > 0f } ?: 1f
            val y = sy.takeIf { it.isFinite() && it > 0f } ?: 1f
            matrix.postScale(x, y)
            matrix.postTranslate(ox.takeIf { it.isFinite() } ?: 0f, oy.takeIf { it.isFinite() } ?: 0f)
            return TouchMapping(matrix)
        }
    }
}

/** 每个窗口独立选择可见主画面。弱引用避免保留已退出的 Activity 或 Surface。 */
internal object GameSurfaces {
    private val windows = WeakHashMap<View, GameSurface>()
    private val queues = WeakHashMap<Any, WeakReference<View>>()

    fun select(sv: SurfaceView, queue: () -> Any?): GameSurface? {
        if (!sv.visibleForInput()) return null
        val root = sv.rootView
        val current = synchronized(this) { windows[root] }
        val previous = current?.view?.get()
        if (previous === sv) {
            current.updateSize(sv.width, sv.height)
            return current
        }
        if (previous != null && previous.rootView === root && previous.visibleForInput() &&
            previous.width.toLong() * previous.height >= sv.width.toLong() * sv.height) return null
        // 安装回调可能触发类加载，不要同时持有触摸事件查询用的锁。
        val input = queue()
        return synchronized(this) {
            if (windows[root] !== current) return null
            current?.queue?.get()?.let { queues.remove(it) }
            if (input != null) queues[input] = WeakReference(root)
            GameSurface(sv, input).also { windows[root] = it }
        }
    }

    @Synchronized
    fun release(view: SurfaceView) {
        val entry = windows.entries.firstOrNull { it.value.view.get() === view } ?: return
        entry.value.queue.get()?.let { queues.remove(it) }
        windows.remove(entry.key)
    }

    @Synchronized
    fun forHolder(holder: Any): GameSurface? =
        windows.values.firstOrNull { it.view.get()?.holder === holder }

    @Synchronized
    fun forReceiver(receiver: Any): GameSurface? {
        return when (receiver) {
            is Activity -> windows[receiver.window?.peekDecorView() ?: return null]
            is View -> {
                val target = windows[receiver.rootView] ?: return null
                // ViewGroup 完成子控件命中测试后，可能由游戏父控件自己接收触摸。
                var v: View? = target.view.get()
                while (v != null && v !== receiver) v = v.parent as? View
                if (v === receiver) target else null
            }
            else -> windows[queues[receiver]?.get() ?: return null]?.takeIf { it.queue.get() === receiver }
        }
    }
}
