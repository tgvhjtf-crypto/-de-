package com.yunduo.stretchbox.data

import android.app.Activity
import android.os.Build
import kotlin.math.max
import kotlin.math.min

data class DeviceInfo(
 val model: String,
 val androidVersion: String,
 val screenLong: Int,
 val screenShort: Int,
 val densityDpi: Int,
 val maxRefreshRate: Float,
 val appVersion: String,
 /** 这台设备真实支持的刷新率档位（去重、升序），用于帧率选项动态生成 */
 val refreshRates: List<Int> = emptyList(),
) {
 companion object {
@Suppress("DEPRECATION")
fun read(activity: Activity): DeviceInfo {
 val b = activity.windowManager.maximumWindowMetrics.bounds
 val model = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) {
  Build.MODEL
 } else {
  "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
 }
 val display = try { activity.display } catch (_: UnsupportedOperationException) {
  activity.windowManager.defaultDisplay
 }
 val modes = DisplayPolicy.available(display)
 val hz = modes.maxOfOrNull { it.refreshRate }
  ?: display?.refreshRate
  ?: 60f
 val version = try {
  activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
 } catch (_: Throwable) {
  null
 }
 val rates = modes
  .map { Math.round(it.refreshRate) }
  .filter { it > 0 }
  .distinct()
  .sorted()
 return DeviceInfo(
  model = model,
  androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
  screenLong = max(b.width(), b.height()),
  screenShort = min(b.width(), b.height()),
  densityDpi = activity.resources.displayMetrics.densityDpi,
  maxRefreshRate = hz,
  appVersion = version ?: "?",
  refreshRates = rates.ifEmpty { listOf(Math.round(hz)) },
 )
}
 }
}
