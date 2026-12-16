package com.yunduo.stretchbox.floating

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * FluidHover 悬浮面板 UI（Compose）
 *
 * 布局：
 *  ┌─────────────────────────────────┐
 *  │  ● 悬浮面板          [玻璃] [×] │
 *  │  FPS: 120   温度: 36.5°C        │
 *  │  CPU: 45%   GPU: 62%            │
 *  │  ╱╲╱╲╱╲  FPS 曲线              │
 *  │  ╲╱╲╱╲╱  温度曲线               │
 *  └─────────────────────────────────┘
 */
@Composable
fun FloatingPanelContent(
    service: FloatingPanelService,
    onClose: () -> Unit
) {
    // 强制 Compose 重组的计数器
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        service.onDataUpdated = { refreshTick++ }
        onDispose { service.onDataUpdated = null }
    }

    // 液态玻璃开关状态
    var glassOn by remember { mutableStateOf(service.liquidGlassEnabled) }

    // 背景色动画
    val bgColor by animateColorAsState(
        targetValue = if (glassOn) Color(0x33FFFFFF) else Color(0xCC1A1A2E),
        animationSpec = tween(300),
        label = "bg"
    )

    val borderColor = if (glassOn) Color(0x55FFFFFF) else Color(0x33FFFFFF)

    Box(
        modifier = Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .padding(16.dp)
    ) {
        Column {
            // ── 标题栏 ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "☁️ 悬浮面板",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 液态玻璃开关
                    Icon(
                        imageVector = Icons.Default.WaterDrop,
                        contentDescription = "液态玻璃",
                        tint = if (glassOn) Color(0xFF64B5F6) else Color(0x66FFFFFF),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = glassOn,
                        onCheckedChange = {
                            glassOn = it
                            service.toggleLiquidGlass()
                        },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = Color(0xFF64B5F6),
                            uncheckedTrackColor = Color(0x33FFFFFF)
                        ),
                        modifier = Modifier.height(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // 关闭按钮
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "关闭",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ── 数据区 ──
            // 第一行：FPS + 温度
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatCard(
                    label = "帧率",
                    value = service.getFpsText(),
                    unit = "FPS",
                    color = Color(0xFF4CAF50)
                )
                StatCard(
                    label = "温度",
                    value = service.getTempText(),
                    unit = "°C",
                    color = tempColor(service.getTempText().toFloatOrNull() ?: 0f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 第二行：CPU + GPU
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatCard(
                    label = "CPU",
                    value = service.getCpuText(),
                    unit = "%",
                    color = Color(0xFF2196F3)
                )
                StatCard(
                    label = "GPU",
                    value = service.getGpuText(),
                    unit = "%",
                    color = Color(0xFFFF9800)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ── FPS 曲线 ──
            Text(
                text = "帧率曲线",
                color = Color(0x99FFFFFF),
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            CurveChart(
                data = service.fpsHistory.toList().map { it.toFloat() },
                color = Color(0xFF4CAF50),
                maxValue = 144f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // ── 温度曲线 ──
            Text(
                text = "温度曲线",
                color = Color(0x99FFFFFF),
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            CurveChart(
                data = service.tempHistory.toList(),
                color = Color(0xFFE91E63),
                maxValue = 60f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            )
        }
    }
}

// ─── 数据卡片 ───
@Composable
private fun StatCard(
    label: String,
    value: String,
    unit: String,
    color: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x22FFFFFF))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = Color(0x88FFFFFF),
            fontSize = 10.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = color,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = unit,
                color = Color(0x66FFFFFF),
                fontSize = 10.sp,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
    }
}

// ─── 曲线图组件 ───
@Composable
fun CurveChart(
    data: List<Float>,
    color: Color,
    maxValue: Float,
    modifier: Modifier = Modifier
) {
    if (data.size < 2) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x11FFFFFF))
        )
        return
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x11FFFFFF))
            .drawBehind {
                val w = size.width
                val h = size.height
                val stepX = w / (data.size - 1)

                // 填充区域
                val fillPath = Path()
                fillPath.moveTo(0f, h)
                data.forEachIndexed { i, v ->
                    val x = i * stepX
                    val y = h - (v / maxValue).coerceIn(0f, 1f) * h
                    if (i == 0) fillPath.lineTo(x, y)
                    else fillPath.lineTo(x, y)
                }
                fillPath.lineTo(w, h)
                fillPath.close()
                drawPath(fillPath, color.copy(alpha = 0.15f))

                // 折线
                val linePath = Path()
                data.forEachIndexed { i, v ->
                    val x = i * stepX
                    val y = h - (v / maxValue).coerceIn(0f, 1f) * h
                    if (i == 0) linePath.moveTo(x, y)
                    else linePath.lineTo(x, y)
                }
                drawPath(
                    linePath,
                    color,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
    )
}

// ─── 温度颜色 ───
private fun tempColor(temp: Float): Color = when {
    temp < 35f -> Color(0xFF4CAF50)  // 绿
    temp < 42f -> Color(0xFFFFC107)  // 黄
    else -> Color(0xFFF44336)         // 红
}
