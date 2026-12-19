package com.yunduo.stretchbox.ui.appearance

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun AppearanceSettingsScreen(
    initial: AppearanceConfig,
    onSave: (AppearanceConfig) -> Unit,
    onOpenCrosshairStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AppearanceStore(context) }
    var config by remember(initial) { mutableStateOf(initial) }
    var status by remember { mutableStateOf("可使用渐变背景，也可以导入自己的图片。") }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                val bitmap = decodePickedImage(context, uri)
                if (bitmap == null) status = "图片读取失败"
                else {
                    val path = store.saveBitmap(bitmap, "global_background")
                    bitmap.recycle()
                    config = config.copy(backgroundPath = path)
                    status = "背景图片已导入"
                }
            } catch (e: Exception) {
                status = "导入失败：${e.message ?: "未知错误"}"
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("外观与准星", style = MaterialTheme.typography.headlineSmall)
        Text("全局背景", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.weight(1f)
            ) { Text("导入背景图片") }
            OutlinedButton(
                onClick = {
                    config = config.copy(backgroundPath = "")
                    status = "已切换回默认流体背景"
                },
                modifier = Modifier.weight(1f)
            ) { Text("恢复默认") }
        }
        Text("背景透明度：${(config.backgroundAlpha * 100).toInt()}%")
        Slider(
            value = config.backgroundAlpha,
            onValueChange = { config = config.copy(backgroundAlpha = it) },
            valueRange = 0.05f..1f
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("启用缓慢背景动效")
            Switch(
                checked = config.fluidAnimationEnabled,
                onCheckedChange = { config = config.copy(fluidAnimationEnabled = it) }
            )
        }
        Text("自定义准星", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = onOpenCrosshairStudio, modifier = Modifier.fillMaxWidth()) {
            Text("打开图片准星工作室")
        }
        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            onClick = { onSave(config); status = "外观设置已保存" },
            modifier = Modifier.fillMaxWidth()
        ) { Text("保存外观设置") }
    }
}
