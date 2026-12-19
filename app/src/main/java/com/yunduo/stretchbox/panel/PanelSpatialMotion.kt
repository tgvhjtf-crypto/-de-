package com.yunduo.stretchbox.panel

/**
 * 面板空间视差参数。
 *
 * 不是 AR 追踪，也不会改变系统显示坐标；它只在面板自己的图层中制造轻量视差：
 * - 外层做小幅反向倾斜，让面板边缘呈现空间深度；
 * - 内层内容做相反方向的平移，文字仍保持可读；
 * - 高光偏移跟随姿态变化。
 *
 * 所有 translation 均为像素，rotation 均为度。
 */
data class PanelSpatialMotion(
    val outerRotationX: Float,
    val outerRotationY: Float,
    val contentTranslationX: Float,
    val contentTranslationY: Float,
    val highlightShift: Float,
    val cameraDistancePx: Float,
)

/**
 * 根据传感器输出计算视觉参数。
 *
 * @param tiltX GyroTilt.rotX，单位度
 * @param tiltY GyroTilt.rotY，单位度
 * @param density Compose density
 * @param enabled 是否启用空间视差
 */
fun calculatePanelSpatialMotion(
    tiltX: Float,
    tiltY: Float,
    density: Float,
    enabled: Boolean,
): PanelSpatialMotion {
    if (!enabled) {
        return PanelSpatialMotion(
            outerRotationX = 0f,
            outerRotationY = 0f,
            contentTranslationX = 0f,
            contentTranslationY = 0f,
            highlightShift = 0f,
            cameraDistancePx = 24f * density,
        )
    }

    val x = tiltX.coerceIn(-24f, 24f)
    val y = tiltY.coerceIn(-24f, 24f)

    return PanelSpatialMotion(
        // 外层只补偿一部分角度，避免整块面板过度倾斜。
        outerRotationX = (-x * 0.55f).coerceIn(-10f, 10f),
        outerRotationY = (-y * 0.55f).coerceIn(-10f, 10f),

        // 内部内容反向移动，形成与外框分离的视差层。
        contentTranslationX = -y * 0.24f * density,
        contentTranslationY = x * 0.24f * density,

        // 供玻璃高光渐变使用，限制范围避免高光跑出面板。
        highlightShift = (y / 24f).coerceIn(-1f, 1f) * 0.16f,
        cameraDistancePx = 24f * density,
    )
}
