package com.yunduo.stretchbox.util

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import com.yunduo.stretchbox.shizuku.ServiceClient
import rikka.shizuku.Shizuku
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Brand { XIAOMI, OPLUS, VIVO, HONOR, OTHER }

/**
* 系统级刷新率 / 插帧(MEMC) 控制，按品牌适配。
* 执行命令优先用 Shizuku，没有就用 Root（需用户已同意 Root 声明）。
* 所有方法都会阻塞，请在子线程调用（currentHz / availableOptions 例外，很快）。
*/
object RefreshRateController {

 /** 想提供的档位；实际是否出现取决于屏幕硬件是否支持 */
 val WANTED_HZ = listOf(120, 144, 165, 185)

 // ================= 执行命令 =================

 private fun shizukuReady(): Boolean = try {
  Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
 } catch (_: Throwable) { false }

 fun isReady(): Boolean = ServiceClient.service != null || shizukuReady() || ServiceClient.checkRoot()

 private fun sh(cmd: String): String {
  ServiceClient.service?.let { s ->
   try { return s.exec(cmd).trim() } catch (t: Throwable) { AppLog.e("Refresh", "服务执行失败：$cmd", t) }
  }
  if (shizukuReady()) {
   return try {
    // Shizuku 的 newProcess 是私有方法，用反射调用
    val m = Shizuku::class.java.getDeclaredMethod(
     "newProcess",
     Array<String>::class.java, Array<String>::class.java, String::class.java
    ).apply { isAccessible = true }
    val p = m.invoke(null, arrayOf("sh", "-c", "$cmd 2>&1"), null, null) as Process
    val out = p.inputStream.bufferedReader().readText()
    p.waitFor()
    out.trim()
   } catch (t: Throwable) {
    AppLog.e("Refresh", "Shizuku 执行失败：$cmd", t)
    ""
   }
  }
  if (ServiceClient.checkRoot()) return RootShell.run(cmd).second
  return ""
 }

 /** getprop 不需要特权 */
 private fun prop(key: String): String = try {
  Runtime.getRuntime().exec(arrayOf("getprop", key)).inputStream.bufferedReader().readText().trim()
 } catch (_: Throwable) { "" }

 fun postToast(ctx: Context, msg: String) {
  Handler(Looper.getMainLooper()).post {
   Toast.makeText(ctx.applicationContext, msg, Toast.LENGTH_LONG).show()
  }
 }

 // ================= 品牌识别 =================

 fun detectBrand(): Brand {
  if (prop("ro.mi.os.version.name").isNotEmpty() ||
   prop("ro.miui.ui.version.name").isNotEmpty()) return Brand.XIAOMI
  if (prop("ro.build.version.oplusrom").isNotEmpty()) return Brand.OPLUS
  if (prop("ro.vivo.os.name").isNotEmpty()) return Brand.VIVO
  if (prop("ro.build.version.magic").isNotEmpty()) return Brand.HONOR
  val m = Build.MANUFACTURER.lowercase()
  return when {
   m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> Brand.XIAOMI
   m.contains("oppo") || m.contains("oneplus") || m.contains("realme") -> Brand.OPLUS
   m.contains("vivo") || m.contains("iqoo") -> Brand.VIVO
   m.contains("honor") -> Brand.HONOR
   else -> Brand.OTHER
  }
 }

 // ================= 刷新率：查询 =================

 private fun display(ctx: Context): Display? =
  ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

 fun currentHz(ctx: Context): Int = display(ctx)?.refreshRate?.roundToInt() ?: 0

 /** 只返回屏幕硬件真正支持的档位 */
 fun availableOptions(ctx: Context): List<Int> {
  val hw = display(ctx)?.supportedModes?.map { it.refreshRate.roundToInt() }?.distinct() ?: emptyList()
  return WANTED_HZ.filter { want -> hw.any { abs(it - want) <= 1 } }
 }

 // ================= 刷新率：设置 / 还原 =================

 fun setRefreshRate(ctx: Context, hz: Int): Boolean {
  if (!isReady()) return false
  val d = display(ctx) ?: return false
  val cur = d.mode
  val target = d.supportedModes
   .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
   .minByOrNull { abs(it.refreshRate - hz) } ?: return false
  if (abs(target.refreshRate - hz) > 1f) return false

  val rate = target.refreshRate
  // A) 标准方式（Android 13+）：指定首选显示模式
  sh("cmd display set-user-preferred-display-mode ${target.physicalWidth} ${target.physicalHeight} $rate")
  // B) 通用：把最低/最高刷新率都锁成目标值，防止系统自动降频
  sh("settings put system min_refresh_rate $rate")
  sh("settings put system peak_refresh_rate $rate")
  // C) 小米系有自己的键，值是 Hz 整数
  if (detectBrand() == Brand.XIAOMI) {
   findNamespace("miui_refresh_rate")?.let { ns -> sh("settings put $ns miui_refresh_rate $hz") }
  }
  // OPPO 系的 oplus_customize_screen_refresh_rate 是档位编号不是 Hz，这里不盲写
  AppLog.i("Refresh", "系统刷新率设为 ${hz}Hz（实际模式 ${rate}Hz）")
  return true
 }

 fun restoreDefault() {
  if (!isReady()) return
  sh("cmd display clear-user-preferred-display-mode")
  sh("settings delete system min_refresh_rate")
  sh("settings delete system peak_refresh_rate")
  AppLog.i("Refresh", "已恢复系统默认刷新率")
 }

 // ================= 插帧 (MEMC)：按品牌 =================

 /** 各品牌可能用到的候选键；不同机型/系统版本不一定都存在，所以只写探测到的 */
 private val MEMC_KEYS: Map<Brand, List<String>> = mapOf(
  Brand.XIAOMI to listOf(
   "miui_memc", "memc_enable", "display_memc",
   "miui_motion_smooth", "motion_smooth", "motion_smoothing"
  ),
  Brand.OPLUS to listOf(
   "oplus_memc", "oplus_motion_smooth",
   "gamecube_frame_interpolation", "global_frame_interpolation",
   "memc_switch", "memc_main_switch_setting"
  ),
  Brand.VIVO to listOf(
   "memc_enable", "memc_switch", "memc_mode", "game_memc",
   "motion_smooth", "motion_smoothing"
  ),
  Brand.HONOR to listOf(
   "memc_enable", "memc_switch", "memc_mode",
   "motion_smooth", "motion_smoothing"
  ),
  Brand.OTHER to listOf("memc_enable", "memc_switch", "motion_smooth"),
 )

 private val NAMESPACES = listOf("system", "secure", "global")

 /** 列出三个命名空间里所有键：键 -> 命名空间 */
 private fun existingKeys(): Map<String, String> {
  val map = HashMap<String, String>()
  for (ns in NAMESPACES) {
   sh("settings list $ns").lineSequence().forEach { line ->
    val k = line.substringBefore('=', "").trim()
    if (k.isNotEmpty() && !map.containsKey(k)) map[k] = ns
   }
  }
  return map
 }

 private fun findNamespace(key: String): String? {
  for (ns in NAMESPACES) {
   val v = sh("settings get $ns $key").trim()
   if (v.isNotEmpty() && v != "null") return ns
  }
  return null
 }

 /** 本机探测到的插帧键（键 -> 命名空间） */
 fun detectMemcKeys(): Map<String, String> {
  if (!isReady()) return emptyMap()
  val all = existingKeys()
  return MEMC_KEYS[detectBrand()].orEmpty().filter { all.containsKey(it) }.associateWith { all.getValue(it) }
 }

 /**
 * 开/关插帧，返回实际写入的键数；0 = 本机没探测到插帧开关。
 * 个别键的值可能不是 0/1 而是模式编号：如果开了没效果，
 * 先手动开启插帧，再用 settings get <命名空间> <键> 看原始值，改这里的 value。
 */
 fun setMemc(enabled: Boolean): Int {
  val found = detectMemcKeys()
  val value = if (enabled) 1 else 0
  found.forEach { (key, ns) -> sh("settings put $ns $key $value") }
  AppLog.i("Refresh", "插帧 ${if (enabled) "开启" else "关闭"}：写入 ${found.size} 个键 ${found.keys}")
  return found.size
 }
}
