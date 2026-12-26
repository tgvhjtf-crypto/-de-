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
    // 只有最外层能替换事件。线程内复用一份状态，避免每层 View、每个 MOVE 分配栈帧对象。
    private class Dispatch {
        var depth = 0
        var original: MotionEvent? = null
        var mapped: MotionEvent? = null
    }
    private val dispatches = ThreadLocal.withInitial { Dispatch() }

    private fun MotionEvent.isContact() =
        isFromSource(InputDevice.SOURCE_CLASS_POINTER) &&
            actionMasked in MotionEvent.ACTION_DOWN..MotionEvent.ACTION_POINTER_UP &&
            actionMasked != MotionEvent.ACTION_OUTSIDE

    // Android 已完成窗口坐标换算，此时原生队列和游戏的 dispatchTouchEvent 还没读取事件。
    internal class WindowInput(loader: ClassLoader) : XC_MethodHook() {
        private val rootType = Class.forName("android.view.ViewRootImpl", false, loader)
        val stage = Class.forName("android.view.ViewRootImpl\$EarlyPostImeInputStage", false, loader)
        val queued = Class.forName("android.view.ViewRootImpl\$QueuedInputEvent", false, loader)
        private val owner = stage.declaredFields.first { it.type == rootType }.apply { isAccessible = true }
        private val rootView = rootType.getDeclaredField("mView").apply { isAccessible = true }
        private val input = queued.getDeclaredField("mEvent").apply { isAccessible = true }
        private var available = true

        override fun afterHookedMethod(param: MethodHookParam) {
            if (!available || param.hasThrowable()) return
            try {
                val event = input.get(param.args[0]) as? MotionEvent ?: return
                if (!event.isContact()) return
                val config = StretchHooker.config ?: return
                val root = rootView.get(owner.get(param.thisObject)) as? View ?: return
                GameSurfaces.forWindow(root)?.mapBeforeDispatch(event, config)
            } catch (e: Exception) {
                available = false
                XposedBridge.log("StretchBox: window input unavailable, using receiver mapping: $e")
            }
        }
    }

    private val callback = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val state = requireNotNull(dispatches.get())
            if (state.depth++ != 0) return
            val original = param.args.firstOrNull() as? MotionEvent ?: return
            try {
                if (!original.isContact()) return
                val config = StretchHooker.config ?: return
                if (!config.enabled || !config.touchFix) return
                val target = GameSurfaces.forReceiver(param.thisObject) ?: return
                val copy = target.map(param.thisObject, original, config) ?: return
                state.original = original
                state.mapped = copy
                param.args[0] = copy
            } catch (e: Exception) {
                XposedBridge.log(e)
            }
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            val state = requireNotNull(dispatches.get())
            if (state.depth == 0 || --state.depth != 0) return
            val copy = state.mapped ?: return
            param.args[0] = state.original
            state.mapped = null
            state.original = null
            copy.recycle()
        }
    }

    private var installed = false

    @Synchronized
    fun install(cl: ClassLoader) {
        if (installed) return
        installed = true
        try {
            val input = WindowInput(cl)
            XposedHelpers.findAndHookMethod(input.stage, "processPointerEvent", input.queued, input)
            XposedBridge.log("StretchBox: early window input installed")
        } catch (t: Throwable) {
            XposedBridge.log("StretchBox: window input unavailable (" + t.javaClass.simpleName + ")")
        }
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
        // 非全屏、高清和定制系统的兼容路径。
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
