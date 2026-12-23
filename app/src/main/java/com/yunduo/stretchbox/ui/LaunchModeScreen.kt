package com.yunduo.stretchbox.ui

import com.yunduo.stretchbox.i18n.messageForUi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import com.yunduo.stretchbox.ui.components.ChoiceIcon
import com.yunduo.stretchbox.ui.components.ChoiceRow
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
import com.yunduo.stretchbox.R
import com.yunduo.stretchbox.adb.AdbClient
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient

private data class Mode(val id: Int, val title: String, val desc: String)
private val MODES = listOf(
 Mode(0, "内置 ADB", "Android 11+，不需要电脑"),
 Mode(1, "Shizuku", "先在 Shizuku 里启动服务"),
 Mode(2, "Root", "使用 su，首次需同意声明"),
 Mode(3, "LSP 启动", "需要 LSPosed"),
)

/** 启动页：上方是软件图标，下方选择启动方式。选好后进入主界面，顶栏“切换”可以回到这里。 */
@Composable
fun LaunchModeScreen(settings: Settings, onChoose: (Int) -> Unit) {
 var selected by rememberSaveable { mutableStateOf(settings.launchMode) }
 var showAdb by rememberSaveable { mutableStateOf(false) }
 Box(
  modifier = Modifier
   .fillMaxSize()
   .background(MaterialTheme.colorScheme.background)
   .systemBarsPadding(),
  contentAlignment = Alignment.Center,
 ) {
  Column(
   modifier = Modifier
    .widthIn(max = 480.dp)
    .fillMaxWidth()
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
   val current = MODES.firstOrNull { it.id == selected } ?: MODES[1]
   com.yunduo.stretchbox.ui.components.AppCard(Modifier.fillMaxWidth()) {
    ChoiceRow("选择启动方式", current.desc, ChoiceIcon.Settings, MODES,
        { it == current }, { it.title }, { selected = it.id })
   }
   Spacer(Modifier.height(16.dp))
   androidx.compose.material3.Button(
    onClick = { if (current.id == 0) showAdb = true else onChoose(current.id) },
    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
   ) { Text(if (current.id == 0) "内置 ADB 配对与连接" else "继续") }
  }
 }
 if (showAdb) {
  AdbConnectionDialog(onDismiss = { showAdb = false }, onEnter = { showAdb = false; onChoose(0) })
 }
}

/** 配对和连接分别填写系统显示的地址。配对码只存在于当前对话框内存。 */
@Composable
fun AdbConnectionDialog(onDismiss: () -> Unit, onEnter: () -> Unit) {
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
     msg = "正在连接 ADB 并启动工具箱服务…"
     scope.launch {
      val previous = ServiceClient.selectedMode
      ServiceClient.selectMode(0)
      var entered = false
      try {
       val err = withContext(Dispatchers.IO) {
        runCatching { AdbClient.connectAndStart(ctx, if (manual) connectAddress.trim() else "") }
            .getOrElse { messageForUi("连接异常：%s", it.javaClass.simpleName) }
       }
       if (err == null && ServiceClient.adbAlive()) {
        entered = true
        msg = "ADB 和工具箱服务均已连接"
        onEnter()
       } else msg = err ?: "服务尚未确认连接，请重试并查看日志。"
      } finally {
       if (!entered && ServiceClient.selectedMode == 0 && previous != 0) {
        ServiceClient.selectMode(previous)
        if (previous == 1) ServiceClient.bind(ctx.applicationContext)
       }
       busy = false
      }
     }
    }) { Text(if (busy) "处理中…" else "连接并启动") }
   }
  },
  dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
 )
}
