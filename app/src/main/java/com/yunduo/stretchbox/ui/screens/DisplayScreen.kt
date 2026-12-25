package com.yunduo.stretchbox.ui.screens

import com.yunduo.stretchbox.i18n.messageForUi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.barInset
import androidx.compose.material3.OutlinedTextField
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.DisplayPolicy
import com.yunduo.stretchbox.data.RatioControl
import com.yunduo.stretchbox.data.RatioMath
import com.yunduo.stretchbox.data.ResBoost
import com.yunduo.stretchbox.data.RenderPreset
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.ChoiceRow
import com.yunduo.stretchbox.ui.components.ChoiceIcon
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.ui.components.HudOverlayCard
import com.yunduo.stretchbox.ui.components.NumberField
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.SliderRow
import com.yunduo.stretchbox.ui.components.SwitchRow
import com.yunduo.stretchbox.util.RefreshRateController
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 「画面」页。按 KernelSU 的方式重排：一张卡只讲一件事，同一件事只出现在一个地方。
 *
 *  1. 拉伸比例       —— 虚拟屏 / Root 直改 / LSP 共用，只在这里选
 *  2. 虚拟屏分辨率   —— 宽高 DPI + 清晰度倍率（原「增强分辨率」）
 *  3. 帧率           —— 虚拟屏目标帧率 + 提升帧率模式
 *  4. 悬浮帧率窗     —— 开关、锁定、位置（原来分散在设置页和滤镜页）
 *  5. 渲染方式       —— 直通模式 + 翻转 + 陀螺仪（直通会让它们失效，所以放在一起）
 *  6. 系统屏幕刷新率 —— 改真机屏幕，和虚拟屏帧率分开
 *  7. LSP / Root 模式专属项
 *
 * 「锐化」「画面调色」只在「滤镜」页出现，这里不再重复。
 */
@Composable
fun DisplayScreen(settings: Settings, device: DeviceInfo, modifier: Modifier = Modifier, onOpenFilters: () -> Unit = {}) {
    val ctx = LocalContext.current

    val manager = ctx.getSystemService(DisplayManager::class.java)
    fun supportedRates() = DisplayPolicy.available(manager.getDisplay(Display.DEFAULT_DISPLAY))
        .map { it.refreshRate.roundToInt() }.distinct().sorted().ifEmpty { device.refreshRates }
    var rates by remember(ctx) { mutableStateOf(supportedRates()) }
    var opts by remember(ctx) { mutableStateOf(RefreshRateController.availableOptions(ctx)) }
    var nowHz by remember(ctx) { mutableStateOf(RefreshRateController.currentHz(ctx)) }
    var pending by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(manager) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) {
                if (id != Display.DEFAULT_DISPLAY) return
                rates = supportedRates()
                opts = RefreshRateController.availableOptions(ctx)
                nowHz = RefreshRateController.currentHz(ctx)
            }
        }
        manager.registerDisplayListener(listener, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { manager.unregisterDisplayListener(listener) }
    }

    // Make the foreground settings window vote for the selected mode while checking it.
    // Keep this separate from the persistent system preference and the game's own target.
    val window = (ctx as? android.app.Activity)?.window
    DisposableEffect(window, requested, rates) {
        val mode = DisplayPolicy.available(manager.getDisplay(Display.DEFAULT_DISPLAY))
            .firstOrNull { it.refreshRate.roundToInt() == requested }
        val old = window?.attributes?.preferredDisplayModeId ?: 0
        if (window != null && mode != null) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = mode.modeId }
        }
        onDispose {
            if (window != null && mode != null && window.attributes.preferredDisplayModeId == mode.modeId) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = old }
            }
        }
    }
    fun requestRate(rate: Int) {
        if (pending) return
        pending = true
        requested = 0
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    when {
                        !RefreshRateController.isReady() -> "需要先连接 Shizuku 或授权 Root"
                        rate == 0 -> {
                            RefreshRateController.restoreDefault()
                            null
                        }
                        !RefreshRateController.setRefreshRate(ctx, rate) -> "设置失败，这个档位可能不被系统接受"
                        else -> null
                    }
                }
                if (result != null) RefreshRateController.postToast(ctx, result)
                else {
                    requested = rate
                    delay(800)
                    nowHz = RefreshRateController.currentHz(ctx)
                    opts = RefreshRateController.availableOptions(ctx)
                }
            } finally {
                pending = false
            }
        }
    }

    AdaptiveColumn(
        modifier = modifier
            .verticalScroll(rememberScrollState()).barInset()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        AppCard {
            com.yunduo.stretchbox.ui.components.ClickRow(
                "画面滤镜", "色彩预设、实时预览与锐化", onClick = onOpenFilters,
            )
        }
        // ── 1. 拉伸比例 ────────────────────────────────────────────
        AppCard {
            ChoiceRow("拉伸比例", "", ChoiceIcon.Display,
                items = listOf(RatioMath.ORIGINAL_IDX to "原比例") + RatioMath.PRESETS.mapIndexed { i, t -> i to t.first } +
                    (RatioMath.CUSTOM_IDX to "自定义"),
                isSelected = { it.first == settings.ratioIdx },
                label = { it.second },
                onClick = { idx ->
                    settings.ratioIdx = idx.first
                    applyRatioToDisplay(settings, device)
                },
            )
            if (settings.ratioIdx >= RatioMath.CUSTOM_IDX) {
                RatioInput(settings) { applyRatioToDisplay(settings, device) }
            }
            if (settings.originalRatio) {
                HintText(if (settings.launchMode == 3) "LSP 直启不支持滤镜，请切换到虚拟屏启动。"
                    else if (settings.effectiveDirect) "原比例 · 系统直通，滤镜已暂停。"
                    else messageForUi("原比例 · %s × %s · GL 虚拟屏，不修改系统分辨率。", device.screenLong, device.screenShort))
                Spacer(Modifier.height(8.dp))
            }
        }

        // ── 2. 虚拟屏分辨率 ───────────────────────────────────────
        AppCard {
            ChoiceRow("虚拟屏分辨率", "", ChoiceIcon.Settings,
                items = RenderPreset.entries,
                isSelected = {
                    kotlin.math.abs(settings.resScale - it.scale) < 0.001f &&
                        settings.sharpness == it.sharpness
                },
                label = { it.label },
                onClick = settings::applyPerfMode,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!settings.originalRatio) {
                    NumberField("宽 px", settings.widthText, { settings.widthText = it }, Modifier.weight(1f))
                    NumberField("高 px", settings.heightText, { settings.heightText = it }, Modifier.weight(1f))
                }
                NumberField("DPI", settings.dpiText, { settings.dpiText = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            HintText(if (settings.originalRatio) "1× 跟随屏幕分辨率。流畅档等比缩小到 0.8×，保留滤镜并降低 GPU 负担。"
                else "1× 使用上方分辨率。降低倍率可减轻 GPU 负担，升高倍率可改善细节。DPI 同步调整。")
            SliderRow(
                title = "清晰度倍率",
                valueText = "%.2f×".format(settings.resScale),
                value = settings.resScale,
                onValueChange = { settings.resScale = it },
                valueRange = 0.5f..4f,
                steps = ((4f - 0.5f) / 0.05f).roundToInt() - 1,
            )
            val w = settings.widthText.toIntOrNull()
            val h = settings.heightText.toIntOrNull()
            val d = settings.dpiText.toIntOrNull()
            if (w != null && h != null && d != null && w >= 200 && h >= 200 && d >= 72) {
                val r = ResBoost.apply(w, h, d, settings.resScale)
                HintText(messageForUi("虚拟屏 %d×%d · %d dpi · 基准像素的 %d%%",
                    r.w, r.h, r.dpi, r.pixelPercent(w, h)))
                if (r.k + 0.001f < settings.resScale) HintText("已按 4096 像素单边和 830 万总像素上限降低倍率。")
            }
            if (settings.resScale > 1.0f) HintText("轻超采样请求 1.10×，不加锐化。画质档请求 1.25×。游戏可能自行限制分辨率，发热或跟手变差时请回到均衡。重进虚拟屏生效。")
            Spacer(Modifier.height(8.dp))
        }

        // ── 3. 帧率 ──────────────────────────────────────────────
        AppCard {
            ChoiceRow("帧率", "虚拟屏目标刷新率", ChoiceIcon.Rate,
                items = listOf(0) + rates,
                isSelected = { it == settings.refreshHz },
                label = { if (it == 0) "自动（最高）" else "$it Hz" },
                onClick = { settings.refreshHz = it },
            )
            if (settings.refreshHz > 0 && settings.refreshHz !in rates) {
                HintText(messageForUi("这台设备没有 %sHz 档位，虚拟屏会用最接近的一档", settings.refreshHz))
            }
            SwitchRow(
                title = "提升帧率模式",
                summary = "请求持续性能模式并提高系统峰值刷新率上限。可能增加功耗，实际帧率仍由游戏和系统决定。",
                checked = settings.boostFps,
                onCheckedChange = { settings.boostFps = it },
            )
            Spacer(Modifier.height(8.dp))
        }

        if (android.os.Build.VERSION.SDK_INT >= 31 && !settings.lspMode &&
            !(settings.launchMode == 2 && settings.rootDirect)) {
            settings.pkg?.let { game ->
                AppCard {
                    SwitchRow(
                        title = "片头 3×（实验）",
                        summary = if (settings.forceStop) "仅对当前游戏冷启动时支持系统倍速的短片生效"
                            else "需先开启启动前结束游戏进程",
                        checked = game in settings.introGames,
                        enabled = settings.forceStop || game in settings.introGames,
                        onCheckedChange = { settings.enableIntroSpeed(game, it) },
                    )
                }
            }
        }

        // ── 4. 悬浮帧率窗 ────────────────────────────────────────
        HudOverlayCard(settings)

        // ── 5. 渲染方式 ──────────────────────────────────────────
        AppCard {
            SectionTitle("渲染方式")
            SwitchRow(
                title = "直通模式",
                summary = "省去一次 GL 重绘，适合优先考虑跟手性的玩家。原比例单独记忆此开关。",
                checked = settings.effectiveDirect,
                enabled = !settings.gyroFix,
                onCheckedChange = { settings.requestedDirect = it },
            )
            if (settings.gyroFix) {
                HintText("陀螺仪修复使用 GL。仅在横竖轴错位时开启，它不会提高传感器采样率。")
            } else if (settings.effectiveDirect) {
                HintText("直通时暂停滤镜、锐化、翻转和陀螺仪修复。需要这些功能时请关闭直通并重新进入游戏。")
            }
            SwitchRow(
                title = "上下翻转",
                summary = null,
                checked = settings.flipV,
                enabled = !settings.effectiveDirect,
                onCheckedChange = { settings.flipV = it },
            )
            SwitchRow(
                title = "左右翻转",
                checked = settings.flipH,
                enabled = !settings.effectiveDirect,
                onCheckedChange = { settings.flipH = it },
            )
            SwitchRow(
                title = "陀螺仪修复模式",
                summary = "跟随系统横屏方向校正坐标轴，仅在轴向错误时开启",
                checked = settings.gyroFix,
                enabled = !settings.effectiveDirect,
                onCheckedChange = { settings.gyroFix = it },
            )
            SwitchRow(
                title = "陀螺仪方向反转",
                summary = "修复后视角方向反了就打开",
                checked = settings.gyroInvert,
                enabled = !settings.effectiveDirect && settings.gyroFix,
                onCheckedChange = { settings.gyroInvert = it },
            )
            Spacer(Modifier.height(8.dp))
        }

        // ── 6. 系统屏幕刷新率（真机） ────────────────────────────
        AppCard {
            if (opts.isEmpty()) {
                SectionTitle("系统屏幕刷新率")
                HintText(messageForUi("当前真屏 %s Hz", nowHz))
            } else {
                ChoiceRow("系统屏幕刷新率", "真屏刷新率，需 Shizuku 或 Root", ChoiceIcon.Rate,
                    fallback = "$nowHz Hz",
                    items = if (pending) emptyList() else opts,
                    isSelected = { it == nowHz },
                    label = { "$it Hz" },
                    onClick = ::requestRate,
                )
                if (!pending && requested > 0 && requested in rates && !settings.lspMode &&
                    !(settings.launchMode == 2 && settings.rootDirect) &&
                    DisplayPolicy.targetHz(settings.refreshHz, rates) != requested) {
                    TextButton(onClick = { settings.refreshHz = requested }) {
                        Text(messageForUi("虚拟屏也使用 %s Hz", requested))
                    }
                }
                if (!pending && requested > 0 && requested != nowHz) {
                    HintText(messageForUi("已请求 %sHz，当前 %sHz", requested, nowHz))
                }
            }
            TextButton(
                enabled = !pending,
                onClick = { requestRate(0) },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text("恢复系统默认刷新率") }
            Spacer(Modifier.height(8.dp))
        }

        // ── 7. LSP 模式 ──────────────────────────────────────────
        if (settings.lspMode) AppCard {
            ChoiceRow("LSP 缩放方式", "重新启动游戏后生效", ChoiceIcon.Display,
                items = listOf(0 to "标准（短边不变）", 1 to "高清（长边不变）", 2 to "自定义宽高"),
                isSelected = { it.first == settings.lspScaleMode },
                label = { it.second },
                onClick = { settings.lspScaleMode = it.first },
            )
            if (settings.lspScaleMode == 2) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NumberField(
                        "宽 px", settings.lspCustomW.toString(),
                        { settings.lspCustomW = it.toIntOrNull() ?: 0 }, Modifier.weight(1f),
                    )
                    NumberField(
                        "高 px", settings.lspCustomH.toString(),
                        { settings.lspCustomH = it.toIntOrNull() ?: 0 }, Modifier.weight(1f),
                    )
                }
            }
            SwitchRow(
                title = "触摸坐标修正",
                summary = "按实际游戏画面换算触点。先用默认值测试，仍有偏差再微调。修改后请强行停止游戏再启动。",
                checked = settings.lspTouch,
                onCheckedChange = { settings.lspTouch = it },
            )
            if (settings.lspTouch) {
                SliderRow(
                    title = "横向偏移",
                    valueText = "${settings.lspOffX} px",
                    value = settings.lspOffX.toFloat(),
                    onValueChange = { settings.lspOffX = it.roundToInt() },
                    valueRange = -2000f..2000f,
                )
                SliderRow(
                    title = "纵向偏移",
                    valueText = "${settings.lspOffY} px",
                    value = settings.lspOffY.toFloat(),
                    onValueChange = { settings.lspOffY = it.roundToInt() },
                    valueRange = -2000f..2000f,
                )
                SliderRow(
                    title = "横向缩放",
                    valueText = "${settings.lspTouchPct}%",
                    value = settings.lspTouchPct.toFloat(),
                    onValueChange = { settings.lspTouchPct = it.roundToInt() },
                    valueRange = 20f..300f,
                )
                TextButton(
                    onClick = {
                        settings.lspOffX = 0
                        settings.lspOffY = 0
                        settings.lspTouchPct = 100
                        settings.save()
                    },
                    enabled = settings.lspOffX != 0 || settings.lspOffY != 0 || settings.lspTouchPct != 100,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("重置触摸微调") }
            }
            SwitchRow(
                title = "同步修改屏幕尺寸（实验）",
                summary = "进游戏后画面又变回正常时再开：让游戏读到的屏幕尺寸也变成拉伸后的尺寸，避免它按真实屏幕重设渲染分辨率。可能影响个别游戏的界面布局，改完要强行停止游戏再启动",
                checked = settings.lspFakeDisplay,
                onCheckedChange = { settings.lspFakeDisplay = it },
            )
            HintText(messageForUi("模块状态：") + if (com.yunduo.stretchbox.lsp.LspStatus.isActive()) messageForUi("已激活") else messageForUi("未检测到"))
            Spacer(Modifier.height(8.dp))
        }

        // ── 8. Root 直改比例 ─────────────────────────────────────
        if (settings.launchMode == 2 && !settings.originalRatio) AppCard {
            SectionTitle("Root 直改比例")
            HintText(
                when {
                    !settings.rootAgreed -> "当前尚未同意 Root 授权声明；启动时会先请求授权"
                    ServiceClient.rootMode && ServiceClient.service != null -> "Root 服务已连接 · 可使用直改比例或 Root 虚拟屏"
                    else -> "Root 模式 · 直改比例只需 su 授权，不依赖 Root 虚拟屏服务"
                },
            )
            SwitchRow(
                title = "启用直改比例",
                summary = "直接修改系统显示比例，退出游戏时尝试恢复。需要 su 授权。直改会跳过虚拟屏、滤镜、准星和面板。",
                checked = settings.ratioMode,
                onCheckedChange = { settings.ratioMode = it },
            )
            val nat = RatioMath.nativeSize(ctx)
            if (nat != null) {
                val plan = RatioMath.plan(nat.first, nat.second, settings.ratioValue())
                HintText(messageForUi("原生 %s×%s → 实际 %s×%s", nat.first, nat.second, plan.w, plan.h))
            }
            TextButton(
                onClick = { RatioControl.restore(ctx) },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text("立即恢复系统比例") }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** 选比例时同步写虚拟屏宽高（虚拟屏用宽高，LSP / Root 用比例值，这里让两边保持一致） */
private fun applyRatioToDisplay(settings: Settings, device: DeviceInfo) {
    if (settings.originalRatio) settings.syncOriginalSize(device) else settings.applyRatio(
        settings.ratioValue().toDouble(),
        device.screenLong,
        device.screenShort,
        device.densityDpi,
    )
    settings.save()
}

/** 自定义宽高比：自己填“宽 : 高”两个数（可以带小数，如 19.5 : 9），不再拖滑块。范围 1:1 ~ 3:1 */
@Composable
private fun RatioInput(settings: Settings, onCommit: () -> Unit) {
    fun fmt(v: Float): String =
        if (v == v.toInt().toFloat()) v.toInt().toString() else "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

    fun clean(s: String): String {
        var dot = false
        return s.filter { c ->
            if (c == '.') {
                if (dot) false else { dot = true; true }
            } else c.isDigit()
        }.take(6)
    }

    var wText by remember { mutableStateOf(fmt(settings.ratioCustom)) }
    var hText by remember { mutableStateOf("1") }
    val w = wText.toFloatOrNull()
    val h = hText.toFloatOrNull()
    val parsed: Float? = if (w != null && h != null && h > 0f) w / h else null

    fun commit(wt: String, ht: String) {
        val a = wt.toFloatOrNull()
        val b = ht.toFloatOrNull()
        if (a != null && b != null && b > 0f) {
            val r = a / b
            if (r >= 1f && r <= 3f) {
                settings.ratioCustom = r
                onCommit()
            }
        }
    }

    // 外部改了比例（比如切换游戏载入了它自己的设置）时，输入框跟着更新；自己输入时不会被打断
    LaunchedEffect(settings.ratioCustom) {
        if (parsed == null || abs(parsed - settings.ratioCustom) > 0.005f) {
            wText = fmt(settings.ratioCustom)
            hText = "1"
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = wText,
            onValueChange = { v ->
                val c = clean(v)
                wText = c
                commit(c, hText)
            },
            label = { Text("宽") },
            singleLine = true,
            shape = androidx.compose.material3.MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
        Text(":")
        OutlinedTextField(
            value = hText,
            onValueChange = { v ->
                val c = clean(v)
                hText = c
                commit(wText, c)
            },
            label = { Text("高") },
            singleLine = true,
            shape = androidx.compose.material3.MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
    }
    HintText(
        when {
            parsed == null -> "请填入数字，比如 21 和 9"
            parsed < 1f || parsed > 3f -> messageForUi("比例需要在 1 : 1 到 3 : 1 之间（现在是 %.2f : 1），超出范围不会生效", parsed)
            else -> messageForUi("当前 %.2f : 1", parsed)
        },
    )
}
