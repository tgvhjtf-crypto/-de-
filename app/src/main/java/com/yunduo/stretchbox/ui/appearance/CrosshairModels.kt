package com.yunduo.stretchbox.ui.appearance

enum class Reticle(val label: String) {
    DOT("圆点"), PLUS("十字"), RING("圆环"), IMAGE("图片")
}

data class CrosshairConfig(
    val enabled: Boolean = false,
    val imagePath: String = "",
    val sizeDp: Float = 54f,
    val alpha: Float = 1f,
    val rotation: Float = 0f,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    val style: Reticle = Reticle.DOT,
    val tint: Int? = null,
)

data class AppearanceConfig(
    val backgroundPath: String = "",
    val backgroundAlpha: Float = 0.28f,
    val backgroundBlur: Float = 0f,
    val fluidAnimationEnabled: Boolean = true,
    val crosshair: CrosshairConfig = CrosshairConfig()
)
