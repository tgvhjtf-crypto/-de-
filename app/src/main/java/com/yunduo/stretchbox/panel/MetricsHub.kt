package com.yunduo.stretchbox.panel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog
import kotlin.math.abs

/**
 * 每秒采样一次的指标中心，仅面板可见时运行，保留最近 150 个采样点。
 * 读不到的指标保持为空，界面显示「--」，不编数字。
 */
class MetricsHub(
    context: Context,
    val directMode: Boolean,
    private val fps: () -> Float,
    private val low1: () -> Float,
    private val frameMs: () -> Float,
    private val screenHz: () -> Float,
) {
    private val ctx = context.applicationContext

    @Volatile var detailed = true
    private val memory = ActivityManager.MemoryInfo()
    val memoryS = Series()
    val frameS = Series()
    val fpsS = Series()
    val low1S = Series()
    val batS = Series()
    val cpuTempS = Series()
    val gpuTempS = Series()
    val cpuS = Series()
    val gpuS = Series()
    val powerS = Series()

    var screenRefresh by mutableFloatStateOf(0f)
        private set

    @Volatile private var thread: Thread? = null

    private var previousWorker: Thread? = null
    private var lastTotal = 0L
    private var lastIdle = 0L
    private var gpuPath: String? = null
    private var gpuProbed = false
    private var cpuZones: List<String> = emptyList()
    private var gpuZones: List<String> = emptyList()
    private var zonesProbed = false

    fun start() {
        if (thread != null) return
        thread = Thread({
            while (thread === Thread.currentThread()) {
                try { sample() } catch (_: Throwable) {}
                try { Thread.sleep(1000) } catch (_: InterruptedException) { break }
            }
        }, "MetricsHub").apply { isDaemon = true }
        thread?.start()
    }

    fun stop() {
        val previous = thread
        thread = null
        previous?.interrupt()
    }

    @Synchronized private fun sample() {
        if (thread !== Thread.currentThread()) return
        if (previousWorker !== thread) {
            previousWorker = thread
            lastTotal = 0L
        }
        screenRefresh = screenHz()
        if (!directMode) {
            val f = fps()
            if (f > 0f) {
                fpsS.add(f)
                frameMs().takeIf { it > 0f }?.let { frameS.add(it) }
                val l = low1()
                if (l > 0f) low1S.add(l)
            }
        }

        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        if (temp > 0f) batS.add(temp)
        if (!detailed || thread !== Thread.currentThread()) {
            lastTotal = 0L
            return
        }
        ctx.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        if (memory.totalMem > 0) memoryS.add((1f - memory.availMem.toFloat() / memory.totalMem) * 100f)
        try {
            val vRaw = (bat?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0).toDouble()
            val volt = if (vRaw > 100) vRaw / 1000.0 else vRaw
            val currentUa = ctx.getSystemService(BatteryManager::class.java)
                .getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if (currentUa != Long.MIN_VALUE && currentUa != 0L && volt > 0) {
                powerS.add((abs(currentUa) * volt / 1_000_000.0).toFloat())
            }
        } catch (_: Throwable) {}

        val svc = ServiceClient.service ?: return

        try {
            val txt = svc.readFile("/proc/stat")
            val line = txt.lineSequence().firstOrNull { it.startsWith("cpu ") }
            if (line != null) {
                val p = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                if (p.size >= 5) {
                    val idle = p[3] + p[4]
                    val total = p.sum()
                    val dT = total - lastTotal
                    val dI = idle - lastIdle
                    val first = lastTotal == 0L
                    lastTotal = total; lastIdle = idle
                    if (!first && dT > 0) cpuS.add(((dT - dI) * 100f / dT).coerceIn(0f, 100f))
                }
            }
        } catch (_: Throwable) {}

        try { gpuUsage(svc)?.let { gpuS.add(it.toFloat()) } } catch (_: Throwable) {}

        try {
            if (!zonesProbed) probeZones(svc)
            maxTemp(svc, cpuZones)?.let { cpuTempS.add(it) }
            maxTemp(svc, gpuZones)?.let { gpuTempS.add(it) }
        } catch (_: Throwable) {}
    }

    private fun gpuUsage(svc: com.yunduo.stretchbox.IStretchService): Int? {
        if (gpuProbed && gpuPath == null) return null
        for (path in gpuPath?.let { listOf(it) } ?: GPU_PATHS) {
            val v = parseGpu(path, svc.readFile(path))
            if (v != null) { gpuPath = path; gpuProbed = true; return v }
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

    private fun probeZones(svc: com.yunduo.stretchbox.IStretchService) {
        val cpu = ArrayList<String>()
        val gpu = ArrayList<String>()
        for (i in 0..89) {
            if (!detailed || thread !== Thread.currentThread()) return
            val type = svc.readFile("/sys/class/thermal/thermal_zone$i/type").trim().lowercase()
            if (type.isEmpty()) continue
            val path = "/sys/class/thermal/thermal_zone$i/temp"
            when {
                type.contains("gpu") -> if (gpu.size < 6) gpu.add(path)
                type.contains("cpu") -> if (cpu.size < 8) cpu.add(path)
            }
        }
        zonesProbed = true
        cpuZones = cpu
        gpuZones = gpu
        AppLog.i("Panel", "温度区探测：CPU ${cpu.size} 个，GPU ${gpu.size} 个")
    }

    private fun maxTemp(svc: com.yunduo.stretchbox.IStretchService, paths: List<String>): Float? {
        var best: Float? = null
        for (p in paths) {
            if (!detailed || thread !== Thread.currentThread()) return null
            val raw = svc.readFile(p).trim().toFloatOrNull() ?: continue
            val c = if (raw > 1000f) raw / 1000f else raw
            if (c in 10f..130f && (best == null || c > best)) best = c
        }
        return best
    }

    private companion object {
        val GPU_PATHS = listOf(
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
            "/sys/class/kgsl/kgsl-3d0/gpubusy",
            "/sys/class/misc/mali0/device/utilisation",
            "/sys/kernel/gpu/gpu_busy",
            "/sys/kernel/ged/hal/gpu_utilization",
        )
    }
}
