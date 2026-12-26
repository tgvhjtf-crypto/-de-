package com.yunduo.stretchbox.util

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient

/** 一键诊断包：设备信息 + 当前设置 + 帧率记录 + 最近日志，通过系统分享发出去 */
object DiagReport {

 fun build(ctx: Context, s: Settings): String {
  val sb = StringBuilder()
  val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Throwable) { "?" }
  sb.appendLine("== 云朵工具箱 诊断包 ==")
  sb.appendLine("版本: $ver")
  sb.appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
  sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.DISPLAY}")
  try {
   val d = ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
   sb.appendLine("屏幕: ${d?.mode?.physicalWidth}x${d?.mode?.physicalHeight} ${d?.refreshRate}Hz 最高 ${d?.supportedModes?.maxOfOrNull { it.refreshRate }}Hz dpi=${ctx.resources.displayMetrics.densityDpi}")
  } catch (_: Throwable) {}
  sb.appendLine("服务: 已连接=${ServiceClient.service != null} Root模式=${ServiceClient.rootMode} 已同意Root声明=${s.rootAgreed}")
  sb.appendLine()
  sb.appendLine("-- 当前设置 --")
  sb.appendLine("按游戏保存=${s.perGame} Shizuku 阶段=${ServiceClient.phase}")
  sb.appendLine("虚拟屏=${s.widthText}x${s.heightText} dpi=${s.dpiText} 请求帧率=${s.refreshHz}")
  sb.appendLine("增强分辨率=${s.resScale}× 提升帧率=${s.boostFps} 锐化=${s.sharpness}")
  sb.appendLine("Root直改比例=${s.ratioMode} 预设序号=${s.ratioIdx} 比例=${s.ratioValue()}")
  sb.appendLine("陀螺仪修复=${s.gyroFix} 反转=${s.gyroInvert} 启动前结束进程=${s.forceStop}")
  sb.appendLine("启动方式=${s.launchMode} 原比例=${s.originalRatio} 直通实际可用=${s.effectiveDirect} Root直改实际启用=${s.rootDirect}")
  sb.appendLine("面板空间悬浮=${s.panelTilt} 阻尼=${s.panelDamping} 底栏玻璃=${s.liquidGlass}")
  try {
   val power = ctx.getSystemService(android.os.PowerManager::class.java)
   sb.appendLine("省电模式=${power.isPowerSaveMode} 热状态=${power.currentThermalStatus}")
   val sensors = ctx.getSystemService(android.hardware.SensorManager::class.java)
   for (type in listOf(android.hardware.Sensor.TYPE_GYROSCOPE, android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR)) {
    val sensor = sensors.getDefaultSensor(type)
    sb.appendLine("传感器类型=$type 名称=${sensor?.name ?: "无"} 最小采样间隔=${sensor?.minDelay}us")
   }
  } catch (_: Exception) {}
  sb.appendLine("说明：面板阻尼只控制面板动画；帧率及采样间隔不代表游戏端到端陀螺仪延迟。")
  FpsRecorder.last(ctx)?.let {
   sb.appendLine()
   sb.appendLine("-- 帧率记录（上一次）--")
   sb.appendLine(it.replace(Regex("(?m)^(游戏|Game) .+"), "$1 [隐藏]"))
  }
  sb.appendLine()
  sb.appendLine("-- 最近日志 --")
  sb.append(safeEvents(AppLog.readTail(60000)))
  return sb.toString()
 }

 // Use only timestamps, known stage names and severity. Raw device logs can contain
 // package names, paths, addresses, tokens and content from other processes.
 internal fun safeEvents(raw: String): String {
  val stage = Regex("""^(\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) ([IWE])/(Svc|Display|Launch|RootSvc|Adb|Touch|Render|Mem|Stretch|Stats): """)
  return raw.lineSequence().mapNotNull { line ->
   val m = stage.find(line) ?: return@mapNotNull null
   m.groupValues.drop(1).joinToString(" ")
  }.toList().takeLast(40).joinToString("\n")
 }

 fun share(ctx: Context, s: Settings) {
  val text = build(ctx, s)
  val send = Intent(Intent.ACTION_SEND).apply {
   type = "text/plain"
   putExtra(Intent.EXTRA_SUBJECT, "云朵工具箱 诊断包")
   putExtra(Intent.EXTRA_TEXT, text)
  }
  try {
   ctx.startActivity(Intent.createChooser(send, com.yunduo.stretchbox.i18n.AppLanguage.text("分享诊断包")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (_: Throwable) {
   Toast.makeText(ctx.applicationContext, "无法打开分享面板", Toast.LENGTH_SHORT).show()
  }
 }
}
