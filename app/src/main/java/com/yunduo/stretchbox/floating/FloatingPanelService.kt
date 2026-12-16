package com.yunduo.stretchbox.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import com.yunduo.stretchbox.shizuku.ServiceClient
import kotlin.math.abs

/**
 * FluidHover 悬浮面板服务
 *
 * 功能：
 *  - 陀螺仪视差：悬浮窗随平板倾斜产生 3D 视差位移/缩放/倾斜
 *  - 性能监控：实时 FPS / 温度 / CPU / GPU 曲线
 *  - 液态玻璃：半透明磨砂背景
 *  - 三击音量键唤出/隐藏
 */
class FloatingPanelService : Service(), SensorEventListener {

    companion object {
        const val ACTION_SHOW = "com.yunduo.stretchbox.floating.SHOW"
        const val ACTION_HIDE = "com.yunduo.stretchbox.floating.HIDE"
        const val ACTION_TOGGLE = "com.yunduo.stretchbox.floating.TOGGLE"
        const val EXTRA_LIQUID_GLASS = "liquid_glass"

        @Volatile
        var isRunning = false
            private set

        fun start(ctx: Context) {
            val intent = Intent(ctx, FloatingPanelService::class.java).apply {
                action = ACTION_SHOW
            }
            ctx.startForegroundService(intent)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, FloatingPanelService::class.java))
        }

        // 内部常量
        private const val CHANNEL_ID = "floating_panel"
        private const val NOTIF_ID = 7002

        private val GPU_PATHS = listOf(
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
            "/sys/class/kgsl/kgsl-3d0/gpubusy",
            "/sys/class/misc/mali0/device/utilisation",
            "/sys/kernel/gpu/gpu_busy",
            "/sys/kernel/ged/hal/gpu_utilization",
        )
    }

    // ── 窗口管理 ──
    private lateinit var wm: WindowManager
    private var panelView: ComposeView? = null
    private var isShowing = false

    // ── 传感器 ──
    private lateinit var sensorManager: SensorManager
    private var gyroSensor: Sensor? = null

    // ── 陀螺仪滤波后数据 ──
    @Volatile private var smoothPitch = 0f
    @Volatile private var smoothRoll = 0f
    private var lastSensorTs = 0L
    private val filterAlpha = 0.12f
    private val parallaxFactor = 280f
    private val maxOffset = 60f

    // ── 性能监控 ──
    private var monitorThread: HandlerThread? = null
    private var monitorHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var curFps = 0
    @Volatile private var curTemp = 0f
    @Volatile private var curCpu = -1
    @Volatile private var curGpu = -1

    val fpsHistory = ArrayDeque<Int>(60)
    val tempHistory = ArrayDeque<Float>(60)
    val cpuHistory = ArrayDeque<Int>(60)
    val gpuHistory = ArrayDeque<Int>(60)

    private var lastCpuTotal = 0L
    private var lastCpuIdle = 0L
    private var gpuPath: String? = null
    private var gpuProbed = false

    @Volatile var liquidGlassEnabled = true
        private set

    var onDataUpdated: (() -> Unit)? = null

    private lateinit var volumeKeyTrigger: VolumeKeyTrigger

    // ═══════════ 生命周期 ═══════════

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        volumeKeyTrigger = VolumeKeyTrigger(this) {
            togglePanel()
        }

        startForeground(NOTIF_ID, buildNotification())
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> showPanel()
            ACTION_HIDE -> hidePanel()
            ACTION_TOGGLE -> togglePanel()
        }
        intent?.let {
            if (it.hasExtra(EXTRA_LIQUID_GLASS)) {
                liquidGlassEnabled = it.getBooleanExtra(EXTRA_LIQUID_GLASS, true)
                onDataUpdated?.invoke()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        hidePanel()
        stopMonitoring()
        volumeKeyTrigger.destroy()
        sensorManager.unregisterListener(this)
        super.onDestroy()
    }

    // ═══════════ 悬浮窗管理 ═══════════

    private fun showPanel() {
        if (isShowing) return
        if (!Settings.canDrawOverlays(this)) return

        val view = ComposeView(this).apply {
            setContent {
                FloatingPanelContent(
                    service = this@FloatingPanelService,
                    onClose = { hidePanel() }
                )
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 80
        }

        wm.addView(view, params)
        panelView = view
        isShowing = true

        startMonitoring()
        startSensor()
        volumeKeyTrigger.start()
    }

    private fun hidePanel() {
        panelView?.let { wm.removeView(it) }
        panelView = null
        isShowing = false
        stopMonitoring()
        stopSensor()
    }

    private fun togglePanel() {
        if (isShowing) hidePanel() else showPanel()
    }

    // ═══════════ 陀螺仪 ═══════════

    private fun startSensor() {
        gyroSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    private fun stopSensor() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_GYROSCOPE) return

        val now = event.timestamp
        if (lastSensorTs == 0L) {
            lastSensorTs = now
            return
        }
        val dt = (now - lastSensorTs) / 1_000_000_000f
        lastSensorTs = now

        val rawPitch = event.values[0] * dt
        val rawRoll = event.values[1] * dt

        smoothPitch += (rawPitch - smoothPitch) * filterAlpha
        smoothRoll += (rawRoll - smoothRoll) * filterAlpha

        applyParallax()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun applyParallax() {
        val view = panelView ?: return
        val lp = view.layoutParams as? WindowManager.LayoutParams ?: return

        val dx = (-smoothRoll * parallaxFactor).coerceIn(-maxOffset, maxOffset)
        val dy = (smoothPitch * parallaxFactor).coerceIn(-maxOffset, maxOffset)

        val tilt = abs(smoothRoll) + abs(smoothPitch)
        val scale = (1.0f - tilt * 0.3f).coerceIn(0.92f, 1.0f)

        mainHandler.post {
            lp.x = dx.toInt()
            lp.y = 80 + dy.toInt()
            view.scaleX = scale
            view.scaleY = scale
            view.rotationX = (smoothPitch * 4f).coerceIn(-5f, 5f)
            view.rotationY = (smoothRoll * 4f).coerceIn(-5f, 5f)
            try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
        }
    }

    // ═══════════ 性能监控 ═══════════

    private fun startMonitoring() {
        stopMonitoring()
        monitorThread = HandlerThread("FloatingPanelMonitor").also { it.start() }
        monitorHandler = Handler(monitorThread!!.looper)
        monitorHandler?.post(monitorRunnable)
    }

    private fun stopMonitoring() {
        monitorHandler?.removeCallbacks(monitorRunnable)
        monitorThread?.quitSafely()
        monitorThread = null
        monitorHandler = null
    }

    private val monitorRunnable = object : Runnable {
        override fun run() {
            sampleStats()
            monitorHandler?.postDelayed(this, 1000)
        }
    }

    private fun sampleStats() {
        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        curTemp = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

        curCpu = readCpuUsage() ?: -1
        curGpu = readGpuUsage() ?: -1

        val display = wm.defaultDisplay
        curFps = display?.refreshRate?.toInt() ?: 60

        pushHistory(fpsHistory, curFps)
        pushHistory(tempHistory, curTemp)
        pushHistory(cpuHistory, curCpu)
        pushHistory(gpuHistory, curGpu)

        mainHandler.post { onDataUpdated?.invoke() }
    }

    private fun <T> pushHistory(deque: ArrayDeque<T>, value: T) {
        if (deque.size >= 60) deque.removeFirst()
        deque.addLast(value)
    }

    private fun readCpuUsage(): Int? {
        val txt = ServiceClient.service?.readFile("/proc/stat") ?: return null
        val line = txt.lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return null
        val p = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (p.size < 5) return null
        val idle = p[3] + p[4]
        val total = p.sum()
        val dT = total - lastCpuTotal
        val dI = idle - lastCpuIdle
        val first = lastCpuTotal == 0L
        lastCpuTotal = total
        lastCpuIdle = idle
        if (first || dT <= 0) return null
        return ((dT - dI) * 100 / dT).toInt().coerceIn(0, 100)
    }

    private fun readGpuUsage(): Int? {
        val svc = ServiceClient.service ?: return null
        if (gpuProbed && gpuPath == null) return null
        for (path in gpuPath?.let { listOf(it) } ?: GPU_PATHS) {
            val v = parseGpu(path, svc.readFile(path))
            if (v != null) {
                gpuPath = path
                gpuProbed = true
                return v
            }
        }
        gpuProbed = true
        return null
    }

    private fun parseGpu(path: String, txt: String): Int? {
        val nums = Regex("\\d+").findAll(txt).map { it.value.toLong() }.toList()
        if (nums.isEmpty()) return null
        val v = if (path.endsWith("gpubusy") && nums.size >= 2) {
            if (nums[1] <= 0) return null
            nums[0] * 100 / nums[1]
        } else nums[0]
        return if (v in 0..100) v.toInt() else null
    }

    // ═══════════ 通知 ═══════════

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "悬浮窗面板", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )

        val openIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("云朵工具箱 · 悬浮面板")
            .setContentText("三击音量键可唤出/隐藏面板")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
            .build()
    }

    // ═══════════ 公开方法 ═══════════

    fun toggleLiquidGlass() {
        liquidGlassEnabled = !liquidGlassEnabled
        onDataUpdated?.invoke()
    }

    fun getFpsText(): String = "$curFps"
    fun getTempText(): String = "%.1f".format(curTemp)
    fun getCpuText(): String = if (curCpu >= 0) "$curCpu" else "--"
    fun getGpuText(): String = if (curGpu >= 0) "$curGpu" else "--"
}