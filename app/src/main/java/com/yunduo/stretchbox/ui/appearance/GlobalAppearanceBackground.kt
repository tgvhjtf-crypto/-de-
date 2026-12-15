package com.yunduo.stretchbox.ui.appearance

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
    content: @Composable BoxScope.() -> Unit
) {
    val bitmap = remember(config.backgroundPath) {
        AppearanceStoreHolder.store?.decode(config.backgroundPath)
    }
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(
                    listOf(Color(0xFF071A2C), Color(0xFF07565B), Color(0xFF10243B))
                )
            )
        )
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().alpha(config.backgroundAlpha),
                contentScale = ContentScale.Crop
            )
        }
        content()
    }
}
