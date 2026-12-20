package com.yunduo.stretchbox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.barInset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.data.AppInfo
import com.yunduo.stretchbox.data.COLOR_FILTERS
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.AppPickerDialog
import com.yunduo.stretchbox.ui.components.FilterPreviewCard
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.SliderRow
import kotlin.math.roundToInt

/** 把预设参数映射成一个能看出冷暖/浓淡的渐变色块（不做真实渲染，只做示意） */
private fun presetBrush(v: FloatArray): Brush {
    val warm = v.getOrElse(3) { 0f }
    val sat = v.getOrElse(2) { 0f } + v.getOrElse(4) { 0f } * 0.5f
    val br = v.getOrElse(0) { 0f }
    val base = when {
        sat < -0.6f -> Color(0xFFB8B8B8)
        warm > 0.5f -> Color(0xFFFF9A5C)
        warm < -0.4f -> Color(0xFF6AB4FF)
        sat > 0.5f -> Color(0xFFFF4D7E)
        sat > 0.15f -> Color(0xFFFF8A5C)
        else -> Color(0xFF7ED6A0)
    }
    val k = (0.5f + br * 0.2f).coerceIn(0.3f, 0.8f)
    val dark = Color(base.red * k, base.green * k, base.blue * k, 1f)
    return Brush.linearGradient(
        colors = listOf(dark, base),
        start = Offset.Zero,
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
}

/**
 * 滤镜页（N 卡 Game Filter 风格 / KSU 卡片式布局）：
 *  1. 顶部：当前游戏 + 按游戏单独保存说明，可点「切换游戏」
 *  2. 调色总开关
 *  3. 预设网格（3 列，带渐变缩略图，选中高亮）
 *  4. 精细调节：明度 / 对比度 / 饱和度 / 色温 / Vibrance / 暗部提亮 / 锐化
 *  5. 游戏内实时调节说明
 *
 * 所有改动直接写入 Settings（按 p_<包名>_* 存档），StretchActivity 进前台立即读取；
 * 游戏内另有悬浮面板可边玩边调。
 */
@Composable
fun FiltersScreen(
    settings: Settings,
    apps: List<AppInfo>,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    val currentApp = apps.firstOrNull { it.pkg == settings.pkg }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState()).barInset()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 0. 画面预览（只看滤镜效果；帧率小窗在「画面」页）─────
        FilterPreviewCard(settings, Modifier.fillMaxWidth())

        // ── 1. 当前游戏（按游戏单独保存）──────────────────────
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                SectionTitle("当前滤镜作用于")
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        currentApp?.label ?: settings.pkg ?: "还没有选择游戏",
                        translate = currentApp == null,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showPicker = true }) { Text("切换游戏") }
                }
                Text(
                    "每个游戏单独保存一套滤镜参数，换游戏自动换回它自己的那套。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ── 2. 调色总开关 ────────────────────────────────────
        AppCard(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("画面调色", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            settings.launchMode == 3 -> "LSP 直启不支持滤镜，请切换到虚拟屏。"
                            (settings.launchMode == 2 && settings.rootDirect) || settings.effectiveDirect ->
                                "请关闭直通和 Root 直改比例，再通过虚拟屏启动游戏。"
                            settings.originalRatio -> "原比例 · 保持屏幕宽高比，仅处理画面。"
                            else -> "在 GL 虚拟屏中实时生效，锐化独立于调色开关。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.colorAdjust,
                    onCheckedChange = { settings.colorAdjust = it; settings.saveVisual(true) },
                )
            }
        }

        // ── 3. 预设网格 ──────────────────────────────────────
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                SectionTitle("滤镜预设")
                Text(
                    "点一下套用，再拖下面的滑块微调",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                val matchIdx = settings.matchedFilterIndex()
                COLOR_FILTERS.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { p ->
                            val selected = COLOR_FILTERS.indexOf(p) == matchIdx
                            val shape = RoundedCornerShape(12.dp)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(shape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .then(
                                        if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                                        else Modifier
                                    )
                                    .clickable {
                                        settings.applyFilter(p)
                                        settings.saveVisual(true)
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .background(presetBrush(p.values)),
                                ) {
                                    if (selected) {
                                        Text(
                                            "✓",
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                                        )
                                    }
                                }
                                Text(
                                    p.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                        // 补齐空位，保持 3 列对齐
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        // ── 4. 精细调节 ──────────────────────────────────────
        if (settings.colorAdjust) {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    SectionTitle("精细调节")
                    Text(
                        "锐化也在这里调（「画面」页不再重复出现），改完即写盘、按游戏单独保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    SliderRow(
                        title = "明度",
                        valueText = (settings.adjust[0] * 100).roundToInt().toString(),
                        value = settings.adjust[0],
                        onValueChange = { settings.adjust[0] = it; settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "对比度",
                        valueText = (settings.adjust[1] * 100).roundToInt().toString(),
                        value = settings.adjust[1],
                        onValueChange = { settings.adjust[1] = it; settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "饱和度",
                        valueText = (settings.adjust[2] * 100).roundToInt().toString(),
                        value = settings.adjust[2],
                        onValueChange = { settings.adjust[2] = it; settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "色温",
                        valueText = (settings.adjust[3] * 100).roundToInt().toString(),
                        value = settings.adjust[3],
                        onValueChange = { settings.adjust[3] = it; settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "自然饱和度 Vibrance",
                        valueText = (settings.vibrance * 100).roundToInt().toString(),
                        value = settings.vibrance,
                        onValueChange = { settings.vibrance = it; settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "暗部提亮",
                        valueText = "${(settings.shadows * 100).roundToInt()}%",
                        value = settings.shadows,
                        onValueChange = { settings.shadows = it; settings.saveVisual(true) },
                        valueRange = 0f..1f,
                    )
                    SliderRow(
                        title = "自适应锐化",
                        valueText = "${(settings.sharpness * 100).roundToInt()}%",
                        value = settings.sharpness,
                        onValueChange = { settings.sharpness = it; settings.saveVisual(true) },
                        valueRange = 0f..1f,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { settings.resetAdjust(); settings.sharpness = 0f; settings.saveVisual(true) }) { Text("全部归零") }
                    }
                }
            }
        }

        // ── 5. 滤镜说明 ─────────────────────────────────────
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                SectionTitle("滤镜说明")
                Text(
                    "⚠ 有人反馈：滤镜自己看得见，录屏里却看不到。"
                        + "这是正常的——滤镜是在容器这一层做画面处理，"
                        + "游戏自带录屏、部分机型的「游戏空间」录制会直接从更底层的画面图层抓取，抓不到这一层；"
                        + "系统自带的「录制整个屏幕」通常可以录到。另外开了「直通模式」时滤镜不起作用。\n\n"
                        + "在游戏面板中可实时调色。调整比例或渲染方式后需要重新进入游戏。\n\n"
                        + "预设里带「FPS·」的是给射击游戏准备的：暗部透视、找人高亮、夜战提亮、冷准星、压高光、久玩护眼。\n\n" +
                        "Vibrance 只提升低饱和颜色，不会让肤色和已饱和的画面过曝；" +
                        "自适应锐化只在边缘生效，平坦区域不放大噪点。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showPicker) {
        AppPickerDialog(
            apps = apps,
            selected = settings.pkg,
            onSelect = {
                settings.selectGame(it.pkg)
                settings.save()
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}
