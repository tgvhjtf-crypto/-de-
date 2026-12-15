package com.yunduo.stretchbox.ui.appearance

import androidx.compose.foundation.Image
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

/**
 * 只叠加在 StretchBox 自己的 Compose 游戏容器中。
 * 不是跨应用悬浮窗；若游戏内容是独立 Surface/VirtualDisplay，需确认层级能覆盖。
 */
@Composable
fun CrosshairOverlay(
    config: CrosshairConfig,
    modifier: Modifier = Modifier
) {
    if (!config.enabled || config.imagePath.isBlank()) return
    val bitmap = remember(config.imagePath) {
        AppearanceStoreHolder.store?.decode(config.imagePath)
    } ?: return

    Box(modifier.fillMaxSize()) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = config.offsetXDp.dp, y = config.offsetYDp.dp)
                .size(config.sizeDp.dp)
                .alpha(config.alpha)
                .graphicsLayer { rotationZ = config.rotation },
            contentScale = ContentScale.Fit
        )
    }
}

/**
 * 主项目启动时可调用 install(context)，或直接把 decode 改成项目内现有 repository。
 */
object AppearanceStoreHolder {
    var store: AppearanceStore? = null
}
