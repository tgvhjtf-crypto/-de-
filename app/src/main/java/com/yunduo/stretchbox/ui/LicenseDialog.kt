package com.yunduo.stretchbox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.yunduo.stretchbox.data.LicenseEntry
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.Licenses

/** 开源许可：列出用到 / 参考的开源项目及完整许可声明 */
@Composable
fun LicenseDialog(onDismiss: () -> Unit) {
 AppDialog(
  onDismissRequest = onDismiss,
  title = { Text("开源许可") },
  text = {
   Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(16.dp),
   ) {
    Text(
     "本应用使用或参考了下面这些开源项目，感谢它们的作者。",
     style = MaterialTheme.typography.bodyMedium,
     color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val assets = LocalContext.current.assets
    val entries = remember(assets) {
     Licenses.ALL + LicenseEntry(
      "Inter · Astra UI", "SIL OFL 1.1", "https://github.com/rsms/inter",
      assets.open("licenses/Inter-OFL.txt").bufferedReader().use { it.readText() },
     )
    }
    entries.forEach { e ->
     Column {
      Text(e.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      Text(
       e.license + " · " + e.url,
       style = MaterialTheme.typography.labelMedium,
       color = MaterialTheme.colorScheme.primary,
      )
      Text(
       e.text,
       style = MaterialTheme.typography.bodySmall,
       fontFamily = FontFamily.Monospace,
       color = MaterialTheme.colorScheme.onSurfaceVariant,
       modifier = Modifier.padding(top = 6.dp),
      )
     }
    }
   }
  },
  confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
 )
}
