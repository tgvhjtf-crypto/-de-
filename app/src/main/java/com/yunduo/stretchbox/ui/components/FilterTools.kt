package com.yunduo.stretchbox.ui.components

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.COLOR_FILTERS
import com.yunduo.stretchbox.data.ColorFilterPreset
import com.yunduo.stretchbox.data.FilterRecipe
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import com.yunduo.stretchbox.render.CubeLut
import com.yunduo.stretchbox.util.Links
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class FilterFiles(val profile: String?) {
    var cube by mutableStateOf<CubeLut?>(null)
    var photo by mutableStateOf<Bitmap?>(null)
    var recommendation by mutableIntStateOf(-1)
    var busy by mutableStateOf(false)
    var message by mutableStateOf("")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterTools(settings: Settings, files: FilterFiles) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    fun setCube(uri: android.net.Uri?) {
        files.busy = true
        scope.launch {
            try {
                files.cube = withContext(Dispatchers.IO) {
                    val cube = uri?.let { requireNotNull(ctx.contentResolver.openInputStream(it)).use(CubeLut::parse) }
                    CubeLut.save(ctx, files.profile, cube)
                    cube
                }
                if (uri != null) {
                    settings.colorAdjust = true
                    settings.saveVisual(true)
                }
                files.message = ""
            } catch (_: Exception) {
                files.message = "请选择标准 .cube 文件（2–33 阶，最大 2 MB）"
            } finally { files.busy = false }
        }
    }
    val table = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) setCube(it)
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            files.busy = true
            try {
                val (image, suggestion) = withContext(Dispatchers.IO) {
                    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver,uri)) { d, info, _ ->
                        val scale = (512f / maxOf(info.size.width, info.size.height)).coerceAtMost(1f)
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        d.setTargetSize(maxOf(1,(info.size.width*scale).toInt()),maxOf(1,(info.size.height*scale).toInt()))
                    }
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
                    bitmap to FilterRecipe.suggestion(pixels)
                }
                files.photo = image
                files.recommendation = suggestion
                files.message = ""
            } catch (_: Exception) {
                files.message = "图片读取失败"
            } finally { files.busy = false }
        }
    }
    ClickRow("截图与滤镜工具", files.cube?.let { "LUT · ${it.size}³" }, onClick = { open = !open })
    if (!open) return
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        TextButton(enabled = !files.busy, onClick = {
            if (files.photo != null) { files.photo = null; files.recommendation = -1 }
            else photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text(if (files.photo == null) "用截图预览" else "恢复示例图") }
        COLOR_FILTERS.getOrNull(files.recommendation)?.let { preset ->
            TextButton(onClick = { settings.applyFilter(preset); settings.saveVisual(true) }) {
                Text("推荐"); Text(" · "); Text(preset.name)
            }
        }
        TextButton(enabled = !files.busy, onClick = { table.launch(arrayOf("*/*")) }) { Text("导入 LUT") }
        if (files.cube != null) TextButton(enabled = !files.busy, onClick = { setCube(null) }) { Text("移除 LUT") }
        TextButton(onClick = {
            Links.copy(ctx, FilterRecipe.encode(settings))
            files.message = "已复制调色参数，不含 LUT"
        }) { Text("复制调色参数") }
        TextButton(onClick = {
            val clip = ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip
            val raw = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text else null
            val parsed = raw?.takeIf { it.length <= 192 }?.let { FilterRecipe.parse(it.toString().trim()) }
            if (parsed == null) files.message = "剪贴板里没有有效的调色参数"
            else {
                settings.applyFilter(ColorFilterPreset("", parsed))
                settings.sharpness = parsed[7]
                settings.saveVisual(true)
                files.message = "调色参数已应用"
            }
        }) { Text("粘贴调色参数") }
    }
    if (files.busy || files.message.isNotEmpty()) HintText(if (files.busy) "读取中…" else files.message)
    Spacer(Modifier.height(8.dp))
}
