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
import androidx.compose.ui.platform.ComposeView
import com.yunduo.stretchbox.ui.appearance.AppearanceStoreHolder
import com.yunduo.stretchbox.ui.appearance.CrosshairOverlay
import com.yunduo.stretchbox.render.StretchRenderer
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog
import com.yunduo.stretchbox.util.FpsRecorder
import com.yunduo.stretchbox.util.HeatAlert
import com.yunduo.stretchbox.util.StatsMonitor
import com.yunduo.stretchbox.panel.ContainerPanelWindow
import com.yunduo.stretchbox.panel.FrameSnapshot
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
 private var gyroFix = false

 private var flipV = false
 private var flipH = false
 private var gyroInvert = false

 /** 虚拟屏当前的逻辑尺寸（陀螺仪修复模式下以它为准） */
 @Volatile private var logicalW = 0
 @Volatile private var logicalH = 0
 private var gyroLog = ""
 private var lastVdRot = -1
 /** 上一次真正下发旋转命令的时间：传感器与 DisplayListener 会连续报同一方向，用它做防抖 */
 private var lastVdAppliedAt = 0L
 /** 传感器最近一次报方向的时间（用于压掉 DisplayListener 的重复/相反方向） */
 private var lastSensorRotAt = 0L

 @Volatile private var displayId = -1
 private var launched = false
 /** 加速陀螺仪感应 */
 private var orientationListener: OrientationEventListener? = null
 private var fpsView: android.widget.TextView? = null
 /** 进容器前的系统峰值刷新率，退出时还原 */
 private var prevPeakRefresh: String? = null
 private var statsMonitor: StatsMonitor? = null
 /** 游戏内控制面板（三击音量键唤出） */
 private var panelController: PanelController? = null
 private var volumeTrigger: VolumeTripleTrigger? = null
 private val uiHandler = Handler(Looper.getMainLooper())
 private val fpsTick = object : Runnable {
override fun run() {
 val temp = batteryTemp()
 renderer?.let { FpsRecorder.sample(it.currentFps(), temp) }
 if (settings.tempAlert && temp >= settings.tempLimit) {
  HeatAlert.check(this@StretchActivity, temp, settings.tempLimit.toInt())
 }
 uiHandler.postDelayed(this, 1000)
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }
 private val statusTick = object : Runnable {
override fun run() {
 val vdHz = try { ServiceClient.service?.displayRefreshRate(displayId) ?: 0f } catch (_: Throwable) { 0f }
 val target = targetRefreshHz()
 val fps = renderer?.currentFps() ?: 0
 val low1 = renderer?.low1Fps() ?: 0
 AppLog.i(
  "状态",
  if (directMode) "直通（GL FPS 不可测）displayId=$displayId 虚拟屏=${vdHz}Hz 真屏=${display?.refreshRate}Hz 目标=${target}Hz"
  else "帧率=$fps 1%L=$low1 直通=false displayId=$displayId 虚拟屏=${vdHz}Hz 真屏=${display?.refreshRate}Hz 目标=${target}Hz"
 )
 if (!hzChecked) {
  hzChecked = true
  if (vdHz > 0f && target >= 90 && vdHz < target * 0.9f) {
   AppLog.w("状态", "虚拟屏只有 ${vdHz}Hz，高刷没生效：游戏会被它压在这个帧率上（不是性能不够）。可在「画面 → 帧率」把目标帧率设成和真屏一样，或在「系统屏幕刷新率」把真屏锁到高刷")
  }
 }
 uiHandler.postDelayed(this, 10000)
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }
 private var hzChecked = false

 /** 画面相关的偏好键：任何一个变了都立刻热更新，避免「改了没反应」或「打着打着滤镜没了」 */
 private val visualKeys = setOf(
  "colorAdj", "vibrance", "shadows", "sharp2", "flipV", "flipH", "gyroInvert",
 )

 private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
  if (key != null && (key.startsWith("adj") || visualKeys.contains(key))) {
   uiHandler.post { applyUserSettings() }
  }
 }

 /** 兜底：每 800ms 对一次设置（上下文重建、被系统回收、别处把值清零等极端情况下也能自己恢复，不用点一下屏幕） */
 private val visualTick = object : Runnable {
  override fun run() {
   applyUserSettings()
   uiHandler.postDelayed(this, 800)
  }
 }
 private var outputSurface: Surface? = null

 private var dm: DisplayManager? = null
 private val displayListener = object : DisplayManager.DisplayListener {
override fun onDisplayAdded(id: Int) {}
override fun onDisplayRemoved(id: Int) {}
override fun onDisplayChanged(id: Int) {
 if (id == displayId) syncDisplayState()
 // 真屏转向时让虚拟屏跟着转；但如果传感器刚刚报过方向，就以传感器为准，避免两路来回打架（画面会转一圈）
 else if (gyroFix && id == (display?.displayId ?: -1) &&
  android.os.SystemClock.elapsedRealtime() - lastSensorRotAt > 1500
 ) applyVdRotation()
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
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
settings = Settings(this)

goImmersive()

// 增强分辨率：按倍率放大虚拟屏（并同步放大 DPI），首页填的分辨率不变
ResBoost.apply(vdW, vdH, dpi, settings.resScale).let { vdW = it.w; vdH = it.h; dpi = it.dpi }
// 提升帧率模式：虚拟屏帧率为“自动”时请求真屏最高刷新率
if (settings.boostFps && hz == 0) {
 hz = (display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 0f).toInt()
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
// 用户选的档位这台设备如果没有，落到最接近的支持档，避免系统直接退回 60Hz
if (hz > 0) {
 val modes = display?.supportedModes?.map { Math.round(it.refreshRate) }?.distinct() ?: emptyList()
 if (modes.isNotEmpty() && hz !in modes) {
  val nearest = modes.minByOrNull { kotlin.math.abs(it - hz) } ?: hz
  android.util.Log.w("Stretch", "设备没有 ${hz}Hz 档位，改用最接近的 ${nearest}Hz（支持：${modes.sorted()}）")
  hz = nearest
 }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}

AppLog.init(this)
FpsRecorder.start(pkg)
AppLog.i("Stretch", "启动游戏 pkg=$pkg 先结束进程=$forceStop 陀螺仪修复=$gyroFix")
AppLog.i("Stretch", "虚拟屏 ${vdW}x$vdH dpi=$dpi 请求帧率=${hz}Hz（倍率 ${settings.resScale}×，提升帧率=${settings.boostFps}，锐化 ${settings.sharpness}）")
AppLog.i("Stretch", "设备 ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}(API ${android.os.Build.VERSION.SDK_INT}) ${android.os.Build.DISPLAY}")
AppLog.i("Stretch", "真屏 ${display?.mode?.physicalWidth}x${display?.mode?.physicalHeight} 当前 ${display?.refreshRate}Hz 最高 ${display?.supportedModes?.maxOfOrNull { it.refreshRate }}Hz")

// 直通模式：虚拟屏直接输出到 SurfaceView，由系统合成器缩放，省掉一整轮 GL 重绘。
// 代价：滤镜、锐化、翻转、陀螺仪旋转都需要 GL，所以这些功能在直通模式下自动失效。
directMode = settings.directMode && !gyroFix
if (settings.directMode && !directMode) {
 Toast.makeText(this, "陀螺仪修复需要 GL 渲染，已跳过直通模式", Toast.LENGTH_LONG).show()
 AppLog.w("Direct", "陀螺仪修复与直通模式冲突，本次使用 GL 渲染")
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}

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
   thread { try { ServiceClient.service?.setSurface(null) } catch (_: Throwable) {} }
  }
 })
 sv.setOnTouchListener { v, ev -> forwardTouch(v, ev); true }
 directView = sv
 root.addView(sv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
 AppLog.i("Stretch", "直通模式：缓冲固定 ${vdW}x$vdH，系统硬件拉伸铺满（无滤镜/锐化/翻转）")
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
} else {
 // 陀螺仪修复模式下虚拟屏是竖屏，缓冲区宽高对调
 val r = StretchRenderer(if (gyroFix) vdH else vdW, if (gyroFix) vdW else vdH) { s -> onOutputSurfaceReady(s) }
 renderer = r
 applyUserSettings()
 val gv = GLSurfaceView(this).apply {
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
setContentView(root)

val crosshairConfig = AppearanceStoreHolder.store?.loadAppearance()?.crosshair
if (crosshairConfig != null && crosshairConfig.enabled) {
 val cv = ComposeView(this).apply {
  setContent { CrosshairOverlay(crosshairConfig) }
 }
 root.addView(cv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
 AppLog.i("Stretch", "加载图片准星 (size=${crosshairConfig.sizeDp}dp alpha=${crosshairConfig.alpha})")
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}

if (settings.showLog) setupLogPanel(root)
uiHandler.postDelayed(statusTick, 3000)
uiHandler.postDelayed(fpsTick, 3000)
installSurfaceFrameRate()
if (settings.boostFps) applyBoost()
if (settings.showFps) setupFpsOverlay(root)
if (settings.showStats) {
 statsMonitor = StatsMonitor(this) { renderer?.currentFps() ?: 0 }.also { it.start() }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
setupOrientationListener()
setupGamePanel(root)
try { settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener) } catch (_: Throwable) {}
uiHandler.postDelayed(visualTick, 2000)

AppLog.i("Svc", "容器启动：服务已连接=${ServiceClient.service != null}")
ServiceClient.bind(this)
uiHandler.postDelayed({ checkServiceConnected(1) }, 4000)
 }

 override fun onResume() {
AppLog.i("Stretch", "回到容器（onResume）")
super.onResume()
orientationListener?.enable()
glView?.onResume()   // GL 重建后会再给一个新 Surface，自动重新 attach

val oldInvert = gyroInvert
applyUserSettings()
if (gyroFix && gyroInvert != oldInvert) applyVdRotation()

val s = outputSurface
if (s != null && displayId >= 0) {
 thread { try { ServiceClient.service?.setSurface(s) } catch (_: Throwable) {} }
 glView?.requestRender()
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }

 override fun onPause() {
orientationListener?.disable()
AppLog.i("Stretch", "离开容器（onPause）isFinishing=$isFinishing")
// 退到后台：只暂停输出，虚拟屏和游戏继续存活
thread { try { ServiceClient.service?.setSurface(null) } catch (_: Throwable) {} }
glView?.onPause()
super.onPause()
 }

 override fun onStop() {
  super.onStop()
  panelController?.hide()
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
panelController?.release()
panelController = null
volumeTrigger = null
try { settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) } catch (_: Throwable) {}
try { dm?.unregisterDisplayListener(displayListener) } catch (_: Throwable) {}
FpsRecorder.finish(this)
AppLog.i("Stretch", "容器关闭")
AppLog.listener = null
uiHandler.removeCallbacksAndMessages(null)
try { touchThread.quitSafely() } catch (_: Throwable) {}
restorePeakRefresh()
statsMonitor?.stop()
if (isFinishing) {
 val s = ServiceClient.service
 thread { try { s?.releaseDisplay() } catch (_: Throwable) {} }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }

 override fun dispatchKeyEvent(event: KeyEvent): Boolean {
  if (volumeTrigger?.onKey(event) == true) return true
  return super.dispatchKeyEvent(event)
 }

 @Deprecated("Deprecated in Java")
 override fun onBackPressed() {
  val c = panelController
  if (c != null && c.visible) { c.hide(); return }
  sendKey(KeyEvent.KEYCODE_BACK)
 }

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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
} else {
 Toast.makeText(
  this,
  "Shizuku 服务没有连上。请打开 Shizuku 确认正在运行，重新授权本应用后再试；有 Root 的话可在“画面”页开启“Root 直改比例”",
  Toast.LENGTH_LONG,
 ).show()
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
fun btn(label: String, onClick: () -> Unit) = android.widget.TextView(this).apply {
 text = label
 setTextColor(Color.WHITE)
 textSize = 14f
 setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
 setOnClickListener { onClick() }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val title = android.widget.TextView(this).apply {
 text = "运行日志"
 setTextColor(Color.WHITE)
 textSize = 13f
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val tv = android.widget.TextView(this).apply {
 textSize = 10f
 typeface = android.graphics.Typeface.MONOSPACE
 setTextColor(Color.rgb(200, 255, 210))
 text = AppLog.sessionText()
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val sv = android.widget.ScrollView(this).apply { addView(tv) }
val bar = android.widget.LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
bar.addView(title, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
bar.addView(btn("复制") {
 getSystemService(android.content.ClipboardManager::class.java)
  .setPrimaryClip(android.content.ClipData.newPlainText("log", AppLog.sessionText()))
 android.widget.Toast.makeText(this, "已复制日志", android.widget.Toast.LENGTH_SHORT).show()
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
})
bar.addView(btn("✕") {
 panel.visibility = View.GONE
 AppLog.listener = null
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
AppLog.listener = { line ->
 synchronized(pending) { pending.append(line).append('\n') }
 if (scheduled.compareAndSet(false, true)) uiHandler.postDelayed(flush, 400)
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }

 // ---------------- 刷新率 / 提升帧率 ----------------

 /** 目标刷新率：用户指定优先，否则跟随真屏最高 */
 private fun targetRefreshHz(): Float =
  if (hz > 0) hz.toFloat() else (display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f)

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
  val maxHz = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f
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
    if (prevPeakRefresh == null) prevPeakRefresh = cur
    svc.exec("settings put system peak_refresh_rate ${maxHz.toInt()}")
    AppLog.i("Boost", "系统峰值刷新率 $cur → ${maxHz.toInt()}Hz")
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
root.addView(tv, lp)
fpsView = tv

// 按保存的相对位置复位（等布局完成后再算，避免宽高还是 0）
root.post {
 val maxX = (root.width - tv.width).coerceAtLeast(1)
 val maxY = (root.height - tv.height).coerceAtLeast(1)
 tv.x = (settings.fpsX * maxX).coerceIn(0f, maxX.toFloat())
 tv.y = (settings.fpsY * maxY).coerceIn(0f, maxY.toFloat())
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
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
    settings.save()
   }
  }
  true
 }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val tick = object : Runnable {
 override fun run() {
  val r = renderer
  tv.text = if (r == null) {
   // 直通模式没有 GL 采样点，这里只显示屏幕刷新率，不冒充游戏 FPS
   "直通 · 屏幕 ${(display?.refreshRate ?: 60f).toInt()}Hz"
  } else {
   "${r.currentFps()} FPS · 1%L ${r.low1Fps()}"
  }
  uiHandler.postDelayed(this, 500)
 }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
uiHandler.post(tick)
 }

 // ---------------- 游戏内控制面板 ----------------

 /** 三击音量键唤出控制面板。有悬浮窗权限用 B（系统悬浮窗），否则退回 A（容器内层）。 */
 private fun setupGamePanel(root: FrameLayout) {
  val hub = MetricsHub(
   this,
   directMode,
   { renderer?.currentFps()?.toFloat() ?: 0f },
   { renderer?.low1Fps()?.toFloat() ?: 0f },
   { display?.refreshRate ?: 60f },
  )
  val tilt = GyroTilt(this) { display?.rotation ?: Surface.ROTATION_0 }
  val snap = FrameSnapshot(source = { directView ?: glView })
  val canOverlay = android.provider.Settings.canDrawOverlays(this)
  if (settings.panelSysOverlay && !canOverlay) {
   AppLog.w("Panel", "未授予悬浮窗权限，控制面板退回容器内层承载（不影响使用）")
  }
  val win: PanelWindow = if (settings.panelSysOverlay && canOverlay) {
   OverlayPanelWindow(this)
  } else {
   ContainerPanelWindow(root)
  }
  val pc = PanelController(this, settings, hub, tilt, snap, directMode, win)
  panelController = pc
  volumeTrigger = VolumeTripleTrigger(this) { pc.toggle() }
  hub.start()
  pc.bind(ComposeView(this))
  AppLog.i("Panel", "控制面板已就绪：承载=${if (win is OverlayPanelWindow) "系统悬浮窗(B)" else "容器内层(A)"}，三击音量键唤出=${settings.panelEnabled}")
 }

 // ---------------- 用户设置 ----------------

 /** 从设置页读取画面调节 / 翻转 / 陀螺仪方向并应用到渲染器 */
 private fun applyUserSettings() {
settings.reloadVisual()
// 画面调色：整个游戏画面过一次色彩变换（明度/对比度/饱和度/色温）
val r = renderer
if (r != null) {
 // 自检：设置是「开着滤镜」但渲染器里的值全为零 → 说明中途被别的路径清零了，这里自动拉回来
 if (settings.colorAdjust && r.stateColors().all { it == 0f } &&
  (settings.adjust.any { it != 0f } || settings.vibrance != 0f || settings.shadows != 0f)
 ) {
  AppLog.w("Filter", "检测到滤镜值被清零，自动恢复（调色=${settings.colorAdjust} 锐化=${settings.sharpness}）")
 }
 if (settings.colorAdjust) {
  r.setAll(
   settings.adjust[0], settings.adjust[1], settings.adjust[2], settings.adjust[3],
   settings.vibrance, settings.shadows, settings.sharpness,
  )
 } else {
  r.setAll(0f, 0f, 0f, 0f, 0f, 0f, settings.sharpness)
 }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
flipV = settings.flipV
flipH = settings.flipH
gyroInvert = settings.gyroInvert
renderer?.setFlip(flipH, flipV)
glView?.requestRender()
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
window.setDecorFitsSystemWindows(false)
window.decorView.windowInsetsController?.apply {
 hide(WindowInsets.Type.systemBars())
 systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }

 // ---------------- 虚拟屏生命周期 ----------------

 private fun onOutputSurfaceReady(s: Surface) {
outputSurface = s
ServiceClient.whenReady { svc ->
 thread {
  try {
   // GL 上下文重建（锁屏、切后台回来等）：复用原来的虚拟屏，只把新 Surface 接上去。
   // 以前这里会再创建一块新虚拟屏，游戏却还在旧的上面跑，表现出来就是画面/滤镜突然没了。
   if (displayId >= 0) {
    svc.setSurface(s)
    runOnUiThread { applyUserSettings() }
    AppLog.i("Display", "GL 上下文重建：复用 displayId=$displayId 并重新接上输出，未重复创建虚拟屏")
    return@thread
   }
   waitForMaxRefreshRate()
 AppLog.i("Display", "真屏刷新率 ${display?.refreshRate}Hz，开始创建虚拟屏")

   // 陀螺仪修复模式：竖屏创建虚拟屏，让游戏按 90° 补偿传感器
   val dispW = if (gyroFix) vdH else vdW
   val dispH = if (gyroFix) vdW else vdH
   val first = !launched
   svc.configure(gyroFix)
   // 先给虚拟屏的输入面声明帧率，SurfaceFlinger 才会按高刷调度合成
   frameRateHint(s, targetRefreshHz())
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }

 /** 等真屏把刷新率抬到目标值（我们已经声明过帧率，通常几百毫秒内到位） */
 private fun waitForMaxRefreshRate() {
val want = targetRefreshHz()
val t0 = System.currentTimeMillis()
while (System.currentTimeMillis() - t0 < 1500 && (display?.refreshRate ?: 0f) < want - 1f) {
 Thread.sleep(80)
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val got = display?.refreshRate ?: 0f
if (got < want - 1f) {
 AppLog.w("Display", "真屏仍在 ${got}Hz（目标 ${want}Hz），系统没放开高刷；虚拟屏仍按目标创建")
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
 }

 // ---------------- 触摸转发 ----------------

 private val touchPropsPool = Array(10) { MotionEvent.PointerProperties() }
 private val touchCoordsPool = Array(10) { MotionEvent.PointerCoords() }

 /** 触摸注入走独立线程：每个事件一次 Binder 调用，放主线程会拖慢输入响应 */
 private val touchThread by lazy {
  android.os.HandlerThread("touch-inject").apply { start() }
 }
 private val touchHandler by lazy { Handler(touchThread.looper) }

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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
val out = MotionEvent.obtain(
 ev.downTime, ev.eventTime, ev.action, n, touchPropsPool, touchCoordsPool,
 ev.metaState, ev.buttonState, 1f, 1f, ev.deviceId, ev.edgeFlags,
 InputDevice.SOURCE_TOUCHSCREEN, ev.flags
)
 touchHandler.post {
   try {
    val t0 = android.os.SystemClock.elapsedRealtimeNanos()
    svc.injectTouch(id, out)
    val dt = (android.os.SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
    // 只在异常慢时记录，避免高频 ACTION_MOVE 刷爆日志
    if (dt > 33.0) {
     AppLog.w("Touch", "注入耗时 ${dt}ms（>33ms，可能有卡顿感）")
    }
   } catch (_: Throwable) {} finally {
    out.recycle()
   }
  }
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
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
 // 只在 1/3（两个横屏方向）时才改渲染旋转：旋转过程中系统会短暂报 0/2，
 // 如果照着 0/2 去转，画面会先转 90° 再转回来，看起来就像「转了一圈」
 val rot = d.rotation
 if (rot == 1 || rot == 3) {
  renderer?.setRotation(rot)
  glView?.requestRender()
 }
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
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
// 防抖：传感器和 DisplayListener 会先后报同一个方向，太快连发会让画面「转一圈」
val now = android.os.SystemClock.elapsedRealtime()
if (now - lastVdAppliedAt < 600) return
lastVdAppliedAt = now
lastVdRot = rot
thread { try { s.setDisplayRotation(id, rot) } catch (_: Throwable) {} }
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
     lastSensorRotAt = android.os.SystemClock.elapsedRealtime()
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
    private fun openPanelBackgroundPicker() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(intent, REQUEST_PANEL_BACKGROUND)
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "无法打开图片选择器：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PANEL_BACKGROUND || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        try {
            val granted = data.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (granted != 0) contentResolver.takePersistableUriPermission(uri, granted)
            settings.panelBackgroundUri = uri.toString()
            settings.savePanel()
            android.widget.Toast.makeText(this, "悬浮面板背景已更新", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            android.widget.Toast.makeText(this, "读取背景图片失败：${t.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
