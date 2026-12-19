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
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

val LocalGlassEnabled = compositionLocalOf { false }
val LocalGlassBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** 把 [backdrop] 标记到内容上；液态玻璃关闭（null）时原样返回。 */
fun Modifier.glassBackdropLayer(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) this.layerBackdrop(backdrop) else this

fun Modifier.glassChrome(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    blurDp: Float = 22f,
    lensDp: Float = 8f,
    shine: Float = 0.12f,
    sheen: (() -> Float)? = null,
): Modifier {
    val rim = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.5f),
            Color.White.copy(alpha = 0.05f),
            Color.White.copy(alpha = 0.28f),
        )
    )
    if (backdrop == null) {
        return this
            .background(tint.copy(alpha = maxOf(tint.alpha, 0.72f)), shape)
            .border(0.8.dp, rim, shape)
    }
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                if (Build.VERSION.SDK_INT >= 33) vibrancy()
                if (blurDp > 0f && Build.VERSION.SDK_INT >= 31) blur(blurDp.dp.toPx())
                if (lensDp > 0f && Build.VERSION.SDK_INT >= 33) {
                    lens(lensDp.dp.toPx(), (lensDp * 1.6f).dp.toPx(), chromaticAberration = true)
                }
            },
            onDrawSurface = {
                drawRect(tint)
                val k = sheen?.invoke() ?: 0f
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0f),
                            Color.White.copy(alpha = shine),
                            Color.White.copy(alpha = 0f),
                        ),
                        start = androidx.compose.ui.geometry.Offset(size.width * (0.05f + k), 0f),
                        end = androidx.compose.ui.geometry.Offset(size.width * (0.65f + k), size.height),
                    ),
                )
            },
        )
        .border(0.8.dp, rim, shape)
}

/**
 * 给游戏内面板加玻璃效果（看穿游戏画面快照这一层）。
 * - [backdrop]：为 null 时退回半透明深色底
 * - [lensDp]：折射高度，0 = 不折射；面板建议给 14~18dp
 * - [sheen]：高光水平偏移（-0.5..0.5），用陀螺仪角度可以让反光跟着转
 */
fun Modifier.glassPanel(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    blurDp: Float = 10f,
    lensDp: Float = 16f,
    shine: Float = 0.16f,
    sheen: (() -> Float)? = null,
): Modifier {
    val rim = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.30f)),
    )
    if (backdrop == null) {
        return this
            .background(tint.copy(alpha = 0.50f + tint.alpha * 0.64f), shape)
            .border(0.8.dp, rim, shape)
    }
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                if (Build.VERSION.SDK_INT >= 33) vibrancy()
                if (blurDp > 0f && Build.VERSION.SDK_INT >= 31) blur(blurDp.dp.toPx())
                if (lensDp > 0f && Build.VERSION.SDK_INT >= 33) {
                    lens(lensDp.dp.toPx(), (lensDp * 1.8f).dp.toPx(), chromaticAberration = true)
                }
            },
            onDrawSurface = {
                drawRect(tint)
                val k = sheen?.invoke() ?: 0f
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0f),
                            Color.White.copy(alpha = shine),
                            Color.White.copy(alpha = 0f),
                        ),
                        start = androidx.compose.ui.geometry.Offset(size.width * (0.05f + k), 0f),
                        end = androidx.compose.ui.geometry.Offset(size.width * (0.65f + k), size.height),
                    ),
                )
            },
        )
        .border(0.8.dp, rim, shape)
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
