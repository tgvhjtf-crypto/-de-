package com.yunduo.stretchbox.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.data.Settings

/**
 * 画面预览（只预览滤镜效果）：
 *  - 一张 16:9 示意画面（天空/地面/暗部/高饱和色块/肤色/细节线）近似展示当前调色与锐化
 *  - 帧率小窗的开关和位置已经独立成 [HudOverlayCard]，这里不再重复，避免两处都在改同一个设置
 *
 * 颜色变换与 GPU 管线保持同一套思路（明度→对比度→饱和度→色温→暗部），
 * 预览是近似结果，最终以容器里 GPU 渲染为准。
 */
@Composable
fun FilterPreviewCard(settings: Settings, modifier: Modifier = Modifier) {
    val scene = remember { buildScene().asImageBitmap() }
    val filter = if (settings.colorAdjust) buildFilter(settings) else null

    AppCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "画面预览",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "拖动下面的滑块，这张示意画面会跟着变（近似效果，实际以容器内 GPU 渲染为准）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
            ) {
                Image(
                    bitmap = scene,
                    contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("滤镜预览"),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    colorFilter = filter,
                )
                if (!settings.colorAdjust) {
                    Text(
                        "调色已关闭 · 原始画面",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "帧率小窗的开关和位置在「画面」页的悬浮帧率窗里调。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 生成一张 16:9 示意画面：亮部、暗部、高饱和、肤色、细节线都齐，便于看滤镜差异 */
private fun buildScene(): Bitmap {
    val w = 640
    val h = 360
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // 天空（冷暖跨度大）
    p.shader = android.graphics.LinearGradient(
        0f, 0f, 0f, h * 0.62f,
        intArrayOf(0xFF2B4A7D.toInt(), 0xFF7FA8D8.toInt(), 0xFFE8C39E.toInt()),
        floatArrayOf(0f, 0.6f, 1f),
        Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, w.toFloat(), h * 0.62f, p)
    p.shader = null

    // 地面
    p.shader = android.graphics.LinearGradient(
        0f, h * 0.62f, 0f, h.toFloat(),
        intArrayOf(0xFF3E5B33.toInt(), 0xFF24331E.toInt()),
        null,
        Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, h * 0.62f, w.toFloat(), h.toFloat(), p)
    p.shader = null

    // 太阳高光
    p.color = 0xFFFFF4D0.toInt()
    c.drawCircle(w * 0.78f, h * 0.2f, 34f, p)

    // 山洞（暗部，用来看「暗部提亮」效果）
    p.color = 0xFF0A0D0C.toInt()
    c.drawRect(w * 0.06f, h * 0.66f, w * 0.30f, h.toFloat(), p)
    p.color = 0xFF1E2A22.toInt()
    c.drawRect(w * 0.11f, h * 0.74f, w * 0.17f, h * 0.86f, p)

    // 高饱和色块 + 肤色（看饱和度和肤色保护）
    p.color = 0xFFE0303A.toInt(); c.drawCircle(w * 0.45f, h * 0.74f, 26f, p)
    p.color = 0xFF2FA85A.toInt(); c.drawCircle(w * 0.56f, h * 0.76f, 22f, p)
    p.color = 0xFF2E6FE0.toInt(); c.drawCircle(w * 0.66f, h * 0.73f, 20f, p)
    p.color = 0xFFE3B08C.toInt(); c.drawCircle(w * 0.86f, h * 0.76f, 24f, p)

    // 细节线（看锐化的边缘增强）
    p.color = 0xFF9AA9B6.toInt()
    for (i in 0..5) {
        c.drawRect(w * 0.36f, h * (0.30f + i * 0.045f), w * 0.52f, h * (0.315f + i * 0.045f), p)
    }
    return bmp
}

/** 把设置里的调色参数近似成一条 ColorMatrix（明度 / 对比度 / 饱和度+Vibrance / 色温 / 暗部） */
private fun buildFilter(s: Settings): ColorFilter {
    val m = android.graphics.ColorMatrix()

    // 明度：整体抬升/压低
    val b = s.adjust[0] * 60f
    if (b != 0f) {
        m.postConcat(
            android.graphics.ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, b,
                    0f, 1f, 0f, 0f, b,
                    0f, 0f, 1f, 0f, b,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    // 对比度：围绕中灰放大
    val k = 1f + s.adjust[1] * 0.9f
    if (k != 1f) {
        val t = (1f - k) * 128f
        m.postConcat(
            android.graphics.ColorMatrix(
                floatArrayOf(
                    k, 0f, 0f, 0f, t,
                    0f, k, 0f, 0f, t,
                    0f, 0f, k, 0f, t,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    // 饱和度 + Vibrance（近似合并）
    val sat = (1f + s.adjust[2] + s.vibrance * 0.45f).coerceIn(0f, 3f)
    if (sat != 1f) {
        val sm = android.graphics.ColorMatrix()
        sm.setSaturation(sat)
        m.postConcat(sm)
    }

    // 色温：暖 → 提红压蓝，冷 → 反之
    val wm = s.adjust[3] * 42f
    if (wm != 0f) {
        m.postConcat(
            android.graphics.ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, wm,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, 1f, 0f, -wm,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    // 暗部提亮：整体轻微抬升（近似）
    val sh = s.shadows * 26f
    if (sh > 0f) {
        m.postConcat(
            android.graphics.ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, sh,
                    0f, 1f, 0f, 0f, sh,
                    0f, 0f, 1f, 0f, sh,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    return ColorFilter.colorMatrix(ColorMatrix(m.array))
}
