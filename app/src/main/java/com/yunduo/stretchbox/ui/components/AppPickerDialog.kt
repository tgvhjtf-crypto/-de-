package com.yunduo.stretchbox.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import com.yunduo.stretchbox.ui.glass.AppDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.AppInfo

/** 带搜索和图标的游戏选择器，替代原来的下拉框 */
@Composable
fun AppPickerDialog(
 apps: List<AppInfo>,
 selected: String?,
 onSelect: (AppInfo) -> Unit,
 onDismiss: () -> Unit,
) {
 var query by remember { mutableStateOf("") }
 val filtered = remember(apps, query) {
if (query.isBlank()) apps
else apps.filter { it.label.contains(query, ignoreCase = true) || it.pkg.contains(query, ignoreCase = true) }
 }

 AppDialog(
onDismissRequest = onDismiss,
title = { Text("选择游戏") },
text = {
 Column {
  OutlinedTextField(
   value = query,
   onValueChange = { query = it },
   singleLine = true,
   placeholder = { Text("搜索名称或包名") },
   modifier = Modifier.fillMaxWidth(),
  )
  Spacer(Modifier.height(8.dp))
  LazyColumn(Modifier.heightIn(max = 400.dp)) {
   items(filtered, key = { it.pkg }) { app ->
    Row(
     modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onSelect(app) }
      .padding(horizontal = 8.dp, vertical = 8.dp),
     verticalAlignment = Alignment.CenterVertically,
    ) {
     AppIcon(app.pkg)
     Spacer(Modifier.width(12.dp))
     Column(Modifier.weight(1f)) {
      Text(
       text = app.label,
       translate = false,
       style = MaterialTheme.typography.bodyLarge,
       maxLines = 1,
       overflow = TextOverflow.Ellipsis,
      )
      Text(
       text = app.pkg,
       style = MaterialTheme.typography.bodySmall,
       color = MaterialTheme.colorScheme.onSurfaceVariant,
       maxLines = 1,
       overflow = TextOverflow.Ellipsis,
      )
     }
     if (app.pkg == selected) {
      Icon(
       imageVector = Icons.Filled.CheckCircle,
       contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("已选择"),
       tint = MaterialTheme.colorScheme.primary,
      )
     }
    }
   }
  }
 }
},
confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
 )
}
