package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import com.yunduo.stretchbox.ui.components.ChoiceIcon
import com.yunduo.stretchbox.ui.components.ChoiceRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.Announcement
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.util.Links

private class Channel(
 val id: Int,
 val name: String,
 val desc: String,
 val url: String,
 val code: String? = null,
)

/** 下载渠道选择：GitHub / UC 网盘 / 迅雷网盘，用户自己选；默认选中上次使用的渠道 */
@Composable
fun DownloadDialog(settings: Settings, onDismiss: () -> Unit) {
 val ctx = LocalContext.current
 val all = listOf(
  Channel(0, "GitHub", "下载最新正式版 APK", Announcement.RELEASE_URL),
  Channel(1, "UC 网盘", "直接打开，不需要提取码", Announcement.URL),
  Channel(
   2, "迅雷网盘",
   messageForUi("提取码 %s（链接里已带上，没自动填就手动输入）", Announcement.XUNLEI_CODE),
   Announcement.URL_XUNLEI, Announcement.XUNLEI_CODE,
  ),
 )
 val selected = androidx.compose.runtime.saveable.rememberSaveable {
  androidx.compose.runtime.mutableIntStateOf(settings.downloadChoice)
 }
 val ch = all.firstOrNull { it.id == selected.intValue } ?: all.first()
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text("选择下载渠道") },
  text = {
   Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
   ) {
    ChoiceRow("下载渠道", "", ChoiceIcon.Display, all, { it == ch }, { it.name }, { selected.intValue = it.id })
    Text(ch.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
  },
  dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
  confirmButton = {
   TextButton(onClick = {
    settings.downloadChoice = ch.id
    settings.save()
    Links.open(ctx, ch.url)
    onDismiss()
   }) { Text("打开") }
  },
 )
}
