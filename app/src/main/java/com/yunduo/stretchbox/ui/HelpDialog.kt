package com.yunduo.stretchbox.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private class HelpItem(val title: String, val body: String)

private val HELP_ITEMS = listOf(
 HelpItem(
  "快速上手",
  "1. 先让服务跑起来：Shizuku、Root、内置无线 ADB 三选一，首页状态卡显示“工作中”或“Root 可用”就行；用 LSP 启动则不需要，见“LSP 启动”一条。\n" +
   "2. 在首页点“游戏”选要运行的游戏，再选画面比例。\n" +
   "3. 点右下角“进入容器并启动”。容器里没有按钮，用系统手势退出。",
 ),
 HelpItem(
  "四种启动方式",
  "Shizuku：先在 Shizuku 应用里启动服务，回到本应用点首页状态卡授权。\n\n" +
   "Root：点首页状态卡，阅读并同意免责声明后才会申请 Root；不同意就不会申请任何 Root 权限。\n\n" +
   "内置无线 ADB：没有 Shizuku 也没有 Root 时用，需要 Android 11 及以上并连着 Wi-Fi。" +
   "在“设置 → 连接方式”里先配对，再点“连接并启动服务”。重启手机后要重新点一次“连接并启动服务”，配对不用重做。\n\n" +
   "LSP：手机已有 LSPosed 时用，不需要上面三种服务，详见最后一条“LSP 启动”。",
 ),
 HelpItem(
  "画面与帧率",
  "系统刷新率与插帧：直接修改整个系统，需要服务已连接。只显示这块屏幕真正支持的档位，不支持的不会出现；" +
   "插帧开关按手机品牌探测，探测不到会提示。\n\n" +
   "刷新率只能让屏幕刷新得更快，游戏自己渲染不到那么高的帧率，画面也不会变多。\n\n" +
   "Root 直改比例：只需要 su，游戏退出后自动恢复；画面异常时点“立即恢复系统比例”。\n\n" +
   "增强分辨率、画面调节、滤镜只对虚拟屏模式生效。",
 ),
 HelpItem(
  "常见问题",
  "服务连不上：到“设置 → 关于与日志 → 查看历史日志”看原因，可以复制后发到反馈群。\n\n" +
   "比例没恢复：画面页点“立即恢复系统比例”，或在终端执行 wm size reset。\n\n" +
   "刷新率没变化：先确认服务已连接，再看屏幕是否支持该档位；系统省电模式会把刷新率改回去，可以重新点一次。\n\n" +
   "发热严重：降低增强分辨率的倍率，或关闭提升帧率模式。",
 ),
 HelpItem(
  "公告与安全提示",
  "科技不是高高在上，而是服务于人人。\n\n" +
   "1. 请只通过官方渠道下载，不要使用来路不明的安装包、转发文件或第三方修改版。\n" +
   "2. 非官方渠道下载的版本，可能被改动或夹带不明内容，由此出现的任何问题，概不负责。\n" +
   "3. 使用 Root、改比例、改刷新率等功能前，请先阅读应用内的免责声明，自行评估风险。\n\n" +
   "感谢大家一直以来的支持。",
 ),
 HelpItem(
  "LSP 启动（Xposed 模块）",
  "原理：本应用同时是一个 LSPosed 模块。启用后它会注入游戏进程，把游戏主画面（SurfaceView）的缓冲区改成你选的比例，" +
   "再由系统拉伸铺满屏幕，并把触摸坐标按比例换算回去（可微调偏移和缩放）。不经过虚拟屏，也不改系统显示大小。\n\n" +
   "步骤：\n" +
   "1. 在 LSPosed 管理器的“模块”里启用“云朵工具箱”。\n" +
   "2. 作用域里勾选要拉伸的游戏；建议同时勾选本应用，首页才能显示“已激活”。\n" +
   "3. “设置 → 连接方式”打开“LSP 启动”，首页选游戏，“画面”页选比例。\n" +
   "4. 点“进入容器并启动”，本应用会直接启动游戏。\n\n" +
   "注意：\n" +
   "· 游戏必须在启用模块后重新启动。已经在后台的游戏要先手动结束；Shizuku、内置 ADB 或 Root 已连接时，本应用会自动先结束它。\n" +
   "· 每个窗口优先处理较大的可见画面，同一窗口内的小视频不会接管主画面的触摸比例。\n" +
   "· 游戏自带的分辨率缩放会被这里的比例覆盖。\n" +
   "· 只支持用 SurfaceView 渲染的游戏（Unity、虚幻等大多数手游）；不支持的游戏没有任何效果，可以在 LSPosed 日志里搜索 StretchBox 查看原因。\n" +
   "· 触点偏移时，先在“画面 → LSP 模式”开启触摸坐标修正，重置触摸微调并强行停止游戏后重启。已有校准值会保留，直到手动重置。\n" +
   "· 加载界面是拉伸的、进游戏后又变回正常：说明游戏自己重设了渲染尺寸，先试“同步修改屏幕尺寸（实验）”；还不行请把 LSPosed 日志里 StretchBox 开头的几行发给开发者。\n" +
   "· 设置通过 LSPosed 的共享设置传给模块，读不到时保留游戏原始画面和触摸。改完比例需要彻底退出并重新启动游戏。\n" +
   "· 风险：注入游戏进程属于修改客户端的行为，比虚拟屏模式更容易被反作弊发现，可能导致警告或封号，请自行评估。",
 ),
)

/** 说明中心：每一条都能点开 / 收起 */
@Composable
fun HelpCenterDialog(initial: Int, onDismiss: () -> Unit, onDownload: () -> Unit) {
 var open by remember { mutableIntStateOf(initial.coerceIn(0, HELP_ITEMS.lastIndex)) }
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text("使用说明") },
  text = {
   Column(Modifier.verticalScroll(rememberScrollState())) {
    HELP_ITEMS.forEachIndexed { i, item ->
     val expanded = open == i
     Column(
      Modifier
       .fillMaxWidth()
       .clip(RoundedCornerShape(12.dp))
       .clickable { open = if (expanded) -1 else i }
       .padding(vertical = 10.dp, horizontal = 4.dp),
     ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
       Text(
        item.title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
       )
       Text(
        if (expanded) "收起" else "展开",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
       )
      }
      if (expanded) {
       Spacer(Modifier.height(6.dp))
       Text(item.body, style = MaterialTheme.typography.bodyMedium)
      }
     }
     if (i < HELP_ITEMS.lastIndex) HorizontalDivider()
    }
   }
  },
  confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
  dismissButton = { TextButton(onClick = onDownload) { Text("下载更新") } },
 )
}
