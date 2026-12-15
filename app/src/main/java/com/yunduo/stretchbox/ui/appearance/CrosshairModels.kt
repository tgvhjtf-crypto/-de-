package com.yunduo.stretchbox.ui.appearance

data class CrosshairConfig(
    val enabled: Boolean = false,
    val imagePath: String = "",
    val sizeDp: Float = 54f,
    val alpha: Float = 1f,
    val rotation: Float = 0f,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f
)

data class AppearanceConfig(
    val backgroundPath: String = "",
    val backgroundAlpha: Float = 0.28f,
    val backgroundBlur: Float = 0f,
    val fluidAnimationEnabled: Boolean = true,
    val crosshair: CrosshairConfig = CrosshairConfig()
)
