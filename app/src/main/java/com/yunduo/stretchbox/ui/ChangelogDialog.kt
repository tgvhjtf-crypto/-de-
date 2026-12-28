package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Column
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import com.yunduo.stretchbox.data.Announcement
import com.yunduo.stretchbox.util.Links

/** 更新后第一次打开弹出；设置页“更新日志”也可随时查看 */
@Composable
fun ChangelogDialog(version: String, text: String, onDismiss: () -> Unit) {
 val ctx = LocalContext.current
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text(messageForUi("更新日志 · %s", version)) },
  text = {
   Column(Modifier.verticalScroll(rememberScrollState())) {
    Text(text.ifBlank { "暂无更新日志" }, style = MaterialTheme.typography.bodyMedium)
   }
  },
  dismissButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
  confirmButton = {
   TextButton(onClick = {
    Links.copy(ctx, Announcement.YUNDUO_APK)
    Toast.makeText(ctx, "已复制链接", Toast.LENGTH_SHORT).show()
   }) { Text("复制链接") }
   TextButton(onClick = { Links.open(ctx, Announcement.YUNDUO_APK) }) { Text("下载云朵") }
  },
 )
}
