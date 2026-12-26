package com.yunduo.stretchbox

import com.yunduo.stretchbox.i18n.messageForUi
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import android.graphics.Color
import android.graphics.Point
import android.hardware.display.DisplayManager
import com.yunduo.stretchbox.data.DisplayPolicy
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import com.yunduo.stretchbox.service.IntroSpeed
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.data.ResBoost
import androidx.compose.ui.platform.ComposeView
import com.yunduo.stretchbox.ui.appearance.AppearanceStore
import com.yunduo.stretchbox.ui.appearance.AppearanceStoreHolder
import com.yunduo.stretchbox.ui.appearance.CrosshairOverlay
import com.yunduo.stretchbox.render.StretchRenderer
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog
import com.yunduo.stretchbox.util.FpsRecorder
import com.yunduo.stretchbox.util.HeatAlert
import com.yunduo.stretchbox.util.GameBattery
import com.yunduo.stretchbox.util.StatsMonitor
import com.yunduo.stretchbox.panel.ContainerPanelWindow
import com.yunduo.stretchbox.panel.GyroTilt
import com.yunduo.stretchbox.panel.MetricsHub
import com.yunduo.stretchbox.panel.OverlayPanelWindow
import com.yunduo.stretchbox.panel.PanelController
import com.yunduo.stretchbox.panel.PanelWindow
import com.yunduo.stretchbox.panel.VolumeTripleTrigger
import kotlin.concurrent.thread

/**
* 游戏容器：
*  - GLSurfaceView 铺满全屏，用 OpenGL 把虚拟屏画面画出来（缓冲区比例 ≠ 屏幕比例 ⇒ 强制拉伸）
*  - GL 渲染支持明度/对比度/饱和度/色温/锐化/翻转
*  - 触摸按 虚拟屏尺寸 / 控件尺寸 缩放后注入虚拟屏
*
* 容器内可以通过侧边把手或音量键打开面板。
* 切回设置页修改后，再回到容器时会立即重新读取并应用。
*/
class StretchActivity : ComponentActivity() {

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
 private var glView: GLSurfaceView? = null
 /** 直通模式的输出视图：虚拟屏直接画在它上面 */
 private var directView: android.view.SurfaceView? = null
 private var renderer: StretchRenderer? = null
 /** 直通模式：跳过一次 GL 重绘，代价是滤镜/锐化/翻转/陀螺仪旋转不可用 */
 private var directMode = false
 private lateinit var pkg: String

 private var vdW = 1920
 private var vdH = 1080
 private var dpi = 420
 private var hz = 0
 private var forceStop = true
 @Volatile private var gyroFix = false

 private var flipV = false
 private var flipH = false
 @Volatile private var gyroInvert = false

 /** 虚拟屏当前的逻辑尺寸（陀螺仪修复模式下以它为准） */
 @Volatile private var logicalW = 0
 @Volatile private var logicalH = 0
 private var gyroLog = ""
 @Volatile private var lastVdRot = -1
 private val rotateOutput = Runnable { applyVdRotation() }
 private var preferredMode: android.view.Display.Mode? = null

 @Volatile private var displayId = -1
 @Volatile private var launched = false
 private var overlayTick: Runnable? = null
 /** 进容器前的系统峰值刷新率，退出时还原 */
 private var prevPeakRefresh: String? = null
 private var statsMonitor: StatsMonitor? = null
 private val battery = GameBattery()
 /** 游戏内控制面板（三击音量键唤出） */
 private var panelController: PanelController? = null
 private var volumeTrigger: VolumeTripleTrigger? = null
 private val uiHandler = Handler(Looper.getMainLooper())
 // 采样不占用触摸线程或 GL 线程。后台不轮询，服务变慢也不积压采样任务。
 private val samplingThread = android.os.HandlerThread("display-stats", android.os.Process.THREAD_PRIORITY_BACKGROUND)
 private val sampling by lazy { samplingThread.start(); Handler(samplingThread.looper) }
 private val detail = com.yunduo.stretchbox.render.AdaptiveDetail()
 private val recording = FpsRecorder()
 private val fpsTick = object : Runnable {
  override fun run() {
   if (!visibleOutput) return
   try {
    val temp = battery.current().temperature
    if (!visibleOutput) return
    renderer?.let {
     val fps = it.currentFps()
     recording.sample(fps, temp)
     if (settings.adaptiveSharpness && detail.sample(
         getSystemService(android.os.PowerManager::class.java).currentThermalStatus, fps, hz)) {
      AppLog.i("Render", "热负载自适应，暂停锐化=${detail.reduced}")
      uiHandler.post(applyVisual)
     }
    }
    if (settings.tempAlert && temp >= settings.tempLimit) {
     HeatAlert.check(this@StretchActivity, temp, settings.tempLimit.toInt())
    }
   } catch (e: Exception) {
    AppLog.w("Stats", "读取电池温度失败：$e")
   }
   if (visibleOutput) sampling.postDelayed(this, 1000)
  }
 }
 private val statusTick = object : Runnable {
  override fun run() {
   if (!visibleOutput) return
   try {
    if (displayId >= 0) {
     logDisplayStatus()
     recording.memory(android.os.Debug.getPss())
    }
   } catch (e: Exception) {
    AppLog.w("Stats", "读取显示状态失败：$e")
   }
   if (visibleOutput) sampling.postDelayed(this, 10000)
  }
 }
 private fun logDisplayStatus() {
 val vdHz = try { ServiceClient.service?.displayRefreshRate(displayId) ?: 0f } catch (_: Throwable) { 0f }
 val target = targetRefreshHz()
 val fps = renderer?.currentFps() ?: 0
 val thermal = getSystemService(android.os.PowerManager::class.java).currentThermalStatus
 val gap = renderer?.takeLongestFrameGapMs() ?: 0
 val low1 = renderer?.low1Fps() ?: 0
 AppLog.i(
  "状态",
  if (directMode) "直通（GL FPS 不可测）displayId=$displayId 虚拟屏=${vdHz}Hz 屏幕模式=${display?.mode?.refreshRate}Hz 应用=${display?.refreshRate}Hz 目标=${target}Hz 热状态=$thermal"
  else "帧率=$fps 1%L=$low1 最长新帧间隔=${gap}ms 热状态=$thermal 直通=false displayId=$displayId 虚拟屏=${vdHz}Hz 屏幕模式=${display?.mode?.refreshRate}Hz 应用=${display?.refreshRate}Hz 目标=${target}Hz"
 )
 touches?.let { AppLog.i("Touch", it.stats()) }
 if (!hzChecked && vdHz > 0f) {
  hzChecked = true
  if (target >= 90 && vdHz < target * 0.9f) {
   AppLog.w("状态", "虚拟屏仅 ${vdHz}Hz，低于目标 ${target}Hz。请检查系统刷新率、省电模式和温度。")
  }
 }
 }
 private var hzChecked = false

 /** 画面相关的偏好键：任何一个变了都立刻热更新，避免「改了没反应」或「打着打着滤镜没了」 */
 private val visualKeys = setOf(
  "colorAdj", "vibrance", "shadows", "highlights", "sharp2", "flipV", "flipH", "gyroInvert",
 )

 private val applyVisual = Runnable { applyUserSettings() }
 private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
  if (key != null && (key == "pkg" || key.startsWith("adj") || key in visualKeys)) {
   // 一次保存涉及多个键，只刷新一次。
   uiHandler.removeCallbacks(applyVisual)
   uiHandler.post(applyVisual)
  }
 }

 private val pickBackground = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if (uri != null) {
   try {
    contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    settings.panelBackgroundUri = uri.toString()
    settings.savePanel()
   } catch (_: SecurityException) {
    Toast.makeText(this, "无法保留图片读取权限，请换一张图片", Toast.LENGTH_SHORT).show()
   }
  }
  panelController?.show()
 }

 @Volatile private var outputSurface: Surface? = null
 @Volatile private var visibleOutput = false
 // 创建、换面、暂时断开和释放必须按顺序执行，防止旧的 detach 晚于新 attach。
 private val outputQueue = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
  Thread(task, "display-output")
 }

 @Volatile private var owner: IStretchService? = null
 private var death: android.os.IBinder.DeathRecipient? = null
 private val startupTimeout = Runnable {
  if (!visibleOutput || isFinishing || isDestroyed) return@Runnable
  if (!launched || (!directMode && renderer?.hasReceivedFrame() != true)) {
   AppLog.w("Display", "启动超时，启动命令已返回=$launched，displayId=$displayId")
   Toast.makeText(this, "启动超时，已退出黑屏容器，请查看诊断", Toast.LENGTH_LONG).show()
   finish()
  }
 }

 private fun observeService(svc: IStretchService): Boolean {
  if (owner === svc) return true
  if (owner != null) return false
  val callback = android.os.IBinder.DeathRecipient {
   uiHandler.post {
    if (owner !== svc || isFinishing || isDestroyed) return@post
    AppLog.w("Display", "服务断开，虚拟屏已失效")
    recording.disconnected = true
    Toast.makeText(this, "虚拟屏服务已断开，请重新进入游戏", Toast.LENGTH_LONG).show()
    finish()
   }
  }
  return try {
   svc.asBinder().linkToDeath(callback, 0)
   owner = svc
   death = callback
   true
  } catch (_: android.os.RemoteException) { false }
 }

 private fun detachOutput() {
  outputQueue.execute {
   if (displayId >= 0) try { owner?.setSurface(null) }
   catch (e: Exception) { AppLog.w("Display", "断开输出失败：$e") }
  }
 }

 private var dm: DisplayManager? = null
 private val displayListener = object : DisplayManager.DisplayListener {
override fun onDisplayAdded(id: Int) {}
override fun onDisplayRemoved(id: Int) {
 if (id != displayId || !launched || isFinishing || isDestroyed) return
 AppLog.w("Display", "运行中的虚拟屏被系统移除 id=$id")
 Toast.makeText(this@StretchActivity, "虚拟屏服务已断开，请重新进入游戏", Toast.LENGTH_LONG).show()
 finish()
}
override fun onDisplayChanged(id: Int) {
 if (id == displayId) syncDisplayState()
 else if (gyroFix && visibleOutput && id == display?.displayId) {
  // 一次切换可能伴随多次刷新率事件。只跟随系统最终确认的方向。
  if (lastVdRot != desiredVdRotation()) {
   uiHandler.removeCallbacks(rotateOutput)
   uiHandler.postDelayed(rotateOutput, 100)
  }
 }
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
com.yunduo.stretchbox.i18n.AppLanguage.initialize(this)
settings = Settings(this)
// 系统回收应用后可能直接恢复容器，MainActivity 尚未执行初始化。
if (ServiceClient.selectedMode == -1) ServiceClient.selectMode(settings.launchMode)

preferredMode = DisplayPolicy.select(display, hz)
hz = Math.round(preferredMode?.refreshRate ?: display?.refreshRate ?: 60f)
goImmersive()

val scaled = ResBoost.apply(vdW, vdH, dpi, settings.resScale)
vdW = scaled.w
vdH = scaled.h
dpi = scaled.dpi
AppLog.init(this)
AppLog.i("Stretch", "启动游戏 pkg=$pkg 先结束进程=$forceStop 陀螺仪修复=$gyroFix")
AppLog.i("Stretch", "虚拟屏 ${vdW}x$vdH dpi=$dpi 请求帧率=${hz}Hz（倍率 ${scaled.k}×，提升帧率=${settings.boostFps}，锐化 ${settings.sharpness}）")
AppLog.i("Stretch", "设备 ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}(API ${android.os.Build.VERSION.SDK_INT}) ${android.os.Build.DISPLAY}")
AppLog.i("Stretch", "真屏 ${display?.mode?.physicalWidth}x${display?.mode?.physicalHeight} 当前 ${display?.refreshRate}Hz 最高 ${display?.supportedModes?.maxOfOrNull { it.refreshRate }}Hz")

// 直通模式：虚拟屏直接输出到 SurfaceView，由系统合成器缩放，省掉一整轮 GL 重绘。
// 代价：滤镜、锐化、翻转、陀螺仪旋转都需要 GL，所以这些功能在直通模式下自动失效。
directMode = settings.effectiveDirect && !gyroFix
if (settings.requestedDirect && !directMode) {
 Toast.makeText(this, "陀螺仪修复需要 GL 渲染，已跳过直通模式", Toast.LENGTH_LONG).show()
 AppLog.w("Direct", "陀螺仪修复与直通模式冲突，本次使用 GL 渲染")
}

// 在游戏开始前准备发送线程，首次按下时不等待 HandlerThread 启动。
touches = TouchDispatcher()
val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
if (directMode) {
 val sv = android.view.SurfaceView(this)
 // 关键：把 SurfaceView 的缓冲区固定为虚拟屏尺寸 vdW×vdH。
 // 不设的话缓冲默认等于真屏大小，VirtualDisplay 输出进去会被系统等比缩放并留一大块黑边（看着像没拉伸）。
 // 设成 vdW×vdH 后，VirtualDisplay 严丝合缝填满缓冲，再由 SurfaceFlinger 直接非等比拉伸铺满整个屏幕。
 sv.holder.setFixedSize(vdW, vdH)
 sv.holder.addCallback(object : android.view.SurfaceHolder.Callback {
  override fun surfaceCreated(h: android.view.SurfaceHolder) {
   h.setFixedSize(vdW, vdH)
   frameRateHint(h.surface, targetRefreshHz())
   onOutputSurfaceReady(h.surface)
  }
  override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, hh: Int) {
   frameRateHint(h.surface, targetRefreshHz())
   AppLog.i("Direct", "直通缓冲 ${w}x$hh → 拉伸铺满 ${sv.width}x${sv.height}")
  }
  override fun surfaceDestroyed(h: android.view.SurfaceHolder) {
   outputSurface = null
   detachOutput()
  }
 })
 sv.setOnTouchListener { v, ev -> forwardTouch(v, ev); true }
 directView = sv
 root.addView(sv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
 AppLog.i("Stretch", "直通模式：缓冲固定 ${vdW}x$vdH，系统硬件拉伸铺满（无滤镜/锐化/翻转）")
} else {
 // 陀螺仪修复模式下虚拟屏是竖屏，缓冲区宽高对调
 val r = StretchRenderer(if (gyroFix) vdH else vdW, if (gyroFix) vdW else vdH) { s -> onOutputSurfaceReady(s) }
 renderer = r
 val lutProfile = pkg.takeIf { settings.perGame }
 outputQueue.execute { r.loadLut(com.yunduo.stretchbox.render.CubeLut.load(applicationContext, lutProfile)) }
 applyUserSettings()
 val gv = GLSurfaceView(this).apply {
  // 低分辨率时让合成器完成最后一步放大。触控仍按 View 的实际布局映射。
  val bounds = windowManager.maximumWindowMetrics.bounds
  if (settings.resScale < 1f && vdW <= maxOf(bounds.width(), bounds.height()) &&
      vdH <= minOf(bounds.width(), bounds.height())) {
   holder.setFixedSize(vdW, vdH)
   AppLog.i("Render", "低倍率 GL 输出 ${vdW}×$vdH，系统合成器负责放大")
  }
  setEGLConfigChooser(8, 8, 8, 8, 0, 0)
  setEGLContextClientVersion(2)
  preserveEGLContextOnPause = true
  setRenderer(r)
  renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
  setOnTouchListener { v, ev -> forwardTouch(v, ev); true }
 }
 r.setView(gv)
 glView = gv
 root.addView(gv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
}
setContentView(root)

val profile = pkg.takeIf { settings.perGame }
val appearance = AppearanceStoreHolder.store?.takeIf { it.profile == profile } ?: AppearanceStore(applicationContext, profile).also {
 AppearanceStoreHolder.store = it
}
val crosshair = ComposeView(this).apply {
 setContent { CrosshairOverlay(appearance.current.crosshair) }
}
root.addView(crosshair, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

if (settings.showLog) setupLogPanel(root)
installSurfaceFrameRate()
if (settings.boostFps) applyBoost()
if (settings.showFps) setupFpsOverlay(root)
setupGamePanel(root)
try { settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener) } catch (_: Throwable) {}

AppLog.i("Svc", "容器启动：服务已连接=${ServiceClient.service != null}")
if (settings.launchMode == 2 && settings.rootAgreed && !settings.rootDirect) {
 ServiceClient.startRootService(this)
} else {
 ServiceClient.bind(this)
}
uiHandler.postDelayed({ checkServiceConnected(1) }, 4000)
 }

 override fun onStart() {
  super.onStart()
  if (!::settings.isInitialized) return
  visibleOutput = true
  if (!launched || (!directMode && renderer?.hasReceivedFrame() != true)) {
   uiHandler.removeCallbacks(startupTimeout)
   uiHandler.postDelayed(startupTimeout, 30_000L)
  }
  if (!directMode || settings.tempAlert || settings.showStats || settings.panelEnabled) battery.start(this)
  overlayTick?.let { uiHandler.post(it) }
  if (settings.showStats) {
   statsMonitor = StatsMonitor(this, battery) { renderer?.currentFps() }.also { it.start() }
  }
  // 和正在结束的旧采样串行，快速切回游戏也只保留一条定时任务。
  val sampleFps = !directMode || settings.tempAlert
  sampling.post {
   sampling.removeCallbacks(statusTick)
   sampling.removeCallbacks(fpsTick)
   if (visibleOutput) {
    sampling.postDelayed(statusTick, 3000)
    if (sampleFps) sampling.postDelayed(fpsTick, 1500)
   }
  }
  renderer?.resetFrameClock()
  glView?.onResume()
  outputSurface?.let { connectOutput(it) }
 }

 override fun onResume() {
AppLog.i("Stretch", "回到容器（onResume）")
super.onResume()
settings.reloadPanel()
panelController?.updateHandle()
applyUserSettings()
if (gyroFix && dm != null) applyVdRotation()
 }

 override fun onPause() {
AppLog.i("Stretch", "离开容器（onPause）isFinishing=$isFinishing")
// 临时失去焦点但仍可见时维持原来的输出。
super.onPause()
 }

 override fun onStop() {
  visibleOutput = false
  uiHandler.removeCallbacks(startupTimeout)
  battery.stop(this)
  overlayTick?.let { uiHandler.removeCallbacks(it) }
  statsMonitor?.stop()
  statsMonitor = null
  if (samplingThread.isAlive) sampling.removeCallbacksAndMessages(null)
  uiHandler.removeCallbacks(rotateOutput)
  cancelOutputWait()
  detachOutput()
  glView?.let { gl ->
   val release = memoryPressure || com.yunduo.stretchbox.util.GameMemory.constrained(this)
   gl.preserveEGLContextOnPause = !release
   gl.onPause()
   if (release) {
    // GL 线程已经停止绘制。下次创建上下文时按原 displayId 接回新 Surface。
    outputSurface = null
    renderer?.releasePausedSurface()
    memoryPressure = false
   }
  }
  super.onStop()
  panelController?.hide()
  AppLog.i("Stretch", "容器不可见（onStop），游戏仍在后台虚拟屏上运行；isFinishing=$isFinishing")
 }

 private var memoryPressure = false
 override fun onTrimMemory(level: Int) {
  super.onTrimMemory(level)
  if (level in android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
   memoryPressure = true
   AppLog.w("Mem", "系统内存紧张（onTrimMemory level=$level）")
  }
 }

 override fun onDestroy() {
cancelOutputWait()
panelController?.release()
super.onDestroy()
panelController = null
volumeTrigger = null
try { settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) } catch (_: Throwable) {}
try { dm?.unregisterDisplayListener(displayListener) } catch (_: Throwable) {}
if (samplingThread.isAlive) samplingThread.quitSafely()
if (::settings.isInitialized) {
 recording.finish(this, renderer?.health?.report(), touches?.summary(), directMode, hz)
}
AppLog.i("Stretch", "容器关闭")
AppLog.listener = null
uiHandler.removeCallbacksAndMessages(null)
touches?.close()
touches = null
restorePeakRefresh()
statsMonitor?.stop()
val s = owner
death?.let { listener -> runCatching { s?.asBinder()?.unlinkToDeath(listener, 0) } }
death = null
owner = null
if (isFinishing) {
 outputQueue.execute { try { s?.releaseDisplay() } catch (_: Throwable) {} }
}
outputQueue.shutdown()
renderer?.release()
 }

 override fun dispatchKeyEvent(event: KeyEvent): Boolean {
  if (settings.panelEnabled && volumeTrigger?.onKey(event) == true) return true
  return super.dispatchKeyEvent(event)
 }

 @Deprecated("Deprecated in Java")
 override fun onBackPressed() {
  val c = panelController
  if (c != null && c.visible) { c.hide(); return }
  sendKey(KeyEvent.KEYCODE_BACK)
 }

 private fun checkServiceConnected(attempt: Int) {
  if (ServiceClient.readyFor(settings.launchMode) || isFinishing || isDestroyed) return
  val mode = settings.launchMode
  // ServiceClient owns retry timing. Do not cancel a slow first bind at 4 s.
  if (!(mode == 1 && ServiceClient.phase == ServiceClient.Phase.FAILED) &&
      attempt < when (mode) { 2 -> 6; 1 -> 5; else -> 3 }) {
   uiHandler.postDelayed({ checkServiceConnected(attempt + 1) }, 4000)
   return
  }
  val message = when (mode) {
   0 -> "内置 ADB 已断开，请重新连接"
   2 -> "Root 连接超时，请检查授权后重试"
   else -> "Shizuku 连接超时，请检查服务与授权"
  }
  AppLog.w("Svc", message)
  Toast.makeText(this, message, Toast.LENGTH_LONG).show()
  finish()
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
 text = com.yunduo.stretchbox.i18n.AppLanguage.text(label)
 setTextColor(Color.WHITE)
 textSize = 14f
 setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
 setOnClickListener { onClick() }
}
val title = android.widget.TextView(this).apply {
 text = com.yunduo.stretchbox.i18n.AppLanguage.text("运行日志")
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
 com.yunduo.stretchbox.i18n.LocalizedToast.makeText(this, "已复制日志", android.widget.Toast.LENGTH_SHORT).show()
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
// 批量刷新：日志多的时候逐行 append 会把主线程拖死（影响帧率和触摸响应）
val pending = java.lang.StringBuilder()
val scheduled = java.util.concurrent.atomic.AtomicBoolean(false)
val flush = object : Runnable {
 override fun run() {
  scheduled.set(false)
  val batch = synchronized(pending) {
   val t = pending.toString()
   pending.setLength(0)
   t
  }
  if (batch.isEmpty()) return
  tv.append(batch)
  if (tv.length() > 30000) tv.text = tv.text.toString().takeLast(20000)
  sv.post { sv.fullScroll(View.FOCUS_DOWN) }
 }
}
AppLog.listener = { line ->
 synchronized(pending) { pending.append(line).append('\n') }
 if (scheduled.compareAndSet(false, true)) uiHandler.postDelayed(flush, 400)
}
 }

 // ---------------- 刷新率 / 提升帧率 ----------------

 /** 目标刷新率：用户指定优先，否则跟随真屏最高 */
 private fun targetRefreshHz(): Float =
  preferredMode?.refreshRate ?: hz.toFloat()

 /**
  * 无条件向系统声明本容器的目标帧率。
  * 这一步很多机型都必须做：不声明的话，即使虚拟屏是 120Hz，合成到真屏也会被压到 60Hz，
  * 表现就是「怎么调都只有 60 帧」。
  */
 private fun installSurfaceFrameRate() {
  val target = targetRefreshHz()
  val cb = object : android.view.SurfaceHolder.Callback {
   override fun surfaceCreated(h: android.view.SurfaceHolder) = frameRateHint(h.surface, target)
   override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, hh: Int) = frameRateHint(h.surface, target)
   override fun surfaceDestroyed(h: android.view.SurfaceHolder) {}
  }
  val holder = glView?.holder ?: directView?.holder
  if (holder == null) return
  holder.addCallback(cb)
  try {
   if (holder.surface?.isValid == true) frameRateHint(holder.surface, target)
  } catch (_: Throwable) {}
  AppLog.i("Boost", "容器帧率声明 ${target}Hz（真屏当前 ${display?.refreshRate}Hz，用户指定 ${hz}Hz）")
 }

 /** 持续性能模式 +（可选）抬高系统峰值刷新率上限 */
 private fun applyBoost() {
  val maxHz = targetRefreshHz()
  try {
   android.view.Window::class.java
    .getMethod("setSustainedPerformanceMode", Boolean::class.javaPrimitiveType)
    .invoke(window, true)
   AppLog.i("Boost", "已请求持续性能模式")
  } catch (t: Throwable) { AppLog.w("Boost", "持续性能模式不可用：$t") }
  // 只抬高峰值刷新率（系统允许的最高值），不改最低值，避免影响触控/息屏策略
  thread {
   try {
    val svc = ServiceClient.service ?: return@thread
    val cur = svc.exec("settings get system peak_refresh_rate").trim()
    if ((cur.toFloatOrNull() ?: 0f) >= maxHz) return@thread
    if (prevPeakRefresh == null) prevPeakRefresh = cur
    svc.exec("settings put system peak_refresh_rate ${Math.round(maxHz)}")
    AppLog.i("Boost", "系统峰值刷新率 $cur → ${Math.round(maxHz)}Hz")
   } catch (_: Throwable) {}
  }
 }

 /** 退出容器时把峰值刷新率改回原值 */
 private fun restorePeakRefresh() {
  val prev = prevPeakRefresh ?: return
  prevPeakRefresh = null
  val v = if (prev.isEmpty() || prev == "null") "" else prev
  thread {
   try {
    val svc = ServiceClient.service ?: return@thread
    if (v.isEmpty()) svc.exec("settings delete system peak_refresh_rate")
    else svc.exec("settings put system peak_refresh_rate $v")
    AppLog.i("Boost", "已恢复系统峰值刷新率（${if (v.isEmpty()) "默认" else v}）")
   } catch (_: Throwable) {}
  }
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
root.addView(tv, lp)


// 按保存的相对位置复位（等布局完成后再算，避免宽高还是 0）
root.post {
 val maxX = (root.width - tv.width).coerceAtLeast(1)
 val maxY = (root.height - tv.height).coerceAtLeast(1)
 tv.x = (settings.fpsX * maxX).coerceIn(0f, maxX.toFloat())
 tv.y = (settings.fpsY * maxY).coerceIn(0f, maxY.toFloat())
}

// 锁定位置时完全不响应触摸，避免游戏中误拖
if (!settings.fpsLock) {
 var dx = 0f
 var dy = 0f
 tv.setOnTouchListener { v, ev ->
  when (ev.actionMasked) {
   MotionEvent.ACTION_DOWN -> { dx = v.x - ev.rawX; dy = v.y - ev.rawY }
   MotionEvent.ACTION_MOVE -> { v.x = ev.rawX + dx; v.y = ev.rawY + dy }
   MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
    // 松手保存位置，下次进游戏还是放在这里
    val maxX = (root.width - v.width).coerceAtLeast(1)
    val maxY = (root.height - v.height).coerceAtLeast(1)
    settings.fpsX = (v.x / maxX).coerceIn(0f, 1f)
    settings.fpsY = (v.y / maxY).coerceIn(0f, 1f)
    settings.prefs.edit().putFloat("fpsX", settings.fpsX).putFloat("fpsY", settings.fpsY).apply()
   }
  }
  true
 }
}
val tick = object : Runnable {
 override fun run() {
  val r = renderer
  val label = if (r == null) {
   // 直通模式没有 GL 采样点，这里只显示屏幕刷新率，不冒充游戏 FPS
   messageForUi("直通 · 屏幕 %sHz", Math.round(display?.refreshRate ?: 60f))
  } else {
   "${r.currentFps()} FPS · 1%L ${r.low1Fps()}"
  }
  if (tv.text != label) tv.text = label
  uiHandler.postDelayed(this, 500)
 }
}
overlayTick = tick
 }

 // ---------------- 游戏内控制面板 ----------------

 /** 三击音量键唤出控制面板。有悬浮窗权限用 B（系统悬浮窗），否则退回 A（容器内层）。 */
 private fun setupGamePanel(root: FrameLayout) {
  val hub = MetricsHub(
   this,
   battery,
   directMode,
   { renderer?.currentFps()?.toFloat() ?: 0f },
   { renderer?.low1Fps()?.toFloat() ?: 0f },
   { renderer?.frameTimeMs() ?: 0f },
   { display?.mode?.refreshRate ?: 0f },
  )
  val tilt = GyroTilt(this) { display?.rotation ?: Surface.ROTATION_0 }
  val canOverlay = android.provider.Settings.canDrawOverlays(this)
  if (settings.panelSysOverlay && !canOverlay) {
   AppLog.w("Panel", "未授予悬浮窗权限，控制面板退回容器内层承载（不影响使用）")
  }
  val win: PanelWindow = if (settings.panelSysOverlay && canOverlay) {
   OverlayPanelWindow(this)
  } else {
   ContainerPanelWindow(root)
  }
  val pc = PanelController(this, settings, hub, tilt, directMode, win)
  panelController = pc
  volumeTrigger = VolumeTripleTrigger(this) { pc.toggle() }
  pc.targetHz = hz
  pc.reconnectOutput = {
   pc.hide()
   reconnectOutput()
  }
  pc.chooseBackgroundHook = {
   try {
    pickBackground.launch(arrayOf("image/*"))
   } catch (_: android.content.ActivityNotFoundException) {
    Toast.makeText(this, "找不到图片选择器", Toast.LENGTH_SHORT).show()
   }
  }
  pc.bind(ComposeView(this).apply {
   // 系统悬浮窗没有 Activity 的父视图树，需要显式提供 Compose 的所有者。
   setViewTreeLifecycleOwner(this@StretchActivity)
   setViewTreeViewModelStoreOwner(this@StretchActivity)
   setViewTreeSavedStateRegistryOwner(this@StretchActivity)
  }, root)
  AppLog.i("Panel", "控制面板已就绪：承载=${if (win is OverlayPanelWindow) "系统悬浮窗(B)" else "容器内层(A)"}，三击音量键唤出=${settings.panelEnabled}")
 }

 // ---------------- 用户设置 ----------------

 /** 从设置页读取画面调节 / 翻转 / 陀螺仪方向并应用到渲染器 */
 private fun applyUserSettings() {
if (settings.prefs.getString("pkg", null) == pkg) settings.reloadVisual()
// 画面调色：整个游戏画面过一次色彩变换（明度/对比度/饱和度/色温）
val r = renderer
if (r != null) {
 r.enableLut(settings.colorAdjust)
 val sharp = if (settings.adaptiveSharpness && detail.reduced) 0f else settings.sharpness
 if (settings.colorAdjust) {
  r.setAll(
   settings.adjust[0], settings.adjust[1], settings.adjust[2], settings.adjust[3],
   settings.vibrance, settings.shadows, sharp, settings.highlights,
  )
 } else {
  r.setAll(0f, 0f, 0f, 0f, 0f, 0f, sharp)
 }
}
// 直通没有画面翻转，旧的 GL 偏好也不能单独翻转触摸。
flipV = !directMode && settings.flipV
flipH = !directMode && settings.flipH
val oldInvert = gyroInvert
gyroInvert = settings.gyroInvert
if (gyroFix && dm != null && oldInvert != gyroInvert) applyVdRotation()
renderer?.setFlip(flipH, flipV)
glView?.requestRender()
 }

 private fun goImmersive() {
window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
window.attributes = window.attributes.apply {
 layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
 preferredMode?.let {
  preferredDisplayModeId = it.modeId
  preferredRefreshRate = it.refreshRate
 }
}
window.setDecorFitsSystemWindows(false)
window.decorView.windowInsetsController?.apply {
 hide(WindowInsets.Type.systemBars())
 systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
}
 }

 // ---------------- 虚拟屏生命周期 ----------------

 private fun onOutputSurfaceReady(s: Surface) {
  runOnUiThread {
   if (isDestroyed || isFinishing || !s.isValid) return@runOnUiThread
   outputSurface = s
   if (visibleOutput) connectOutput(s)
  }
 }

 private var waitingOutput: ((IStretchService) -> Unit)? = null
 private fun cancelOutputWait() {
  waitingOutput?.let(ServiceClient::cancelWait)
  waitingOutput = null
 }

 private fun connectOutput(s: Surface) {
  cancelOutputWait()
  fun current() = visibleOutput && !isFinishing && !isDestroyed && outputSurface === s && s.isValid
  val ready: (IStretchService) -> Unit = { svc ->
   uiHandler.post {
    if (!current() || outputQueue.isShutdown || ServiceClient.service !== svc) return@post
    if (!observeService(svc)) {
     AppLog.w("Display", "服务在输出建立前已失效")
     Toast.makeText(this, "虚拟屏服务已断开，请重新进入游戏", Toast.LENGTH_LONG).show()
     finish()
     return@post
    }
    outputQueue.execute {
     if (!current() || owner !== svc) return@execute
     try {
      // GL 上下文重建（锁屏、切后台回来等）：复用原来的虚拟屏，只把新 Surface 接上去。
      // 以前这里会再创建一块新虚拟屏，游戏却还在旧的上面跑，表现出来就是画面/滤镜突然没了。
      if (displayId >= 0 && launched) {
       // 新建的 Surface 不继承上一次声明的刷新率。
       frameRateHint(s, targetRefreshHz())
       svc.setSurface(s)
       runOnUiThread { applyUserSettings() }
       AppLog.i("Display", "GL 上下文重建：复用 displayId=$displayId 并重新接上输出，未重复创建虚拟屏")
       return@execute
      }
      AppLog.i("Display", "真屏刷新率 ${display?.refreshRate}Hz，开始创建虚拟屏")

      // 陀螺仪修复模式：竖屏创建虚拟屏，让游戏按 90° 补偿传感器
      val dispW = if (gyroFix) vdH else vdW
      val dispH = if (gyroFix) vdW else vdH
      svc.configure(gyroFix)
      // 先给虚拟屏的输入面声明帧率，SurfaceFlinger 才会按高刷调度合成
      frameRateHint(s, targetRefreshHz())
      val t0 = android.os.SystemClock.elapsedRealtime()
      displayId = svc.createDisplay(dispW, dispH, dpi, targetRefreshHz(), s)
      AppLog.i("Display", "创建虚拟屏 ${dispW}x$dispH dpi=$dpi 请求${hz}Hz → displayId=$displayId（${android.os.SystemClock.elapsedRealtime() - t0}ms）")

      check(displayId > 0) { "虚拟屏未创建" }
      if (!current()) return@execute
      if (gyroFix) {
       val rot = desiredVdRotation()
       gyroLog = svc.setDisplayRotation(displayId, rot)
       if (awaitLandscape(displayId, rot, ::current)) {
        lastVdRot = rot
        renderer?.setRotation(rot)
       } else {
        if (!current()) return@execute
        // Never launch a landscape game on the unrotated portrait buffer.
        AppLog.w("Display", "旋转未生效，改用横屏 ${vdW}x$vdH，输出=$gyroLog")
        svc.releaseDisplay()
        displayId = -1
        if (!current()) return@execute
        renderer?.landscapeBuffer(vdW, vdH)
        gyroFix = false
        lastVdRot = -1
        svc.configure(false)
        displayId = svc.createDisplay(vdW, vdH, dpi, targetRefreshHz(), s)
        check(displayId > 0) { "横屏创建失败" }
        uiHandler.post {
         if (current()) Toast.makeText(this, "虚拟屏旋转失败，本次使用标准横屏", Toast.LENGTH_LONG).show()
        }
       }
      }
      if (!current()) return@execute
      val start = android.os.SystemClock.elapsedRealtime()
      val out = svc.launch(pkg, displayId, forceStop)
      AppLog.i("Launch", "am start 输出：" + out.ifBlank { "（无输出）" })
      if (DisplayPolicy.launchFailed(out)) {
       uiHandler.post { if (current()) { Toast.makeText(this, out.take(240), Toast.LENGTH_LONG).show(); finish() } }
       return@execute
      }
      launched = true
      uiHandler.post started@{
       if (isDestroyed || isFinishing) return@started
       startDisplayWatch()
       if (current() && forceStop && pkg in settings.introGames) checkIntro(svc, displayId, 0)
       if (gyroFix) uiHandler.postDelayed({ if (visibleOutput) showGyroDiag() }, 2500)
       if (!directMode && current()) watchLaunchFrames(svc, s, start)
      }
     } catch (t: Throwable) {
      AppLog.e("Display", "创建虚拟屏失败", t)
    runOnUiThread { if (current()) { Toast.makeText(this, messageForUi("创建虚拟屏失败: %s", t.message), Toast.LENGTH_LONG).show(); finish() } }
     }
    }
   }
  }
  waitingOutput = ready
  ServiceClient.whenReady(ready)
 }

 private fun checkIntro(svc: IStretchService, id: Int, attempt: Int) {
  fun active() = visibleOutput && owner === svc && displayId == id && !isFinishing && !isDestroyed
  if (!active() || outputQueue.isShutdown) return
  outputQueue.execute {
   if (!active()) return@execute
   val result = try { svc.tryIntroSpeed(id) } catch (_: Exception) { IntroSpeed.UNSUPPORTED }
   when {
    result == IntroSpeed.PENDING && attempt < 15 ->
     uiHandler.postDelayed({ checkIntro(svc, id, attempt + 1) }, 500L)
    result == IntroSpeed.REQUESTED -> AppLog.i("Intro", "已向游戏播放器请求 3×，播放器决定是否接受")
    result == IntroSpeed.DENIED -> AppLog.w("Intro", "系统不允许访问媒体会话，保持原速")
    else -> AppLog.i("Intro", "未找到支持倍速的游戏短片，保持原速")
   }
  }
 }

 @Suppress("DEPRECATION")
 private fun awaitLandscape(id: Int, rotation: Int, current: () -> Boolean): Boolean {
  val manager = getSystemService(DisplayManager::class.java)
  val size = Point()
  val deadline = android.os.SystemClock.elapsedRealtime() + 900
  while (current() && android.os.SystemClock.elapsedRealtime() < deadline) {
   manager.getDisplay(id)?.let { d ->
    d.getRealSize(size)
    if (DisplayPolicy.matchesLandscape(d.rotation, size.x, size.y, rotation)) {
     logicalW = size.x
     logicalH = size.y
     return true
    }
   }
   Thread.sleep(32)
  }
  return false
 }

 // Only recover a missing output. An animated 0% loading screen is still a live stream.
 private fun watchLaunchFrames(svc: IStretchService, surface: Surface, start: Long) {
  val id = displayId
  uiHandler.postDelayed({
   if (displayId == id && owner === svc && outputSurface === surface) reconnectOutput(start)
  }, 8000L)
 }

 private fun reconnectOutput(missingSince: Long? = null) {
  val id = displayId
  val svc = owner ?: return
  val surface = outputSurface ?: return
  fun current() = visibleOutput && !isDestroyed && !isFinishing && launched && owner === svc &&
   displayId == id && outputSurface === surface && surface.isValid
  if (!current() || outputQueue.isShutdown) return
  outputQueue.execute {
   if (!current()) return@execute
   if (missingSince != null && (renderer?.lastFrameTime() ?: Long.MAX_VALUE) > missingSince) return@execute
   try {
    AppLog.i("Display", "重连原虚拟屏 id=$id 自动=${missingSince != null}")
    svc.setSurface(null)
    if (current()) {
     frameRateHint(surface, targetRefreshHz())
     svc.setSurface(surface)
     glView?.requestRender()
    }
   } catch (e: Exception) {
    AppLog.w("Display", "重连画面失败：$e")
   }
  }
 }

 // ---------------- 触摸转发 ----------------

 private val touchProjection = TouchProjection()
 @Volatile private var touches: TouchDispatcher? = null

 private fun forwardTouch(v: View, ev: MotionEvent) {
  val svc = ServiceClient.service ?: return
  val id = displayId
  if (id < 0 || v.width <= 0 || v.height <= 0) return
  val w = if (gyroFix && logicalW > 0) logicalW else vdW
  val h = if (gyroFix && logicalH > 0) logicalH else vdH
  if (w <= 0 || h <= 0) return
  if (ev.actionMasked == MotionEvent.ACTION_DOWN) v.requestUnbufferedDispatch(ev)
  val dispatcher = touches ?: return
  val transform = touchProjection.forSize(v.width, v.height, w, h, flipH, flipV)
  dispatcher.send(svc, id, MotionEvent.obtain(ev), transform)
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
applyVdRotation()
 }

 @Suppress("DEPRECATION")
 private fun syncDisplayState() {
val d = dm?.getDisplay(displayId) ?: return
panelController?.virtualHz = Math.round(d.refreshRate)
val p = Point()
d.getRealSize(p)
if (p.x >= p.y && p.y > 0) {
 logicalW = p.x
 logicalH = p.y
}
if (gyroFix) {
 // 只在 1/3（两个横屏方向）时才改渲染旋转：旋转过程中系统会短暂报 0/2，
 // 如果照着 0/2 去转，画面会先转 90° 再转回来，看起来就像「转了一圈」
 val rot = d.rotation
 if (rot == 1 || rot == 3) {
  if (renderer?.setRotation(rot) == true) glView?.requestRender()
 }
}
 }

 private fun desiredVdRotation() =
  DisplayPolicy.landscapeRotation(display?.rotation ?: Surface.ROTATION_90, gyroInvert)

 private fun applyVdRotation() {
  val id = displayId
  val svc = ServiceClient.service ?: return
  if (!gyroFix || !visibleOutput || id < 0 || outputQueue.isShutdown) return
  val rotation = desiredVdRotation()
  if (rotation == lastVdRot) return
  lastVdRot = rotation
  outputQueue.execute {
   try {
    if (displayId != id || lastVdRot != rotation) return@execute
    val out = svc.setDisplayRotation(id, rotation)
    if (DisplayPolicy.launchFailed(out) && lastVdRot == rotation) lastVdRot = -1
    AppLog.i("Display", "虚拟屏方向 → $rotation $out")
   } catch (e: Exception) {
    if (lastVdRot == rotation) lastVdRot = -1
    AppLog.w("Display", "旋转失败：$e")
   }
  }
 }

 private fun showGyroDiag() {
syncDisplayState()
val d = dm?.getDisplay(displayId)
val msg = "真屏旋转 = ${display?.rotation}\n" +
 "虚拟屏旋转 = ${d?.rotation}（期望 ${desiredVdRotation()}）\n" +
 "逻辑尺寸 = ${logicalW}x${logicalH}\n" +
 "锁定旋转命令输出：${if (gyroLog.isEmpty()) "（无输出=成功）" else gyroLog}"
msg.lines().forEach { AppLog.i("陀螺仪", it) }
 }
}
