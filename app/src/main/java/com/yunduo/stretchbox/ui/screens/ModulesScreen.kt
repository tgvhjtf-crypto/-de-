package com.yunduo.stretchbox.ui.screens

import com.yunduo.stretchbox.i18n.messageForUi
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.data.Announcement
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.module.ModuleInfo
import com.yunduo.stretchbox.module.ModuleRunner
import com.yunduo.stretchbox.module.ModuleStore
import com.yunduo.stretchbox.ui.ModuleTuneDialog
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.util.Links
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
* 模块页（仿 KernelSU）：右下角 + 刷入 .zip / .sh；点卡片或“运行”直接运行；
* 长按卡片创建桌面快捷方式；点“卸载”直接卸载。
*/
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModulesScreen(settings: Settings, modifier: Modifier = Modifier) {
 val ctx = LocalContext.current
 val scope = rememberCoroutineScope()
 var modules by remember { mutableStateOf(ModuleStore.list(ctx)) }
 var flashLog by remember { mutableStateOf<String?>(null) }
 var flashing by remember { mutableStateOf(false) }
 var tuning by remember { mutableStateOf<ModuleInfo?>(null) }
 var shortcutMsg by remember { mutableStateOf<String?>(null) }

 val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if (uri != null) {
   flashing = true
   flashLog = "正在刷入…\n"
   scope.launch {
    val log = withContext(Dispatchers.IO) {
     val r = ModuleStore.install(ctx, uri)
     val sb = StringBuilder(r.log)
     val id = r.id
     if (r.ok && id != null) {
      val m = ModuleStore.get(ctx, id)
      if (m != null && java.io.File(m.dir, "install.sh").isFile) {
       sb.append("\n运行 install.sh …\n")
       sb.append(ModuleRunner.runScript(m, "install.sh", 120, 2)).append('\n')
      }
      sb.append("\n完成。")
     } else {
      sb.append("\n刷入失败。")
     }
     sb.toString()
    }
    modules = ModuleStore.list(ctx)
    flashLog = log
    flashing = false
   }
  }
 }

 Box(modifier) {
  Column(
   modifier = Modifier
    .verticalScroll(rememberScrollState())
    .padding(horizontal = 16.dp, vertical = 8.dp),
   verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
   if (modules.isEmpty()) {
    AppCard(Modifier.fillMaxWidth()) {
     Column(Modifier.padding(20.dp)) {
      Text(
       "还没有模块",
       style = MaterialTheme.typography.titleMedium,
       fontWeight = FontWeight.SemiBold,
      )
      Spacer(Modifier.height(6.dp))
      Text(
       "点右下角 + 选择 .zip 模块包或 .sh 脚本刷入。\n" +
        "模块会以当前连接方式（Shizuku / Root / 内置 ADB）的权限运行脚本，只刷入你信任的模块。",
       style = MaterialTheme.typography.bodyMedium,
       color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
     }
    }
   } else {
    HintText("点击运行 · 长按创建桌面快捷方式")
    modules.forEach { m ->
     AppCard(Modifier.fillMaxWidth()) {
      Column(
       modifier = Modifier
        .combinedClickable(
         onClick = {
          settings.runModuleFromShortcut = false
          settings.runModuleId = m.id
         },
         onLongClick = { shortcutMsg = ModuleStore.pinShortcut(ctx, m) },
        )
        .padding(16.dp),
      ) {
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
         m.name,
         style = MaterialTheme.typography.titleMedium,
         fontWeight = FontWeight.SemiBold,
         modifier = Modifier.weight(1f),
        )
        if (m.version.isNotBlank()) {
         Text(
          m.version,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
         )
        }
       }
       if (m.author.isNotBlank()) {
        Text(
         messageForUi("作者：") + m.author,
         style = MaterialTheme.typography.bodySmall,
         color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
       }
       if (m.description.isNotBlank()) {
        Spacer(Modifier.height(4.dp))
        Text(m.description, style = MaterialTheme.typography.bodyMedium)
       }
       Spacer(Modifier.height(10.dp))
       Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
         onClick = {
          settings.runModuleFromShortcut = false
          settings.runModuleId = m.id
         },
         enabled = m.script != null,
        ) {
         Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
         Spacer(Modifier.width(6.dp))
         Text(if (m.script != null) "运行" else "无 run.sh")
        }
        if (m.params.isNotEmpty()) {
         Spacer(Modifier.width(8.dp))
         FilledTonalButton(onClick = { tuning = m }) {
          Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("调节")
         }
        }
        Spacer(Modifier.weight(1f))
        TextButton(
         onClick = {
          scope.launch {
           withContext(Dispatchers.IO) { ModuleStore.uninstall(ctx, m) }
           modules = ModuleStore.list(ctx)
           Toast.makeText(ctx, messageForUi("已卸载：") + m.name, Toast.LENGTH_SHORT).show()
          }
         },
        ) {
         Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
         Spacer(Modifier.width(6.dp))
         Text("卸载")
        }
       }
      }
     }
    }
   }
   AppCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
     Text(
      "获取更多模块",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
     )
     Text(
      "模块和软件更新都发布在下面的网盘，想要更多模块可以到这里下载，下载后点右下角 + 刷入。",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
     )
     Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilledTonalButton(
       onClick = { Links.open(ctx, Announcement.URL) },
       modifier = Modifier.weight(1f),
      ) { Text("UC 网盘") }
      FilledTonalButton(
       onClick = {
        Links.copy(ctx, Announcement.XUNLEI_CODE)
        Toast.makeText(ctx, messageForUi("提取码 ") + Announcement.XUNLEI_CODE + messageForUi(" 已复制"), Toast.LENGTH_SHORT).show()
        Links.open(ctx, Announcement.URL_XUNLEI)
       },
       modifier = Modifier.weight(1f),
      ) { Text("迅雷网盘") }
     }
     Text(
      messageForUi("迅雷提取码：") + Announcement.XUNLEI_CODE + messageForUi("（点迅雷按钮会自动复制）"),
      style = MaterialTheme.typography.bodySmall,
     )
    }
   }
   Spacer(Modifier.height(88.dp))
  }

  FloatingActionButton(
   onClick = { picker.launch(arrayOf("*/*")) },
   modifier = Modifier
    .align(Alignment.BottomEnd)
    .padding(16.dp),
  ) {
   Icon(Icons.Filled.Add, contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("刷入模块"))
  }
 }

 tuning?.let { t -> ModuleTuneDialog(module = t, onClose = { tuning = null }) }

 val sm = shortcutMsg
 if (sm != null) {
  AppDialog(
   onDismissRequest = { shortcutMsg = null },
   title = { Text("创建快捷方式") },
   text = { Text(sm) },
   confirmButton = {
    TextButton(
     onClick = {
      ModuleStore.openAppPermissionPage(ctx)
      shortcutMsg = null
     },
    ) { Text("去设置") }
   },
   dismissButton = { TextButton(onClick = { shortcutMsg = null }) { Text("知道了") } },
  )
 }

 val log = flashLog
 if (log != null) {
  AppDialog(
   onDismissRequest = { if (!flashing) flashLog = null },
   title = { Text("刷入模块") },
   text = {
    Column(Modifier.verticalScroll(rememberScrollState())) {
     if (flashing) {
      CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
      Spacer(Modifier.height(8.dp))
     }
     Text(log, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
   },
   confirmButton = {
    TextButton(onClick = { flashLog = null }, enabled = !flashing) { Text("完成") }
   },
  )
 }
}
