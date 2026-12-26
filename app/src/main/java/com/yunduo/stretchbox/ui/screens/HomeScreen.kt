package com.yunduo.stretchbox.ui.screens

import com.yunduo.stretchbox.i18n.messageForUi
import com.yunduo.stretchbox.ui.components.AstraMark
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.barInset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.AppInfo
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.data.ResBoost
import com.yunduo.stretchbox.data.refreshRateLabel
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.shizuku.ShizukuState
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.AppIcon
import com.yunduo.stretchbox.ui.components.AppPickerDialog
import com.yunduo.stretchbox.ui.components.InfoRow
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.StatCard
import com.yunduo.stretchbox.ui.components.StatusCard
import kotlin.math.roundToInt

private class StatusStyle(
 val icon: ImageVector,
 val title: String,
 val subtitle: String,
 val container: Color,
 val content: Color,
)

@Composable
fun HomeScreen(
 settings: Settings,
 shizuku: ShizukuState,
 device: DeviceInfo,
 apps: List<AppInfo>,
 onStatusClick: () -> Unit,
 modifier: Modifier = Modifier,
) {
 var showPicker by remember { mutableStateOf(false) }
 val selectedApp = apps.firstOrNull { it.pkg == settings.pkg }

 AdaptiveColumn(
 modifier = modifier
  .verticalScroll(rememberScrollState()).barInset()
  .padding(horizontal = 16.dp, vertical = 8.dp),
) {
// ---- 状态卡 + 两个数据卡（对应 KernelSU 首页顶部） ----
val colors = MaterialTheme.colorScheme
val style = if (settings.lspMode) {
 val on = com.yunduo.stretchbox.lsp.LspStatus.isActive()
 StatusStyle(
  icon = if (on) Icons.Filled.CheckCircle else Icons.Filled.Warning,
  title = "LSP 模式",
  subtitle = if (on) "模块已在 LSPosed 激活，点“进入”直接启动游戏" else "未检测到激活。请在 LSPosed 启用本模块并勾选游戏（也勾选本应用才能显示“已激活”），点击查看说明",
  container = if (on) colors.primaryContainer else colors.tertiaryContainer,
  content = if (on) colors.onPrimaryContainer else colors.onTertiaryContainer,
 )
} else when (shizuku.status) {
 ServiceClient.Status.READY -> StatusStyle(
  icon = if (shizuku.serviceBound) Icons.Filled.CheckCircle else Icons.Filled.Warning,
  title = if (shizuku.serviceBound) "工作中" else "未就绪",
  subtitle = buildString {
   if (!shizuku.serviceBound && settings.launchMode == 1) {
    val message = when (shizuku.phase) {
     ServiceClient.Phase.BINDING -> "Shizuku 已授权，正在连接虚拟屏"
     ServiceClient.Phase.RETRYING -> "正在重新连接虚拟屏（2/2）"
     ServiceClient.Phase.SHELL -> "正在通过 Shell 直连虚拟屏"
     ServiceClient.Phase.FAILED -> "虚拟屏未连接，点此选择连接方式"
     else -> "正在检查服务"
    }
    append(com.yunduo.stretchbox.i18n.AppLanguage.text(message))
    return@buildString
   }
   append(when {
    ServiceClient.usingShell -> com.yunduo.stretchbox.i18n.AppLanguage.text("Shell 直连")
    ServiceClient.adbMode -> com.yunduo.stretchbox.i18n.AppLanguage.text("内置 ADB")
    else -> "Shizuku"
   })
   if (shizuku.version > 0) append(" v${shizuku.version}")
   shizuku.mode?.let { append(" · $it") }
  },
  container = colors.primaryContainer,
  content = colors.onPrimaryContainer,
 )
 ServiceClient.Status.NO_PERMISSION -> StatusStyle(
  icon = Icons.Filled.Warning,
  title = "未授权",
  subtitle = "点击授权本应用",
  container = colors.tertiaryContainer,
  content = colors.onTertiaryContainer,
 )
 ServiceClient.Status.ROOT_READY -> StatusStyle(
  icon = Icons.Filled.CheckCircle,
  title = "Root 可用",
  subtitle = when {
   settings.rootDirect -> "Root 直改比例"
   shizuku.serviceBound -> "Root 虚拟屏已连接"
   ServiceClient.rootStarting -> "正在通过 Root 启动服务…"
   else -> "点击通过 root 启动服务"
  },
  container = colors.primaryContainer,
  content = colors.onPrimaryContainer,
 )
 ServiceClient.Status.SHIZUKU_NOT_RUNNING -> StatusStyle(
  icon = Icons.Filled.Warning,
  title = "未运行",
  subtitle = when (settings.launchMode) {
   0 -> "内置 ADB 未连接，点此重连。已配对可直接连接并启动"
   2 -> "请检查 Root 授权后重试"
   else -> "请先连接并授权 Shizuku，或使用 root"
  },
  container = colors.errorContainer,
  content = colors.onErrorContainer,
 )
}
val w = settings.widthText.toIntOrNull()
val h = settings.heightText.toIntOrNull()
val resText = if (w != null && h != null) {
 val actual = ResBoost.apply(w, h, device.densityDpi, settings.resScale)
 "${actual.w}×${actual.h}"
} else "—"

Row(
 modifier = Modifier
  .fillMaxWidth()
  .height(176.dp),
 horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
 StatusCard(
  icon = style.icon,
  title = style.title,
  subtitle = style.subtitle,
  containerColor = style.container,
  contentColor = style.content,
  onClick = onStatusClick,
  modifier = Modifier
   .weight(1f)
   .fillMaxHeight(),
 )
 Column(
  modifier = Modifier
   .weight(1f)
   .fillMaxHeight(),
  verticalArrangement = Arrangement.spacedBy(12.dp),
 ) {
  StatCard(
   label = "虚拟屏分辨率",
   value = resText,
   modifier = Modifier
    .weight(1f)
    .fillMaxWidth(),
  )
  StatCard(
   label = "目标刷新率",
   value = refreshRateLabel(settings.refreshHz),
   modifier = Modifier
    .weight(1f)
    .fillMaxWidth(),
  )
 }
}

// ---- 游戏 ----
AppCard(onClick = { showPicker = true }) {
 SectionTitle("游戏")
 Row(
  modifier = Modifier
   .fillMaxWidth()
   .padding(horizontal = 20.dp, vertical = 12.dp),
  verticalAlignment = Alignment.CenterVertically,
 ) {
  if (selectedApp != null) {
   AppIcon(selectedApp.pkg, size = 48.dp)
   Spacer(Modifier.width(16.dp))
   Column(Modifier.weight(1f)) {
    Text(
     text = selectedApp.label,
     translate = false,
     style = MaterialTheme.typography.titleMedium,
     maxLines = 1,
     overflow = TextOverflow.Ellipsis,
    )
    Text(
     text = selectedApp.pkg,
     style = MaterialTheme.typography.bodySmall,
     color = MaterialTheme.colorScheme.onSurfaceVariant,
     maxLines = 1,
     overflow = TextOverflow.Ellipsis,
    )
   }
  } else {
   Text(
    text = "点击选择要运行的游戏",
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
   )
  }
 }
}

if (settings.panelEnabled) {
 val entry = when {
  settings.originalRatio && settings.launchMode == 3 -> "原比例滤镜需切换到虚拟屏启动。"
  settings.lspMode || settings.launchMode == 3 -> "LSP 直启不支持面板，切换到虚拟屏启动后可用。"
  settings.launchMode == 2 && settings.rootDirect -> "要使用游戏面板，请在「画面」关闭 Root 直改比例。"
  settings.panelHandle -> "游戏面板 · 三击音量键或点屏幕右侧把手"
  else -> "游戏面板 · 三击音量键打开或收起"
 }
 Text(entry, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
  modifier = Modifier.padding(horizontal = 8.dp))
}

// ---- 设备信息（对应 KernelSU 首页下方的信息卡） ----
AppCard {
 Spacer(Modifier.height(4.dp))
 InfoRow(if (ServiceClient.adbMode) "内置 ADB" else "Shizuku / Root", shizukuSummary(shizuku))
 InfoRow("虚拟屏服务", if (shizuku.serviceBound) "已绑定" else "未绑定")
 InfoRow("设备型号", device.model)
 InfoRow("系统版本", device.androidVersion)
 InfoRow(
  "屏幕",
  messageForUi("%s×%s · %s dpi · 最高 %s Hz", device.screenLong, device.screenShort, device.densityDpi, device.maxRefreshRate.roundToInt()),
 )
 Spacer(Modifier.height(4.dp))
}

AstraMark(Modifier.padding(vertical = 8.dp), compact = true)

// 给悬浮的“启动”按钮留出空间
Spacer(Modifier.height(80.dp))
 }

 if (showPicker) {
AppPickerDialog(
 apps = apps,
 selected = settings.pkg,
 onSelect = {
  settings.selectGame(it.pkg)
  showPicker = false
 },
 onDismiss = { showPicker = false },
)
 }
}

private fun shizukuSummary(s: ShizukuState): String = when (s.status) {
 ServiceClient.Status.SHIZUKU_NOT_RUNNING -> "未运行"
 ServiceClient.Status.NO_PERMISSION -> "已运行，本应用未授权"
 ServiceClient.Status.READY -> buildString {
append(if (s.version > 0) "v${s.version}" else "已连接")
s.mode?.let { append(" · $it") }
 }
 ServiceClient.Status.ROOT_READY -> "Root 可用"
}
