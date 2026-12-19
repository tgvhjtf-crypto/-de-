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

/** 预览和游戏使用同一中心坐标，缩放只影响显示，保存值始终使用原始 dp。 */
fun CrosshairConfig.forPreview(scale: Float): CrosshairConfig = copy(
    sizeDp = sizeDp * scale,
    offsetXDp = offsetXDp * scale,
    offsetYDp = offsetYDp * scale,
)

fun CrosshairConfig.constrained(widthDp: Float, heightDp: Float): CrosshairConfig {
    val size = sizeDp.coerceIn(6f, 150f)
    val x = ((widthDp - size) / 2).coerceAtLeast(0f)
    val y = ((heightDp - size) / 2).coerceAtLeast(0f)
    return copy(sizeDp = size, offsetXDp = offsetXDp.coerceIn(-x, x),
        offsetYDp = offsetYDp.coerceIn(-y, y), alpha = alpha.coerceIn(0.05f, 1f))
}

data class AppearanceConfig(
    val backgroundPath: String = "",
    val backgroundAlpha: Float = 0.28f,
    val backgroundBlur: Float = 0f,
    val fluidAnimationEnabled: Boolean = true,
    val crosshair: CrosshairConfig = CrosshairConfig()
)
