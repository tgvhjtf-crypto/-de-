package com.yunduo.stretchbox.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens

val LocalGlassEnabled = compositionLocalOf { false }
val LocalGlassBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** 把 [backdrop] 标记到内容上；液态玻璃关闭（null）时原样返回。 */
fun Modifier.glassBackdropLayer(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) this.layerBackdrop(backdrop) else this

// 只在固定导航、状态卡和面板上采样背景。长列表里的卡片共用轻量描边。
private val glassRim = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.52f),
    0.36f to Color.White.copy(alpha = 0.09f),
    0.72f to Color.White.copy(alpha = 0.05f),
    1f to Color.White.copy(alpha = 0.26f),
)

fun Modifier.glassChrome(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    blurDp: Float = 12f,
    lensDp: Float = 8f,
    shine: Float = 0.12f,
    sheen: (() -> Float)? = null,
): Modifier {
    if (backdrop == null) {
        return background(tint.copy(alpha = (0.56f + tint.alpha * 0.42f).coerceAtMost(1f)), shape)
    }
    // 使用 Kyant0 的纯背景管线。只做一层窄边折射，不再叠加默认阴影和色散。
    return border(0.8.dp, glassRim, shape)
        .clip(shape)
        .drawPlainBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                if (blurDp > 0f && Build.VERSION.SDK_INT >= 31) blur(blurDp.dp.toPx())
                if (lensDp > 0f && Build.VERSION.SDK_INT >= 33) {
                    val edge = lensDp.dp.toPx()
                    lens(edge, edge * 0.68f, chromaticAberration = false)
                }
            },
            onDrawSurface = { drawRect(tint) },
        )
        .drawWithCache {
            // 高光沿左上缘向内衰减。姿态变化只平移光斑，不重新创建渐变。
            val glint = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = shine), Color.Transparent),
                center = Offset(size.width * 0.24f, -size.height * 0.10f),
                radius = size.minDimension * 0.94f,
            )
            val shade = Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black.copy(alpha = 0.055f)),
            )
            onDrawBehind {
                drawRect(shade)
                if (shine > 0f) {
                    val shift = (sheen?.invoke() ?: 0f) * size.width
                    translate(left = shift) {
                        drawRect(glint, topLeft = Offset(-size.width * 0.25f, 0f),
                            size = size.copy(width = size.width * 1.5f))
                    }
                }
            }
        }
}

/** 对话框有独立的 Window，采用同色半透明表面，避免跨窗口采集。 */
@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val glass = LocalGlassEnabled.current
    val shape = RoundedCornerShape(28.dp)
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        properties = properties,
        shape = shape,
        containerColor = if (glass) surface.copy(alpha = 0.95f) else surface,
        modifier = if (glass) Modifier.border(0.8.dp, Color.White.copy(alpha = 0.30f), shape) else Modifier,
    )
}
