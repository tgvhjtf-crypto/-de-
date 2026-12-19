package com.yunduo.stretchbox.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import com.yunduo.stretchbox.ui.glass.AppDialog
import com.yunduo.stretchbox.ui.glass.LocalGlassBackdrop
import com.yunduo.stretchbox.ui.glass.LocalGlassEnabled
import com.yunduo.stretchbox.ui.glass.glassChrome
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap

val CardShape = RoundedCornerShape(20.dp)

/** 普通列表使用轻量半透明表面，首页状态卡单独采样背景。 */
@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun AppCard(
 modifier: Modifier = Modifier,
 containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
 contentColor: Color = MaterialTheme.colorScheme.onSurface,
 onClick: (() -> Unit)? = null,
 content: @Composable ColumnScope.() -> Unit,
) {
 val cardShape = CardShape
 val glass = LocalGlassEnabled.current
 val cardModifier = if (glass && containerColor.alpha > 0f) modifier.border(
  0.75.dp, androidx.compose.ui.graphics.Brush.linearGradient(listOf(
   Color.White.copy(alpha = 0.38f), MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
   Color.White.copy(alpha = 0.15f),
  )), cardShape,
 ) else modifier
 val cardColor = if (glass) containerColor.copy(alpha = containerColor.alpha * 0.72f) else containerColor
 val cardElevation = 0.dp   // KSU 风格：扁平无阴影，靠圆角和底色区分层级
 if (onClick != null) {
  androidx.compose.material3.ElevatedCard(
   onClick = onClick,
   modifier = cardModifier,
   shape = cardShape,
   colors = CardDefaults.elevatedCardColors(containerColor = cardColor, contentColor = contentColor),
   elevation = CardDefaults.elevatedCardElevation(defaultElevation = cardElevation),
   content = content,
  )
 } else {
  androidx.compose.material3.ElevatedCard(
   modifier = cardModifier,
   shape = cardShape,
   colors = CardDefaults.elevatedCardColors(containerColor = cardColor, contentColor = contentColor),
   elevation = CardDefaults.elevatedCardElevation(defaultElevation = cardElevation),
   content = content,
  )
 }
}

/** 首页左侧的大状态卡：标题 + 副标题 + 右下角半透明大图标 */
@Composable
fun StatusCard(
 icon: ImageVector,
 title: String,
 subtitle: String,
 containerColor: Color,
 contentColor: Color,
 onClick: () -> Unit,
 modifier: Modifier = Modifier,
) {
 val backdrop = LocalGlassBackdrop.current
 val surface = if (backdrop == null) modifier else modifier.glassChrome(
  backdrop, CardShape, containerColor.copy(alpha = 0.62f), blurDp = 12f, lensDp = 9f,
 )
 AppCard(
modifier = surface,
containerColor = if (backdrop == null) containerColor else Color.Transparent,
contentColor = contentColor,
onClick = onClick,
 ) {
Box(Modifier.fillMaxSize()) {
 Icon(
  imageVector = icon,
  contentDescription = null,
  tint = contentColor.copy(alpha = 0.28f),
  modifier = Modifier
   .size(128.dp)
   .align(Alignment.BottomEnd)
   .offset(x = 28.dp, y = 28.dp),
 )
 Column(Modifier.padding(20.dp)) {
  Text(
   text = title,
   style = MaterialTheme.typography.titleLarge,
   fontWeight = FontWeight.SemiBold,
  )
  Text(
   text = subtitle,
   style = MaterialTheme.typography.bodySmall,
   modifier = Modifier.padding(top = 4.dp),
  )
 }
}
 }
}

/** 首页右侧的小数据卡：小标题 + 大数字 */
@Composable
fun StatCard(
 label: String,
 value: String,
 modifier: Modifier = Modifier,
 onClick: (() -> Unit)? = null,
) {
 AppCard(modifier = modifier, onClick = onClick) {
Column(
 modifier = Modifier
  .fillMaxSize()
  .padding(horizontal = 18.dp, vertical = 12.dp),
 verticalArrangement = Arrangement.Center,
) {
 Text(
  text = label,
  style = MaterialTheme.typography.bodySmall,
  color = MaterialTheme.colorScheme.onSurfaceVariant,
 )
 Text(
  text = value,
  style = MaterialTheme.typography.titleLarge,
  fontWeight = FontWeight.SemiBold,
  maxLines = 1,
  overflow = TextOverflow.Ellipsis,
  modifier = Modifier.padding(top = 2.dp),
 )
}
 }
}

/** 信息列表行：上面标题，下面灰色的值 */
@Composable
fun InfoRow(title: String, value: String, modifier: Modifier = Modifier) {
 Column(
modifier = modifier
 .fillMaxWidth()
 .padding(horizontal = 20.dp, vertical = 12.dp),
 ) {
Text(text = title, style = MaterialTheme.typography.bodyLarge)
Text(
 text = value,
 style = MaterialTheme.typography.bodyMedium,
 color = MaterialTheme.colorScheme.onSurfaceVariant,
 modifier = Modifier.padding(top = 2.dp),
)
 }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
 Text(
text = text,
style = MaterialTheme.typography.titleSmall,
fontWeight = FontWeight.SemiBold,
color = MaterialTheme.colorScheme.primary,
modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
 )
}

@Composable
fun SectionTitleOld(text: String, modifier: Modifier = Modifier) {
 Row(
modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
verticalAlignment = Alignment.CenterVertically,
 ) {
Box(
 Modifier
  .size(width = 4.dp, height = 16.dp)
  .clip(RoundedCornerShape(2.dp))
  .background(MaterialTheme.colorScheme.primary)
)
androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp, 0.dp))
Text(
 text = text,
 style = MaterialTheme.typography.titleMedium,
 fontWeight = FontWeight.SemiBold,
 color = MaterialTheme.colorScheme.onSurface,
)
 }
}

@Composable
fun HintText(text: String, modifier: Modifier = Modifier) {
 Text(
text = text,
style = MaterialTheme.typography.bodySmall,
color = MaterialTheme.colorScheme.onSurfaceVariant,
modifier = modifier.padding(horizontal = 20.dp),
 )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwitchRow(
 title: String,
 checked: Boolean,
 onCheckedChange: (Boolean) -> Unit,
 modifier: Modifier = Modifier,
 summary: String? = null,
 enabled: Boolean = true,
 /** true = 说明文字一直显示在标题下面（KernelSU 风格）；false = 只在打开开关时弹一次提示 */
 supporting: Boolean = false,
) {
 val hint = remember { androidx.compose.runtime.mutableStateOf(false) }
 val sup: (@Composable () -> Unit)? = if (supporting && summary != null) {
  { Text(summary) }
 } else null
 ListItem(
  modifier = modifier.clickable(enabled = enabled) {
   onCheckedChange(!checked)
   if (!supporting && !checked && summary != null) hint.value = true
  },
  headlineContent = { Text(title) },
  supportingContent = sup,
  trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
  colors = ListItemDefaults.colors(containerColor = Color.Transparent),
 )
 if (hint.value && summary != null) {
  AppDialog(
   onDismissRequest = { hint.value = false },
   title = { Text(title) },
   text = { Text(summary) },
   confirmButton = { TextButton(onClick = { hint.value = false }) { Text("知道了") } },
  )
 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClickRow(
 title: String,
 summary: String?,
 modifier: Modifier = Modifier,
 onClick: (() -> Unit)? = null,
 /** 右侧显示红点（有新版本等） */
 badge: Boolean = false,
) {
 val dot: (@Composable () -> Unit)? = if (badge) {
  { androidx.compose.material3.Badge() }
 } else null
 ListItem(
  modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
  headlineContent = { Text(title) },
  supportingContent = summary?.let { { Text(it) } },
  trailingContent = dot,
  colors = ListItemDefaults.colors(containerColor = Color.Transparent),
 )
}

@Composable
fun SliderRow(
 title: String,
 valueText: String,
 value: Float,
 onValueChange: (Float) -> Unit,
 valueRange: ClosedFloatingPointRange<Float>,
 modifier: Modifier = Modifier,
 steps: Int = 0,
) {
 Column(modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
 Text(
  text = title,
  style = MaterialTheme.typography.bodyLarge,
  modifier = Modifier.weight(1f),
 )
 Text(
  text = valueText,
  style = MaterialTheme.typography.bodyMedium,
  color = MaterialTheme.colorScheme.primary,
 )
}
Slider(value = value, onValueChange = onValueChange, valueRange = valueRange, steps = steps)
 }
}

/** 横向可滚动的单选 Chip 行 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable

fun <T> ChipRow(
 items: List<T>,
 isSelected: (T) -> Boolean,
 label: (T) -> String,
 onClick: (T) -> Unit,
 modifier: Modifier = Modifier,
) {
 androidx.compose.foundation.layout.FlowRow(
modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
horizontalArrangement = Arrangement.spacedBy(8.dp),
verticalArrangement = Arrangement.spacedBy(8.dp),
 ) {
items.forEach { item ->
 FilterChip(
  selected = isSelected(item),
  onClick = { onClick(item) },
  label = { Text(label(item)) },
 )
}
 }
}

@Composable
fun NumberField(
 label: String,
 value: String,
 onValueChange: (String) -> Unit,
 modifier: Modifier = Modifier,
) {
 OutlinedTextField(
value = value,
onValueChange = { onValueChange(it.filter { c -> c.isDigit() }.take(5)) },
label = { Text(label) },
singleLine = true,
keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
modifier = modifier,
 )
}

/** 应用图标（异步前同步取，列表只会取可见项） */
@Composable
fun AppIcon(pkg: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
 val pm = LocalContext.current.packageManager
 val bitmap = remember(pkg) {
try {
 pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
} catch (_: Throwable) {
 null
}
 }
 val shape = RoundedCornerShape(10.dp)
 if (bitmap != null) {
Image(
 bitmap = bitmap,
 contentDescription = null,
 modifier = modifier.size(size).clip(shape),
)
 } else {
Box(
 modifier
  .size(size)
  .background(MaterialTheme.colorScheme.surfaceVariant, shape),
)
 }
}
