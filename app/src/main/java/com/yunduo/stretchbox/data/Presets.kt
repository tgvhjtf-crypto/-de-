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

/** values = 明度、对比度、饱和度、色温、第 5 项自然饱和度(Vibrance)、第 6 项暗部提亮(可选 0..1) */
class ColorFilterPreset(val name: String, val values: FloatArray)

val COLOR_FILTERS = listOf(
 ColorFilterPreset("原色", floatArrayOf(0f, 0f, 0f, 0f, 0f)),
 ColorFilterPreset("数字振动", floatArrayOf(0.02f, 0.12f, 0.30f, -0.10f, 0.55f)),
 ColorFilterPreset("电竞锐目", floatArrayOf(0.06f, 0.22f, 0.15f, -0.30f, 0.30f)),
 ColorFilterPreset("浓艳", floatArrayOf(0f, 0.06f, 0.45f, 0f, 0.40f)),
 ColorFilterPreset("电影感", floatArrayOf(-0.02f, 0.15f, -0.12f, 0.25f, 0f)),
 ColorFilterPreset("夜间护眼", floatArrayOf(-0.08f, 0f, -0.10f, 0.80f, 0f)),
 ColorFilterPreset("冷冽", floatArrayOf(0f, 0.05f, -0.05f, -0.60f, 0.10f)),
 ColorFilterPreset("黑白", floatArrayOf(0f, 0.05f, -1f, 0f, 0f)),
 ColorFilterPreset("复古", floatArrayOf(0.05f, -0.05f, -0.28f, 0.45f, 0f)),
 ColorFilterPreset("柔和", floatArrayOf(0.03f, -0.10f, -0.05f, 0.15f, 0f)),

 // ---- FPS 专用（找人、看暗角、压高光；第 6 项是暗部提亮）----
 ColorFilterPreset("FPS·暗部透视", floatArrayOf(0.02f, 0.18f, 0.10f, -0.15f, 0.25f, 0.55f)),
 ColorFilterPreset("FPS·找人高亮", floatArrayOf(0.05f, 0.30f, 0.25f, 0.05f, 0.55f, 0.35f)),
 ColorFilterPreset("FPS·夜战提亮", floatArrayOf(0.10f, 0.10f, 0.15f, 0.25f, 0.30f, 0.75f)),
 ColorFilterPreset("FPS·冷准星", floatArrayOf(-0.02f, 0.25f, 0.05f, -0.55f, 0.20f, 0.30f)),
 ColorFilterPreset("FPS·压高光（雪地沙漠）", floatArrayOf(-0.06f, 0.12f, -0.10f, 0.15f, 0f, 0.20f)),
 ColorFilterPreset("FPS·久玩护眼", floatArrayOf(-0.05f, 0.05f, -0.25f, 0.30f, 0f, 0.25f)),
)

/** 请求的虚拟屏帧率：0 表示自动（跟随真屏最高） */
fun refreshRateLabel(hz: Int): String = if (hz <= 0) "自动" else "$hz Hz"
