package com.yunduo.stretchbox.ui.appearance

import com.yunduo.stretchbox.i18n.messageForUi
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.CardShape
import androidx.compose.material3.*
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.ui.components.ChoiceRow
import com.yunduo.stretchbox.ui.components.ChoiceIcon
import com.yunduo.stretchbox.ui.components.SliderRow
import com.yunduo.stretchbox.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 预览缩放和坐标换算与实际准星共用配置。参数保留为游戏屏幕上的 dp。 */
@Composable
fun CrosshairStudioScreen(
    initial: CrosshairConfig = CrosshairConfig(),
    onSave: (CrosshairConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AppearanceStoreHolder.store ?: AppearanceStore(context).also { AppearanceStoreHolder.store = it } }
    var config by remember { mutableStateOf(initial) }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(true) }
    val density = LocalDensity.current.density
    val manager = context.getSystemService(android.view.WindowManager::class.java)
    val bounds = manager.maximumWindowMetrics.bounds
    val screenW = maxOf(bounds.width(), bounds.height()) / density
    val screenH = minOf(bounds.width(), bounds.height()) / density
    val currentConfig by rememberUpdatedState(config)
    val saveLatest by rememberUpdatedState(onSave)
    LaunchedEffect(config) {
        kotlinx.coroutines.delay(180)
        saveLatest(config)
    }
    DisposableEffect(Unit) {
        onDispose { saveLatest(currentConfig) }
    }
    fun update(value: CrosshairConfig) { config = value.constrained(screenW, screenH) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                original = decodePickedImage(context, uri)
                result = null
                val bitmap = original
                if (bitmap == null) message = "图片读取失败"
                else {
                    val path = withContext(Dispatchers.IO) { store.saveBitmap(bitmap, "crosshair_${System.currentTimeMillis()}") }
                    update(config.copy(enabled = true, style = Reticle.IMAGE, imagePath = path, tint = null))
                    message = "图片已导入，可直接使用。"
                }
            } catch (e: Exception) { message = messageForUi("导入失败：%s", e.message ?: messageForUi("未知错误")) }
            finally { working = false }
        }
    }

    com.yunduo.stretchbox.ui.components.PreviewEditor(modifier, preview = {
        BoxWithConstraints(Modifier.aspectRatio(screenW / screenH)
            .clip(CardShape).background(Color(0xFF172737))) {
            val scale = maxWidth.value / screenW
            val image = remember(result, original) { (result ?: original)?.asImageBitmap() }
            CrosshairOverlay(config.forPreview(scale).copy(enabled = true), previewImage = image)
            if (editing) {
                Box(Modifier.matchParentSize().pointerInput(scale, density) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        update(currentConfig.copy(
                            offsetXDp = currentConfig.offsetXDp + drag.x / density / scale,
                            offsetYDp = currentConfig.offsetYDp + drag.y / density / scale,
                        ))
                    }
                })
            }
            Text(if (!config.enabled) "预览 · 游戏中显示已关闭" else if (editing) "拖动定位" else "位置已锁定", Modifier.align(Alignment.TopStart).padding(10.dp),
                color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
        }
    }) {
        AppCard(Modifier.fillMaxWidth()) {
            SwitchRow("显示准星", checked = config.enabled, onCheckedChange = { update(config.copy(enabled = it)) })
            ChoiceRow("准星样式", "", ChoiceIcon.Target, Reticle.entries, { config.style == it }, { it.label }, { update(config.copy(style = it)) })
            ChoiceRow("准星颜色", "", ChoiceIcon.Theme, listOf<Int?>(null, 0xFFFFFFFF.toInt(), 0xFF80FF80.toInt(), 0xFFFF7070.toInt(), 0xFFFFDE71.toInt(), 0xFF6CD7FF.toInt()),
                { config.tint == it }, { when (it) { null -> "原色"; -1 -> "白色"; 0xFF80FF80.toInt() -> "绿色"; 0xFFFF7070.toInt() -> "红色"; 0xFFFFDE71.toInt() -> "黄"; else -> "蓝色" } },
                { update(config.copy(tint = it)) })
        }
        AppCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(4.dp), onClick = { editing = !editing }) { Text(if (editing) "锁定位置" else "编辑位置") }
                OutlinedButton(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(4.dp), onClick = { update(config.copy(offsetXDp = 0f, offsetYDp = 0f)) }) { Text("居中") }
            }
            val limitX = ((screenW - config.sizeDp) / 2).coerceAtLeast(1f)
            val limitY = ((screenH - config.sizeDp) / 2).coerceAtLeast(1f)
            SliderRow("水平位置", "${config.offsetXDp.toInt()} dp", config.offsetXDp,
                { update(config.copy(offsetXDp = it)) }, -limitX..limitX)
            SliderRow("垂直位置", "${config.offsetYDp.toInt()} dp", config.offsetYDp,
                { update(config.copy(offsetYDp = it)) }, -limitY..limitY)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(4.dp), onClick = { update(config.copy(offsetXDp = config.offsetXDp - 1f)) }) { Text("左 1") }
                OutlinedButton(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(4.dp), onClick = { update(config.copy(offsetXDp = config.offsetXDp + 1f)) }) { Text("右 1") }
                OutlinedButton(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(4.dp), onClick = { update(config.copy(offsetYDp = config.offsetYDp - 1f)) }) { Text("上 1") }
                OutlinedButton(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(4.dp), onClick = { update(config.copy(offsetYDp = config.offsetYDp + 1f)) }) { Text("下 1") }
            }
        }
        AppCard(Modifier.fillMaxWidth()) {
            SliderRow("大小", "${config.sizeDp.toInt()} dp", config.sizeDp,
                { update(config.copy(sizeDp = it)) }, 6f..150f)
            SliderRow("透明度", "${(config.alpha * 100).toInt()}%", config.alpha,
                { update(config.copy(alpha = it)) }, 0.05f..1f)
            SliderRow("旋转", "${config.rotation.toInt()}°", config.rotation,
                { update(config.copy(rotation = it)) }, 0f..360f)
        }
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(shape = MaterialTheme.shapes.medium, enabled = !working, onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("导入透明图片") }
                if (original != null) {
                    OutlinedButton(shape = MaterialTheme.shapes.medium, enabled = !working, onClick = {
                        scope.launch {
                            working = true
                            val cutter = PersonForegroundCutout()
                            try {
                                val cut = withContext(Dispatchers.Default) { cutter.process(original!!) }
                                result = cut
                                val path = withContext(Dispatchers.IO) { store.saveBitmap(cut, "crosshair_cut_${System.currentTimeMillis()}") }
                                update(config.copy(imagePath = path, style = Reticle.IMAGE))
                                message = "人物抠图完成，已应用。"
                            } catch (e: Exception) { message = messageForUi("抠图失败：%s", e.message ?: messageForUi("未知错误")) }
                            finally { cutter.close(); working = false }
                        }
                    }) { Text("人物自动抠图") }
                }
                if (working) CircularProgressIndicator()
                if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
                Text("准星显示需要虚拟屏容器。LSP 直启和 Root 直改比例目前不显示准星。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(enabled = !working, onClick = { original = null; result = null; update(CrosshairConfig()); message = "已恢复默认准星，图片文件保留。" }) { Text("重置准星") }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
