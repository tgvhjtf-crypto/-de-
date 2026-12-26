package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.yunduo.stretchbox.data.Announcement
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.util.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
* 检查更新：打开就自动检查。
* 有新版本时，点“稍后”或关闭弹窗算跳过该版本；同一版本重复跳过只计 1 次，全局累计跳过 Announcement.FORCE_AFTER_SKIPS 个版本更新（所有版本共享，不清零）后变成强制更新，
* 弹窗不能关闭，只能去下载或退出应用。计数不会清零。
*/
@Composable
fun UpdateDialog(settings: Settings, currentVersion: String, onDismiss: () -> Unit) {
 val ctx = LocalContext.current
 var result by remember { mutableStateOf<UpdateChecker.Result?>(null) }
 var round by remember { mutableIntStateOf(0) }
 LaunchedEffect(round) {
  result = null
  val res = withContext(Dispatchers.IO) { UpdateChecker.check(ctx, currentVersion) }
  if (res.ok) settings.updateAvailable = if (res.hasNew) res.latest else ""
  result = res
 }
 val r = result
 val hasNew = r != null && r.ok && r.hasNew
 val limit = Announcement.FORCE_AFTER_SKIPS
 val forced = hasNew && settings.updateSkips >= limit

 val skip = {
  // 同一个版本只累计一次；累计跳过 3 个不同版本后立即强制更新。
  if (hasNew && settings.lastSkippedVersion != r.latest) {
   settings.updateSkips += 1
   settings.lastSkippedVersion = r.latest
   settings.save()
  }
  // 达到上限后保留弹窗，重新组合时 forced=true，不能继续跳过。
  if (settings.updateSkips < limit) onDismiss()
 }
 val openDownload = {
  settings.showDownload = true
 }

 AppDialog(
  onDismissRequest = { if (!forced) skip() },
  properties = DialogProperties(dismissOnBackPress = !forced, dismissOnClickOutside = !forced),
  title = { Text(if (forced) "需要更新" else "检查更新") },
  text = {
   Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
   ) {
    Text(messageForUi("当前版本：%s", currentVersion), style = MaterialTheme.typography.bodyMedium)
    when {
     r == null -> Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
     ) {
      CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
      Text("正在检查…", style = MaterialTheme.typography.bodyMedium)
     }
     !r.ok -> Text(
      messageForUi("检查失败：%s", r.error),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.error,
     )
     r.hasNew -> {
      Text(
       messageForUi("发现新版本：%s", r.latest),
       style = MaterialTheme.typography.titleSmall,
       fontWeight = FontWeight.SemiBold,
      )
      if (r.notes.isNotBlank()) {
       Text(
        r.notes.take(600),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
       )
      }
      Text("请只从官方渠道下载安装。", style = MaterialTheme.typography.bodySmall)
      if (forced) {
       Text(
        messageForUi("你已累计跳过 %s 个版本更新，请更新到最新版后再继续使用。", limit),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
       )
      } else {
       val left = limit - settings.updateSkips
       Text(
        messageForUi("已跳过 %s 个不同版本，再跳过 %s 个版本将强制更新。", settings.updateSkips, left),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
       )
      }
     }
     else -> {
      if (r.ok && !r.hasNew && (settings.updateSkips > 0 || settings.updateAvailable.isNotEmpty())) {
       settings.updateAvailable = ""
       settings.updateSkips = 0
       settings.lastSkippedVersion = ""
       settings.save()
      }
      Text(messageForUi("已经是最新版本（线上最新：%s）。", r.latest), style = MaterialTheme.typography.bodyMedium)
     }
    }
   }
  },
  confirmButton = {
   when {
    r == null -> TextButton(onClick = onDismiss) { Text("取消") }
    !r.ok -> TextButton(onClick = { round++ }) { Text("重试") }
    r.hasNew -> TextButton(onClick = { openDownload() }) { Text("去更新") }
    else -> TextButton(onClick = onDismiss) { Text("好的") }
   }
  },
  dismissButton = {
   Row {
    if (r != null && r.ok && r.hasNew) {
     if (forced) {
      TextButton(onClick = { (ctx as? Activity)?.finish() }) { Text("退出应用") }
     } else {
      TextButton(onClick = { skip() }) { Text("跳过") }
     }
    }
    if (r != null && !r.ok) {
     TextButton(onClick = { settings.showDownload = true }) { Text("下载渠道") }
     TextButton(onClick = onDismiss) { Text("关闭") }
    }
   }
  },
 )
}
