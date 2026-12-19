package com.yunduo.stretchbox.lsp

import android.graphics.Matrix
import android.view.InputDevice
import android.view.MotionEvent
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/** 在分发入口转换已有的局部坐标，保留多指、历史采样、压力和事件时间。 */
object TouchFix {
    @Volatile private var installed = false
    @Volatile private var mapping = Mapping(1f, 1f, 0f, 0f)
    private class Mapping(val sx: Float, val sy: Float, val ox: Float, val oy: Float) {
        val matrix = Matrix().apply { setValues(floatArrayOf(sx, 0f, ox, 0f, sy, oy, 0f, 0f, 1f)) }
        val identity = sx == 1f && sy == 1f && ox == 0f && oy == 0f
    }
    private data class Dispatch(val original: MotionEvent?, val mapped: MotionEvent?)
    private val dispatches = ThreadLocal.withInitial { java.util.ArrayDeque<Dispatch>() }

    private val callback = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val stack = requireNotNull(dispatches.get())
            val original = param.args.firstOrNull() as? MotionEvent
            var copy: MotionEvent? = null
            try {
                // View 级备用入口可能嵌套，最外层完成转换即可。
                if (stack.isEmpty() && original?.isFromSource(InputDevice.SOURCE_CLASS_POINTER) == true) {
                    StretchHooker.tick()
                    copy = transformEvent(original)
                    if (copy != null) param.args[0] = copy
                }
            } catch (e: Exception) {
                copy?.recycle()
                copy = null
                if (original != null) param.args[0] = original
                XposedBridge.log(e)
            } finally {
                stack.push(Dispatch(original, copy))
            }
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            val stack = requireNotNull(dispatches.get())
            val frame = stack.poll() ?: return
            frame.mapped?.let {
                param.args[0] = frame.original
                it.recycle()
            }
        }
    }

    internal fun transformEvent(event: MotionEvent): MotionEvent? {
        val current = mapping
        if (current.identity) return null
        return MotionEvent.obtain(event).apply { transform(current.matrix) }
    }

    @Synchronized
    fun install(cl: ClassLoader) {
        if (installed) return
        installed = hookOn(cl, "android.view.ViewRootImpl", "dispatchPointerEvent") ||
            hookOn(cl, "android.app.Activity", "dispatchTouchEvent") ||
            hookOn(cl, "android.app.Dialog", "dispatchTouchEvent") ||
            hookOn(cl, "android.view.View", "dispatchPointerEvent")
        XposedBridge.log("StretchBox: touch fix " + if (installed) "installed" else "unavailable")
    }

    private fun hookOn(cl: ClassLoader, cls: String, method: String): Boolean = try {
        XposedHelpers.findAndHookMethod(cls, cl, method, MotionEvent::class.java, callback)
        true
    } catch (_: Throwable) { false }

    fun setMapping(sx: Float, sy: Float, ox: Float, oy: Float) {
        val x = sx.takeIf { it.isFinite() && it > 0f && it < 8f } ?: 1f
        val y = sy.takeIf { it.isFinite() && it > 0f && it < 8f } ?: 1f
        val dx = ox.takeIf { it.isFinite() } ?: 0f
        val dy = oy.takeIf { it.isFinite() } ?: 0f
        val old = mapping
        if (old.sx != x || old.sy != y || old.ox != dx || old.oy != dy) mapping = Mapping(x, y, dx, dy)
    }
}
