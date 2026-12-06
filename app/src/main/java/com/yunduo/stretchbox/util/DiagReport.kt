package com.yunduo.stretchbox.util

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.widget.Toast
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
  sb.appendLine("游戏=${s.pkg} 按游戏保存=${s.perGame}")
  sb.appendLine("虚拟屏=${s.widthText}x${s.heightText} dpi=${s.dpiText} 请求帧率=${s.refreshHz}")
  sb.appendLine("增强分辨率=${s.resScale}× 提升帧率=${s.boostFps} 锐化=${s.sharpness}")
  sb.appendLine("Root直改比例=${s.ratioMode} 预设序号=${s.ratioIdx} 比例=${s.ratioValue()}")
  sb.appendLine("陀螺仪修复=${s.gyroFix} 反转=${s.gyroInvert} 启动前结束进程=${s.forceStop}")
  FpsRecorder.last(ctx)?.let {
   sb.appendLine()
   sb.appendLine("-- 帧率记录（上一次）--")
   sb.appendLine(it)
  }
  sb.appendLine()
  sb.appendLine("-- 最近日志 --")
  sb.append(AppLog.readTail(60000))
  return sb.toString()
 }

 fun share(ctx: Context, s: Settings) {
  val text = build(ctx, s)
  val send = Intent(Intent.ACTION_SEND).apply {
   type = "text/plain"
   putExtra(Intent.EXTRA_SUBJECT, "云朵工具箱 诊断包")
   putExtra(Intent.EXTRA_TEXT, text)
  }
  try {
   ctx.startActivity(Intent.createChooser(send, "分享诊断包").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (_: Throwable) {
   Toast.makeText(ctx.applicationContext, "无法打开分享面板", Toast.LENGTH_SHORT).show()
  }
 }
}
