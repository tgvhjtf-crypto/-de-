package com.yunduo.stretchbox.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.ChoiceRow
import com.yunduo.stretchbox.ui.components.ChoiceIcon

/**
 * 监控与工具页：由「设置 → 工具」进入，分 3 组——监控概览 / 工具箱 / 备忘。
 * 原来的「帮助」搬到了设置页的「帮助与下载」卡片，避免同一个入口散落在两处。
 */
@Composable
fun ToolsScreen(settings: Settings, onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier) {
        ChoiceRow("工具", "选择工具分类", ChoiceIcon.Settings,
            items = listOf(0 to "监控概览", 1 to "工具箱", 2 to "备忘"),
            isSelected = { it.first == sub },
            label = { it.second },
            onClick = { sub = it.first },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (sub) {
                0 -> OverviewScreen(settings, onCopy, Modifier.fillMaxSize())
                1 -> ToolboxScreen(settings, onCopy, Modifier.fillMaxSize())
                else -> MemoScreen(settings, Modifier.fillMaxSize())
            }
        }
    }
}
