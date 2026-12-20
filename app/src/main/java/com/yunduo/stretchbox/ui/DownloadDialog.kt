package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.Announcement
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.util.Links

private class Channel(
 val id: Int,
 val name: String,
 val desc: String,
 val url: String,
 val code: String? = null,
)

/** 下载渠道选择：UC 网盘 / 迅雷网盘，用户自己选；上次用的排在最前面 */
@Composable
fun DownloadDialog(settings: Settings, onDismiss: () -> Unit) {
 val ctx = LocalContext.current
 val all = listOf(
  Channel(1, "UC 网盘", "直接打开，不需要提取码", Announcement.URL),
  Channel(
   2, "迅雷网盘",
   messageForUi("提取码 %s（链接里已带上，没自动填就手动输入）", Announcement.XUNLEI_CODE),
   Announcement.URL_XUNLEI, Announcement.XUNLEI_CODE,
  ),
 )
 val ordered = all.sortedByDescending { it.id == settings.downloadChoice }
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text("选择下载渠道") },
  text = {
   Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
   ) {
    Text("两个渠道的内容一致，选哪个都行。请只从官方渠道下载。", style = MaterialTheme.typography.bodyMedium)
    ordered.forEach { ch ->
     val openIt = {
      settings.downloadChoice = ch.id
      settings.save()
      Links.open(ctx, ch.url)
      onDismiss()
     }
     AppCard(onClick = { openIt() }) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
         ch.name,
         style = MaterialTheme.typography.titleMedium,
         fontWeight = FontWeight.SemiBold,
         modifier = Modifier.weight(1f),
        )
        if (settings.downloadChoice == ch.id) {
         Text("上次使用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
       }
       Text(ch.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
       Row {
        TextButton(onClick = { openIt() }) { Text("打开") }
        TextButton(onClick = {
         Links.copy(ctx, ch.url)
         Toast.makeText(ctx, "已复制链接", Toast.LENGTH_SHORT).show()
        }) { Text("复制链接") }
        ch.code?.let { code ->
         TextButton(onClick = {
          Links.copy(ctx, code)
          Toast.makeText(ctx, "已复制提取码", Toast.LENGTH_SHORT).show()
         }) { Text("复制提取码") }
        }
       }
      }
     }
    }
   }
  },
  confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
 )
}
