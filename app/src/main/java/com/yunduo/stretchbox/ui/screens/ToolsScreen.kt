package com.yunduo.stretchbox.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.ChipRow
import com.yunduo.stretchbox.ui.components.ClickRow
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.ui.components.SectionTitle

/** 工具页：监控概览 / 工具箱 / 备忘 / 帮助，用上面的切换行换页 */
@Composable
fun ToolsScreen(settings: Settings, onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
 var sub by rememberSaveable { mutableIntStateOf(0) }
 Column(modifier) {
  ChipRow(
   items = listOf(0 to "监控概览", 1 to "工具箱", 2 to "备忘", 3 to "帮助"),
   isSelected = { it.first == sub },
   label = { it.second },
   onClick = { sub = it.first },
  )
  Box(Modifier.weight(1f).fillMaxWidth()) {
   when (sub) {
    0 -> OverviewScreen(settings, onCopy, Modifier.fillMaxSize())
    1 -> ToolboxScreen(settings, onCopy, Modifier.fillMaxSize())
    2 -> MemoScreen(settings, Modifier.fillMaxSize())
    else -> HelpPane(settings, Modifier.fillMaxSize())
   }
  }
 }
}

/** 帮助页：使用帮助 / 更新与下载 / 其他，三组 */
@Composable
private fun HelpPane(settings: Settings, modifier: Modifier = Modifier) {
 AdaptiveColumn(
  modifier = modifier
   .verticalScroll(rememberScrollState())
   .padding(horizontal = 16.dp, vertical = 8.dp),
 ) {
  AppCard {
   SectionTitle("使用帮助")
   ClickRow(
    title = "使用说明",
    summary = "快速上手、三种启动方式、画面与帧率怎么用",
    onClick = { settings.helpIndex = 0; settings.showHelp = true },
   )
   ClickRow(
    title = "常见问题",
    summary = "服务连不上、比例没恢复、刷新率没变化、发热严重",
    onClick = { settings.helpIndex = 3; settings.showHelp = true },
   )
   ClickRow(
    title = "公告与安全提示",
    summary = "只从官方渠道下载，使用前请阅读免责声明",
    onClick = { settings.helpIndex = 4; settings.showHelp = true },
   )
   ClickRow(
    title = "查看公告",
    summary = "重新阅读启动公告全文",
    onClick = { settings.showAnnouncement = true },
   )
   Spacer(Modifier.height(8.dp))
  }
  AppCard {
   SectionTitle("更新与下载")
   ClickRow(
    title = "下载渠道",
    summary = "UC 网盘或迅雷网盘，自己选一个",
    onClick = { settings.showDownload = true },
   )
   Spacer(Modifier.height(8.dp))
  }
  AppCard {
   SectionTitle("其他")
   ClickRow(
    title = "开源许可",
    summary = "Shizuku、scrcpy、libadb-android、AndroidX 等开源项目的许可声明",
    onClick = { settings.showLicenses = true },
   )
   Spacer(Modifier.height(8.dp))
  }
 }
}
