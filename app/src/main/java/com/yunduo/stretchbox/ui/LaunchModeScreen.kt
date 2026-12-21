package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.R
import com.yunduo.stretchbox.adb.AdbClient
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient

private class Mode(val id: Int, val icon: String, val title: String, val badge: String, val desc: String)

private val MODES = listOf(
 Mode(0, "🤖", "内置 ADB", "", "Android 11+，不需要电脑"),
 Mode(1, "🔗", "Shizuku", "", "先在 Shizuku 里启动服务"),
 Mode(2, "🔑", "Root", "需要 Root", "使用 su，首次需同意声明"),
 Mode(3, "🧩", "LSP 启动", "需要 LSPosed", "注入游戏改比例，不用虚拟屏"),
)

/** 启动页：上方是软件图标，下方选择启动方式。选好后进入主界面，顶栏“切换”可以回到这里。 */
@Composable
fun LaunchModeScreen(settings: Settings, onChoose: (Int) -> Unit) {
 var showAdb by remember { mutableStateOf(false) }
 Box(
  modifier = Modifier
   .fillMaxSize()
   .background(MaterialTheme.colorScheme.background)
   .systemBarsPadding(),
  contentAlignment = Alignment.Center,
 ) {
  Column(
   modifier = Modifier
    .fillMaxWidth()
    .widthIn(max = 480.dp)
    .verticalScroll(rememberScrollState())
    .padding(horizontal = 24.dp, vertical = 16.dp),
   horizontalAlignment = Alignment.CenterHorizontally,
  ) {
   Image(
    painter = painterResource(R.drawable.icon),
    contentDescription = null,
    modifier = Modifier.size(120.dp).clip(RoundedCornerShape(28.dp)),
   )
   Spacer(Modifier.height(16.dp))
   Text("云朵工具箱", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
   Spacer(Modifier.height(28.dp))
   Text("选择启动方式", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
   Spacer(Modifier.height(8.dp))
   MODES.forEach { m ->
    ModeRow(m, last = settings.launchMode == m.id) {
     if (m.id == 0) showAdb = true else onChoose(m.id)
    }
   }
  }
 }
 if (showAdb) {
  AdbConnectionDialog(onDismiss = { showAdb = false }, onEnter = { showAdb = false; onChoose(0) })
 }
}

@Composable
private fun ModeRow(m: Mode, last: Boolean, onClick: () -> Unit) {
 Row(
  modifier = Modifier
   .fillMaxWidth()
   .clip(RoundedCornerShape(16.dp))
   .clickable(onClick = onClick)
   .padding(horizontal = 12.dp, vertical = 14.dp),
  verticalAlignment = Alignment.CenterVertically,
 ) {
  Box(
   modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
   contentAlignment = Alignment.Center,
  ) { Text(m.icon, fontSize = 22.sp) }
  Spacer(Modifier.width(14.dp))
  Column(Modifier.weight(1f)) {
   Row(verticalAlignment = Alignment.CenterVertically) {
    Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (last || m.badge.isNotBlank()) Spacer(Modifier.width(8.dp))
    if (last || m.badge.isNotBlank()) Text(
     if (last) "上次使用" else m.badge,
     style = MaterialTheme.typography.labelSmall,
     color = if (last) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
     modifier = Modifier
      .clip(RoundedCornerShape(8.dp))
      .background(if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer)
      .padding(horizontal = 8.dp, vertical = 2.dp),
    )
   }
   Text(m.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
 }
}

/** 配对和连接分别填写系统显示的地址。配对码只存在于当前对话框内存。 */
@Composable
fun AdbConnectionDialog(onDismiss: () -> Unit, onEnter: () -> Unit = {}) {
 val ctx = LocalContext.current
 val scope = rememberCoroutineScope()
 var msg by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 var manual by rememberSaveable { mutableStateOf(false) }
 var pairAddress by rememberSaveable { mutableStateOf("") }
 var connectAddress by rememberSaveable { mutableStateOf("") }
 var code by remember { mutableStateOf("") }
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text("内置 ADB") },
  text = {
   Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
       verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(msg.ifBlank { "先配对，再连接并启动服务。两步使用的端口通常不同。" })
    TextButton(enabled = !busy, onClick = { manual = !manual }) {
     Text(if (manual) "收起手动配对" else "自动发现失败？手动填写地址")
    }
    if (manual) {
     Text("保持系统「使用配对码配对设备」窗口打开。可以分屏填写，也可使用通知栏配对。")
     OutlinedTextField(value = pairAddress, onValueChange = { pairAddress = it },
      label = { Text("配对窗口的 IP:端口") }, singleLine = true, enabled = !busy)
     OutlinedTextField(value = code, onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(6) },
      label = { Text("6 位配对码") }, singleLine = true, enabled = !busy)
     TextButton(enabled = !busy && code.length == 6, onClick = {
      busy = true
      msg = "正在配对…"
      val enteredCode = code
      scope.launch {
       try {
        val error = withContext(Dispatchers.IO) {
            runCatching { AdbClient.pair(ctx, enteredCode, pairAddress.trim()) }
                .getOrElse { messageForUi("配对异常：%s", it.javaClass.simpleName) }
        }
        code = ""
        msg = error ?: "配对成功。接下来填写无线调试主页面的连接地址，再点「连接并启动」。"
       } finally { busy = false }
      }
     }) { Text("使用配对码配对") }
     OutlinedTextField(value = connectAddress, onValueChange = { connectAddress = it },
      label = { Text("无线调试主页面的 IP:连接端口") }, singleLine = true, enabled = !busy)
     Text("地址留空时自动发现。连接端口请勿填成配对端口。")
    }
   }
  },
  confirmButton = {
   Column {
    TextButton(enabled = !busy, onClick = {
     if (!AdbClient.startPairing(ctx)) {
      msg = "通知已关闭。可允许通知后重试，也可用上方手动配对。"
      manual = true
     }
    }) { Text("通知栏配对") }
    TextButton(enabled = !busy, onClick = {
     busy = true
     ServiceClient.selectMode(0)
     msg = "正在连接 ADB 并启动工具箱服务…"
     scope.launch {
      try {
       val err = withContext(Dispatchers.IO) {
        runCatching { AdbClient.connectAndStart(ctx, if (manual) connectAddress.trim() else "") }
            .getOrElse { messageForUi("连接异常：%s", it.javaClass.simpleName) }
       }
       if (err == null && ServiceClient.adbAlive()) {
        msg = "ADB 和工具箱服务均已连接"
        onEnter()
       } else msg = err ?: "服务尚未确认连接，请重试并查看日志。"
      } finally { busy = false }
     }
    }) { Text(if (busy) "处理中…" else "连接并启动") }
   }
  },
  dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
 )
}
