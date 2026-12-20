package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/** 公告必须读满的秒数 */
const val ANNOUNCEMENT_WAIT_SECONDS = 10

/**
* 公告弹窗。
* mustWait = true（这版公告还没同意过）：不能点外面/返回键关闭，倒计时结束“同意”才能点，也可以选择“不同意并退出”。
* mustWait = false（同意过，从帮助里重新查看）：随时可以关闭。
*/
@Composable
fun AnnouncementDialog(
 mustWait: Boolean,
 onAgree: () -> Unit,
 onExit: () -> Unit,
 onDownload: () -> Unit,
 onHelp: () -> Unit,
) {
 var left by rememberSaveable { mutableIntStateOf(if (mustWait) ANNOUNCEMENT_WAIT_SECONDS else 0) }
 LaunchedEffect(Unit) {
  while (left > 0) {
   delay(1000)
   left -= 1
  }
 }
 val locked = mustWait && left > 0

 AppDialog(
  onDismissRequest = { if (!mustWait) onAgree() },
  properties = DialogProperties(dismissOnBackPress = !mustWait, dismissOnClickOutside = !mustWait),
  title = { Text(com.yunduo.stretchbox.i18n.appString(com.yunduo.stretchbox.R.string.announcement_title)) },
  text = {
   Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
   ) {
    repeat(3) {
     Text(com.yunduo.stretchbox.i18n.appString(com.yunduo.stretchbox.R.string.free_notice),
      color = MaterialTheme.colorScheme.error,
      fontWeight = FontWeight.Bold,
      style = MaterialTheme.typography.titleSmall)
    }
    Text(com.yunduo.stretchbox.i18n.appString(com.yunduo.stretchbox.R.string.free_notice_detail),
      style = MaterialTheme.typography.bodySmall)
    Text(
     "科技不是高高在上，而是服务于人人。",
     style = MaterialTheme.typography.titleSmall,
     fontWeight = FontWeight.SemiBold,
    )
    Text(
     "最近似乎有人在关注云朵工具箱，为了大家的使用安全，请注意：",
     style = MaterialTheme.typography.bodyMedium,
    )
    Text(
     "1. 请只通过官方渠道下载，不要使用来路不明的安装包、转发文件或第三方修改版。\n" +
      "2. 非官方渠道下载的版本，可能被改动或夹带不明内容，由此出现的任何问题，概不负责。\n" +
      "3. 使用 Root、改比例等功能前，请先阅读应用内的免责声明，自行评估风险。",
     style = MaterialTheme.typography.bodyMedium,
    )
    Text(
     "官方下载有 UC 网盘和迅雷网盘两个渠道，点下面的“下载更新”自己选。第一次用可以先看“使用说明”。",
     style = MaterialTheme.typography.bodyMedium,
    )
    Text("感谢大家一直以来的支持。", style = MaterialTheme.typography.bodyMedium)
    Row {
     TextButton(onClick = onDownload) { Text("下载更新") }
     TextButton(onClick = onHelp) { Text("使用说明") }
    }
    if (locked) {
     Text(
      messageForUi("请先阅读公告，%s 秒后可以点“同意”。", left),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.primary,
     )
    }
   }
  },
  confirmButton = {
   TextButton(onClick = onAgree, enabled = !locked) {
    Text(
     when {
      locked -> messageForUi("同意（%s）", left)
      mustWait -> "我已阅读并同意"
      else -> "知道了"
     },
    )
   }
  },
  dismissButton = {
   if (mustWait) TextButton(onClick = onExit) { Text("不同意并退出") }
  },
 )
}
