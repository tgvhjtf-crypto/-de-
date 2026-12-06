package com.yunduo.stretchbox.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 更新后第一次打开弹出；设置页“更新日志”也可随时查看 */
@Composable
fun ChangelogDialog(version: String, text: String, onDismiss: () -> Unit) {
 AlertDialog(
  onDismissRequest = onDismiss,
  title = { Text("更新日志 · $version") },
  text = {
   Text(
    text.ifBlank { "暂无更新日志" },
    style = MaterialTheme.typography.bodyMedium,
    modifier = Modifier.verticalScroll(rememberScrollState()),
   )
  },
  confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
 )
}
