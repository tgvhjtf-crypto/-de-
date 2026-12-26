package com.yunduo.stretchbox.ui

import android.content.ContentValues
import android.graphics.BitmapFactory
import android.provider.MediaStore
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** 赞助弹窗：直接显示赞赏码，可保存到相册后用微信扫码 */
@Composable
fun SponsorDialog(onDismiss: () -> Unit) {
 val ctx = LocalContext.current
 val bitmap = remember {
  try {
   ctx.assets.open("sponsor.png").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
  } catch (e: Throwable) { null }
 }
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text("赞助一下", fontWeight = FontWeight.SemiBold) },
  text = {
   Column(Modifier.verticalScroll(rememberScrollState())) {
    Text("本工具完全免费，如果帮到你了，可以请作者喝杯奶茶～")
    Spacer(Modifier.height(4.dp))
    Text("你的支持是持续更新的动力！", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(12.dp))
    if (bitmap != null) {
     Image(
      bitmap = bitmap,
      contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("赞赏码"),
      modifier = Modifier.fillMaxWidth(),
      contentScale = ContentScale.FillWidth,
     )
     Spacer(Modifier.height(8.dp))
     Text(
      "微信扫码，或点“保存图片”后在微信里从相册识别。",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
     )
    } else {
     Text("赞赏码加载失败", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
   }
  },
  confirmButton = {
   TextButton(onClick = {
    try {
     val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, "StretchBox_sponsor.png")
      put(MediaStore.Images.Media.MIME_TYPE, "image/png")
      put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/StretchBox")
     }
     val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
      ?: throw IllegalStateException("insert failed")
     ctx.contentResolver.openOutputStream(uri)!!.use { out ->
      ctx.assets.open("sponsor.png").use { it.copyTo(out) }
     }
     Toast.makeText(ctx, "已保存到相册", Toast.LENGTH_SHORT).show()
    } catch (e: Throwable) {
     Toast.makeText(ctx, "保存失败", Toast.LENGTH_SHORT).show()
    }
   }) { Text("保存图片") }
  },
  dismissButton = {
   TextButton(onClick = onDismiss) { Text("关闭") }
  },
 )
}
