package com.yunduo.stretchbox.lsp

import de.robv.android.xposed.XSharedPreferences
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 游戏进程里读到的配置。每次 load() 都重新从共享设置读一份。 */
class ModuleConfig(
 val enabled: Boolean,
 val mode: Int,
 val ratio: Float,
 val customW: Int,
 val customH: Int,
 val touchFix: Boolean,
 val offX: Float,
 val offY: Float,
 val touchScale: Float,
 val fakeDisplay: Boolean,
) {
 /** 控件 w×h 对应的缓冲区尺寸（偶数；竖屏时宽高对调） */
 fun targetSize(w: Int, h: Int): IntArray {
  val land = w >= h
  var long = max(w, h)
  var short = min(w, h)
  when (mode) {
   1 -> short = (long / ratio).roundToInt()
   2 -> {
    long = max(customW, customH)
    short = min(customW, customH)
   }
   else -> long = (short * ratio).roundToInt()
  }
  long = max(2, long and -2)
  short = max(2, short and -2)
  return if (land) intArrayOf(long, short) else intArrayOf(short, long)
 }

 companion object {
  private fun clampScale(v: Float): Float = if (v >= 0.2f && v <= 3.0f) v else 1.0f

  fun load(): ModuleConfig {
   return try {
    val p = XSharedPreferences(LspKeys.MODULE_PKG, LspKeys.PREFS)
    p.reload()
    ModuleConfig(
     enabled = p.getBoolean(LspKeys.KEY_ENABLED, false),
     mode = p.getInt(LspKeys.KEY_MODE, 0),
     ratio = p.getFloat(LspKeys.KEY_RATIO, 4f / 3f).coerceIn(1f, 3f),
     customW = max(2, p.getInt(LspKeys.KEY_CUSTOM_W, 1440)),
     customH = max(2, p.getInt(LspKeys.KEY_CUSTOM_H, 1080)),
     touchFix = p.getBoolean(LspKeys.KEY_TOUCH, true),
     offX = p.getInt(LspKeys.KEY_OFF_X, 0).toFloat(),
     offY = p.getInt(LspKeys.KEY_OFF_Y, 0).toFloat(),
     touchScale = clampScale(p.getInt(LspKeys.KEY_SCALE, 100) / 100f),
     fakeDisplay = p.getBoolean(LspKeys.KEY_FAKE, false),
    )
   } catch (_: Throwable) {
    ModuleConfig(false, 0, 4f / 3f, 1440, 1080, false, 0f, 0f, 1f, false)
   }
  }
 }
}
