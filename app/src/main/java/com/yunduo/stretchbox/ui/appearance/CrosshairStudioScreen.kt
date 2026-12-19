package com.yunduo.stretchbox.ui.appearance

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Bitmap

@Composable
fun CrosshairStudioScreen(
    initial: CrosshairConfig = CrosshairConfig(),
    onSave: (CrosshairConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AppearanceStore(context) }
    var config by remember { mutableStateOf(initial) }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("导入图片，可直接使用，也可尝试人物自动抠图。") }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                val bitmap = decodePickedImage(context, uri)
                original?.recycle()
                result?.recycle()
                original = bitmap
                result = null
                message = if (bitmap == null) "图片读取失败" else "图片已导入"
            } catch (e: Exception) {
                message = "导入失败：${e.message ?: "未知错误"}"
            } finally { working = false }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            original?.recycle()
            result?.recycle()
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("图片准星工作室", style = MaterialTheme.typography.headlineSmall)
        Text("支持透明 PNG。人物自动抠图适用于人物照片，复杂物体建议使用已抠好的透明图片。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)

        Card(
            modifier = Modifier.fillMaxWidth().height(220.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // 棋盘格效果提示透明区域；预览背景为深色。
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF142638)))
                val preview = result ?: original
                if (preview != null) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = "准星预览",
                        modifier = Modifier.size(config.sizeDp.dp)
                            .alpha(config.alpha)
                            .graphicsLayer { rotationZ = config.rotation },
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text("图片预览", color = androidx.compose.ui.graphics.Color.White)
                }
                Text("PREVIEW", Modifier.align(Alignment.BottomEnd).padding(10.dp),
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.65f))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !working,
                modifier = Modifier.weight(1f)
            ) { Text("从相册导入") }
            Button(
                onClick = {
                    val bitmap = original
                    if (bitmap == null) {
                        message = "请先导入图片"
                    } else scope.launch {
                        working = true
                        message = "正在进行人物分割…"
                        val cutter = PersonForegroundCutout()
                        try {
                            val cut = withContext(Dispatchers.Default) { cutter.process(bitmap) }
                            result?.recycle()
                            result = cut
                            message = "人物抠图完成"
                        } catch (e: Exception) {
                            message = "抠图失败：${e.message ?: "请换一张清晰人物照片"}"
                        } finally {
                            cutter.close()
                            working = false
                        }
                    }
                },
                enabled = !working && original != null,
                modifier = Modifier.weight(1f)
            ) { Text("人物自动抠图") }
        }
        if (working) CircularProgressIndicator()
        Text(message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text("大小：${config.sizeDp.toInt()} dp")
        Slider(config.sizeDp, { config = config.copy(sizeDp = it) }, valueRange = 18f..150f)
        Text("透明度：${(config.alpha * 100).toInt()}%")
        Slider(config.alpha, { config = config.copy(alpha = it) }, valueRange = 0.1f..1f)
        Text("旋转：${config.rotation.toInt()}°")
        Slider(config.rotation, { config = config.copy(rotation = it) }, valueRange = 0f..360f)

        Spacer(Modifier.height(2.dp))
        Button(
            onClick = {
                val bitmap = result ?: original
                if (bitmap == null) {
                    message = "请先导入图片"
                } else scope.launch {
                    working = true
                    try {
                        val path = withContext(Dispatchers.IO) {
                            store.saveBitmap(bitmap, "crosshair_${System.currentTimeMillis()}")
                        }
                        val saved = config.copy(enabled = true, imagePath = path, style = Reticle.IMAGE, tint = null)
                        config = saved
                        onSave(saved)
                        message = "已保存准星图片"
                    } catch (e: Exception) {
                        message = "保存失败：${e.message ?: "未知错误"}"
                    } finally { working = false }
                }
            },
            enabled = !working && (result != null || original != null),
            modifier = Modifier.fillMaxWidth()
        ) { Text("保存并应用") }
    }
}
