package com.yunduo.stretchbox.ui.appearance

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/**
 * 可选自定义全局背景。
 * 把它包在 MainScreen 的 Scaffold 外层；Scaffold containerColor 设为 Transparent。
 */
@Composable
fun GlobalAppearanceBackground(
    config: AppearanceConfig,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    // 主界面被游戏盖住后不再保留壁纸。返回时后台解码，避免占用触摸线程。
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val path = config.backgroundPath
    val bitmap = if (path.isBlank() || config.backgroundAlpha <= 0f ||
        !state.isAtLeast(Lifecycle.State.STARTED)) null else {
        val context = androidx.compose.ui.platform.LocalContext.current
        val image by produceState<android.graphics.Bitmap?>(null, path) {
            value = withContext(Dispatchers.IO) {
                val edge = if (com.yunduo.stretchbox.util.GameMemory.constrained(context)) 1280 else 2048
                AppearanceStoreHolder.store?.decode(path, edge)
            }
        }
        image
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
