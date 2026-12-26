package com.yunduo.stretchbox.util

import android.content.Context
import java.util.Locale
import com.yunduo.stretchbox.render.FrameHealth
import com.yunduo.stretchbox.TouchDispatcher

/** 帧率记录：游戏容器运行期间每秒采样一次帧率和电池温度，关闭时汇总并保存，在“概览”页查看 */
internal class FpsRecorder {
 private val samples = ArrayList<Int>()
 private val temps = ArrayList<Float>()
 private var peakPssKb = 0L
 var disconnected = false
 @Synchronized fun memory(kb: Long) { peakPssKb = maxOf(peakPssKb, kb) }

 @Synchronized
 fun sample(fps: Int, temp: Float = 0f) {
  if (fps > 0 && samples.size < 20000) {
   samples.add(fps)
   temps.add(temp)
  }
 }

 @Synchronized
 fun finish(ctx: Context, frames: FrameHealth.Report?, touch: TouchDispatcher.Summary?, direct: Boolean, target: Int) {
  val valid = !direct && samples.size >= 3
  val temp = temps.filter { it.isFinite() && it > 0f }
  val avg = if (valid) samples.average() else 0.0
  val low5 = if (valid) samples.sorted().take(maxOf(1, samples.size / 20)).average() else 0.0
  val stability = if (valid) samples.count { it >= avg * .9 } * 100 / samples.size else 0
  fun report(en: Boolean) = buildString {
   if (valid) {
    appendLine((if (en) "Samples %d · Average %.1f FPS" else "采样 %d 次 · 平均 %.1f FPS").format(Locale.US, samples.size, avg))
    appendLine((if (en) "Min / max" else "最低 / 最高") + " ${samples.min()} / ${samples.max()} FPS")
    appendLine((if (en) "Lowest 5%% of samples %.1f · Stability %d%%" else "5%% 低帧采样 %.1f · 稳定度 %d%%").format(Locale.US, low5, stability))
    frames?.let {
     appendLine("1% Low ${it.low1 ?: "—"} FPS · ≥50 ms × ${it.stalls}")
     appendLine((if (en) "Longest interval" else "最长帧间隔") + " ${it.longestMs} ms · >1.5 s × ${it.interruptions}")
    }
   } else appendLine(if (en) "No GL frame data" else "无可用 GL 帧率样本")
   if (temp.isNotEmpty()) appendLine((if (en) "Battery peak" else "最高电池温度") + " ${temp.max()} ℃")
   if (touch != null && touch.sent > 0) {
    appendLine((if (en) "Peak touch queue / IPC" else "触摸排队 / 往返峰值") + " ${touch.queued} / ${touch.roundTrip} ms")
    appendLine((if (en) "Failed submissions" else "触摸提交失败") + " ${touch.errors} / ${touch.sent}")
   }
   if (peakPssKb > 0) appendLine((if (en) "Toolbox peak PSS" else "工具箱内存采样峰值") + " ${peakPssKb / 1024} MiB")
   if (disconnected) appendLine(if (en) "Service disconnected" else "虚拟屏服务断开")
   if (valid && avg < target * .8) append(if (en) "Try a lower frame target or turn off sharpening." else "可对比降低帧率目标或关闭锐化后的表现。")
  }.trim()
  val editor = ctx.applicationContext.getSharedPreferences("fpsrec", Context.MODE_PRIVATE).edit()
   .putString("last", report(false)).putString("last_en", report(true))
  if (valid) {
   editor.putString("series_fps", encode(samples.map { it.toFloat() }))
   editor.putString("series_temp", encode(temps))
  } else editor.remove("series_fps").remove("series_temp")
  editor.apply()
 }
 companion object {
 fun last(ctx: Context): String? {
  val sp = ctx.applicationContext.getSharedPreferences("fpsrec", Context.MODE_PRIVATE)
  val key = if (com.yunduo.stretchbox.i18n.AppLanguage.languageTag() == "en") "last_en" else "last"
  return sp.getString(key, null) ?: sp.getString("last", null)
 }

 /** 上一次游戏的曲线数据（帧率, 电池温度）；没有则 null */
 fun series(ctx: Context): Pair<List<Float>, List<Float>>? {
  val sp = ctx.applicationContext.getSharedPreferences("fpsrec", Context.MODE_PRIVATE)
  fun decode(k: String) = (sp.getString(k, "") ?: "").split(",").mapNotNull { it.toFloatOrNull() }
  val f = decode("series_fps")
  val t = decode("series_temp")
  return if (f.size >= 2) f to t else null
 }

 }

 /** 最多保留 240 个点：按桶取平均 */
 private fun encode(v: List<Float>): String {
  if (v.isEmpty()) return ""
  val n = minOf(240, v.size)
  val out = ArrayList<Float>(n)
  for (i in 0 until n) {
   val a = i * v.size / n
   val b = maxOf(a + 1, (i + 1) * v.size / n)
   out.add(v.subList(a, b).average().toFloat())
  }
  return out.joinToString(",") { String.format(Locale.US, "%.1f", it) }
 }
}
