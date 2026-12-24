package com.yunduo.stretchbox.ui.screens

import com.yunduo.stretchbox.i18n.messageForUi
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.Display
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.barInset
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.RatioControl
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.TileGrid
import com.yunduo.stretchbox.ui.components.LineChart
import com.yunduo.stretchbox.ui.components.ToolTile
import com.yunduo.stretchbox.util.DiagReport
import com.yunduo.stretchbox.util.FpsRecorder
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope

private class LiveState(
 val battery: List<Pair<String, String>> = emptyList(),
 val cpu: List<Pair<String, String>> = emptyList(),
 val thermal: List<Pair<String, String>> = emptyList(),
 val needService: Boolean = false,
)

/** 采样器：电池用系统接口；CPU / GPU / 温度通过 Shizuku(shell) 读 /proc、/sys */
private class Sampler(private val ctx: Context) {
 private var lastTotal = 0L
 private var lastIdle = 0L
 private var gpuPath: String? = null
 private var zones: List<Pair<String, String>>? = null

 fun sample(): LiveState {
  val battery = battery()
  val svc = ServiceClient.service ?: return LiveState(battery = battery, needService = true)
  val read: (String) -> String = { p -> try { svc.readFile(p) } catch (_: Throwable) { "" } }

  val cpu = ArrayList<Pair<String, String>>()
  cpuUsage(read)?.let { cpu.add("CPU 占用" to "$it%") }
  gpuUsage(read)?.let { cpu.add("GPU 占用" to "$it%") }
  read("/sys/class/kgsl/kgsl-3d0/gpuclk").trim().toLongOrNull()?.let { cpu.add("GPU 频率" to "${it / 1000000} MHz") }
  val n = Runtime.getRuntime().availableProcessors()
  val freqs = (0 until n).map { i ->
   read("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq").trim().toLongOrNull()?.let { "${it / 1000}" } ?: "-"
  }
  cpu.add("核心频率 (MHz)" to freqs.joinToString("  "))

  val z = zones ?: scanZones(read).also { if (it.isNotEmpty()) zones = it }
  val thermal = z.mapNotNull { (type, path) ->
   read(path).trim().toLongOrNull()?.let { type to tempText(it) }
  }
  return LiveState(battery, cpu, thermal)
 }

 private fun battery(): List<Pair<String, String>> {
  val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return emptyList()
  val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
  val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
  val status = when (b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
   BatteryManager.BATTERY_STATUS_CHARGING -> "充电中"
   BatteryManager.BATTERY_STATUS_FULL -> "已充满"
   BatteryManager.BATTERY_STATUS_DISCHARGING -> "放电中"
   BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "未充电"
   else -> "未知"
  }
  val plugged = when (b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
   BatteryManager.BATTERY_PLUGGED_AC -> "交流"
   BatteryManager.BATTERY_PLUGGED_USB -> "USB"
   BatteryManager.BATTERY_PLUGGED_WIRELESS -> "无线"
   else -> "未接入"
  }
  val health = when (b.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
   BatteryManager.BATTERY_HEALTH_GOOD -> "良好"
   BatteryManager.BATTERY_HEALTH_OVERHEAT -> "过热"
   BatteryManager.BATTERY_HEALTH_DEAD -> "损坏"
   BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "过压"
   BatteryManager.BATTERY_HEALTH_COLD -> "过冷"
   else -> "未知"
  }
  val vRaw = b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0).toDouble()
  val volt = if (vRaw > 100) vRaw / 1000.0 else vRaw
  val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
  var cur = ctx.getSystemService(BatteryManager::class.java)
   .getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toDouble()
  if (abs(cur) >= 20000) cur /= 1000.0
  val watt = if (cur == 0.0 || volt == 0.0) null else abs(cur) / 1000.0 * volt
  return listOf(
   "电量" to "${level * 100 / scale}% (${com.yunduo.stretchbox.i18n.AppLanguage.text(status)})",
   "电源" to plugged,
   "电压" to "%.2f V".format(volt),
   "电流" to if (cur == 0.0) "--" else "%.0f mA".format(abs(cur)),
   "功率" to (watt?.let { "%.2f W".format(it) } ?: "--"),
   "温度" to "%.1f ℃".format(temp),
   "健康" to health,
  )
 }

 private fun cpuUsage(read: (String) -> String): Int? {
  val line = read("/proc/stat").lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return null
  val p = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
  if (p.size < 5) return null
  val idle = p[3] + p[4]
  val total = p.sum()
  val dT = total - lastTotal
  val dI = idle - lastIdle
  val first = lastTotal == 0L
  lastTotal = total
  lastIdle = idle
  if (first || dT <= 0) return null
  return ((dT - dI) * 100 / dT).toInt().coerceIn(0, 100)
 }

 private fun gpuUsage(read: (String) -> String): Int? {
  for (path in gpuPath?.let { listOf(it) } ?: GPU_PATHS) {
   val txt = read(path)
   val nums = Regex("\\d+").findAll(txt).map { it.value.toLong() }.toList()
   if (nums.isEmpty()) continue
   val v = if (path.endsWith("gpubusy") && nums.size >= 2) {
    if (nums[1] <= 0) continue
    nums[0] * 100 / nums[1]
   } else nums[0]
   if (v in 0..100) {
    gpuPath = path
    return v.toInt()
   }
  }
  return null
 }

 private fun scanZones(read: (String) -> String): List<Pair<String, String>> {
  val all = ArrayList<Pair<String, String>>()
  var miss = 0
  for (z in 0 until 100) {
   val type = read("/sys/class/thermal/thermal_zone$z/type").trim()
   if (type.isEmpty()) {
    miss++
    if (miss >= 6) break
    continue
   }
   miss = 0
   all.add(type to "/sys/class/thermal/thermal_zone$z/temp")
  }
  val re = Regex("cpu|gpu|batt|skin|soc|shell|case|pa-therm|xo", RegexOption.IGNORE_CASE)
  val pick = all.filter { re.containsMatchIn(it.first) }
  return (if (pick.isNotEmpty()) pick else all).take(8)
 }

 private fun tempText(raw: Long): String {
  val c = when {
   raw >= 1000 -> raw / 1000.0
   raw >= 200 -> raw / 10.0
   else -> raw.toDouble()
  }
  return "%.1f ℃".format(c)
 }

 companion object {
  private val GPU_PATHS = listOf(
   "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
   "/sys/class/kgsl/kgsl-3d0/gpubusy",
   "/sys/class/misc/mali0/device/utilisation",
   "/sys/kernel/gpu/gpu_busy",
   "/sys/kernel/ged/hal/gpu_utilization",
  )
 }
}

private fun staticInfo(ctx: Context): List<Pair<String, String>> {
 val dm = ctx.getSystemService(DisplayManager::class.java)
 val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
 val m = d?.mode
 val maxHz = d?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 0f
 val am = ctx.getSystemService(ActivityManager::class.java)
 val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
 val gb = 1024.0 * 1024 * 1024
 val st = StatFs(Environment.getDataDirectory().path)
 val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
 return listOf(
  "设备" to "${Build.MANUFACTURER} ${Build.MODEL}",
  "处理器" to messageForUi("%s · %s 核", soc, Runtime.getRuntime().availableProcessors()),
  "Android" to "${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）",
  "系统版本" to Build.DISPLAY,
  "内核" to (System.getProperty("os.version") ?: "-"),
  "架构" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "-"),
  "屏幕" to messageForUi("%s×%s · %sdpi · %sHz（最高 %sHz）", m?.physicalWidth, m?.physicalHeight, ctx.resources.displayMetrics.densityDpi, d?.refreshRate?.toInt(), maxHz.toInt()),
  "内存" to messageForUi("%.1f / %.1f GB 可用", mi.availMem / gb, mi.totalMem / gb),
  "存储" to messageForUi("%.1f / %.1f GB 可用", st.availableBytes / gb, st.totalBytes / gb),
 )
}

private fun openSystem(ctx: Context, intent: Intent) {
 try {
  ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
 } catch (_: Throwable) {
  Toast.makeText(ctx, "无法打开该系统页面", Toast.LENGTH_SHORT).show()
 }
}

@Composable
private fun InfoRow(label: String, value: String) {
 androidx.compose.foundation.layout.Column(
  Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
 ) {
  Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
  Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
 }
}

@Composable
private fun InfoRowOld(label: String, value: String) {
 Row(
  modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp),
  verticalAlignment = Alignment.Top,
 ) {
  Text(
   label,
   style = MaterialTheme.typography.bodyMedium,
   color = MaterialTheme.colorScheme.onSurfaceVariant,
   modifier = Modifier.weight(0.35f),
  )
  Text(
   value,
   style = MaterialTheme.typography.bodyMedium,
   textAlign = TextAlign.End,
   modifier = Modifier.weight(0.65f),
  )
 }
}

/** “概览”页：设备信息、电池与功耗、CPU/GPU、温度、帧率记录、工具箱 */
@Composable
fun OverviewScreen(
 settings: Settings,
 onCopy: (String) -> Unit,
 modifier: Modifier = Modifier,
) {
 val ctx = LocalContext.current
 val info = remember { staticInfo(ctx) }
 val sampler = remember { Sampler(ctx) }
 var live by remember { mutableStateOf(LiveState()) }
 var lastFps by remember { mutableStateOf(FpsRecorder.last(ctx)) }
 var lastSeries by remember { mutableStateOf(FpsRecorder.series(ctx)) }

 val lifecycle = LocalLifecycleOwner.current.lifecycle
 LaunchedEffect(lifecycle, sampler) {
  lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
   lastFps = FpsRecorder.last(ctx)
   lastSeries = FpsRecorder.series(ctx)
   while (true) {
    live = withContext(Dispatchers.IO) { sampler.sample() }
    delay(1500)
   }
  }
 }

 Box(modifier) {
  AdaptiveColumn(
   modifier = Modifier
    .fillMaxSize()
    .verticalScroll(rememberScrollState()).barInset()
    .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
   AppCard {
    SectionTitle("设备信息")
    info.forEach { InfoRow(it.first, it.second) }
    Spacer(Modifier.height(8.dp))
   }
   AppCard {
    SectionTitle("电池与功耗")
    if (live.battery.isEmpty()) HintText("读取中…")
    live.battery.forEach { InfoRow(it.first, it.second) }
    Spacer(Modifier.height(8.dp))
   }
   AppCard {
    SectionTitle("CPU / GPU")
    if (live.needService) {
     HintText("需要先连接 Shizuku 或 Root（首页状态卡显示“工作中”）才能读取 CPU / GPU 数据")
    } else {
     if (live.cpu.isEmpty()) HintText("读取中…")
     live.cpu.forEach { InfoRow(it.first, it.second) }
     HintText("GPU 占用依赖厂商节点，部分机型读不到会不显示")
    }
    Spacer(Modifier.height(8.dp))
   }
   if (live.thermal.isNotEmpty()) {
    AppCard {
     SectionTitle("温度")
     live.thermal.forEach { InfoRow(it.first, it.second) }
     Spacer(Modifier.height(8.dp))
    }
   }
   AppCard {
    SectionTitle("游戏诊断（上一次虚拟屏会话）")
    Text(
     lastFps ?: "还没有记录。进入游戏运行一段时间后退出，这里会显示平均、最低、最高帧率和稳定度。",
     style = MaterialTheme.typography.bodyMedium,
     modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
    Spacer(Modifier.height(8.dp))
   }
   AppCard {
    SectionTitle("帧率与温度曲线（上一次游戏）")
    val series = lastSeries
    if (series == null) {
     HintText("还没有数据。进入游戏运行一段时间后退出，这里会显示曲线。")
    } else {
     LineChart("帧率 (FPS)", series.first, MaterialTheme.colorScheme.primary)
     if (series.second.size >= 2) {
      LineChart("电池温度 (℃)", series.second, MaterialTheme.colorScheme.error)
     }
    }
    Spacer(Modifier.height(8.dp))
   }
  }
 }
}

/** “工具箱”页：按用途分 4 组，不再是 12 个按钮堆在一起 */
@Composable
fun ToolboxScreen(
 settings: Settings,
 onCopy: (String) -> Unit,
 modifier: Modifier = Modifier,
) {
 val ctx = LocalContext.current
 val scope = rememberCoroutineScope()
 var showColorTest by remember { mutableStateOf(false) }

 val diag = listOf(
  ToolTile("🧭", "自检向导") { settings.showSetup = true },
  ToolTile("📝", "查看日志") { settings.showLogDialog = true },
  ToolTile("📤", "分享诊断包") { DiagReport.share(ctx, settings) },
  ToolTile("📋", "复制设备信息") {
   scope.launch {
    val text = withContext(Dispatchers.IO) {
     val live = Sampler(ctx).sample()
     (staticInfo(ctx) + live.battery + live.cpu + live.thermal)
      .joinToString("\n") { "${it.first}：${it.second}" }
    }
    onCopy(text)
   }
  },
 )
 val screen = listOf(
  ToolTile("🖥", "屏幕测试") { showColorTest = true },
  ToolTile("↩", "恢复系统比例") { RatioControl.restore(ctx) },
  ToolTile("📱", "显示设置") { openSystem(ctx, Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)) },
 )
 val background = listOf(
  ToolTile("🔋", "电池优化") { openSystem(ctx, Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
  ToolTile("🔔", "通知设置") {
   openSystem(ctx, Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
  },
  ToolTile("ℹ", "应用详情") {
   openSystem(ctx, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
  },
 )
 val system = listOf(
  ToolTile("🛠", "开发者选项") { openSystem(ctx, Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) },
  ToolTile("📦", "关于手机") { openSystem(ctx, Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)) },
 )

 Box(modifier) {
  AdaptiveColumn(
   modifier = Modifier
    .fillMaxSize()
    .verticalScroll(rememberScrollState()).barInset()
    .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
   AppCard {
    SectionTitle("诊断与反馈")
    TileGrid(diag)
    Spacer(Modifier.height(12.dp))
   }
   AppCard {
    SectionTitle("画面与显示")
    TileGrid(screen)
    Spacer(Modifier.height(12.dp))
   }
   AppCard {
    SectionTitle("后台与权限")
    TileGrid(background)
    Spacer(Modifier.height(12.dp))
   }
   AppCard {
    SectionTitle("系统")
    TileGrid(system)
    Spacer(Modifier.height(12.dp))
   }
  }
  if (showColorTest) ColorTestDialog { showColorTest = false }
 }
}

/** 全屏纯色 / 渐变测试：检查坏点、色偏、拖影；点击切换，最后一页再点退出 */
@Composable
private fun ColorTestDialog(onClose: () -> Unit) {
 var i by remember { mutableStateOf(0) }
 val colors = listOf(Color.Black, Color.White, Color.Red, Color.Green, Color.Blue, Color.Gray)
 val total = colors.size + 1
 androidx.compose.ui.window.Dialog(
  onDismissRequest = onClose,
  properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
 ) {
  val bg = if (i < colors.size) Modifier.background(colors[i])
  else Modifier.background(Brush.horizontalGradient(listOf(Color.Black, Color.White)))
  Box(
   modifier = Modifier
    .fillMaxSize()
    .then(bg)
    .clickable { if (i >= colors.size) onClose() else i++ },
   contentAlignment = Alignment.BottomCenter,
  ) {
   Text(
    messageForUi("点击切换 %s/%s，最后一页再点退出", i + 1, total),
    color = if (i == 1) Color.Black else Color.White,
    modifier = Modifier.padding(24.dp),
   )
  }
 }
}
