package com.yunduo.stretchbox.panel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.yunduo.stretchbox.data.COLOR_FILTERS
import com.yunduo.stretchbox.ui.glass.glassPanel
import com.yunduo.stretchbox.ui.glass.rememberGlassBackdrop
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val Accent = Color(0xFF5CE1E6)
private val PanelTint = Color(0xFF141C2C)
private val TextMain = Color.White
private val TextDim = Color.White.copy(alpha = 0.62f)

private val CFps = Color(0xFF7CFFB2)
private val CLow = Color(0xFFFFB454)
private val CBat = Color(0xFFFFE066)
private val CCpuT = Color(0xFFFF6B6B)
private val CGpuT = Color(0xFFD28BFF)
private val CCpu = Color(0xFF5CE1E6)
private val CGpu = Color(0xFFB69CFF)
private val CPower = Color(0xFFFFB454)

/** 与游戏共用容器的轻量控制面板。 */
@Composable
fun PanelBox(c: PanelController) {
    val s = c.settings
    val density = LocalDensity.current.density
    val glass = s.liquidGlass
    val shape = RoundedCornerShape(s.panelCorner.dp)
    val customUri = if (glass) s.panelBackgroundUri else null
    val spatial by remember(c, density) {
        derivedStateOf {
            calculatePanelSpatialMotion(c.tilt.rotX, c.tilt.rotY, density, s.panelTilt)
        }
    }

    DisposableEffect(s.panelTilt) {
        if (s.panelTilt) c.tilt.start()
        onDispose { c.tilt.stop() }
    }
    LaunchedEffect(s.panelTiltStrength, s.panelTiltInvX, s.panelTiltInvY, s.panelAutoCenter) { c.syncTilt() }
    LaunchedEffect(glass, customUri, s.panelSnapMs) {
        c.snap.clear()
        if (glass && customUri == null) {
            c.snap.capture()
            while (s.panelSnapMs > 0) {
                delay(s.panelSnapMs.toLong())
                c.snap.capture()
            }
        }
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(240)) }

    Box(
        Modifier.fillMaxSize().padding(10.dp).graphicsLayer {
            alpha = enter.value
            val scale = 0.91f + 0.09f * enter.value
            scaleX = scale
            scaleY = scale
            rotationX = spatial.outerRotationX
            rotationY = spatial.outerRotationY
            cameraDistance = spatial.cameraDistancePx
            this.shape = shape
            clip = true
        },
    ) {
        val backdrop = if (glass) rememberGlassBackdrop() else null
        if (backdrop != null) {
            val custom = rememberPanelBackgroundBitmap(customUri, LocalContext.current.contentResolver)
            Canvas(Modifier.matchParentSize().layerBackdrop(backdrop)) {
                val image = if (customUri == null) c.snap.bitmap else custom
                drawRect(PanelTint)
                if (image != null) {
                    val ratio = maxOf(size.width / image.width, size.height / image.height)
                    val w = (image.width * ratio).roundToInt()
                    val h = (image.height * ratio).roundToInt()
                    drawImage(
                        image,
                        dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
                        dstSize = IntSize(w, h),
                        filterQuality = FilterQuality.Low,
                    )
                    if (custom != null) drawRect(Color.Black.copy(alpha = s.panelBackgroundDim))
                }
            }
        }
        Box(
            Modifier.matchParentSize().glassPanel(
                backdrop = backdrop,
                shape = shape,
                tint = PanelTint.copy(alpha = s.panelAlpha),
                blurDp = if (customUri == null) 10f else 3f,
                lensDp = minOf(14f, s.panelCorner * 0.7f),
                sheen = { spatial.highlightShift },
            ),
        )
        Column(Modifier.matchParentSize().graphicsLayer {
            translationX = spatial.contentTranslationX
            translationY = spatial.contentTranslationY
        }.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Header(
                c = c,
                onDrag = { dx, dy -> c.moveBy(dx, dy) },
                onDragEnd = { c.commitDrag() },
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.weight(1f).fillMaxWidth()) {
                TabRail(c)
                Spacer(Modifier.width(10.dp))
                val scroll = key(c.tab) { rememberScrollState() }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll)) {
                    when (c.tab) {
                        0 -> MonitorTab(c)
                        1 -> VisualTab(c)
                        else -> LookTab(c)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun Header(c: PanelController, onDrag: (Float, Float) -> Unit, onDragEnd: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("云朵", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(10.dp))
        Text(
            if (c.directMode) "直通" else "GL",
            color = Accent, fontSize = 11.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Accent.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f))
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = onDragEnd,
                        onDrag = { change, drag ->
                            change.consume()
                            onDrag(drag.x, drag.y)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(36.dp, 3.dp).background(TextDim, RoundedCornerShape(50))) }
        if (c.settings.panelTilt && c.tilt.available) PillButton("校准") { c.tilt.calibrate() }
        Spacer(Modifier.width(6.dp))
        PillButton("关闭") { c.hide() }
    }
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    Text(
        label, color = TextMain, fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
private fun TabRail(c: PanelController) {
    val names = listOf("监控", "画面", "外观")
    Column(
        Modifier.width(58.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f)).padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        names.forEachIndexed { i, n ->
            val on = c.tab == i
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Accent.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { c.tab = i },
                contentAlignment = Alignment.Center,
            ) { Text(n, color = if (on) Accent else TextDim, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
}

@Composable
private fun MonitorTab(c: PanelController) {
    val h = c.hub
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 340.dp
        Column {
            if (compact) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatCell("帧率", h.fpsS, 0, "", CFps, Modifier.weight(1f), if (c.directMode) "直通" else "--")
                    StatCell("电池温度", h.batS, 1, "℃", CBat, Modifier.weight(1f))
                }
            } else {
                StatGrid(c)
            }
            Charts(c)
        }
    }
}

@Composable
private fun StatGrid(c: PanelController) {
    val h = c.hub
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StatCell("帧率", h.fpsS, 0, "", CFps, Modifier.weight(1f), emptyText = if (c.directMode) "直通" else "--")
        StatCell("1% 低帧", h.low1S, 0, "", CLow, Modifier.weight(1f))
        StatCell("电池温度", h.batS, 1, "℃", CBat, Modifier.weight(1f))
        StatCell("CPU 温度", h.cpuTempS, 1, "℃", CCpuT, Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StatCell("GPU 温度", h.gpuTempS, 1, "℃", CGpuT, Modifier.weight(1f))
        StatCell("CPU 占用", h.cpuS, 0, "%", CCpu, Modifier.weight(1f))
        StatCell("GPU 占用", h.gpuS, 0, "%", CGpu, Modifier.weight(1f))
        StatCell("功率", h.powerS, 1, "W", CPower, Modifier.weight(1f))
    }
}

@Composable
private fun Charts(c: PanelController) {
    val h = c.hub
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartCard("帧率 FPS", "绿 = 帧率　橙 = 1% 低帧", Modifier.weight(1f)) {
            if (c.directMode) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("直通模式测不到游戏帧率\n屏幕 ${c.hub.screenRefresh.roundToInt()}Hz", color = TextDim, fontSize = 11.sp)
                }
            } else {
                LineChart(listOf(h.fpsS, h.low1S), listOf(CFps, CLow), Modifier.fillMaxSize(), fixedMin = 0f, minSpan = 20f)
            }
        }
        ChartCard("温度 ℃", "黄 = 电池　红 = CPU　紫 = GPU", Modifier.weight(1f)) {
            LineChart(listOf(h.batS, h.cpuTempS, h.gpuTempS), listOf(CBat, CCpuT, CGpuT), Modifier.fillMaxSize(), minSpan = 8f)
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartCard("占用 %", "青 = CPU　紫 = GPU", Modifier.weight(1f)) {
            LineChart(listOf(h.cpuS, h.gpuS), listOf(CCpu, CGpu), Modifier.fillMaxSize(), fixedMin = 0f, fixedMax = 100f)
        }
        ChartCard("功率 W", "电池电流 × 电压", Modifier.weight(1f)) {
            LineChart(listOf(h.powerS), listOf(CPower), Modifier.fillMaxSize(), fixedMin = 0f, minSpan = 4f)
        }
    }
    Spacer(Modifier.height(4.dp))
    Text("面板打开时每秒采样，保留最近 150 个点", color = TextDim, fontSize = 10.sp)
}

@Composable
private fun StatCell(label: String, s: Series, decimals: Int, unit: String, color: Color, modifier: Modifier, emptyText: String = "--") {
    s.version
    val v = s.last
    val text = if (v.isNaN()) emptyText else (if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v)) + unit
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(label, color = TextDim, fontSize = 10.sp, maxLines = 1)
        Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ChartCard(title: String, legend: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(8.dp)) {
        Text(title, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(legend, color = TextDim, fontSize = 9.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(78.dp)) { content() }
    }
}

@Composable
private fun VisualTab(c: PanelController) {
    val s = c.settings
    Group("画面调色（实时生效）") {
        if (c.directMode) {
            Text("当前是直通模式：滤镜和锐化需要 GL 渲染，不会生效。去「画面」页关掉直通后重进游戏。", color = CLow, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
        }
        SwitchLine("启用画面调色", s.colorAdjust) { s.colorAdjust = it; s.saveVisual(true) }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val cur = s.matchedFilterIndex()
            COLOR_FILTERS.forEachIndexed { i, p ->
                Text(
                    p.name, fontSize = 12.sp,
                    color = if (cur == i) Color(0xFF062A2C) else TextMain,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (cur == i) Accent else Color.White.copy(alpha = 0.12f))
                        .clickable {
                            s.applyFilter(p)
                            s.colorAdjust = i != 0
                            s.saveVisual(true)
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        val names = listOf("明度", "对比度", "饱和度", "色温")
        for (i in 0..3) {
            PSlider(names[i], s.adjust[i], -1f..1f, "%+.2f".format(s.adjust[i]), { s.adjust[i] = it; s.saveVisual() }, { s.saveVisual(true) })
        }
        PSlider("自然饱和度", s.vibrance, -1f..1f, "%+.2f".format(s.vibrance), { s.vibrance = it; s.saveVisual() }, { s.saveVisual(true) })
        PSlider("暗部提亮", s.shadows, 0f..1f, "%.2f".format(s.shadows), { s.shadows = it; s.saveVisual() }, { s.saveVisual(true) })
        PSlider("锐化", s.sharpness, 0f..1f, "%.2f".format(s.sharpness), { s.sharpness = it; s.saveVisual() }, { s.saveVisual(true) })
        Spacer(Modifier.height(4.dp))
        PillButton("全部重置") { s.resetAdjust(); s.sharpness = 0.35f; s.saveVisual(true) }
    }
}

@Composable
private fun LookTab(c: PanelController) {
    val s = c.settings
    Group("玻璃外观") {
        SwitchLine("液态玻璃", s.liquidGlass) { s.liquidGlass = it; s.savePanel() }
        Text(if (s.liquidGlass) "与应用导航同步" else "纯色玻璃 · 已停止采集画面", color = TextDim, fontSize = 11.sp)
        if (s.liquidGlass) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("选择背景图") { c.chooseBackground() }
                if (s.panelBackgroundUri != null) {
                    PillButton("恢复游戏背景") { s.panelBackgroundUri = null; s.savePanel() }
                }
            }
            if (s.panelBackgroundUri != null) {
                PSlider("背景压暗", s.panelBackgroundDim, 0f..0.8f, "%.0f%%".format(s.panelBackgroundDim * 100),
                    { s.panelBackgroundDim = it }, { s.savePanel() })
            }
        }
        PSlider("玻璃深浅", s.panelAlpha, 0.08f..0.75f, "%.0f%%".format(s.panelAlpha * 100), { s.panelAlpha = it; s.savePanel() })
        PSlider("圆角", s.panelCorner, 10f..44f, "%.0f".format(s.panelCorner), { s.panelCorner = it; s.savePanel() })
        PSlider("面板大小", s.panelScale, 0.7f..1.25f, "%.2f×".format(s.panelScale), { s.panelScale = it }, { c.resize(); s.savePanel() })
        Spacer(Modifier.height(4.dp))
        if (s.liquidGlass && s.panelBackgroundUri == null) {
            Text("背景画面刷新", color = TextDim, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp)) {
                listOf(0 to "仅打开时", 1000 to "1 秒", 2000 to "2 秒", 4000 to "4 秒").forEach { (ms, label) ->
                    val on = s.panelSnapMs == ms
                    Text(
                        label, fontSize = 12.sp, color = if (on) Color(0xFF062A2C) else TextMain,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) Accent else Color.White.copy(alpha = 0.12f))
                            .clickable { s.panelSnapMs = ms; s.savePanel() }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Group("陀螺仪倾斜") {
        SwitchLine("面板随手机倾斜", s.panelTilt) { s.panelTilt = it; s.savePanel() }
        if (!c.tilt.available) Text("这台设备没有旋转传感器，倾斜不可用。", color = CLow, fontSize = 10.sp)
        PSlider("倾斜强度", s.panelTiltStrength, 0f..1f, "%.0f%%".format(s.panelTiltStrength * 100), { s.panelTiltStrength = it; s.savePanel() })
        SwitchLine("上下方向反转", s.panelTiltInvX) { s.panelTiltInvX = it; s.savePanel() }
        SwitchLine("左右方向反转", s.panelTiltInvY) { s.panelTiltInvY = it; s.savePanel() }
        SwitchLine("自动回中（慢慢换姿势不会歪）", s.panelAutoCenter) { s.panelAutoCenter = it; s.savePanel() }
        Spacer(Modifier.height(4.dp))
        PillButton("以当前姿势校准为正对") { c.tilt.calibrate() }
    }
    Spacer(Modifier.height(8.dp))
    Group("唤出方式") {
        SwitchLine("显示侧边把手", s.panelHandle) { s.panelHandle = it; s.savePanel() }
        Text("也可以连按三次音量键打开或收起。", color = TextDim, fontSize = 10.sp)
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f)).padding(10.dp)) {
        Text(title, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = Accent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.85f), uncheckedTrackColor = Color.White.copy(alpha = 0.2f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun PSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    text: String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextMain, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(text, color = TextDim, fontSize = 11.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            modifier = Modifier.height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
        )
    }
}
