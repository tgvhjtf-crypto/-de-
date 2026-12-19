package com.yunduo.stretchbox.ui.appearance

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/**
 * 可选自定义全局背景 + 深海蓝青绿渐变底色。
 * 把它包在 MainScreen 的 Scaffold 外层；Scaffold containerColor 设为 Transparent。
 */
@Composable
fun GlobalAppearanceBackground(
    config: AppearanceConfig,
    modifier: Modifier = Modifier,
    backgroundModifier: Modifier = Modifier,
    glassGradient: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val bitmap = remember(config.backgroundPath) {
        AppearanceStoreHolder.store?.decode(config.backgroundPath)
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(backgroundModifier).background(MaterialTheme.colorScheme.background)) {
            if (bitmap == null && glassGradient) {
                val colors = MaterialTheme.colorScheme
                Box(Modifier.fillMaxSize().drawWithCache {
                    val span = size.maxDimension
                    fun glow(color: Color, x: Float, y: Float, radius: Float) =
                        Brush.radialGradient(
                            listOf(color, color.copy(alpha = 0f)),
                            center = Offset(size.width * x, size.height * y),
                            radius = span * radius,
                        )
                    val sky = glow(colors.primary.copy(alpha = 0.32f), 0.12f, 0.14f, 0.57f)
                    val iris = glow(colors.tertiary.copy(alpha = 0.28f), 0.96f, 0.47f, 0.48f)
                    val mist = glow(Color(0x3080CBC4), 0.25f, 0.96f, 0.44f)
                    onDrawBehind {
                        drawRect(sky)
                        drawRect(iris)
                        drawRect(mist)
                    }
                })
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().alpha(config.backgroundAlpha),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        content()
    }
}
