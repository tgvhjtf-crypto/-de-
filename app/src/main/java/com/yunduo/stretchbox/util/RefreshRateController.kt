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
import com.yunduo.stretchbox.data.DisplayPolicy
import kotlin.math.roundToInt

enum class Brand { XIAOMI, OPLUS, VIVO, HONOR, OTHER }

/**
* 系统级刷新率 控制，按品牌适配。
* 执行命令优先用 Shizuku，没有就用 Root（需用户已同意 Root 声明）。
* 所有方法都会阻塞，请在子线程调用（currentHz / availableOptions 例外，很快）。
*/
object RefreshRateController {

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
    if (p.waitFor() == 0) out.trim() else "ERR: $out"
   } catch (t: Throwable) {
    AppLog.e("Refresh", "Shizuku 执行失败：$cmd", t)
    "ERR: $t"
   }
  }
  if (ServiceClient.checkRoot()) {
   val (code, out) = RootShell.run(cmd)
   return if (code == 0) out else "ERR: $out"
  }
  return "ERR: unavailable"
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

 // App-specific frame-rate overrides can differ from the active panel mode.
 fun currentHz(ctx: Context): Int = display(ctx)?.mode?.refreshRate?.roundToInt() ?: 0

 fun availableOptions(ctx: Context): List<Int> =
  DisplayPolicy.highRates(DisplayPolicy.available(display(ctx)).map { it.refreshRate })

 @Synchronized
 fun setRefreshRate(ctx: Context, hz: Int): Boolean {
  if (!isReady()) return false
  val target = DisplayPolicy.available(display(ctx)).firstOrNull {
   it.refreshRate.roundToInt() == hz
  } ?: return false

  val rate = target.refreshRate
  // A) 标准方式（Android 13+）：指定首选显示模式
  val preferred = sh("cmd display set-user-preferred-display-mode ${target.physicalWidth} ${target.physicalHeight} $rate 0")
  // B) 通用：把最低/最高刷新率都锁成目标值，防止系统自动降频
  val peak = sh("settings put system peak_refresh_rate $rate")
  val minimum = sh("settings put system min_refresh_rate $rate")
  if (listOf(preferred, peak, minimum).all { DisplayPolicy.launchFailed(it) || it.contains("unknown command", true) }) {
   AppLog.w("Refresh", "系统拒绝刷新率请求 $hz Hz")
   return false
  }
  // C) 小米系有自己的键，值是 Hz 整数
  if (detectBrand() == Brand.XIAOMI) {
   findNamespace("miui_refresh_rate")?.let { ns -> sh("settings put $ns miui_refresh_rate $hz") }
  }
  // OPPO 系的 oplus_customize_screen_refresh_rate 是档位编号不是 Hz，这里不盲写
  AppLog.i("Refresh", "请求系统刷新率  ${hz}Hz（实际模式 ${rate}Hz）")
  return true
 }

 @Synchronized
 fun restoreDefault() {
  if (!isReady()) return
  sh("cmd display clear-user-preferred-display-mode 0")
  sh("settings delete system min_refresh_rate")
  sh("settings delete system peak_refresh_rate")
  AppLog.i("Refresh", "已恢复系统默认刷新率")
 }

 private val NAMESPACES = listOf("system", "secure", "global")

 private fun findNamespace(key: String): String? {
  for (ns in NAMESPACES) {
   val v = sh("settings get $ns $key").trim()
   if (v.toFloatOrNull() != null) return ns
  }
  return null
 }
}
