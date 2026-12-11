package com.yunduo.stretchbox.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.ASPECT_RATIOS
import com.yunduo.stretchbox.data.AspectRatio
import com.yunduo.stretchbox.data.COLOR_FILTERS
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.REFRESH_RATES
import com.yunduo.stretchbox.data.ResBoost
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.ChipRow
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.ui.components.NumberField
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.SliderRow
import com.yunduo.stretchbox.ui.components.SwitchRow
import androidx.compose.ui.platform.LocalContext
import com.yunduo.stretchbox.data.RatioControl
import com.yunduo.stretchbox.data.RatioMath
import com.yunduo.stretchbox.util.RefreshRateController
import com.yunduo.stretchbox.shizuku.ServiceClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.KeyboardType
import kotlin.math.abs
import kotlin.math.roundToInt

private val ADJUST_NAMES = listOf("明度", "对比度", "饱和度", "色温")

/** “画面”页：虚拟屏分辨率、分辨率增强、帧率、画面调节、滤镜、翻转 */
@Composable
fun DisplayScreen(settings: Settings, device: DeviceInfo, modifier: Modifier = Modifier) {
 AdaptiveColumn(
 modifier = modifier
  .verticalScroll(rememberScrollState())
  .padding(horizontal = 16.dp, vertical = 8.dp),
) {
  AppCard {
   SectionTitle("性能与画质模式")
   ChipRow(
    items = listOf(0 to "智能自动", 1 to "极限性能", 2 to "专业手动"),
    isSelected = { it.first == settings.perfMode },
    label = { it.second },
    onClick = { settings.applyPerfMode(it.first) },
   )
   HintText(
    when (settings.perfMode) {
     0 -> "智能自动：平衡高刷与功耗，优先稳帧并开启过热保护"
     1 -> "极限性能：锁定屏幕最高刷新率、持续性能调度与超清锐化"
     else -> "专业手动：完全自由调节下方分辨率倍率、刷新率与画质参数"
    }
   )
   Spacer(Modifier.height(8.dp))
  }

  // ---- 虚拟屏分辨率（从首页移入） ----
  AppCard {
   SectionTitle("虚拟屏分辨率")
   ChipRow(
    items = ASPECT_RATIOS,
    isSelected = { ratioMatches(settings, it) },
    label = { it.name },
    onClick = { settings.applyRatio(it.value, device.screenLong, device.densityDpi) },
   )
   Row(
    modifier = Modifier
     .fillMaxWidth()
     .padding(horizontal = 20.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
   ) {
    NumberField("宽 px", settings.widthText, { settings.widthText = it }, Modifier.weight(1f))
    NumberField("高 px", settings.heightText, { settings.heightText = it }, Modifier.weight(1f))
    NumberField("DPI", settings.dpiText, { settings.dpiText = it }, Modifier.weight(1f))
   }
   Spacer(Modifier.height(16.dp))
  }

    AppCard {
     val ctx = LocalContext.current
     val opts = remember { RefreshRateController.availableOptions(ctx) }
     var nowHz by remember { mutableStateOf(RefreshRateController.currentHz(ctx)) }
     var memcOn by remember { mutableStateOf(false) }
     SectionTitle("系统刷新率与插帧")
     HintText("当前真屏 ${nowHz} Hz")
     if (opts.isEmpty()) {
      HintText("这块屏幕没有 120 / 144 / 165 / 185 Hz 档位")
     } else {
      ChipRow(
       items = opts,
       isSelected = { it == nowHz },
       label = { "$it Hz" },
       onClick = { hz ->
        thread {
         if (!RefreshRateController.isReady()) {
          RefreshRateController.postToast(ctx, "需要先连接 Shizuku 或授权 Root")
         } else {
          val ok = RefreshRateController.setRefreshRate(ctx, hz)
          Thread.sleep(800)
          nowHz = RefreshRateController.currentHz(ctx)
          RefreshRateController.postToast(ctx, if (ok) "已请求 ${hz}Hz，当前 ${nowHz}Hz" else "设置失败，这个档位可能不被系统接受")
         }
        }
       },
      )
     }
     SwitchRow(
      title = "插帧（MEMC）",
      summary = "按品牌探测系统里的插帧开关再写入，找不到会提示",
      checked = memcOn,
      onCheckedChange = { on ->
       memcOn = on
       thread {
        if (!RefreshRateController.isReady()) {
         RefreshRateController.postToast(ctx, "需要先连接 Shizuku 或授权 Root")
         memcOn = false
        } else {
         val n = RefreshRateController.setMemc(on)
         val act = if (on) "开启" else "关闭"
         if (n > 0) {
          RefreshRateController.postToast(ctx, "已${act} ${n} 个插帧开关")
         } else {
          memcOn = false
          RefreshRateController.postToast(ctx, "本机没有探测到插帧开关")
         }
        }
       }
      },
     )
     TextButton(
      onClick = {
       thread {
        RefreshRateController.restoreDefault()
        Thread.sleep(800)
        nowHz = RefreshRateController.currentHz(ctx)
        RefreshRateController.postToast(ctx, "已恢复系统默认刷新率")
       }
      },
      modifier = Modifier.padding(horizontal = 8.dp),
     ) { Text("恢复系统默认刷新率") }
     Spacer(Modifier.height(8.dp))
    }

  if (settings.lspMode) AppCard {
   SectionTitle("LSP 画面（Xposed 模块）")
   ChipRow(
    items = RatioMath.PRESETS.mapIndexed { i, t -> i to t.first } + (RatioMath.CUSTOM_IDX to "自定义"),
    isSelected = { it.first == settings.ratioIdx },
    label = { it.second },
    onClick = { settings.ratioIdx = it.first },
   )
   if (settings.ratioIdx >= RatioMath.CUSTOM_IDX) {
    RatioInput(settings)
   }
   ChipRow(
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
     NumberField("宽 px", settings.lspCustomW.toString(), { settings.lspCustomW = it.toIntOrNull() ?: 0 }, Modifier.weight(1f))
     NumberField("高 px", settings.lspCustomH.toString(), { settings.lspCustomH = it.toIntOrNull() ?: 0 }, Modifier.weight(1f))
    }
   }
   SwitchRow(
    title = "触摸坐标修正",
    summary = "拉伸后点击位置会偏，开启后按拉伸比例换算触摸；下面可以微调偏移和横向缩放。改完设置后，强行停止游戏再启动才完全生效",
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
   }
   SwitchRow(
    title = "同步修改屏幕尺寸（实验）",
    summary = "进游戏后画面又变回正常时再开：让游戏读到的屏幕尺寸也变成拉伸后的尺寸，避免它按真实屏幕重设渲染分辨率。可能影响个别游戏的界面布局，改完要强行停止游戏再启动",
    checked = settings.lspFakeDisplay,
    onCheckedChange = { settings.lspFakeDisplay = it },
   )
   HintText("模块状态：" + if (com.yunduo.stretchbox.lsp.LspStatus.isActive()) "已激活" else "未检测到")
   Spacer(Modifier.height(8.dp))
  }

  if (settings.launchMode == 2) AppCard {
   val ctx = LocalContext.current
   SectionTitle("Root 直改比例")
   HintText(
    when {
     !settings.rootAgreed -> "当前尚未同意 Root 授权声明；启动时会先请求授权"
     ServiceClient.rootMode && ServiceClient.service != null -> "Root 服务已连接 · 可使用直改比例或 Root 虚拟屏"
     else -> "Root 模式 · 直改比例只需 su 授权，不依赖 Root 虚拟屏服务"
    }
   )
   SwitchRow(
    title = "启用",
    summary = "只需要 su 授权，不依赖 Root 服务。用 Root 启动时，直接修改系统显示比例再启动游戏，不经过虚拟屏：没有额外合成，帧率和延迟与原生一致，短边保持原生清晰度；游戏退出后自动恢复。下面的“增强分辨率”“画面调节”只对虚拟屏（Shizuku）模式生效",
    checked = settings.ratioMode,
    onCheckedChange = { settings.ratioMode = it },
   )
   ChipRow(
    items = RatioMath.PRESETS.mapIndexed { i, t -> i to t.first } + (RatioMath.CUSTOM_IDX to "自定义"),
    isSelected = { it.first == settings.ratioIdx },
    label = { it.second },
    onClick = { settings.ratioIdx = it.first },
   )
   if (settings.ratioIdx >= RatioMath.CUSTOM_IDX) {
    RatioInput(settings)
   }
   val nat = RatioMath.nativeSize(ctx)
   if (nat != null) {
    val plan = RatioMath.plan(nat.first, nat.second, settings.ratioValue())
    HintText("原生 ${nat.first}×${nat.second} → 实际 ${plan.w}×${plan.h}")
   }
   TextButton(
    onClick = { RatioControl.restore(ctx) },
    modifier = Modifier.padding(horizontal = 8.dp),
   ) { Text("立即恢复系统比例") }
   Spacer(Modifier.height(8.dp))
  }

  AppCard {
   SectionTitle("增强分辨率 / 提升帧率")
   ChipRow(
    items = ResBoost.SCALES,
    isSelected = { it.first == settings.resScale },
    label = { it.second },
    onClick = { settings.resScale = it.first },
   )
   val w = settings.widthText.toIntOrNull()
   val h = settings.heightText.toIntOrNull()
   val d = settings.dpiText.toIntOrNull()
   if (w != null && h != null && d != null) {
    val r = ResBoost.apply(w, h, d, settings.resScale)
    HintText("实际虚拟屏：${r.w}×${r.h} · ${r.dpi} dpi" + if (r.k < settings.resScale) "（已按像素上限自动降低，避免掉帧）" else "")
   }
   SwitchRow(
    title = "直通模式（最低延迟）",
    summary = "虚拟屏直接输出到屏幕，由系统合成器缩放，省掉一整轮 GL 重绘，帧率最高。" +
     "代价：滤镜、锐化、翻转和陀螺仪旋转在直通模式下不生效；与「陀螺仪修复」同时开时会自动退回 GL 渲染",
    checked = settings.directMode,
    onCheckedChange = { settings.directMode = it },
   )
   SwitchRow(
    title = "提升帧率模式",
    summary = "锁定真屏最高刷新率、开启持续性能模式、向系统声明目标帧率；更费电、更热，不能超过游戏自身的帧率上限",
    checked = settings.boostFps,
    onCheckedChange = { settings.boostFps = it },
   )
   ChipRow(
    items = REFRESH_RATES,
    isSelected = { it.first == settings.refreshHz },
    label = { it.second },
    onClick = { settings.refreshHz = it.first },
   )
   Spacer(Modifier.height(8.dp))
  }

  AppCard {
   SectionTitle("画质增强")
   HintText("锐化补偿拉伸后的发糊。画面调色只在「拉伸容器」里生效，并且按游戏单独保存：换游戏自动换回它自己的参数")
   SliderRow(
    title = "锐化（画质增强）",
    valueText = "${(settings.sharpness * 100).roundToInt()}%",
    value = settings.sharpness,
    onValueChange = { settings.sharpness = it },
    valueRange = 0f..1f,
   )
   SwitchRow(
    title = "画面调色",
    summary = "明度 / 对比度 / 饱和度 / 色温，预设一键套用；个别机型开着可能闪烁，闪就关掉",
    checked = settings.colorAdjust,
    onCheckedChange = { settings.colorAdjust = it },
   )
   if (settings.colorAdjust) {
    ChipRow(
     items = COLOR_FILTERS,
     isSelected = { p -> (0..3).all { i -> abs(settings.adjust[i] - p.values[i]) < 0.001f } },
     label = { it.name },
     onClick = { settings.applyFilter(it) },
    )
    ADJUST_NAMES.forEachIndexed { i, name ->
     SliderRow(
      title = name,
      valueText = (settings.adjust[i] * 100).roundToInt().toString(),
      value = settings.adjust[i],
      onValueChange = { settings.adjust[i] = it },
      valueRange = -1f..1f,
     )
    }
    TextButton(onClick = { settings.resetAdjust() }) { Text("全部归零") }
   }
   Spacer(Modifier.height(12.dp))
  }

  AppCard {
   SectionTitle("画面翻转")
   SwitchRow(
    title = "上下翻转",
    summary = "画面倒了就打开",
    checked = settings.flipV,
    onCheckedChange = { settings.flipV = it },
   )
   SwitchRow(
    title = "左右翻转",
    checked = settings.flipH,
    onCheckedChange = { settings.flipH = it },
   )
   Spacer(Modifier.height(8.dp))
  }

  AppCard {
   SectionTitle("陀螺仪")
   SwitchRow(
    title = "陀螺仪修复模式",
    summary = "竖屏创建虚拟屏，修复陀螺仪轴错位",
    checked = settings.gyroFix,
    onCheckedChange = { settings.gyroFix = it },
   )
   SwitchRow(
    title = "陀螺仪方向反转",
    summary = "修复后视角方向反了就打开",
    checked = settings.gyroInvert,
    onCheckedChange = { settings.gyroInvert = it },
    enabled = settings.gyroFix,
   )
   Spacer(Modifier.height(8.dp))
  }
 }
}

/** 自定义宽高比：自己填“宽 : 高”两个数（可以带小数，如 19.5 : 9），不再拖滑块。范围 1:1 ~ 3:1 */
@Composable
private fun RatioInput(settings: Settings) {
 fun fmt(v: Float): String =
  if (v == v.toInt().toFloat()) v.toInt().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')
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
   if (r >= 1f && r <= 3f) settings.ratioCustom = r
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
   keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
   modifier = Modifier.weight(1f),
  )
 }
 HintText(
  when {
   parsed == null -> "请填入数字，比如 21 和 9"
   parsed < 1f || parsed > 3f -> "比例需要在 1 : 1 到 3 : 1 之间（现在是 %.2f : 1），超出范围不会生效".format(parsed)
   else -> "当前 %.2f : 1".format(parsed)
  },
 )
}

private fun ratioMatches(s: Settings, r: AspectRatio): Boolean {
 val w = s.widthText.toIntOrNull() ?: return false
 val h = s.heightText.toIntOrNull() ?: return false
 return h > 0 && kotlin.math.abs(w.toDouble() / h - r.value) < 0.01
}

private fun signedPercent(v: Float): String {
 val p = (v * 100).roundToInt()
 return if (p > 0) "+$p%" else "$p%"
}
