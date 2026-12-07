package com.yunduo.stretchbox

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.SensorManager
import android.view.OrientationEventListener
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.data.ResBoost
import com.yunduo.stretchbox.render.StretchRenderer
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog
import com.yunduo.stretchbox.util.FpsRecorder
import com.yunduo.stretchbox.util.HeatAlert
import com.yunduo.stretchbox.util.StatsMonitor
import kotlin.concurrent.thread

/**
* 游戏容器：
*  - GLSurfaceView 铺满全屏，用 OpenGL 把虚拟屏画面画出来（缓冲区比例 ≠ 屏幕比例 ⇒ 强制拉伸）
*  - GL 渲染支持明度/对比度/饱和度/色温/锐化/翻转
*  - 触摸按 虚拟屏尺寸 / 控件尺寸 缩放后注入虚拟屏
*
* 容器里没有任何按钮，所有设置都在 [MainActivity]；
* 切回设置页修改后，再回到容器时会立即重新读取并应用。
*/
class StretchActivity : Activity() {

 companion object {
const val EXTRA_PKG = "pkg"
const val EXTRA_W = "w"
const val EXTRA_H = "h"
const val EXTRA_DPI = "dpi"
const val EXTRA_HZ = "hz"
const val EXTRA_FORCE_STOP = "force"
const val EXTRA_GYRO_FIX = "gyroFix"
 }

 private lateinit var settings: Settings
 private lateinit var glView: GLSurfaceView
 private lateinit var renderer: StretchRenderer
 private lateinit var pkg: String

 private var vdW = 1920
 private var vdH = 1080
 private var dpi = 420
 private var hz = 0
 private var forceStop = true
 private var gyroFix = false

 private var flipV = false
 private var flipH = false
 private var gyroInvert = false

 /** 虚拟屏当前的逻辑尺寸（陀螺仪修复模式下以它为准） */
 @Volatile private var logicalW = 0
 @Volatile private var logicalH = 0
 private var gyroLog = ""
 private var lastVdRot = -1

 @Volatile private var displayId = -1
 private var launched = false
 /** 游戏内实时滤镜面板 */
 private var filterPanelVisible = false
 private var filterPanel: android.widget.FrameLayout? = null
 /** 加速陀螺仪感应 */
 private var orientationListener: OrientationEventListener? = null
 private var fpsView: android.widget.TextView? = null
 private var statsMonitor: StatsMonitor? = null
 private val uiHandler = Handler(Looper.getMainLooper())
 private val fpsTick = object : Runnable {
override fun run() {
 val temp = batteryTemp()
 FpsRecorder.sample(renderer.currentFps(), temp)
 if (settings.tempAlert && temp >= settings.tempLimit) {
  HeatAlert.check(this@StretchActivity, temp, settings.tempLimit.toInt())
 }
 uiHandler.postDelayed(this, 1000)
}
 }
 private val statusTick = object : Runnable {
override fun run() {
 AppLog.i("状态", "帧率=${renderer.currentFps()} displayId=$displayId 真屏=${display?.refreshRate}Hz")
 uiHandler.postDelayed(this, 10000)
}
 }
 private var outputSurface: Surface? = null

 private var dm: DisplayManager? = null
 private val displayListener = object : DisplayManager.DisplayListener {
override fun onDisplayAdded(id: Int) {}
override fun onDisplayRemoved(id: Int) {}
override fun onDisplayChanged(id: Int) {
 if (id == displayId) syncDisplayState()
 else if (gyroFix && id == (display?.displayId ?: -1)) applyVdRotation()   // 真屏转向时，虚拟屏跟着转
}
 }

 // ---------------- 生命周期 ----------------

 override fun onCreate(savedInstanceState: Bundle?) {
super.onCreate(savedInstanceState)
pkg = intent.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
vdW = intent.getIntExtra(EXTRA_W, vdW)
vdH = intent.getIntExtra(EXTRA_H, vdH)
dpi = intent.getIntExtra(EXTRA_DPI, dpi)
hz = intent.getIntExtra(EXTRA_HZ, 0)
forceStop = intent.getBooleanExtra(EXTRA_FORCE_STOP, true)
gyroFix = intent.getBooleanExtra(EXTRA_GYRO_FIX, false)
settings = Settings(this)

goImmersive()

// 增强分辨率：按倍率放大虚拟屏（并同步放大 DPI），首页填的分辨率不变
ResBoost.apply(vdW, vdH, dpi, settings.resScale).let { vdW = it.w; vdH = it.h; dpi = it.dpi }
// 提升帧率模式：虚拟屏帧率为“自动”时请求真屏最高刷新率
if (settings.boostFps && hz == 0) {
 hz = (display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 0f).toInt()
}

AppLog.init(this)
FpsRecorder.start(pkg)
AppLog.i("Stretch", "启动游戏 pkg=$pkg 先结束进程=$forceStop 陀螺仪修复=$gyroFix")
AppLog.i("Stretch", "虚拟屏 ${vdW}x$vdH dpi=$dpi 请求帧率=${hz}Hz（倍率 ${settings.resScale}×，提升帧率=${settings.boostFps}，锐化 ${settings.sharpness}）")
AppLog.i("Stretch", "设备 ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}(API ${android.os.Build.VERSION.SDK_INT}) ${android.os.Build.DISPLAY}")
AppLog.i("Stretch", "真屏 ${display?.mode?.physicalWidth}x${display?.mode?.physicalHeight} 当前 ${display?.refreshRate}Hz 最高 ${display?.supportedModes?.maxOfOrNull { it.refreshRate }}Hz")

// 陀螺仪修复模式下虚拟屏是竖屏，缓冲区宽高对调
renderer = StretchRenderer(if (gyroFix) vdH else vdW, if (gyroFix) vdW else vdH) { s -> onOutputSurfaceReady(s) }
applyUserSettings()

glView = GLSurfaceView(this).apply {
 setEGLConfigChooser(8, 8, 8, 8, 0, 0)
 setEGLContextClientVersion(2)
 preserveEGLContextOnPause = true
 setRenderer(renderer)
 renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
 setOnTouchListener { v, ev -> forwardTouch(v, ev); true }
}
renderer.setView(glView)

val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
root.addView(glView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
setContentView(root)

if (settings.showLog) setupLogPanel(root)
uiHandler.postDelayed(statusTick, 3000)
uiHandler.postDelayed(fpsTick, 3000)
if (settings.boostFps) applyBoost()
if (settings.showFps) setupFpsOverlay(root)
if (settings.showStats) {
 statsMonitor = StatsMonitor(this) { renderer.currentFps() }.also { it.start() }
}
setupFilterPanel(root)
setupOrientationListener()

AppLog.i("Svc", "容器启动：服务已连接=${ServiceClient.service != null}")
ServiceClient.bind(this)
uiHandler.postDelayed({ checkServiceConnected(1) }, 4000)
 }

 override fun onResume() {
AppLog.i("Stretch", "回到容器（onResume）")
super.onResume()
orientationListener?.enable()
glView.onResume()   // GL 重建后会再给一个新 Surface，自动重新 attach

val oldInvert = gyroInvert
applyUserSettings()
if (gyroFix && gyroInvert != oldInvert) applyVdRotation()

val s = outputSurface
if (s != null && displayId >= 0) {
 thread { try { ServiceClient.service?.setSurface(s) } catch (_: Throwable) {} }
 glView.requestRender()
}
 }

 override fun onPause() {
orientationListener?.disable()
AppLog.i("Stretch", "离开容器（onPause）isFinishing=$isFinishing")
// 退到后台：只暂停输出，虚拟屏和游戏继续存活
thread { try { ServiceClient.service?.setSurface(null) } catch (_: Throwable) {} }
glView.onPause()
super.onPause()
 }

 override fun onStop() {
  super.onStop()
  AppLog.i("Stretch", "容器不可见（onStop），游戏仍在后台虚拟屏上运行；isFinishing=$isFinishing")
 }

 override fun onTrimMemory(level: Int) {
  super.onTrimMemory(level)
  if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
   AppLog.w("Mem", "系统内存紧张（onTrimMemory level=$level）")
  }
 }

 override fun onDestroy() {
super.onDestroy()
try { dm?.unregisterDisplayListener(displayListener) } catch (_: Throwable) {}
FpsRecorder.finish(this)
AppLog.i("Stretch", "容器关闭")
AppLog.listener = null
uiHandler.removeCallbacksAndMessages(null)
statsMonitor?.stop()
if (isFinishing) {
 val s = ServiceClient.service
 thread { try { s?.releaseDisplay() } catch (_: Throwable) {} }
}
 }

 @Deprecated("Deprecated in Java")
 override fun onBackPressed() = sendKey(KeyEvent.KEYCODE_BACK)

 /** 电池温度（℃） */
 private fun batteryTemp(): Float {
val b = registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
return (b?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
 }

 // ---------------- 服务连接自检 ----------------

 /** 4 秒后服务还没连上：记录原因并重新绑定（最多两次），仍不行就提示用户 */
 private fun checkServiceConnected(attempt: Int) {
if (ServiceClient.service != null) return
AppLog.e("Svc", "第 $attempt 次检查：服务仍未连接（状态=${ServiceClient.status()}，Shizuku v${ServiceClient.serverVersion()}，运行身份=${ServiceClient.runMode()}，${ServiceClient.diag()}）")
if (attempt <= 2) {
 ServiceClient.rebind(this)
 uiHandler.postDelayed({ checkServiceConnected(attempt + 1) }, 4000)
} else {
 Toast.makeText(
  this,
  "Shizuku 服务没有连上。请打开 Shizuku 确认正在运行，重新授权本应用后再试；有 Root 的话可在“画面”页开启“Root 直改比例”",
  Toast.LENGTH_LONG,
 ).show()
}
 }

 // ---------------- 日志窗口 ----------------

 /** 游戏容器内的实时日志窗口：启动后自动显示，可滚动、可复制、可手动关闭 */
 private fun setupLogPanel(root: FrameLayout) {
val d = resources.displayMetrics.density
val dm = resources.displayMetrics
val panel = android.widget.LinearLayout(this).apply {
 orientation = android.widget.LinearLayout.VERTICAL
 background = android.graphics.drawable.GradientDrawable().apply {
  setColor(Color.argb(215, 0, 0, 0))
  cornerRadius = 12 * d
 }
 setPadding((8 * d).toInt(), (2 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
}
fun btn(label: String, onClick: () -> Unit) = android.widget.TextView(this).apply {
 text = label
 setTextColor(Color.WHITE)
 textSize = 14f
 setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
 setOnClickListener { onClick() }
}
val title = android.widget.TextView(this).apply {
 text = "运行日志"
 setTextColor(Color.WHITE)
 textSize = 13f
}
val tv = android.widget.TextView(this).apply {
 textSize = 10f
 typeface = android.graphics.Typeface.MONOSPACE
 setTextColor(Color.rgb(200, 255, 210))
 text = AppLog.sessionText()
}
val sv = android.widget.ScrollView(this).apply { addView(tv) }
val bar = android.widget.LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
bar.addView(title, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
bar.addView(btn("复制") {
 getSystemService(android.content.ClipboardManager::class.java)
  .setPrimaryClip(android.content.ClipData.newPlainText("log", AppLog.sessionText()))
 android.widget.Toast.makeText(this, "已复制日志", android.widget.Toast.LENGTH_SHORT).show()
})
bar.addView(btn("✕") {
 panel.visibility = View.GONE
 AppLog.listener = null
})
panel.addView(bar)
panel.addView(sv, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
val lp = FrameLayout.LayoutParams((dm.widthPixels * 0.6f).toInt(), (dm.heightPixels * 0.5f).toInt())
lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
lp.leftMargin = (48 * d).toInt()
lp.bottomMargin = (16 * d).toInt()
root.addView(panel, lp)
sv.post { sv.fullScroll(View.FOCUS_DOWN) }
AppLog.listener = { line ->
 runOnUiThread {
  tv.append(line + "\n")
  if (tv.length() > 30000) tv.text = tv.text.toString().takeLast(20000)
  sv.post { sv.fullScroll(View.FOCUS_DOWN) }
 }
}
 }

 // ---------------- 提升帧率 ----------------

 /** 持续性能模式 + 向系统声明目标帧率，避免系统把真屏刷新率压低 */
 private fun applyBoost() {
val maxHz = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f
try {
 android.view.Window::class.java
  .getMethod("setSustainedPerformanceMode", Boolean::class.javaPrimitiveType)
  .invoke(window, true)
 AppLog.i("Boost", "已请求持续性能模式")
} catch (t: Throwable) { AppLog.w("Boost", "持续性能模式不可用：$t") }
AppLog.i("Boost", "提升帧率模式：目标刷新率 ${maxHz}Hz")
glView.holder.addCallback(object : android.view.SurfaceHolder.Callback {
 override fun surfaceCreated(h: android.view.SurfaceHolder) = frameRateHint(h.surface, maxHz)
 override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, hh: Int) = frameRateHint(h.surface, maxHz)
 override fun surfaceDestroyed(h: android.view.SurfaceHolder) {}
})
 }

 private fun frameRateHint(s: Surface, hz: Float) {
try {
 if (android.os.Build.VERSION.SDK_INT >= 31) {
  s.setFrameRate(hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ALWAYS)
 } else {
  s.setFrameRate(hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
 }
} catch (t: Throwable) { AppLog.w("Boost", "setFrameRate 失败：$t") }
 }

 // ---------------- 悬浮帧率 ----------------

 /** 容器内可拖动的帧率显示；不需要悬浮窗权限 */
 private fun setupFpsOverlay(root: FrameLayout) {
val d = resources.displayMetrics.density
val tv = android.widget.TextView(this).apply {
 text = "-- FPS"
 setTextColor(Color.rgb(120, 255, 160))
 textSize = 14f
 typeface = android.graphics.Typeface.MONOSPACE
 setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
 background = android.graphics.drawable.GradientDrawable().apply {
  setColor(Color.argb(150, 0, 0, 0))
  cornerRadius = 10 * d
 }
}
val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
lp.leftMargin = (48 * d).toInt()
lp.topMargin = (16 * d).toInt()
var dx = 0f
var dy = 0f
tv.setOnTouchListener { v, ev ->
 when (ev.actionMasked) {
  MotionEvent.ACTION_DOWN -> { dx = v.x - ev.rawX; dy = v.y - ev.rawY }
  MotionEvent.ACTION_MOVE -> { v.x = ev.rawX + dx; v.y = ev.rawY + dy }
 }
 true
}
root.addView(tv, lp)
fpsView = tv
val tick = object : Runnable {
 override fun run() {
  tv.text = "${renderer.currentFps()} FPS · 1%L ${renderer.low1Fps()}"
  uiHandler.postDelayed(this, 500)
 }
}
uiHandler.post(tick)
 }

 // ---------------- 用户设置 ----------------

 /** 从设置页读取画面调节 / 翻转 / 陀螺仪方向并应用到渲染器 */
 private fun applyUserSettings() {
settings.reload()
// 画面调色：整个游戏画面过一次色彩变换（明度/对比度/饱和度/色温）
if (settings.colorAdjust) {
 renderer.setColors(settings.adjust[0], settings.adjust[1], settings.adjust[2], settings.adjust[3])
} else {
 renderer.setColors(0f, 0f, 0f, 0f)
}
renderer.setSharpness(settings.sharpness)
if (settings.colorAdjust) renderer.setVibrance(settings.vibrance) else renderer.setVibrance(0f)
if (settings.colorAdjust) renderer.setShadows(settings.shadows) else renderer.setShadows(0f)
flipV = settings.flipV
flipH = settings.flipH
gyroInvert = settings.gyroInvert
renderer.setFlip(flipH, flipV)
if (::glView.isInitialized) glView.requestRender()
 }

 private fun goImmersive() {
window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
window.attributes = window.attributes.apply {
 layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
 // 在同一分辨率下选最高刷新率的模式
 val cur = display?.mode
 val best = display?.supportedModes
  ?.filter { cur != null && it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
  ?.maxByOrNull { it.refreshRate }
 if (best != null) preferredDisplayModeId = best.modeId
}
window.setDecorFitsSystemWindows(false)
window.decorView.windowInsetsController?.apply {
 hide(WindowInsets.Type.systemBars())
 systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
}
 }

 // ---------------- 虚拟屏生命周期 ----------------

 private fun onOutputSurfaceReady(s: Surface) {
outputSurface = s
ServiceClient.whenReady { svc ->
 thread {
  try {
   waitForMaxRefreshRate()
 AppLog.i("Display", "真屏刷新率 ${display?.refreshRate}Hz，开始创建虚拟屏")

   // 陀螺仪修复模式：竖屏创建虚拟屏，让游戏按 90° 补偿传感器
   val dispW = if (gyroFix) vdH else vdW
   val dispH = if (gyroFix) vdW else vdH
   val first = !launched
   svc.configure(gyroFix)
   val t0 = android.os.SystemClock.elapsedRealtime()
 displayId = svc.createDisplay(dispW, dispH, dpi, hz.toFloat(), s)
 AppLog.i("Display", "创建虚拟屏 ${dispW}x$dispH dpi=$dpi 请求${hz}Hz → displayId=$displayId（${android.os.SystemClock.elapsedRealtime() - t0}ms）")

   if (gyroFix) {
    // 虚拟屏旋转方向 = 真屏当前的横屏方向(1或3)，在启动游戏之前设置
    val rot = desiredVdRotation()
    lastVdRot = rot
    val rr = svc.setDisplayRotation(displayId, rot)
  AppLog.i("Display", "锁定虚拟屏旋转 rot=$rot 输出=${rr.ifBlank { "（空=成功）" }}")
    if (first) gyroLog = rr
    runOnUiThread { startDisplayWatch() }
   }

   if (!launched) {
    launched = true
    val out = svc.launch(pkg, displayId, forceStop)
  AppLog.i("Launch", "am start 输出：" + out.ifBlank { "（无输出）" })
    if (out.contains("Error", true) || out.startsWith("ERR") || out.startsWith("找不到"))
     runOnUiThread { Toast.makeText(this, out, Toast.LENGTH_LONG).show() }
   }

   if (gyroFix && first) {
    Thread.sleep(2500)
    runOnUiThread { showGyroDiag() }
   }
  } catch (t: Throwable) {
   AppLog.e("Display", "创建虚拟屏失败", t)
 runOnUiThread { Toast.makeText(this, "创建虚拟屏失败: ${t.message}", Toast.LENGTH_LONG).show() }
  }
 }
}
 }

 /** 真屏刷新率升到最高再创建虚拟屏，最多等 3 秒，避免虚拟屏被锁在低刷新率 */
 private fun waitForMaxRefreshRate() {
val maxHz = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 0f
val t0 = System.currentTimeMillis()
while (System.currentTimeMillis() - t0 < 3000 && (display?.refreshRate ?: 0f) < maxHz - 1f) {
 Thread.sleep(100)
}
 }

 // ---------------- 触摸转发 ----------------

 private val touchPropsPool = Array(10) { MotionEvent.PointerProperties() }
 private val touchCoordsPool = Array(10) { MotionEvent.PointerCoords() }

 private fun forwardTouch(v: View, ev: MotionEvent) {
val svc = ServiceClient.service ?: return
val id = displayId
if (id < 0 || v.width == 0 || v.height == 0) return

val lw = if (gyroFix && logicalW > 0) logicalW else vdW
val lh = if (gyroFix && logicalH > 0) logicalH else vdH
val sx = lw.toFloat() / v.width
val sy = lh.toFloat() / v.height
val n = ev.pointerCount.coerceAtMost(10)
for (i in 0 until n) {
 ev.getPointerProperties(i, touchPropsPool[i])
 ev.getPointerCoords(i, touchCoordsPool[i])
 touchCoordsPool[i].x = (if (flipH) v.width - touchCoordsPool[i].x else touchCoordsPool[i].x) * sx
 touchCoordsPool[i].y = (if (flipV) v.height - touchCoordsPool[i].y else touchCoordsPool[i].y) * sy
}
val out = MotionEvent.obtain(
 ev.downTime, ev.eventTime, ev.action, n, touchPropsPool, touchCoordsPool,
 ev.metaState, ev.buttonState, 1f, 1f, ev.deviceId, ev.edgeFlags,
 InputDevice.SOURCE_TOUCHSCREEN, ev.flags
)
try { svc.injectTouch(id, out) } catch (_: Throwable) {} finally { out.recycle() }
 }

 private fun sendKey(code: Int) {
val id = displayId
val s = ServiceClient.service ?: return
if (id >= 0) thread { try { s.injectKey(id, code) } catch (_: Throwable) {} }
 }

 // ---------------- 陀螺仪修复：跟踪虚拟屏旋转 ----------------

 private fun startDisplayWatch() {
if (dm == null) {
 dm = getSystemService(DisplayManager::class.java)
 dm?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
}
syncDisplayState()
 }

 @Suppress("DEPRECATION")
 private fun syncDisplayState() {
val d = dm?.getDisplay(displayId) ?: return
val p = Point()
d.getRealSize(p)
logicalW = p.x
logicalH = p.y
if (gyroFix) {
 renderer.setRotation(d.rotation)
 glView.requestRender()
}
 }

 /** 虚拟屏应锁定的旋转方向：跟随真屏的横屏方向(1或3)，可手动反转 */
 private fun desiredVdRotation(): Int {
val r = display?.rotation ?: 1
val base = if (r == 1 || r == 3) r else 1
return if (gyroInvert) 4 - base else base
 }

 private fun applyVdRotation(fromSensor: Int = -1) {
val id = displayId
val s = ServiceClient.service ?: return
if (id < 0 || !gyroFix) return
val rot = if (fromSensor in 1..3) (if (gyroInvert) 4 - fromSensor else fromSensor) else desiredVdRotation()
if (rot == lastVdRot) return
lastVdRot = rot
thread { try { s.setDisplayRotation(id, rot) } catch (_: Throwable) {} }
 }

 /** 游戏内实时滤镜悬浮面板（画笔图标 → 底部滑块，拖动即生效） */
 @Suppress("DEPRECATION")
 private fun setupFilterPanel(root: android.widget.FrameLayout) {
  val d = resources.displayMetrics.density
  val panel = android.widget.FrameLayout(this)
  panel.setBackgroundColor(0xCC1A1A1A.toInt())
  panel.visibility = android.view.View.GONE
  val panelLp = android.widget.FrameLayout.LayoutParams(
   android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
   (d * 250).toInt(),
  ).apply { gravity = android.view.Gravity.BOTTOM }
  root.addView(panel, panelLp)
  filterPanel = panel
  val sv = android.widget.ScrollView(this)
  val sliderBox = android.widget.LinearLayout(this).apply {
   orientation = android.widget.LinearLayout.VERTICAL
   setPadding((d * 12).toInt(), (d * 10).toInt(), (d * 12).toInt(), (d * 8).toInt())
  }
  sv.addView(sliderBox)
  panel.addView(sv, android.widget.FrameLayout.LayoutParams(
   android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
   android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
  ))
  val titleTv = android.widget.TextView(this).apply {
   text = "滤镜"; textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
   setPadding(0, 0, 0, (d * 6).toInt())
  }
  sliderBox.addView(titleTv)
  data class SD(val label: String, val get: () -> Float, val set: (Float) -> Unit, val lo: Float, val hi: Float)
  val defs = listOf(
   SD("明度",      { settings.adjust[0] }, { v -> settings.adjust[0] = v }, -1f, 1f),
   SD("对比度",    { settings.adjust[1] }, { v -> settings.adjust[1] = v }, -1f, 1f),
   SD("饱和度",    { settings.adjust[2] }, { v -> settings.adjust[2] = v }, -1f, 1f),
   SD("色温",      { settings.adjust[3] }, { v -> settings.adjust[3] = v }, -1f, 1f),
   SD("Vibrance",  { settings.vibrance },   { v -> settings.vibrance = v },   -1f, 1f),
   SD("暗部提亮",  { settings.shadows },    { v -> settings.shadows = v },     0f, 1f),
   SD("锐化",      { settings.sharpness },  { v -> settings.sharpness = v },   0f, 1f),
  )
  defs.forEach { sd ->
   val row = android.widget.LinearLayout(this).apply {
    orientation = android.widget.LinearLayout.HORIZONTAL
    setPadding(0, (d * 2).toInt(), 0, (d * 2).toInt())
   }
   val lbl = android.widget.TextView(this).apply {
    text = sd.label; textSize = 11f; setTextColor(0xFFCCCCCC.toInt())
    minWidth = (d * 76).toInt()
   }
   val seek = android.widget.SeekBar(this).apply {
    max = 200
    progress = ((sd.get() - sd.lo) / (sd.hi - sd.lo) * 200).toInt().coerceIn(0, 200)
   }
   val valTv = android.widget.TextView(this).apply {
    text = "${(sd.get() * 100).toInt()}"; textSize = 11f; setTextColor(0xFFCCCCCC.toInt())
    minWidth = (d * 36).toInt(); gravity = android.view.Gravity.END
   }
   seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
    override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
    override fun onStopTrackingTouch(sb: android.widget.SeekBar) { settings.save() }
    override fun onProgressChanged(sb: android.widget.SeekBar, prog: Int, fromUser: Boolean) {
     if (!fromUser) return
     val v = sd.lo + prog.toFloat() / 200f * (sd.hi - sd.lo)
     sd.set(v); valTv.text = "${(v * 100).toInt()}"
     settings.colorAdjust = true
     renderer.setColors(settings.adjust[0], settings.adjust[1], settings.adjust[2], settings.adjust[3])
     renderer.setVibrance(settings.vibrance)
     renderer.setShadows(settings.shadows)
     renderer.setSharpness(settings.sharpness)
     glView.requestRender()
    }
   })
   row.addView(lbl, android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
   row.addView(seek, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
   row.addView(valTv, android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
   sliderBox.addView(row)
  }
  val fab = android.widget.ImageButton(this).apply {
   setImageResource(android.R.drawable.ic_menu_edit)
   setBackgroundColor(0xCC333333.toInt())
   val p2 = (d * 10).toInt(); setPadding(p2, p2, p2, p2)
  }
  val fabLp = android.widget.FrameLayout.LayoutParams((d * 44).toInt(), (d * 44).toInt()).apply {
   gravity = android.view.Gravity.BOTTOM or android.view.Gravity.END
   setMargins(0, 0, (d * 16).toInt(), (d * 80).toInt())
  }
  fab.setOnClickListener {
   filterPanelVisible = !filterPanelVisible
   panel.visibility = if (filterPanelVisible) android.view.View.VISIBLE else android.view.View.GONE
   if (filterPanelVisible) {
    var idx = 0
    for (i in 0 until sliderBox.childCount) {
     val r_ = sliderBox.getChildAt(i) as? android.widget.LinearLayout ?: continue
     val s_ = r_.getChildAt(1) as? android.widget.SeekBar ?: continue
     val v_ = r_.getChildAt(2) as? android.widget.TextView ?: continue
     val sd_ = defs.getOrNull(idx++) ?: break
     val cur = sd_.get()
     s_.progress = ((cur - sd_.lo) / (sd_.hi - sd_.lo) * 200).toInt().coerceIn(0, 200)
     v_.text = "${(cur * 100).toInt()}"
    }
   }
  }
  root.addView(fab, fabLp)
 }

 /** OrientationEventListener：加速度计直读，比 DisplayListener 早 100-300ms 感知旋转 */
 private fun setupOrientationListener() {
  if (!gyroFix) return
  var lastLandscape = -1
  orientationListener = object : OrientationEventListener(this, SensorManager.SENSOR_DELAY_GAME) {
   override fun onOrientationChanged(orientation: Int) {
    if (orientation == ORIENTATION_UNKNOWN) return
    val landscape = when {
     orientation in 60..120  -> 1
     orientation in 240..300 -> 3
     else -> return
    }
    if (landscape != lastLandscape) {
     lastLandscape = landscape
     applyVdRotation(landscape)   // 直接用传感器方向，不等滞后的 DisplayListener
    }
   }
  }.also { if (it.canDetectOrientation()) it.enable() }
 }

 private fun showGyroDiag() {
syncDisplayState()
val d = dm?.getDisplay(displayId)
val msg = "真屏旋转 = ${display?.rotation}\n" +
 "虚拟屏旋转 = ${d?.rotation}（应为 1 或 3，且与真屏一致）\n" +
 "逻辑尺寸 = ${logicalW}x${logicalH}\n" +
 "锁定旋转命令输出：${if (gyroLog.isEmpty()) "（无输出=成功）" else gyroLog}"
msg.lines().forEach { AppLog.i("陀螺仪", it) }
 }
}
