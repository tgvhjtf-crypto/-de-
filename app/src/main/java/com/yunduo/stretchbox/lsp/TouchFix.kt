package com.yunduo.stretchbox.lsp

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

object TouchFix {
    private val hooked = HashSet<Class<*>>()
    private data class Dispatch(val original: MotionEvent?, val mapped: MotionEvent?)
    private val dispatches = ThreadLocal.withInitial { java.util.ArrayDeque<Dispatch>() }

    private val callback = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val stack = requireNotNull(dispatches.get())
            val original = param.args.firstOrNull() as? MotionEvent
            var copy: MotionEvent? = null
            try {
                if (stack.isEmpty() && original?.isFromSource(InputDevice.SOURCE_CLASS_POINTER) == true &&
                    original.actionMasked in MotionEvent.ACTION_DOWN..MotionEvent.ACTION_POINTER_UP &&
                    original.actionMasked != MotionEvent.ACTION_OUTSIDE) {
                    val target = GameSurfaces.forReceiver(param.thisObject) ?: return
                    StretchHooker.tick()
                    val config = StretchHooker.config ?: return
                    copy = target.map(param.thisObject, original, config)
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
            val frame = requireNotNull(dispatches.get()).poll() ?: return
            frame.mapped?.let {
                param.args[0] = frame.original
                it.recycle()
            }
        }
    }

    private var installed = false

    @Synchronized
    fun install(cl: ClassLoader) {
        if (installed) return
        installed = true
        // NativeActivity 在 View 分发之前就能消费事件。AOSP 在 sendInputEvent 内同步复制
        // MotionEvent，返回后可回收副本，未消费时 Java 路径仍从原始事件开始。
        try {
            XposedHelpers.findAndHookMethod(
                "android.view.InputQueue", cl, "sendInputEvent", InputEvent::class.java,
                Any::class.java, Boolean::class.javaPrimitiveType,
                "android.view.InputQueue\$FinishedInputEventCallback", callback
            )
            XposedBridge.log("StretchBox: native input queue hook installed")
        } catch (t: Throwable) {
            XposedBridge.log("StretchBox: native input unavailable (" + t.javaClass.simpleName + ")")
        }
        // 不在窗口命中测试前放大坐标，避免高清模式下右侧或底部的按下事件被丢弃。
        hookJava(View::class.java, "dispatchTouchEvent")
    }

    /** 新建窗口时只解析一次。不同弹窗或其他窗口的原生队列不能套用这块画面的比例。 */
    fun bind(sv: SurfaceView): Any? {
        hookJava(sv.javaClass, "dispatchTouchEvent")
        var context: Context = sv.context
        while (context is ContextWrapper && context !is Activity) {
            val base = context.baseContext ?: break
            if (base === context) break
            context = base
        }
        if (context is Activity) hookJava(context.javaClass, "onTouchEvent")
        val parent = sv.rootView.parent ?: return null
        return try {
            XposedHelpers.getObjectField(parent, "mInputQueue")
        } catch (t: Throwable) {
            XposedBridge.log("StretchBox: cannot identify window input queue (" + t.javaClass.simpleName + ")")
            null
        }
    }

    @Synchronized
    private fun hookJava(type: Class<*>, name: String) {
        try {
            val owner = type.getMethod(name, MotionEvent::class.java).declaringClass
            if (owner in hooked) return
            XposedHelpers.findAndHookMethod(owner, name, MotionEvent::class.java, callback)
            hooked.add(owner)
            XposedBridge.log("StretchBox: hooked " + owner.name + "." + name)
        } catch (t: Throwable) {
            XposedBridge.log("StretchBox: " + type.name + "." + name + " not hooked (" + t.javaClass.simpleName + ")")
        }
    }
}
