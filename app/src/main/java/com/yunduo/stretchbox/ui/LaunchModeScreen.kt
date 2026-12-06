package com.yunduo.stretchbox.ui

import android.widget.Toast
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import android.os.Handler
import android.os.Looper
import com.yunduo.stretchbox.R
import com.yunduo.stretchbox.adb.AdbClient
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient
import kotlin.concurrent.thread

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
  AdbDialog(onDismiss = { showAdb = false }, onEnter = { showAdb = false; onChoose(0) })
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

/** 内置无线 ADB：配对 → 连接并启动服务 → 进入 */
@Composable
private fun AdbDialog(onDismiss: () -> Unit, onEnter: () -> Unit) {
 val ctx = LocalContext.current
 var msg by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 AlertDialog(
  onDismissRequest = onDismiss,
  title = { Text("内置 ADB") },
  text = { Text(msg.ifBlank { "先“开始配对”，再“连接并启动”。" }) },
  confirmButton = {
   Row {
    TextButton(onClick = {
     if (!AdbClient.startPairing(ctx)) {
      Toast.makeText(ctx, "通知被关闭了，请先允许通知，否则无法输入配对码", Toast.LENGTH_LONG).show()
     }
    }) { Text("开始配对") }
    TextButton(enabled = !busy, onClick = {
     busy = true
     msg = "正在连接本机无线调试…"
     thread {
      val err = try {
       AdbClient.connectAndStart(ctx)
      } catch (t: Throwable) {
       "出错：" + (t.message ?: t.javaClass.simpleName)
      }
      Handler(Looper.getMainLooper()).post {
       busy = false
       if (err == null && ServiceClient.adbAlive()) {
        msg = "内置 ADB 已连接，正在进入…"
        onEnter()
       } else {
        msg = err ?: "连接结果未确认：请重新连接并查看日志"
       }
      }
     }
    }) { Text(if (busy) "连接中…" else "连接并启动") }
   }
  },
  dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
 )
}
