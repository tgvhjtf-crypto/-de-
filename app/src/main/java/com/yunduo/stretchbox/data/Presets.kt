package com.yunduo.stretchbox.data

class AspectRatio(val name: String, val value: Double)

val ASPECT_RATIOS = listOf(
 AspectRatio("4:3", 4.0 / 3),
 AspectRatio("16:10", 1.6),
 AspectRatio("16:9", 16.0 / 9),
 AspectRatio("18:9", 2.0),
 AspectRatio("19.5:9", 19.5 / 9),
 AspectRatio("21:9", 21.0 / 9),
 AspectRatio("1:1", 1.0),
)

/** values = 明度、对比度、饱和度、色温 */
class ColorFilterPreset(val name: String, val values: FloatArray)

val COLOR_FILTERS = listOf(
 ColorFilterPreset("无", floatArrayOf(0f, 0f, 0f, 0f)),
 ColorFilterPreset("夜间护眼", floatArrayOf(-0.08f, 0f, -0.1f, 0.8f)),
 ColorFilterPreset("冷色调", floatArrayOf(0f, 0f, 0f, -0.6f)),
 ColorFilterPreset("黑白", floatArrayOf(0f, 0f, -1f, 0f)),
 ColorFilterPreset("鲜艳", floatArrayOf(0f, 0.1f, 0.4f, 0f)),
)

/** 请求的虚拟屏帧率：0 表示自动 */
val REFRESH_RATES = listOf(0 to "自动", 120 to "120 Hz", 144 to "144 Hz", 165 to "165 Hz", 185 to "185 Hz")

fun refreshRateLabel(hz: Int): String = REFRESH_RATES.firstOrNull { it.first == hz }?.second ?: "自动"
