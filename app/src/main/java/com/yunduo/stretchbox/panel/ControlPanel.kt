package com.yunduo.stretchbox.panel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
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
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.yunduo.stretchbox.ui.appearance.AppearanceStoreHolder
import com.yunduo.stretchbox.ui.appearance.CrosshairConfig
import com.yunduo.stretchbox.ui.appearance.Reticle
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
import com.yunduo.stretchbox.ui.glass.glassChrome
import com.yunduo.stretchbox.ui.glass.rememberGlassBackdrop
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val Accent = Color(0xFFB3D9FF)
private val PanelTint = Color(0xFF101724)
private val TextMain = Color.White
private val TextDim = Color.White.copy(alpha = 0.78f)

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
    LaunchedEffect(s.panelDamping, s.panelTiltStrength, s.panelTiltInvX, s.panelTiltInvY, s.panelAutoCenter) { c.syncTilt() }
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
            rotationZ = if (s.panelTilt) c.tilt.rotZ else 0f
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
                    if (custom != null) {
                        val ratio = maxOf(size.width / image.width, size.height / image.height)
                        val w = (image.width * ratio).roundToInt()
                        val h = (image.height * ratio).roundToInt()
                        drawImage(
                            image,
                            dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
                            dstSize = IntSize(w, h),
                            filterQuality = FilterQuality.Low,
                        )
                    } else {
                        // 使用面板实际覆盖的位置，移动面板时不再把整屏背景缩进面板。
                        drawImage(image, dstOffset = c.backgroundOffset((10 * density).roundToInt()),
                            dstSize = c.backgroundSize(), filterQuality = FilterQuality.Low)
                    }
                    if (custom != null) drawRect(Color.Black.copy(alpha = s.panelBackgroundDim))
                }
            }
        }
        Box(
            Modifier.matchParentSize().glassChrome(
                backdrop = backdrop,
                shape = shape,
                tint = PanelTint.copy(alpha = s.panelAlpha),
                blurDp = if (customUri == null) s.glassBlur else s.glassBlur * 0.6f,
                lensDp = minOf(s.glassLens, s.panelCorner * 0.7f),
                shine = s.glassShine * 0.72f,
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
                        2 -> ReticleTab()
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
    Row(
        Modifier.fillMaxWidth().height(34.dp).pointerInput(c) {
            detectDragGestures(
                onDragEnd = onDragEnd,
                onDragCancel = onDragEnd,
                onDrag = { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                },
            )
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                .background(Color.White.copy(alpha = 0.08f)),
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
    val names = listOf("监控", "画面", "准星", "外观")
    Column(
        Modifier.width(64.dp).verticalScroll(rememberScrollState())
            .clip(RoundedCornerShape(18.dp)).background(PanelTint.copy(alpha = 0.32f)).padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        names.forEachIndexed { i, label ->
            val selected = c.tab == i
            Box(
                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50))
                    .background(if (selected) Accent else Color.Transparent)
                    .clickable { c.tab = i },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (selected) PanelTint else TextMain, fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun MonitorTab(c: PanelController) {
    val h = c.hub
    val details = c.settings.panelDetails
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 340.dp
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!c.directMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatCell("采样帧率", h.fpsS, 0, "", CFps, Modifier.weight(1f))
                    StatCell("1% 低帧", h.low1S, 0, "", CLow, Modifier.weight(1f))
                    if (!compact) StatCell("平均帧时间", h.frameS, 1, " ms", Accent, Modifier.weight(1f))
                    if (!compact) StatCell("电池", h.batS, 1, "°", CBat, Modifier.weight(1f))
                }
            } else {
                Text("直通模式仅显示屏幕刷新率  ${h.screenRefresh.roundToInt()} Hz", color = TextDim, fontSize = 12.sp)
            }
            if (details) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatCell("CPU", h.cpuS, 0, "%", CCpu, Modifier.weight(1f))
                    StatCell("GPU", h.gpuS, 0, "%", CGpu, Modifier.weight(1f))
                    if (!compact) StatCell("系统内存", h.memoryS, 0, "%", Accent, Modifier.weight(1f))
                    if (!compact) StatCell("电池功率", h.powerS, 1, " W", CPower, Modifier.weight(1f))
                }
            }
            if (details || compact || c.directMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (compact || c.directMode) StatCell("电池", h.batS, 1, "°", CBat, Modifier.weight(1f))
                    if (details) {
                        StatCell("CPU 温度", h.cpuTempS, 1, "°", CCpuT, Modifier.weight(1f))
                        StatCell("GPU 温度", h.gpuTempS, 1, "°", CGpuT, Modifier.weight(1f))
                    }
                    if (compact && !details && !c.directMode) {
                        StatCell("帧时间", h.frameS, 1, " ms", Accent, Modifier.weight(1f))
                    }
                }
            }
            val fps: @Composable (Modifier) -> Unit = { m ->
                ChartCard("帧率 FPS", "绿 · 采样帧率    橙 · 1% 低帧", m) {
                    LineChart(listOf(h.fpsS, h.low1S), listOf(CFps, CLow), Modifier.fillMaxSize(), fixedMin = 0f, minSpan = 20f)
                }
            }
            val heat: @Composable (Modifier) -> Unit = { m ->
                ChartCard("温度 ℃", if (details) "黄 · 电池    红 · CPU    紫 · GPU" else "电池", m) {
                    val series = if (details) listOf(h.batS, h.cpuTempS, h.gpuTempS) else listOf(h.batS)
                    LineChart(series, listOf(CBat, CCpuT, CGpuT), Modifier.fillMaxSize(), minSpan = 8f)
                }
            }
            if (compact || c.directMode) {
                if (!c.directMode) fps(Modifier.fillMaxWidth())
                heat(Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fps(Modifier.weight(1f))
                    heat(Modifier.weight(1f))
                }
            }
            if (details) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartCard("占用 %", "青 · CPU    紫 · GPU", Modifier.weight(1f)) {
                        LineChart(listOf(h.cpuS, h.gpuS), listOf(CCpu, CGpu), Modifier.fillMaxSize(), fixedMin = 0f, fixedMax = 100f)
                    }
                    if (!compact) ChartCard("电池功率 W", "电流 × 电压", Modifier.weight(1f)) {
                        LineChart(listOf(h.powerS), listOf(CPower), Modifier.fillMaxSize(), fixedMin = 0f, minSpan = 4f)
                    }
                }
            }
            Text("每秒采样 · 最近 150 个点 · 缺少读数时显示 --", color = TextDim, fontSize = 10.sp)
        }
    }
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
            Text("直通模式已跳过 GL 重绘。要实时调色，请在应用的「画面」页关闭直通后重新进入游戏。", color = CLow, fontSize = 11.sp)
            return@Group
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
                            s.saveVisual(true)
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        if (s.colorAdjust) {
            Spacer(Modifier.height(6.dp))
            val names = listOf("明度", "对比度", "饱和度", "色温")
            for (i in 0..3) {
                PSlider(names[i], s.adjust[i], -1f..1f, "%+.2f".format(s.adjust[i]), { s.adjust[i] = it; s.saveVisual() }, { s.saveVisual(true) })
            }
            PSlider("自然饱和度", s.vibrance, -1f..1f, "%+.2f".format(s.vibrance), { s.vibrance = it; s.saveVisual() }, { s.saveVisual(true) })
            PSlider("暗部提亮", s.shadows, 0f..1f, "%.2f".format(s.shadows), { s.shadows = it; s.saveVisual() }, { s.saveVisual(true) })
        }
        PSlider("锐化", s.sharpness, 0f..1f, "%.2f".format(s.sharpness), { s.sharpness = it; s.saveVisual() }, { s.saveVisual(true) })
        Spacer(Modifier.height(4.dp))
        PillButton("全部重置") { s.resetAdjust(); s.sharpness = 0f; s.saveVisual(true) }
    }
}

@Composable
private fun ReticleTab() {
    val store = AppearanceStoreHolder.store ?: return
    val mark = store.current.crosshair
    fun update(value: CrosshairConfig) {
        store.previewCrosshair(value)
    }
    DisposableEffect(store) {
        onDispose { store.saveAppearance(store.current) }
    }
    Group("准星") {
        SwitchLine("显示准星", mark.enabled) { update(mark.copy(enabled = it)) }
        if (!mark.enabled) return@Group
        val styles = Reticle.entries.filter { it != Reticle.IMAGE || mark.imagePath.isNotBlank() }
        Choices(styles, mark.style, { it.label }) { update(mark.copy(style = it)) }
        val colors = listOf(null, 0xFF77FF98.toInt(), 0xFFFF626C.toInt(), 0xFFFFDE71.toInt(), 0xFF64D9FF.toInt())
        val labels = listOf("原色", "绿", "红", "黄", "蓝")
        Choices(colors, mark.tint, { labels[colors.indexOf(it)] }) { update(mark.copy(tint = it)) }
        PSlider("大小", mark.sizeDp, 18f..150f, "${mark.sizeDp.roundToInt()} dp", { update(mark.copy(sizeDp = it)) })
        PSlider("透明度", mark.alpha, 0.1f..1f, "%.0f%%".format(mark.alpha * 100), { update(mark.copy(alpha = it)) })
        PSlider("水平偏移", mark.offsetXDp, -80f..80f, "%.0f dp".format(mark.offsetXDp),
            { update(mark.copy(offsetXDp = it.roundToInt().toFloat())) })
        PSlider("垂直偏移", mark.offsetYDp, -80f..80f, "%.0f dp".format(mark.offsetYDp),
            { update(mark.copy(offsetYDp = it.roundToInt().toFloat())) })
        PillButton("恢复居中") { update(mark.copy(offsetXDp = 0f, offsetYDp = 0f)) }
    }
}

@Composable
private fun <T> Choices(items: List<T>, selected: T, label: (T) -> String, select: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { value ->
            val active = selected == value
            Text(
                label(value), fontSize = 12.sp, color = if (active) Color(0xFF062A2C) else TextMain,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (active) Accent else Color.White.copy(alpha = 0.10f))
                    .clickable { select(value) }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun LookTab(c: PanelController) {
    val s = c.settings
    var expanded by remember { mutableStateOf(false) }
    val dynamic = s.liquidGlass && s.panelBackgroundUri == null
    Group("效果与功耗") {
        SwitchLine("液态玻璃", s.liquidGlass) { s.liquidGlass = it; s.savePanel() }
        if (dynamic) {
            SwitchLine("定时刷新背景", s.panelSnapMs > 0) {
                s.panelSnapMs = if (it) 2000 else 0
                s.savePanel()
            }
        }
        if (c.tilt.available) SwitchLine("空间悬浮", s.panelTilt) { s.panelTilt = it; s.savePanel() }
        else Text("设备未提供旋转向量传感器", color = TextDim, fontSize = 11.sp)
        SwitchLine("硬件监控", s.panelDetails) {
            s.panelDetails = it
            c.hub.detailed = it
            s.savePanel()
        }
        Text("关闭硬件监控后保留帧率和电池温度。", color = TextDim, fontSize = 11.sp)
    }
    Spacer(Modifier.height(8.dp))
    Group("面板") {
        PSlider("面板大小", s.panelScale, 0.7f..1.25f, "%.2f×".format(s.panelScale),
            { s.panelScale = it }, { c.resize(); s.savePanel() })
        PSlider("玻璃深浅", s.panelAlpha, 0.08f..0.75f, "%.0f%%".format(s.panelAlpha * 100),
            { s.panelAlpha = it }, { s.savePanel() })
        if (s.liquidGlass) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton("选择背景图") { c.chooseBackground() }
                if (s.panelBackgroundUri != null) {
                    PillButton("恢复游戏背景") { s.panelBackgroundUri = null; s.savePanel() }
                }
            }
        }
        SwitchLine("显示侧边把手", s.panelHandle) { s.panelHandle = it; s.savePanel() }
        PillButton(if (expanded) "收起高级调节" else "高级调节") { expanded = !expanded }
    }
    if (!expanded) return
    Spacer(Modifier.height(8.dp))
    Group("玻璃细节") {
        PSlider("圆角", s.panelCorner, 10f..44f, "%.0f dp".format(s.panelCorner),
            { s.panelCorner = it }, { s.savePanel() })
        if (dynamic && s.panelSnapMs > 0) {
            Choices(listOf(1000, 2000, 4000), s.panelSnapMs, { "${it / 1000} 秒" }) {
                s.panelSnapMs = it
                s.savePanel()
            }
        }
        if (!s.liquidGlass) return@Group
        if (s.panelBackgroundUri != null) {
            PSlider("背景压暗", s.panelBackgroundDim, 0f..0.8f, "%.0f%%".format(s.panelBackgroundDim * 100),
                { s.panelBackgroundDim = it }, { s.savePanel() })
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            PSlider("模糊", s.glassBlur, 0f..22f, "%.0f dp".format(s.glassBlur),
                { s.glassBlur = it }, { s.savePanel() })
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            PSlider("折射", s.glassLens, 0f..18f, "%.0f dp".format(s.glassLens),
                { s.glassLens = it }, { s.savePanel() })
        }
        PSlider("高光", s.glassShine, 0f..0.32f, "%.0f%%".format(s.glassShine * 100),
            { s.glassShine = it }, { s.savePanel() })
    }
    if (s.panelTilt && c.tilt.available) {
        Spacer(Modifier.height(8.dp))
        Group("姿态补偿") {
            PSlider("灵敏度", s.panelTiltStrength, 0f..1f, "%.0f%%".format(s.panelTiltStrength * 100),
                { s.panelTiltStrength = it }, { s.savePanel() })
            PSlider("阻尼", s.panelDamping, 0f..1f, "%.0f%%".format(s.panelDamping * 100),
                { s.panelDamping = it }, { s.savePanel() })
            SwitchLine("上下反转", s.panelTiltInvX) { s.panelTiltInvX = it; s.savePanel() }
            SwitchLine("左右反转", s.panelTiltInvY) { s.panelTiltInvY = it; s.savePanel() }
            SwitchLine("自动回中", s.panelAutoCenter) { s.panelAutoCenter = it; s.savePanel() }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().border(0.7.dp, Color.White.copy(alpha = 0.13f), shape)
        .background(PanelTint.copy(alpha = 0.26f), shape).padding(12.dp)) {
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
