package com.yunduo.stretchbox.lsp

import android.graphics.Point
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.SurfaceHolder
import android.view.SurfaceView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/** 每次游戏进程启动读取一次配置。只在可见、已创建的画面上异步调整缓冲区。 */
object StretchHooker {
 @Volatile var config: ModuleConfig? = null
 private val applying = ThreadLocal<Boolean>()
 private val tracked = java.util.WeakHashMap<SurfaceView, SurfaceWatch>()
 private var inputLoader: ClassLoader? = null
 private val hookedHolders = HashSet<Class<*>>()

 private val surfaceHook = object : XC_MethodHook() {
  override fun afterHookedMethod(param: MethodHookParam) {
   try {
    (param.thisObject as? SurfaceView)?.let { watch(it) }
   } catch (t: Throwable) {
    XposedBridge.log(t)
   }
  }
 }

 /** 游戏自己调 setFixedSize：参数换成目标尺寸 */
 private val holderFixedHook = object : XC_MethodHook() {
  override fun beforeHookedMethod(param: MethodHookParam) {
   try {
    if (applying.get() == true) return
    val c = config ?: return
    if (!c.enabled) return
    val size = GameSurfaces.forHolder(param.thisObject)?.size ?: return
    val t = c.targetSize(size.width, size.height)
    val rw = param.args[0] as Int
    val rh = param.args[1] as Int
    if (rw == t[0] && rh == t[1]) return
    param.args[0] = t[0]
    param.args[1] = t[1]
   } catch (t: Throwable) {
    XposedBridge.log(t)
   }
  }
 }

 /** 游戏调 setSizeFromLayout：执行完再改回目标尺寸 */
 private val holderResetHook = object : XC_MethodHook() {
  override fun afterHookedMethod(param: MethodHookParam) {
   try {
    val sv = GameSurfaces.forHolder(param.thisObject)?.view?.get() ?: return
    sv.handler?.post { watch(sv) }
   } catch (t: Throwable) {
    XposedBridge.log(t)
   }
  }
 }

 /** 让游戏读到的屏幕尺寸也变成目标尺寸 */
 private val displayHook = object : XC_MethodHook() {
  override fun afterHookedMethod(param: MethodHookParam) {
   try {
    val c = config ?: return
    if (!c.enabled || !c.fakeDisplay) return
    when (val a = param.args[0]) {
     is Point -> {
      val t = c.targetSize(a.x, a.y)
      a.set(t[0], t[1])
     }
     is DisplayMetrics -> {
      val t = c.targetSize(a.widthPixels, a.heightPixels)
      a.widthPixels = t[0]
      a.heightPixels = t[1]
     }
    }
   } catch (t: Throwable) {
    XposedBridge.log(t)
   }
  }
 }

 fun install(cl: ClassLoader, cfg: ModuleConfig) {
  config = cfg
  // 延迟到主画面可用再安装输入回调，避免在启动页干扰输入。
  if (cfg.touchFix) inputLoader = cl
  val int = Int::class.javaPrimitiveType!!
  var n = 0
  n += hookOne(cl, "updateSurface")
  n += hookOne(cl, "onSizeChanged", int, int, int, int)
  n += hookOne(cl, "onWindowVisibilityChanged", int)
  if (n == 0) {
   XposedBridge.log("StretchBox: no SurfaceView entry point found, module inactive")
  } else {
   XposedBridge.log("StretchBox: hooked $n SurfaceView entry point(s), mode=" + cfg.mode + " fakeDisplay=" + cfg.fakeDisplay)
  }
  if (cfg.fakeDisplay) installDisplay(cl)
 }

 private fun hookOne(cl: ClassLoader, name: String, vararg types: Class<*>): Int {
  return try {
   val args = arrayOfNulls<Any>(types.size + 1)
   System.arraycopy(types, 0, args, 0, types.size)
   args[types.size] = surfaceHook
   XposedHelpers.findAndHookMethod("android.view.SurfaceView", cl, name, *args)
   1
  } catch (t: Throwable) {
   XposedBridge.log("StretchBox: $name not hooked (" + t.javaClass.simpleName + ")")
   0
  }
 }

 private fun installDisplay(cl: ClassLoader) {
  var n = 0
  for (name in arrayOf("getRealSize", "getSize")) {
   n += hookDisplay(cl, name, Point::class.java)
  }
  for (name in arrayOf("getRealMetrics", "getMetrics")) {
   n += hookDisplay(cl, name, DisplayMetrics::class.java)
  }
  XposedBridge.log("StretchBox: display size spoof hooked $n method(s)")
 }

 private fun hookDisplay(cl: ClassLoader, name: String, type: Class<*>): Int {
  return try {
   XposedHelpers.findAndHookMethod("android.view.Display", cl, name, type, displayHook)
   1
  } catch (t: Throwable) {
   XposedBridge.log("StretchBox: Display.$name not hooked (" + t.javaClass.simpleName + ")")
   0
  }
 }

 /** SurfaceHolder 的实现类只挂一次 */
 private fun hookHolder(holder: SurfaceHolder) {
  val cls = holder.javaClass
  synchronized(hookedHolders) {
   if (!hookedHolders.add(cls)) return
  }
  val int = Int::class.javaPrimitiveType!!
  try {
   XposedHelpers.findAndHookMethod(cls, "setFixedSize", int, int, holderFixedHook)
   XposedBridge.log("StretchBox: hooked " + cls.name + ".setFixedSize")
  } catch (t: Throwable) {
   XposedBridge.log("StretchBox: holder setFixedSize not hooked (" + t.javaClass.simpleName + ")")
  }
  try {
   XposedHelpers.findAndHookMethod(cls, "setSizeFromLayout", holderResetHook)
  } catch (t: Throwable) {
   XposedBridge.log("StretchBox: holder setSizeFromLayout not hooked (" + t.javaClass.simpleName + ")")
  }
 }

 private fun watch(sv: SurfaceView) {
  if (applying.get() == true || !sv.isAttachedToWindow) return
  val handler = sv.handler ?: return
  if (handler.looper !== android.os.Looper.myLooper()) {
   handler.post { watch(sv) }
   return
  }
  val observer = synchronized(tracked) {
   tracked.getOrPut(sv) {
    SurfaceWatch(sv).also { sv.holder.addCallback(it) }
   }
  }
  observer.schedule()
 }

 // 不能在 updateSurface / surfaceChanged 的调用栈中改尺寸或安装输入回调。
 private class SurfaceWatch(view: SurfaceView) : SurfaceHolder.Callback, Runnable {
  private val ref = java.lang.ref.WeakReference(view)
  private val retry = ResizeBudget()
  private var pending = false
  private var ready = false

  override fun surfaceCreated(holder: SurfaceHolder) = schedule()
  override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = schedule()
  override fun surfaceDestroyed(holder: SurfaceHolder) {
   ref.get()?.let {
    it.handler?.removeCallbacks(this)
    GameSurfaces.release(it)
   }
   pending = false
   ready = false
   retry.reset()
  }

  fun schedule() {
   val sv = ref.get() ?: return
   if (pending || !sv.visibleForInput()) return
   pending = sv.handler?.postDelayed(this, if (ready) 32L else 240L) == true
  }

  override fun run() {
   pending = false
   try {
    val sv = ref.get() ?: return
    val c = config ?: return
    val holder = sv.holder
    val frame = holder.surfaceFrame ?: return
    if (!c.enabled || !sv.isAttachedToWindow || !sv.visibleForInput() ||
        !holder.surface.isValid || frame.isEmpty) return
    GameSurfaces.select(sv) {
     if (c.touchFix) {
      inputLoader?.let { TouchFix.install(it) }
      TouchFix.bind(sv)
     } else null
    } ?: return
    ready = true
    hookHolder(holder)
    val t = c.targetSize(sv.width, sv.height)
    if (frame.width() == t[0] && frame.height() == t[1]) return
    val wait = retry.delay(SystemClock.uptimeMillis())
    if (wait < 0) return
    if (wait > 0) {
     pending = sv.handler?.postDelayed(this, wait) == true
     return
    }
    applying.set(true)
    try {
     XposedBridge.log("StretchBox: buffer " + frame.width() + "x" + frame.height() +
         " -> " + t[0] + "x" + t[1])
     holder.setFixedSize(t[0], t[1])
    } finally {
     applying.remove()
    }
    schedule()
   } catch (t: Throwable) { XposedBridge.log(t) }
  }
 }
}

/** 同一轮最多发三次请求。给渲染器留出响应时间，持续冲突时停止主动重试。 */
internal class ResizeBudget {
 private var count = 0
 private var last = 0L
 fun reset() { count = 0 }
 fun delay(now: Long): Long {
  if (now - last >= 2000) reset()
  if (count >= 3) return -1
  if (count > 0) {
   val remaining = (120L * count) - (now - last)
   if (remaining > 0) return remaining
  }
  count++
  last = now
  return 0
 }
}
