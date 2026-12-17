package com.yunduo.stretchbox.ui.glass

import android.os.Build
import androidx.compose.foundation.background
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
    lensDp: Float = 0f,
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
                if (Build.VERSION.SDK_INT >= 31) blur(blurDp.dp.toPx())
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
                            Color.White.copy(alpha = 0.12f),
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
