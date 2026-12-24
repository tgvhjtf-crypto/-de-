package com.yunduo.stretchbox.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.AppInfo
import com.yunduo.stretchbox.data.COLOR_FILTERS
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.AppPickerDialog
import com.yunduo.stretchbox.ui.components.FilterPreviewCard
import com.yunduo.stretchbox.ui.components.FilterFiles
import com.yunduo.stretchbox.ui.components.FilterTools
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.SliderRow
import kotlin.math.roundToInt

import com.yunduo.stretchbox.ui.components.ChoiceRow
import com.yunduo.stretchbox.ui.components.ChoiceIcon

@Composable
fun FiltersScreen(
    settings: Settings,
    apps: List<AppInfo>,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    val currentApp = apps.firstOrNull { it.pkg == settings.pkg }

    val context = androidx.compose.ui.platform.LocalContext.current
    val profile = settings.pkg.takeIf { settings.perGame }
    val files = remember(profile) { FilterFiles(profile) }
    androidx.compose.runtime.LaunchedEffect(files) {
        files.busy = true
        try {
            files.cube = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.yunduo.stretchbox.render.CubeLut.load(context, profile)
            }
        } finally { files.busy = false }
    }
    com.yunduo.stretchbox.ui.components.PreviewEditor(modifier, preview = {
        FilterPreviewCard(settings, picture = files.photo, cube = files.cube)
    }) {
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
            }
        }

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

        AppCard(Modifier.fillMaxWidth()) {
            val index = settings.matchedFilterIndex()
            ChoiceRow("滤镜预设", "", ChoiceIcon.Theme, COLOR_FILTERS.indices.toList(),
                { it == index }, { COLOR_FILTERS[it].name }, {
                    settings.applyFilter(COLOR_FILTERS[it])
                    settings.saveVisual(true)
                })
            androidx.compose.runtime.key(profile) { FilterTools(settings, files) }
        }

        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                SectionTitle("精细调节")
                if (settings.colorAdjust) {
                    SliderRow(
                        title = "明度",
                        valueText = (settings.adjust[0] * 100).roundToInt().toString(),
                        value = settings.adjust[0],
                        onValueChange = { settings.adjust[0] = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "对比度",
                        valueText = (settings.adjust[1] * 100).roundToInt().toString(),
                        value = settings.adjust[1],
                        onValueChange = { settings.adjust[1] = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "饱和度",
                        valueText = (settings.adjust[2] * 100).roundToInt().toString(),
                        value = settings.adjust[2],
                        onValueChange = { settings.adjust[2] = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "色温",
                        valueText = (settings.adjust[3] * 100).roundToInt().toString(),
                        value = settings.adjust[3],
                        onValueChange = { settings.adjust[3] = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "自然饱和度",
                        valueText = (settings.vibrance * 100).roundToInt().toString(),
                        value = settings.vibrance,
                        onValueChange = { settings.vibrance = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = -1f..1f,
                    )
                    SliderRow(
                        title = "暗部提亮",
                        valueText = "${(settings.shadows * 100).roundToInt()}%",
                        value = settings.shadows,
                        onValueChange = { settings.shadows = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = 0f..1f,
                    )
                    SliderRow(
                        title = "高光压缩",
                        valueText = "${(settings.highlights * 100).roundToInt()}%",
                        value = settings.highlights,
                        onValueChange = { settings.highlights = it },
                        onValueChangeFinished = { settings.saveVisual(true) },
                        valueRange = 0f..1f,
                    )
                }
                SliderRow(
                    title = "自适应锐化",
                    valueText = "${(settings.sharpness * 100).roundToInt()}%",
                    value = settings.sharpness,
                    onValueChange = { settings.sharpness = it },
                    onValueChangeFinished = { settings.saveVisual(true) },
                    valueRange = 0f..1f,
                )
                com.yunduo.stretchbox.ui.components.SwitchRow(
                    title = "过热时暂停锐化",
                    summary = "降温后自动恢复，不会修改已保存的参数",
                    checked = settings.adaptiveSharpness,
                    onCheckedChange = { settings.adaptiveSharpness = it; settings.save() },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { settings.resetAdjust(); settings.sharpness = 0f; settings.saveVisual(true) }) { Text("全部归零") }
                }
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
