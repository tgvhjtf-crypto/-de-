package com.yunduo.stretchbox.lsp

import android.view.MotionEvent
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import kotlin.math.abs

/**
* 触摸修正（做法和参考模块一致）：
* 在触摸事件分发入口把它换成一个“坐标已换算”的新事件：x' = x × 横向缩放 + 横向偏移，y' = y × 纵向缩放 + 纵向偏移。
* 挂钩点按顺序尝试，第一个成功的为准：ViewRootImpl.dispatchPointerEvent → Activity.dispatchTouchEvent →
* Dialog.dispatchTouchEvent → View.dispatchPointerEvent。
*/
object TouchFix {
 @Volatile private var installed = false
 @Volatile private var scaleX = 1f
 @Volatile private var scaleY = 1f
 @Volatile private var offX = 0f
 @Volatile private var offY = 0f
 @Volatile private var traced = false

 private val callback = object : XC_MethodHook() {
  override fun beforeHookedMethod(param: MethodHookParam) {
   try {
    rewrite(param)
   } catch (t: Throwable) {
    XposedBridge.log(t)
   }
  }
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

 private fun hookOn(cl: ClassLoader, cls: String, method: String): Boolean {
  return try {
   XposedHelpers.findAndHookMethod(cls, cl, method, MotionEvent::class.java, callback)
   true
  } catch (_: Throwable) {
   false
  }
 }

 fun setMapping(sx: Float, sy: Float, ox: Float, oy: Float) {
  scaleX = if (sx > 0f && sx < 8f) sx else 1f
  scaleY = if (sy > 0f && sy < 8f) sy else 1f
  offX = ox
  offY = oy
 }

 private fun rewrite(param: MethodHookParam) {
  val ev = param.args[0] as? MotionEvent ?: return
  StretchHooker.tick()
  val sx = scaleX
  val sy = scaleY
  val ox = offX
  val oy = offY
  if (abs(sx - 1f) < 0.001f && abs(sy - 1f) < 0.001f && abs(ox) < 0.5f && abs(oy) < 0.5f) return
  val n = rebuild(ev, sx, sy, ox, oy, param) ?: return
  param.args[0] = n
  if (!traced && ev.actionMasked == MotionEvent.ACTION_DOWN) {
   traced = true
   XposedBridge.log("StretchBox: touch raw finger=" + ev.rawX + "," + ev.rawY + " -> map " + sx + "/" + sy + " off " + ox + "/" + oy)
  }
 }

 private fun rebuild(ev: MotionEvent, sx: Float, sy: Float, ox: Float, oy: Float, param: MethodHookParam? = null): MotionEvent? {
  return try {
   val n = ev.pointerCount
   val props = Array(n) { i ->
    MotionEvent.PointerProperties().also { p -> ev.getPointerProperties(i, p) }
   }
   // 修复触控错位：以 rawX/rawY 为基准重建坐标，避免与系统/其他模块的坐标修正叠加。
   // raw 坐标是屏幕物理坐标，换算成 view 坐标后再加上映射偏移。
   val vloc = IntArray(2)
   try {
    val view = param?.args?.getOrNull(0) as? android.view.View
    if (view != null) view.getLocationOnScreen(vloc) else { vloc[0] = 0; vloc[1] = 0 }
   } catch (_: Throwable) { vloc[0] = 0; vloc[1] = 0 }
   val coords = Array(n) { i ->
    MotionEvent.PointerCoords().also { c ->
     ev.getPointerCoords(i, c)
     // 优先用 raw 坐标减去 view 位置，得到干净的 view 坐标，再做映射
     val rx = if (android.os.Build.VERSION.SDK_INT >= 29) {
      ev.getRawX(i) - vloc[0]
     } else {
      c.x + (ev.rawX - ev.x) - vloc[0]
     }
     val ry = if (android.os.Build.VERSION.SDK_INT >= 29) {
      ev.getRawY(i) - vloc[1]
     } else {
      c.y + (ev.rawY - ev.y) - vloc[1]
     }
     c.x = rx * sx + ox
     c.y = ry * sy + oy
    }
   }
   MotionEvent.obtain(
    ev.downTime, ev.eventTime, ev.action, n, props, coords,
    ev.metaState, ev.buttonState, ev.xPrecision, ev.yPrecision,
    ev.deviceId, ev.edgeFlags, ev.source, ev.flags,
   )
  } catch (t: Throwable) {
   XposedBridge.log(t)
   null
  }
 }
}
