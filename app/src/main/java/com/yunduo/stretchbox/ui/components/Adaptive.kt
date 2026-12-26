package com.yunduo.stretchbox.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
* 响应式瀑布流：按实际可用宽度自动分栏——手机竖屏 1 列，平板 / 横屏 2 列，大屏 3 列。
* 子项按“最短的一列优先”排布，所以各页面原有的卡片不用改就能自适应。
*/
@Composable
fun AdaptiveColumn(
 modifier: Modifier = Modifier,
 spacing: Dp = 12.dp,
 content: @Composable () -> Unit,
) {
 Layout(content = content, modifier = modifier) { measurables, constraints ->
  val gap = spacing.roundToPx()
  val totalW = constraints.maxWidth
  val wDp = totalW / density
  val cols = when {
   wDp >= 960f -> 3
   wDp >= 560f -> 2
   else -> 1
  }
  val colW = (totalW - gap * (cols - 1)) / cols
  val heights = IntArray(cols)
  val placeables = measurables.map { it.measure(Constraints(minWidth = colW, maxWidth = colW)) }
  val slots = ArrayList<IntArray>()
  placeables.forEach { p ->
   var c = 0
   for (i in 1 until cols) if (heights[i] < heights[c]) c = i
   slots.add(intArrayOf(c, heights[c]))
   heights[c] += p.height + gap
  }
  val h = ((heights.maxOrNull() ?: 0) - gap).coerceAtLeast(0)
  layout(totalW, maxOf(h, constraints.minHeight)) {
   placeables.forEachIndexed { i, p ->
    p.placeRelative(slots[i][0] * (colW + gap), slots[i][1])
   }
  }
 }
}

/** 工具磁贴：emoji 图标 + 名称，点击执行 */
class ToolTile(val icon: String, val label: String, val onClick: () -> Unit)

@Composable
fun TileGrid(tiles: List<ToolTile>, columns: Int = 2, modifier: Modifier = Modifier) {
 Column(
  modifier = modifier.padding(horizontal = 12.dp),
  verticalArrangement = Arrangement.spacedBy(8.dp),
 ) {
  tiles.chunked(columns).forEach { row ->
   Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    row.forEach { t -> Tile(t, Modifier.weight(1f)) }
    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
   }
  }
 }
}

@Composable
private fun Tile(t: ToolTile, modifier: Modifier = Modifier) {
 Row(
  modifier = modifier
   .clip(RoundedCornerShape(16.dp))
   .background(MaterialTheme.colorScheme.surfaceContainerHigh)
   .clickable(onClick = t.onClick)
   .padding(horizontal = 12.dp, vertical = 14.dp),
  verticalAlignment = Alignment.CenterVertically,
 ) {
  Box(
   modifier = Modifier
    .size(34.dp)
    .clip(CircleShape)
    .background(MaterialTheme.colorScheme.primaryContainer),
   contentAlignment = Alignment.Center,
  ) { Text(t.icon) }
  Spacer(Modifier.width(10.dp))
  Text(
   text = t.label,
   style = MaterialTheme.typography.bodyMedium,
   maxLines = 2,
   overflow = TextOverflow.Ellipsis,
  )
 }
}
