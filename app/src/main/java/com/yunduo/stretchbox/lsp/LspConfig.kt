package com.yunduo.stretchbox.lsp

import android.content.Context
import android.content.SharedPreferences
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.util.AppLog
import java.io.File

/** 把 LSP 相关设置写成一份“模块能读”的共享设置（LSPosed 的新版 XSharedPreferences），写完再放开读取权限。 */
object LspConfig {
 /** 最近一次是否成功以“可被模块读取”的方式写入 */
 @Volatile var shared = false
  private set

 @Suppress("DEPRECATION", "WorldReadableFiles")
 private fun open(ctx: Context): SharedPreferences = try {
  ctx.getSharedPreferences(LspKeys.PREFS, Context.MODE_WORLD_READABLE).also { shared = true }
 } catch (_: SecurityException) {
  // 系统不允许（LSPosed 没有接管本应用）：退回私有文件，模块读不到配置就跳过
  shared = false
  ctx.getSharedPreferences(LspKeys.PREFS, Context.MODE_PRIVATE)
 }

 fun write(ctx: Context, s: Settings) {
  try {
   val app = ctx.applicationContext
   open(app).edit()
    .putBoolean(LspKeys.KEY_ENABLED, s.lspMode && !s.originalRatio)
    .putInt(LspKeys.KEY_MODE, s.lspScaleMode)
    .putFloat(LspKeys.KEY_RATIO, s.ratioValue())
    .putInt(LspKeys.KEY_CUSTOM_W, s.lspCustomW.coerceIn(240, 10000))
    .putInt(LspKeys.KEY_CUSTOM_H, s.lspCustomH.coerceIn(240, 10000))
    .putBoolean(LspKeys.KEY_TOUCH, s.lspTouch)
    .putInt(LspKeys.KEY_OFF_X, s.lspOffX.coerceIn(-2000, 2000))
    .putInt(LspKeys.KEY_OFF_Y, s.lspOffY.coerceIn(-2000, 2000))
    .putInt(LspKeys.KEY_SCALE, s.lspTouchPct.coerceIn(20, 300))
  .putBoolean(LspKeys.KEY_FAKE, s.lspFakeDisplay)
    .commit()
   makeWorldReadable(app)
  } catch (t: Throwable) {
   AppLog.w("LSP", "写入模块配置失败：$t")
  }
 }

 /** 和参考模块一样：放开 shared_prefs 目录和文件的读取权限（只在老系统 / 没有 LSPosed 接管时才有用） */
 private fun makeWorldReadable(ctx: Context) {
  try {
   val dir = File(ctx.applicationInfo.dataDir, "shared_prefs")
   val f = File(dir, LspKeys.PREFS + ".xml")
   if (f.exists()) f.setReadable(true, false)
   dir.setExecutable(true, false)
  } catch (_: Throwable) {
  }
 }
}
