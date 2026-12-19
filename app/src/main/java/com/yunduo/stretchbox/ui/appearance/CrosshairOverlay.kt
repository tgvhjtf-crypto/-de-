package com.yunduo.stretchbox.ui.appearance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** 仅绘制在容器内，没有触摸处理器。 */
@Composable
fun CrosshairOverlay(config: CrosshairConfig, modifier: Modifier = Modifier, previewImage: androidx.compose.ui.graphics.ImageBitmap? = null) {
    if (!config.enabled) return
    val tint = config.tint?.let { Color(it) }
    Box(modifier.fillMaxSize()) {
        val mark = Modifier.align(Alignment.Center)
            .offset(x = config.offsetXDp.dp, y = config.offsetYDp.dp)
            .size(config.sizeDp.dp)
            .alpha(config.alpha)
            .graphicsLayer { rotationZ = config.rotation }
        if (config.style == Reticle.IMAGE) {
            val bitmap = remember(config.imagePath, previewImage) {
                previewImage ?: AppearanceStoreHolder.store?.decode(config.imagePath)?.asImageBitmap()
            }
            if (bitmap != null) {
                Image(bitmap, null, mark, contentScale = ContentScale.Fit, colorFilter = tint?.let { ColorFilter.tint(it) })
            }
        } else {
            Canvas(mark) {
                val radius = size.minDimension * 0.45f
                val stroke = (radius * 0.10f).coerceAtLeast(1.dp.toPx())
                val ink = tint ?: Color.White
                when (config.style) {
                    Reticle.DOT -> drawCircle(ink, radius * 0.15f)
                    Reticle.RING -> drawCircle(ink, radius * 0.55f, style = Stroke(stroke))
                    Reticle.PLUS -> {
                        val x = Offset(radius, 0f)
                        val y = Offset(0f, radius)
                        drawLine(ink, center - x, center + x, stroke)
                        drawLine(ink, center - y, center + y, stroke)
                    }
                    Reticle.IMAGE -> Unit
                }
            }
        }
    }
}

object AppearanceStoreHolder {
    var store: AppearanceStore? = null
}
