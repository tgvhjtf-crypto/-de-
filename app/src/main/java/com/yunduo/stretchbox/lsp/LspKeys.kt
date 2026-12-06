package com.yunduo.stretchbox.lsp

/** 应用（设置界面）和模块（游戏进程里）共用的常量。不依赖任何其他类，保证在游戏进程里加载很轻。 */
object LspKeys {
 const val MODULE_PKG = "com.yunduo.stretchbox"
 const val PREFS = "lsp_cfg"
 const val KEY_ENABLED = "enabled"
 /** 0 标准（短边不变，长边 = 短边 × 比例）/ 1 高清（长边不变，短边 = 长边 ÷ 比例）/ 2 自定义宽高 */
 const val KEY_MODE = "mode"
 const val KEY_RATIO = "ratio"
 const val KEY_CUSTOM_W = "custom_w"
 const val KEY_CUSTOM_H = "custom_h"
 const val KEY_TOUCH = "touch_fix"
 const val KEY_OFF_X = "touch_off_x"
 const val KEY_OFF_Y = "touch_off_y"
 /** 横向触摸缩放，百分比，100 = 不额外缩放 */
 const val KEY_SCALE = "touch_scale"
 /** 实验：让游戏读到的屏幕尺寸也变成拉伸后的尺寸 */
 const val KEY_FAKE = "fake_display"
}
