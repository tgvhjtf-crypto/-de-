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
import java.lang.ref.WeakReference

/**
* 在游戏进程里改画面缓冲区尺寸：
*  1. SurfaceView 的 updateSurface / onSizeChanged / onWindowVisibilityChanged 执行之后，缓冲区不是目标尺寸就 setFixedSize(目标)。
*  2. 游戏自己调用 SurfaceHolder.setFixedSize(...) 时，直接把参数换成目标尺寸（进游戏后画面变回正常，多半是游戏重设了尺寸）。
*  3. 游戏调用 setSizeFromLayout()（恢复成控件尺寸）后，立刻再改回目标尺寸。
*  4. 可选（实验）：让游戏读到的屏幕尺寸也是目标尺寸，避免游戏按真实屏幕尺寸重设渲染分辨率。
* 用 ThreadLocal 防止我们自己的 setFixedSize 引发重入。
*/
object StretchHooker {
 @Volatile var config: ModuleConfig? = null
 @Volatile private var lastVw = 0
 @Volatile private var lastVh = 0
 @Volatile private var lastTick = 0L
 @Volatile private var lastSv: WeakReference<SurfaceView>? = null
 private val applying = ThreadLocal<Boolean>()
 private val refreshing = java.util.concurrent.atomic.AtomicBoolean(false)
 private val configWorker by lazy {
  java.util.concurrent.Executors.newSingleThreadExecutor { job ->
   Thread(job, "stretchbox-config").apply { isDaemon = true }
  }
 }
 private val hookedHolders = HashSet<Class<*>>()

 private val surfaceHook = object : XC_MethodHook() {
  override fun afterHookedMethod(param: MethodHookParam) {
   try {
    (param.thisObject as? SurfaceView)?.let { apply(it) }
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
    val vw = lastVw
    val vh = lastVh
    if (vw <= 0 || vh <= 0) return
    val t = c.targetSize(vw, vh)
    val rw = param.args[0] as Int
    val rh = param.args[1] as Int
    if (rw == t[0] && rh == t[1]) return
    param.args[0] = t[0]
    param.args[1] = t[1]
    XposedBridge.log("StretchBox: game setFixedSize " + rw + "x" + rh + " -> " + t[0] + "x" + t[1])
   } catch (t: Throwable) {
    XposedBridge.log(t)
   }
  }
 }

 /** 游戏调 setSizeFromLayout：执行完再改回目标尺寸 */
 private val holderResetHook = object : XC_MethodHook() {
  override fun afterHookedMethod(param: MethodHookParam) {
   try {
    lastSv?.get()?.let { apply(it) }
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
  if (cfg.touchFix) TouchFix.install(cl)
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

 private fun apply(sv: SurfaceView) {
  if (applying.get() == true) return
  tick()
  val c = config ?: return
  if (!c.enabled) return
  val w = sv.width
  val h = sv.height
  if (w <= 0 || h <= 0) return
  val holder = sv.holder ?: return
  lastVw = w
  lastVh = h
  lastSv = WeakReference(sv)
  hookHolder(holder)
  val t = c.targetSize(w, h)
  updateMapping(w, h, c)
  val f = holder.surfaceFrame
  if (f != null && f.width() == t[0] && f.height() == t[1]) return
  applying.set(true)
  try {
   holder.setFixedSize(t[0], t[1])
   XposedBridge.log("StretchBox: buffer " + t[0] + "x" + t[1] + " (view " + w + "x" + h + ", was " + (f?.width() ?: -1) + "x" + (f?.height() ?: -1) + ")")
  } finally {
   applying.set(false)
  }
 }

 /** 由画面或触摸触发后台读配置，避免在输入分发线程读取文件 */
 fun tick() {
  val now = SystemClock.uptimeMillis()
  if (now - lastTick < 1000 || !refreshing.compareAndSet(false, true)) return
  lastTick = now
  configWorker.execute {
   try {
    val c = ModuleConfig.load()
    config = c
    if (lastVw > 0 && lastVh > 0) updateMapping(lastVw, lastVh, c)
   } finally { refreshing.set(false) }
  }
 }

 private fun updateMapping(vw: Int, vh: Int, c: ModuleConfig) {
  if (!c.touchFix) {
   TouchFix.setMapping(1f, 1f, 0f, 0f)
   return
  }
  val t = c.targetSize(vw, vh)
  val sx = t[0].toFloat() / vw * c.touchScale
  val sy = t[1].toFloat() / vh
  TouchFix.setMapping(sx, sy, c.offX, c.offY)
 }
}
