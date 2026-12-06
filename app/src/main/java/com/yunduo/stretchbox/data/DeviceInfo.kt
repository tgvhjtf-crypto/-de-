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
) {
 companion object {
@Suppress("DEPRECATION")
fun read(activity: Activity): DeviceInfo {
 val b = activity.windowManager.currentWindowMetrics.bounds
 val model = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) {
  Build.MODEL
 } else {
  "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
 }
 val hz = activity.display?.supportedModes?.maxOfOrNull { it.refreshRate }
  ?: activity.display?.refreshRate
  ?: 60f
 val version = try {
  activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
 } catch (_: Throwable) {
  null
 }
 return DeviceInfo(
  model = model,
  androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
  screenLong = max(b.width(), b.height()),
  screenShort = min(b.width(), b.height()),
  densityDpi = activity.resources.displayMetrics.densityDpi,
  maxRefreshRate = hz,
  appVersion = version ?: "?",
 )
}
 }
}
