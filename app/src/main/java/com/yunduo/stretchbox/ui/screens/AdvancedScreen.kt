package com.yunduo.stretchbox.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.adb.AdbClient
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.ChipRow
import com.yunduo.stretchbox.ui.components.ClickRow
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.ui.components.HueSwatches
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.SliderRow
import com.yunduo.stretchbox.ui.components.SwitchRow
import kotlin.concurrent.thread
import kotlin.math.roundToInt

const val FEEDBACK_GROUP = "1132886263"

/**
* 设置页：按用途分成 5 组——连接方式 / 游戏启动 / 游戏中显示 / 外观 / 关于与日志。
* 说明与帮助已移入工具页（ToolsScreen → 帮助）。
*/
@Composable
fun AdvancedScreen(
 settings: Settings,
 device: DeviceInfo,
 onCopy: (String) -> Unit,
 modifier: Modifier = Modifier,
) {
 val ctx = LocalContext.current
 var adbMsg by remember { mutableStateOf("") }
 var adbBusy by remember { mutableStateOf(false) }
 val monetOk = android.os.Build.VERSION.SDK_INT >= 31
 val openHelp = { index: Int ->
  settings.helpIndex = index
  settings.showHelp = true
 }

 AdaptiveColumn(
  modifier = modifier
   .verticalScroll(rememberScrollState())
   .padding(horizontal = 16.dp, vertical = 8.dp),
 ) {
  // ---------- 1. 更新（仿 KernelSU） ----------
  AppCard {
   SectionTitle("更新")
   SwitchRow(
    title = "检查更新",
    summary = "在应用启动后自动检查是否有最新版",
    checked = settings.autoCheckUpdate,
    onCheckedChange = { settings.autoCheckUpdate = it },
    supporting = true,
   )
   ClickRow(
    title = "立即检查更新",
    summary = if (settings.updateAvailable.isNotEmpty()) "发现新版本：" + settings.updateAvailable else if (settings.updateSkips > 0) "已跳过 ${settings.updateSkips} 个版本" else "联网查看是否有新版本",
    onClick = { settings.showUpdate = true },
    badge = settings.updateAvailable.isNotEmpty() || settings.updateSkips > 0,
   )
   Spacer(Modifier.height(8.dp))
  }
  // ---------- 2. 游戏启动 ----------
  AppCard {
   SectionTitle("游戏启动")
   SwitchRow(
    title = "启动前强制停止游戏",
    summary = "推荐开启，避免游戏进程留在主屏",
    checked = settings.forceStop,
    onCheckedChange = { settings.forceStop = it },
   )
   SwitchRow(
    title = "按游戏单独保存配置",
    summary = "每款游戏记住自己的分辨率、比例、帧率、锐化、陀螺仪等设置，切换游戏自动载入",
    checked = settings.perGame,
    onCheckedChange = { settings.perGame = it },
   )
   Spacer(Modifier.height(8.dp))
  }

  // ---------- 3. 游戏中显示 ----------
  AppCard {
   SectionTitle("游戏中显示")
   SwitchRow(
    title = "悬浮显示帧率",
    summary = "进游戏后显示帧率小窗；位置可在「滤镜」页的预览里拖动调整",
    checked = settings.showFps,
    onCheckedChange = { settings.showFps = it },
   )
   SwitchRow(
    title = "局内锁定帧率窗位置",
    summary = "锁定后小窗不能被拖走，只显示、不误触",
    checked = settings.fpsLock,
    enabled = settings.showFps,
    onCheckedChange = { settings.fpsLock = it },
   )
   SwitchRow(
    title = "通知栏显示性能",
    summary = "帧率、功率、CPU、GPU 占用、电池温度；GPU 因机型而异",
    checked = settings.showStats,
    onCheckedChange = { settings.showStats = it },
   )
   SwitchRow(
    title = "运行日志窗口（含陀螺仪诊断）",
    summary = "进入游戏后在容器内显示详细的实时日志，可滚动、复制，点 ✕ 手动关闭",
    checked = settings.showLog,
    onCheckedChange = { settings.showLog = it },
   )
   SwitchRow(
    title = "过热提醒",
    summary = "游戏中电池温度达到设定值时弹通知提醒，建议降低倍率或让手机休息",
    checked = settings.tempAlert,
    onCheckedChange = { settings.tempAlert = it },
   )
   if (settings.tempAlert) {
    SliderRow(
     title = "提醒温度",
     valueText = "${settings.tempLimit.roundToInt()} ℃",
     value = settings.tempLimit,
     onValueChange = { settings.tempLimit = it },
     valueRange = 38f..50f,
    )
   }
   Spacer(Modifier.height(8.dp))
  }

  // ---------- 4. 外观 ----------
  AppCard {
   SectionTitle("外观")
   ChipRow(
    items = listOf(0 to "跟随系统", 1 to "浅色", 2 to "深色"),
    isSelected = { it.first == settings.themeMode },
    label = { it.second },
    onClick = { settings.themeMode = it.first },
   )
   SwitchRow(
    title = "莫奈取色",
    summary = if (monetOk) "辅色跟随系统壁纸" else "需要 Android 12 及以上",
    checked = settings.monet && monetOk,
    onCheckedChange = { settings.monet = it },
    enabled = monetOk,
   )
   HueSwatches(
    hues = listOf(0f, 25f, 45f, 150f, 180f, 215f, 270f, 330f),
    selected = if (settings.monet && monetOk) null else settings.accentHue,
    onPick = {
     settings.monet = false
     settings.accentHue = it
    },
   )
   SwitchRow(
    title = "纯黑深色（AMOLED）",
    summary = "深色模式下背景用纯黑，OLED 屏更省电",
    checked = settings.amoled,
    onCheckedChange = { settings.amoled = it },
   )
   if (!(settings.monet && monetOk)) {
    SliderRow(
     title = "色相",
     valueText = "${settings.accentHue.roundToInt()}°",
     value = settings.accentHue,
     onValueChange = { settings.accentHue = it },
     valueRange = 0f..360f,
    )
    SliderRow(
     title = "饱和度",
     valueText = "${(settings.accentSat * 100).roundToInt()}%",
     value = settings.accentSat,
     onValueChange = { settings.accentSat = it },
     valueRange = 0.1f..1f,
    )
   }
   Spacer(Modifier.height(8.dp))
  }

  // ---------- 5. 关于 ----------
  AppCard {
   SectionTitle("关于")
   ClickRow(
    title = "版本",
    summary = device.appVersion,
   )
   ClickRow(
    title = "更新日志",
    summary = null,
    onClick = { settings.showChangelog = true },
   )
   ClickRow(
    title = "反馈 bug，获取最新版",
    summary = "QQ 群：$FEEDBACK_GROUP（点击复制群号）",
    onClick = { onCopy(FEEDBACK_GROUP) },
   )
   ClickRow(
    title = "赞助一下",
    summary = "支持开发，感谢你的鼓励",
    onClick = { settings.showSponsor = true },
   )
   Spacer(Modifier.height(8.dp))
  }

  // ---------- 6. 日志 ----------
  AppCard {
   SectionTitle("日志")
   ClickRow(
    title = "查看历史日志",
    summary = "日志保存在本机，退出或结束进程都不会删除，只有点“清空”才会清除",
    onClick = { settings.showLogDialog = true },
   )
   Spacer(Modifier.height(8.dp))
  }

  Spacer(Modifier.height(16.dp))
 }
}
