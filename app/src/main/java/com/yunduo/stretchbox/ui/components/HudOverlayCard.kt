package com.yunduo.stretchbox.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.data.Settings
import kotlin.math.roundToInt

/**
 * 悬浮帧率窗：开关、锁定、位置，全部集中在这一张卡里。
 *
 * 上面那块深色区域是「游戏画面」的替身，直接拖动里面的小窗就是在设置它在局内的位置，
 * 拖完自动保存，下次进游戏还在同一个位置。
 */
@Composable
fun HudOverlayCard(settings: Settings, modifier: Modifier = Modifier) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    val maxX = (boxSize.width - pillSize.width).coerceAtLeast(1)
    val maxY = (boxSize.height - pillSize.height).coerceAtLeast(1)

    AppCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "悬浮帧率窗",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "深色区域代表游戏画面，直接拖动小窗就是在设置它在局内的位置。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF141A22), Color(0xFF0A0D10)),
                            start = Offset.Zero,
                            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                        ),
                    )
                    .onSizeChanged { boxSize = it },
            ) {
                // 几条淡淡的装饰线，让“画面”有一点层次感，不干扰拖动
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.5f)
                            .height(2.dp)
                            .background(Color.White.copy(alpha = 0.06f)),
                    )
                    Text(
                        "游戏画面（示意）",
                        color = Color.White.copy(alpha = 0.22f),
                        fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                }

                if (settings.showFps) {
                    Box(
                        Modifier
                            .offset {
                                IntOffset(
                                    (settings.fpsX * maxX).roundToInt(),
                                    (settings.fpsY * maxY).roundToInt(),
                                )
                            }
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0x96000000))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                            .onSizeChanged { pillSize = it }
                            .pointerInput(settings.fpsLock, maxX, maxY) {
                                if (settings.fpsLock) return@pointerInput
                                detectDragGestures(onDragEnd = { settings.save() }) { change, drag ->
                                    change.consume()
                                    settings.fpsX = ((settings.fpsX * maxX + drag.x) / maxX).coerceIn(0f, 1f)
                                    settings.fpsY = ((settings.fpsY * maxY + drag.y) / maxY).coerceIn(0f, 1f)
                                }
                            },
                    ) {
                        Text(
                            "60 FPS · 1%L 58",
                            color = Color(0xFF78FFA0),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                        )
                    }
                } else {
                    Text(
                        "帧率窗已关闭",
                        color = Color.White.copy(alpha = 0.35f),
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            SwitchRow(
                title = "游戏内显示帧率",
                summary = "在容器里显示这个实时帧率小窗（含 1% Low）",
                checked = settings.showFps,
                onCheckedChange = { settings.showFps = it; settings.save() },
            )
            SwitchRow(
                title = "锁定位置（防误触）",
                summary = "锁定后手指拖不动它，只显示；位置仍可在这里调",
                checked = settings.fpsLock,
                enabled = settings.showFps,
                onCheckedChange = { settings.fpsLock = it; settings.save() },
            )
        }
    }
}
