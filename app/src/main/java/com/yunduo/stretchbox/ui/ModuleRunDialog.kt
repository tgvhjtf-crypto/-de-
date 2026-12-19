package com.yunduo.stretchbox.ui

import android.content.ClipData
import android.content.ClipboardManager
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.yunduo.stretchbox.module.ModuleRunner
import com.yunduo.stretchbox.module.ModuleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 运行模块：弹出窗口显示运行输出；脚本跑完才能关闭（可复制输出、重新运行） */
@Composable
fun ModuleRunDialog(moduleId: String, fromShortcut: Boolean, onClose: () -> Unit) {
 val ctx = LocalContext.current
 var output by remember(moduleId) { mutableStateOf("") }
 var running by remember(moduleId) { mutableStateOf(true) }
 var round by remember(moduleId) { mutableIntStateOf(0) }
 val title = remember(moduleId) { ModuleStore.get(ctx, moduleId)?.name ?: moduleId }

 LaunchedEffect(moduleId, round) {
  running = true
  output = ""
  val text = withContext(Dispatchers.IO) {
   ModuleRunner.run(ctx, moduleId, if (fromShortcut) 25 else 2)
  }
  output = text
  running = false
 }

 AppDialog(
  onDismissRequest = { if (!running) onClose() },
  properties = DialogProperties(dismissOnBackPress = !running, dismissOnClickOutside = false),
  title = { Text(title) },
  text = {
   Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
    if (running) {
     Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
     ) {
      CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
      Text("正在运行…")
     }
    } else {
     Text(
      output,
      fontFamily = FontFamily.Monospace,
      fontSize = 12.sp,
     )
    }
   }
  },
  confirmButton = {
   TextButton(onClick = onClose, enabled = !running) { Text("关闭") }
  },
  dismissButton = {
   Row {
    TextButton(
     onClick = {
      ctx.getSystemService(ClipboardManager::class.java)
       .setPrimaryClip(ClipData.newPlainText("module", output))
      Toast.makeText(ctx, "已复制输出", Toast.LENGTH_SHORT).show()
     },
     enabled = !running,
    ) { Text("复制") }
    TextButton(onClick = { round += 1 }, enabled = !running) { Text("重新运行") }
   }
  },
 )
}
