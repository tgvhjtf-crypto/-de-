package com.yunduo.stretchbox.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.ui.glass.barInset

/** 预览始终可见。按实际可用空间分栏，横屏调节时不必来回滚动。 */
@Composable
internal fun PreviewEditor(
    modifier: Modifier, preview: @Composable () -> Unit, controls: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize().barInset().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val scroll = rememberScrollState()
        val gap = Arrangement.spacedBy(12.dp)
        if (maxWidth >= 640.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(.92f), contentAlignment = Alignment.Center) { preview() }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll), verticalArrangement = gap, content = controls)
            }
        } else {
            val limit = maxHeight * .35f
            Column(Modifier.fillMaxSize(), verticalArrangement = gap) {
                Box(Modifier.fillMaxWidth().heightIn(max = limit), contentAlignment = Alignment.Center) { preview() }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = gap, content = controls)
            }
        }
    }
}
