package com.yunduo.stretchbox.ui

import android.view.Gravity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.yunduo.stretchbox.module.ModuleInfo
import com.yunduo.stretchbox.module.ModuleRunner
import com.yunduo.stretchbox.module.ModuleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
* 模块的“调节”面板：按 params.txt 生成滑块，presets.txt 生成预设按钮。
* 拖动时把值写进模块目录的 config.sh，再运行模块的 run.sh，效果实时生效。
* 面板贴在屏幕底部、不压暗背景，方便边调边看画面。
*/
@Composable
fun ModuleTuneDialog(module: ModuleInfo, onClose: () -> Unit) {
 val scope = rememberCoroutineScope()
 val values = remember(module.id) {
  mutableStateMapOf<String, Int>().apply {
   val saved = ModuleStore.readConfig(module)
   module.params.forEach { put(it.key, (saved[it.key] ?: it.def).coerceIn(it.min, it.max)) }
  }
 }
 var status by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 val dirty = remember { BooleanArray(1) }
 val script = module.script

 // 拖动很快时合并请求：脚本在跑就只记一下“还要再跑一次”，跑完用最新的值再来一遍
 val apply = {
  if (busy) {
   dirty[0] = true
  } else {
   busy = true
   scope.launch {
    do {
     dirty[0] = false
     val snapshot = HashMap<String, Int>(values)
     val out = withContext(Dispatchers.IO) {
      ModuleStore.writeConfig(module, snapshot)
      if (script == null) "这个模块没有 run.sh" else ModuleRunner.runScript(module, script, 30, 2)
     }
     status = out.trim().lines().take(4).joinToString("\n")
    } while (dirty[0])
    busy = false
   }
  }
 }

 Dialog(
  onDismissRequest = onClose,
  properties = DialogProperties(usePlatformDefaultWidth = false),
 ) {
  val window = (LocalView.current.parent as? DialogWindowProvider)?.window
  SideEffect {
   window?.setDimAmount(0f)
   window?.setGravity(Gravity.BOTTOM)
  }
  Surface(
   modifier = Modifier.fillMaxWidth(),
   shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
   tonalElevation = 6.dp,
  ) {
   Column(
    modifier = Modifier
     .verticalScroll(rememberScrollState())
     .padding(horizontal = 20.dp, vertical = 16.dp),
   ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
     Text(
      module.name,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.weight(1f),
     )
     TextButton(
      onClick = {
       module.params.forEach { values[it.key] = it.def }
       apply()
      },
     ) { Text("重置") }
     TextButton(onClick = onClose) { Text("完成") }
    }
    if (module.presets.isNotEmpty()) {
     Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
     ) {
      module.presets.forEach { p ->
       FilledTonalButton(
        onClick = {
         module.params.forEach { values[it.key] = (p.values[it.key] ?: it.def).coerceIn(it.min, it.max) }
         apply()
        },
       ) { Text(p.name) }
      }
     }
     Spacer(Modifier.height(8.dp))
    }
    module.params.forEach { p ->
     val v = values[p.key] ?: p.def
     Row(verticalAlignment = Alignment.CenterVertically) {
      Text(p.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
      Text(v.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
     }
     Slider(
      value = v.toFloat(),
      onValueChange = {
       values[p.key] = it.roundToInt().coerceIn(p.min, p.max)
       apply()
      },
      valueRange = p.min.toFloat()..p.max.toFloat(),
     )
    }
    if (status.isNotBlank()) {
     Text(
      status,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
     )
    }
   }
  }
 }
}
