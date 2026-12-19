package com.yunduo.stretchbox.panel

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 异步、限尺寸加载用户背景图。
 *
 * 不在主线程解码，不一次性把超大原图塞进游戏悬浮窗。
 * URI 的持久读取权限应由调用方在 ACTION_OPEN_DOCUMENT 返回后申请。
 */
@Composable
fun rememberPanelBackgroundBitmap(
    uriText: String?,
    contentResolver: ContentResolver,
    maxEdgePx: Int = 1600,
): ImageBitmap? {
    val result = produceState<ImageBitmap?>(initialValue = null, uriText, contentResolver, maxEdgePx) {
        value = null
        if (uriText.isNullOrBlank()) return@produceState

        val decoded = withContext(Dispatchers.IO) {
            decodePanelBitmap(
                contentResolver = contentResolver,
                uri = runCatching { Uri.parse(uriText) }.getOrNull(),
                maxEdgePx = maxEdgePx,
            )
        }
        value = decoded?.asImageBitmap()
    }
    return result.value
}

private fun decodePanelBitmap(
    contentResolver: ContentResolver,
    uri: Uri?,
    maxEdgePx: Int,
): Bitmap? {
    if (uri == null) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        val maxEdge = maxEdgePx.coerceAtLeast(256)
        while (
            bounds.outWidth / sample > maxEdge ||
            bounds.outHeight / sample > maxEdge
        ) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = false
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        }
    } catch (_: SecurityException) {
        // 用户撤销了图片权限，UI 自动回退到默认背景。
        null
    } catch (_: OutOfMemoryError) {
        // 极端图片/内存压力时宁可回退默认背景，也不影响游戏主流程。
        null
    } catch (_: Exception) {
        null
    }
}
