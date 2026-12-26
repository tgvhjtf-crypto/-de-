package com.yunduo.stretchbox.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import com.yunduo.stretchbox.shizuku.ServiceClient
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

enum class RenderPreset(val label: String, val scale: Float, val sharpness: Float) {
    SMOOTH("流畅", 0.8f, 0f),
    BALANCED("均衡", 1f, 0f),
    QUALITY("画质", 1.25f, 0.35f),
    DETAIL("轻超采样", 1.10f, 0f)
}

/**
* 全部用户设置。
* 字段是 Compose 状态，界面直接读写；[save] 落盘，[reload] 重新读盘。
* SharedPreferences 的文件名和 key 与旧版保持一致，升级后原有设置不会丢。
*/
class Settings(context: Context) {

 private val sp = context.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)
 private val appCtx = context.applicationContext

 var pkg by mutableStateOf<String?>(null)

 // 输入框用字符串保存，允许用户清空后重新输入
 var widthText by mutableStateOf("")
 var heightText by mutableStateOf("")
 var dpiText by mutableStateOf("")

 /** 0 = 自动跟随真屏 */
 var refreshHz by mutableIntStateOf(0)
 var forceStop by mutableStateOf(true)

 var gyroFix by mutableStateOf(false)
 var gyroInvert by mutableStateOf(false)
 var gyroDiag by mutableStateOf(false)

 var flipV by mutableStateOf(false)
 var flipH by mutableStateOf(false)

 /** 容器内悬浮帧率 / 通知栏性能监控 */
 var showFps by mutableStateOf(true)
 var showStats by mutableStateOf(false)

 /** 帧率悬浮窗位置（0..1 相对比例，按屏幕尺寸自适应）与局内锁定（禁止拖动） */
 var fpsX by mutableStateOf(0.06f)
 var fpsY by mutableStateOf(0.03f)
 var fpsLock by mutableStateOf(false)

 /** 外观：莫奈取色（Android 12+）；关闭后用色相/饱和度手动调色 */
 var monet by mutableStateOf(true)
 var accentHue by mutableStateOf(150f)
 var accentSat by mutableStateOf(0.6f)

 /** Root 免责声明：是否已同意（持久化）/ 是否正在显示对话框（仅界面状态） */
 var rootAgreed by mutableStateOf(false)
 var showRootDisclaimer by mutableStateOf(false)

 /** 画质增强（锐化）0..1，补偿拉伸缩放带来的发糊 */
 var sharpness by mutableStateOf(0f)

 /** 画面预设：0 流畅 / 1 均衡 / 2 画质 / 3 轻超采样 */
 var perfMode by mutableIntStateOf(0)

 /** 增强分辨率倍率（1 = 关）与提升帧率模式 */
 var resScale by mutableStateOf(1f)
 var introGames by mutableStateOf(emptySet<String>())
  private set
 fun enableIntroSpeed(game: String, enabled: Boolean) {
  introGames = if (enabled) introGames + game else introGames - game
  sp.edit().putStringSet("introGames", introGames).apply()
 }
 var boostFps by mutableStateOf(false)

 /** 直通模式：虚拟屏直接输出到屏幕，由系统缩放，零 GL 重绘；代价是滤镜/锐化/翻转/陀螺仪旋转失效 */
 var directMode by mutableStateOf(false)
 // 原比例默认继续使用 GL 滤镜，不继承其他比例下的直通选择。
 var originalDirect by mutableStateOf(false)

 /** 启动后在容器内显示实时日志窗口/ 历史日志对话框（仅界面状态） */
 var showLog by mutableStateOf(false)
 var showLogDialog by mutableStateOf(false)

 /** 0 跟随系统 / 1 浅色 / 2 深色 */
 var themeMode by mutableStateOf(0)

 /** 按游戏单独保存配置 / 过热提醒 / 自检向导 */
 var perGame by mutableStateOf(true)
 var tempAlert by mutableStateOf(true)
 var tempLimit by mutableStateOf(42f)
 var setupDone by mutableStateOf(false)
 var amoled by mutableStateOf(false)
 var showLicenses by mutableStateOf(false)
 var showSetup by mutableStateOf(false)

 var panelBackgroundUri by mutableStateOf<String?>(null)
 var panelBackgroundDim by mutableStateOf(0.28f)
 var liquidGlass by mutableStateOf(true)

 /** 游戏内控制面板：三击音量键唤出 */
 var panelEnabled by mutableStateOf(true)
 var panelHandle by mutableStateOf(false)
 /** 面板形态：true = 系统悬浮窗（B，主）；false = 容器内悬浮层（A，辅助） */
 var panelSysOverlay by mutableStateOf(false)
 /** 面板位置（0..1 相对比例）与大小/圆角/底色透明度 */
 var panelX by mutableStateOf(0.5f)
 var panelY by mutableStateOf(0.5f)
 var panelScale by mutableStateOf(1f)
 var panelCorner by mutableStateOf(24f)
 var panelAlpha by mutableStateOf(0.55f)
 /** 陀螺仪倾斜（空间感知） */
 var panelDetails by mutableStateOf(true)
 var panelDamping by mutableStateOf(0.45f)
 var panelTilt by mutableStateOf(false)
 var panelTiltStrength by mutableStateOf(0.6f)
 var panelTiltInvX by mutableStateOf(false)
 var panelTiltInvY by mutableStateOf(false)
 var panelAutoCenter by mutableStateOf(true)

 /** 说明中心（helpIndex = 默认展开第几条）/ 下载渠道选择对话框 */
 var showHelp by mutableStateOf(false)
 var helpIndex by mutableStateOf(0)
 var showDownload by mutableStateOf(false)

 /** 上次选的下载渠道：0 没选过 / 1 UC 网盘 / 2 迅雷 */
 var downloadChoice by mutableStateOf(0)

 /** Root 直改比例：开关 / 预设序号（等于预设数量表示自定义）/ 自定义宽高比 */
 var ratioMode by mutableStateOf(true)
 var ratioIdx by mutableStateOf(2)
 var ratioCustom by mutableStateOf(1.78f)

 /** LSP 启动：通过 LSPosed 注入游戏进程拉伸画面；比例与 Root 直改比例共用 ratioIdx / ratioCustom */
 var lspMode by mutableStateOf(false)
 var lspTouch by mutableStateOf(true)
 var lspLandscapeOnly by mutableStateOf(true)
 /** LSP 画面模式：0 标准（短边不变）/ 1 高清（长边不变）/ 2 自定义宽高；以及触摸微调 */
 var lspScaleMode by mutableStateOf(0)
 var lspCustomW by mutableStateOf(1440)
 var lspCustomH by mutableStateOf(1080)
 var lspOffX by mutableStateOf(0)
 var lspOffY by mutableStateOf(0)
 var lspTouchPct by mutableStateOf(100)
 var lspFakeDisplay by mutableStateOf(false)

 /** 启动方式：0 内置 ADB / 1 Shizuku / 2 Root / 3 LSP；首次选 LSP 时弹一次说明 */
 var launchMode by mutableStateOf(1)
 var modeChosen by mutableStateOf(false)
 var lspIntroSeen by mutableStateOf(false)

 /** 更新日志：上次看过的版本 / 是否正在显示 */
 var changelogSeen by mutableStateOf("")
 var showChangelog by mutableStateOf(false)

 /** 赞助 */
 var showSponsor by mutableStateOf(false)

 /** 公告：已同意的公告版本 / 手动重看公告 / 检查更新对话框 */
 var annAgreed by mutableStateOf(0)
 var showAnnouncement by mutableStateOf(false)
 var showUpdate by mutableStateOf(false)

 /** 已跳过的不同版本更新数；确认当前已是最新版后清零，同一版本只计一次 */
 var updateSkips by mutableStateOf(0)
 /** 最近一次被跳过的新版本号，用来避免同一版本每次启动重复计数 */
 var lastSkippedVersion by mutableStateOf("")

/** 启动后自动检查更新（设置里的开关，仿 KernelSU） */
var autoCheckUpdate by mutableStateOf(true)
 fun shouldCheckOnLaunch() = Announcement.checkOnLaunch(autoCheckUpdate, updateSkips)
 var adaptiveSharpness by mutableStateOf(false)
/** 检查到的新版本号；非空 = 有可用更新，设置入口显示红点（只在运行时有效，每次启动重新检查） */
var updateAvailable by mutableStateOf("")

/** 要运行的模块 id（非空时弹出运行窗口）/ 是否来自桌面快捷方式（关闭窗口后顺手退出） */
var runModuleId by mutableStateOf("")
var runModuleFromShortcut by mutableStateOf(false)


 val originalRatio get() = ratioIdx == RatioMath.ORIGINAL_IDX
 val rootDirect get() = ratioMode && !originalRatio
 var requestedDirect: Boolean
  get() = if (originalRatio) originalDirect else directMode
  set(value) { if (originalRatio) originalDirect = value else directMode = value }
 val effectiveDirect get() = requestedDirect && !gyroFix

 fun ratioValue(): Float {
  if (originalRatio) {
   val w = widthText.toIntOrNull() ?: 0
   val h = heightText.toIntOrNull() ?: 0
   if (w > 0 && h > 0) return w.toFloat() / h
  }
  return RatioMath.PRESETS.getOrNull(ratioIdx)?.let { it.second / it.third } ?: ratioCustom
 }

 fun syncOriginalSize(device: DeviceInfo) {
  if (!originalRatio) return
  widthText = device.screenLong.toString()
  heightText = device.screenShort.toString()
  if (dpiText.toIntOrNull() == null) dpiText = device.densityDpi.toString()
 }

 /** 明度 / 对比度 / 饱和度 / 色温（-1..1），第 5 项锐化（0..1） */
 val adjust = mutableStateListOf(0f, 0f, 0f, 0f, 0f)

 /** 画面调色总开关：只在拉伸容器里对游戏画面做色彩变换，按游戏单独保存 */
 var colorAdjust by mutableStateOf(false)
 /** 自然饱和度（Vibrance），-1..1；独立于 adjust[] */
 var vibrance by mutableStateOf(0f)
 /** 高光压缩与暗部提亮独立保存，避免占用旧版锐化的 adj4。 */
 var highlights by mutableStateOf(0f)
 var shadows by mutableStateOf(0f)

 init { reload() }

 fun reload() {
pkg = sp.getString("pkg", null)
widthText = sp.getInt("w", 0).takeIf { it > 0 }?.toString() ?: ""
heightText = sp.getInt("h", 0).takeIf { it > 0 }?.toString() ?: ""
dpiText = sp.getInt("dpi", 0).takeIf { it > 0 }?.toString() ?: ""
refreshHz = sp.getInt("hz", 0)
forceStop = sp.getBoolean("force", true)
gyroFix = sp.getBoolean("gyroFix", false)
gyroInvert = sp.getBoolean("gyroInvert", false)
gyroDiag = sp.getBoolean("gyroDiag", false)
flipV = sp.getBoolean("flipV", false)
flipH = sp.getBoolean("flipH", false)
for (i in 0..4) adjust[i] = sp.getFloat("adj$i", 0f)
colorAdjust = sp.getBoolean("colorAdj", false)
vibrance = sp.getFloat("vibrance", 0f)
shadows = sp.getFloat("shadows", 0f)
highlights = sp.getFloat("highlights", 0f)
showFps = sp.getBoolean("showFps", true)
showStats = sp.getBoolean("showStats", false)
fpsX = sp.getFloat("fpsX", 0.06f)
fpsY = sp.getFloat("fpsY", 0.03f)
fpsLock = sp.getBoolean("fpsLock", false)
monet = sp.getBoolean("monet", true)
accentHue = sp.getFloat("accentHue", 150f)
accentSat = sp.getFloat("accentSat", 0.6f)
rootAgreed = sp.getBoolean("rootAgreed", false)
perfMode = sp.getInt("perfMode", 0)
sharpness = sp.getFloat("sharp2", 0f)
resScale = sp.getFloat("resScale", 1f).coerceIn(0.5f, 4f)
showLog = sp.getBoolean("showLog", false)
themeMode = sp.getInt("themeMode", 0)
ratioMode = sp.getBoolean("ratioMode", true)
ratioIdx = sp.getInt("ratioIdx", 2)
ratioCustom = sp.getFloat("ratioCustom", 1.78f)
lspMode = sp.getBoolean("lspMode", false)
lspTouch = sp.getBoolean("lspTouch", true)
lspLandscapeOnly = sp.getBoolean("lspLand", true)
lspScaleMode = sp.getInt("lspSMode", 0)
lspCustomW = sp.getInt("lspCW", 1440)
lspCustomH = sp.getInt("lspCH", 1080)
lspOffX = sp.getInt("lspOX", 0)
lspOffY = sp.getInt("lspOY", 0)
lspTouchPct = sp.getInt("lspTP", 100)
lspFakeDisplay = sp.getBoolean("lspFake", false)
launchMode = sp.getInt("launchMode", 1)
modeChosen = sp.getBoolean("modeChosen", false)
lspIntroSeen = sp.getBoolean("lspIntroSeen", false)
changelogSeen = sp.getString("chlogSeen", "") ?: ""
introGames = sp.getStringSet("introGames", null)?.toSet().orEmpty()
boostFps = sp.getBoolean("boostFps", false)
directMode = sp.getBoolean("directMode", false)
originalDirect = sp.getBoolean("originalDirect", false)
perGame = sp.getBoolean("perGame", true)
tempAlert = sp.getBoolean("tempAlert", true)
tempLimit = sp.getFloat("tempLimit", 42f)
setupDone = sp.getBoolean("setupDone", false)
amoled = sp.getBoolean("amoled", false)
reloadPanel()
downloadChoice = sp.getInt("downloadChoice", 0)
annAgreed = sp.getInt("annAgreed", 0)
updateSkips = sp.getInt("updateSkips", 0)
lastSkippedVersion = sp.getString("lastSkippedVersion", "") ?: ""
autoCheckUpdate = sp.getBoolean("autoCheckUpdate", true)
adaptiveSharpness = sp.getBoolean("adaptiveSharpness", false)
ServiceClient.rootAllowed = rootAgreed
 }

 fun save() {
val e = sp.edit()
pkg?.let { e.putString("pkg", it) }
widthText.toIntOrNull()?.let { e.putInt("w", it) }
heightText.toIntOrNull()?.let { e.putInt("h", it) }
dpiText.toIntOrNull()?.let { e.putInt("dpi", it) }
e.putInt("hz", refreshHz)
e.putBoolean("force", forceStop)
e.putBoolean("gyroFix", gyroFix)
e.putBoolean("gyroInvert", gyroInvert)
e.putBoolean("gyroDiag", gyroDiag)
e.putBoolean("flipV", flipV)
e.putBoolean("flipH", flipH)
for (i in 0..4) e.putFloat("adj$i", adjust[i])
e.putBoolean("colorAdj", colorAdjust)
e.putFloat("vibrance", vibrance)
e.putFloat("shadows", shadows)
e.putFloat("highlights", highlights)
e.putBoolean("showFps", showFps)
e.putBoolean("showStats", showStats)
e.putFloat("fpsX", fpsX)
e.putFloat("fpsY", fpsY)
e.putBoolean("fpsLock", fpsLock)
e.putBoolean("monet", monet)
e.putFloat("accentHue", accentHue)
e.putFloat("accentSat", accentSat)
e.putBoolean("rootAgreed", rootAgreed)
e.putInt("perfMode", perfMode)
e.putFloat("sharp2", sharpness)
e.putFloat("resScale", resScale)
e.putBoolean("showLog", showLog)
e.putInt("themeMode", themeMode)
e.putBoolean("ratioMode", ratioMode)
e.putInt("ratioIdx", ratioIdx)
e.putFloat("ratioCustom", ratioCustom)
e.putBoolean("lspMode", lspMode)
e.putBoolean("lspTouch", lspTouch)
e.putBoolean("lspLand", lspLandscapeOnly)
e.putInt("lspSMode", lspScaleMode)
e.putInt("lspCW", lspCustomW)
e.putInt("lspCH", lspCustomH)
e.putInt("lspOX", lspOffX)
e.putInt("lspOY", lspOffY)
e.putInt("lspTP", lspTouchPct)
e.putBoolean("lspFake", lspFakeDisplay)
e.putInt("launchMode", launchMode)
e.putBoolean("modeChosen", modeChosen)
e.putBoolean("lspIntroSeen", lspIntroSeen)
e.putString("chlogSeen", changelogSeen)
e.putBoolean("boostFps", boostFps)
e.putBoolean("directMode", directMode)
e.putBoolean("originalDirect", originalDirect)
e.putBoolean("perGame", perGame)
e.putBoolean("tempAlert", tempAlert)
e.putFloat("tempLimit", tempLimit)
e.putBoolean("setupDone", setupDone)
e.putBoolean("amoled", amoled)
e.putInt("downloadChoice", downloadChoice)
e.putInt("annAgreed", annAgreed)
e.putInt("updateSkips", updateSkips)
e.putString("lastSkippedVersion", lastSkippedVersion)
e.putBoolean("autoCheckUpdate", autoCheckUpdate)
e.putBoolean("adaptiveSharpness", adaptiveSharpness)
if (perGame) pkg?.let { writeProfile(e, it) }
e.apply()
// 同步一份给 LSP 模块读取（模块在游戏进程里，读不到应用的私有设置）
com.yunduo.stretchbox.lsp.LspConfig.write(appCtx, this)
 }

 fun reloadPanel() {
  panelBackgroundUri = sp.getString("panelBgUri", null)
  panelBackgroundDim = sp.getFloat("panelBgDim", 0.28f).coerceIn(0f, 0.8f)
  liquidGlass = sp.getBoolean("liquidGlass", sp.getBoolean("glass", true))
  panelEnabled = sp.getBoolean("panelEnabled", true)
  panelHandle = sp.getBoolean("panelHandle", false)
  panelSysOverlay = sp.getBoolean("panelSys", false)
  panelX = sp.getFloat("panelX", 0.5f)
  panelY = sp.getFloat("panelY", 0.5f)
  panelScale = sp.getFloat("panelScale", 1f)
  panelCorner = sp.getFloat("panelCorner", 24f)
  panelAlpha = sp.getFloat("panelAlpha", 0.55f)
  panelDetails = sp.getBoolean("panelDetails", true)
  panelDamping = sp.getFloat("panelDamping", 0.45f).coerceIn(0f, 1f)
  panelTilt = sp.getBoolean("panelTilt", false)
  panelTiltStrength = sp.getFloat("panelTiltStrength", 0.6f)
  panelTiltInvX = sp.getBoolean("panelTiltInvX", false)
  panelTiltInvY = sp.getBoolean("panelTiltInvY", false)
  panelAutoCenter = sp.getBoolean("panelAutoCenter", true)
 }

 /** 底栏属于应用外观，游戏面板保存位置时不能覆盖它。 */
 fun setBarGlass(enabled: Boolean) {
  liquidGlass = enabled
  sp.edit().putBoolean("liquidGlass", enabled).apply()
 }

 fun savePanel() {
  val e = sp.edit()
  e.putBoolean("panelEnabled", panelEnabled)
  e.putBoolean("panelSys", panelSysOverlay)
  e.putBoolean("panelHandle", panelHandle)
  e.putFloat("panelX", panelX)
  e.putFloat("panelY", panelY)
  e.putFloat("panelScale", panelScale)
  e.putFloat("panelCorner", panelCorner)
  e.putFloat("panelAlpha", panelAlpha)
  e.putBoolean("panelDetails", panelDetails)
  e.putFloat("panelDamping", panelDamping)
  e.putBoolean("panelTilt", panelTilt)
  e.putFloat("panelTiltStrength", panelTiltStrength)
  e.putBoolean("panelTiltInvX", panelTiltInvX)
  e.putBoolean("panelTiltInvY", panelTiltInvY)
  e.putBoolean("panelAutoCenter", panelAutoCenter)
  e.putString("panelBgUri", panelBackgroundUri)
  e.putFloat("panelBgDim", panelBackgroundDim)
  e.apply()
 }

 /** 只写画面调节字段（面板里拖动时实时生效，[finish] 松手后把按游戏配置也落盘） */
 fun saveVisual(finish: Boolean = false) {
  val e = sp.edit()
  val active = pkg
  // 另一款游戏已在主页被选中时，不能把旧容器的参数写进新游戏。
  if (sp.getString("pkg", null) == active) {
   for (i in 0..4) e.putFloat("adj$i", adjust[i])
   e.putBoolean("colorAdj", colorAdjust)
   e.putFloat("vibrance", vibrance)
   e.putFloat("shadows", shadows)
   e.putFloat("highlights", highlights)
   e.putFloat("sharp2", sharpness)
  }
  if (finish && perGame && active != null) writeVisualProfile(e, active)
  e.apply()
 }

 private fun writeVisualProfile(e: android.content.SharedPreferences.Editor, p: String) {
  fun k(n: String) = "p_${p}_$n"
  for (i in 0..4) e.putFloat(k("adj$i"), adjust[i])
  e.putBoolean(k("cadj"), colorAdjust)
  e.putFloat(k("vibr"), vibrance)
  e.putFloat(k("shadow"), shadows)
  e.putFloat(k("highlights"), highlights)
  e.putFloat(k("sharp"), sharpness)
 }

 // ---------------- 便捷操作 ----------------

 /** 按比例设置虚拟屏分辨率：长边取「真屏长边」与「真屏短边 × 比例」中更大的那个，
  *  这样换到更宽的比例（如 21:9）时短边也不会低于真屏短边（以前会缩成 2400×1028 → 被放大糊掉）。
  *  已有的 DPI 会保留，没有才用真屏 DPI */
 fun applyRatio(ratio: Double, longSide: Int, shortSide: Int, baseDpi: Int) {
  val fromRatio = (shortSide * ratio).roundToInt()
  val w = maxOf(longSide, fromRatio, 1280).coerceAtMost(3840)
  val h = ((w / ratio / 2).roundToInt() * 2).coerceAtLeast(720)
  widthText = w.toString()
  heightText = h.toString()
  if (dpiText.toIntOrNull() == null) dpiText = baseDpi.toString()
 }

 fun applyFilter(preset: ColorFilterPreset) {
colorAdjust = preset !== COLOR_FILTERS.first()
for (i in 0..3) adjust[i] = preset.values[i]
vibrance = preset.values.getOrElse(4) { 0f }
shadows = preset.values.getOrElse(5) { 0f }
highlights = preset.values.getOrElse(6) { 0f }
 }

 fun resetAdjust() {
for (i in 0..4) adjust[i] = 0f
vibrance = 0f
shadows = 0f
highlights = 0f
 }

 /** 切换画质不覆盖用户选定的刷新率。 */
 fun applyPerfMode(preset: RenderPreset) {
  perfMode = preset.ordinal
  resScale = preset.scale
  sharpness = preset.sharpness
 }

 // ---------------- 按游戏单独保存配置 ----------------

 /** 每个游戏单独保存的字段；总开关见 [perGame] */
 private fun writeProfile(e: android.content.SharedPreferences.Editor, p: String) {
fun k(n: String) = "p_${p}_$n"
e.putString(k("w"), widthText)
e.putString(k("h"), heightText)
e.putString(k("dpi"), dpiText)
e.putInt(k("hz"), refreshHz)
e.putBoolean(k("force"), forceStop)
e.putBoolean(k("gyroFix"), gyroFix)
e.putBoolean(k("gyroInvert"), gyroInvert)
e.putBoolean(k("flipV"), flipV)
e.putBoolean(k("flipH"), flipH)
writeVisualProfile(e, p)
e.putFloat(k("resScale"), resScale)
e.putBoolean(k("boost"), boostFps)
e.putBoolean(k("direct"), directMode)
e.putBoolean(k("originalDirect"), originalDirect)
e.putBoolean(k("ratioMode"), ratioMode)
e.putInt(k("ratioIdx"), ratioIdx)
e.putFloat(k("ratioCustom"), ratioCustom)
 }

 fun saveProfile(p: String) {
if (!perGame) return
val e = sp.edit()
writeProfile(e, p)
e.apply()
 }

 /** 读取该游戏保存过的配置；没保存过就沿用当前值 */
 fun loadProfile(p: String) {
if (!perGame || !sp.contains("p_${p}_hz")) return
fun k(n: String) = "p_${p}_$n"
widthText = sp.getString(k("w"), widthText) ?: widthText
heightText = sp.getString(k("h"), heightText) ?: heightText
dpiText = sp.getString(k("dpi"), dpiText) ?: dpiText
refreshHz = sp.getInt(k("hz"), refreshHz)
forceStop = sp.getBoolean(k("force"), forceStop)
gyroFix = sp.getBoolean(k("gyroFix"), gyroFix)
gyroInvert = sp.getBoolean(k("gyroInvert"), gyroInvert)
flipV = sp.getBoolean(k("flipV"), flipV)
flipH = sp.getBoolean(k("flipH"), flipH)
for (i in 0..4) adjust[i] = sp.getFloat(k("adj$i"), adjust[i])
colorAdjust = sp.getBoolean(k("cadj"), colorAdjust)
vibrance = sp.getFloat(k("vibr"), vibrance)
shadows = sp.getFloat(k("shadow"), shadows)
highlights = sp.getFloat(k("highlights"), 0f)
sharpness = sp.getFloat(k("sharp"), sharpness)
resScale = sp.getFloat(k("resScale"), resScale).coerceIn(0.5f, 4f)
boostFps = sp.getBoolean(k("boost"), boostFps)
directMode = sp.getBoolean(k("direct"), directMode)
originalDirect = sp.getBoolean(k("originalDirect"), false)
ratioMode = sp.getBoolean(k("ratioMode"), ratioMode)
ratioIdx = sp.getInt(k("ratioIdx"), ratioIdx)
ratioCustom = sp.getFloat(k("ratioCustom"), ratioCustom)
 }

 /** 切换游戏：先保存旧游戏的配置，再载入新游戏的配置 */
 fun selectGame(newPkg: String) {
val old = pkg
if (old != null && old != newPkg) saveProfile(old)
pkg = newPkg
loadProfile(newPkg)
 }

 /** 供容器注册监听：设置一变就能立刻热更新画面，不用重启游戏 */
 val prefs get() = sp

 /** 只重新读取「画面」相关字段（滤镜/锐化/翻转），用于容器内热更新，避免把分辨率等一起覆盖掉。
  *  读不到时保留当前值，绝不会把已经开着的滤镜重置回关闭。 */
 fun reloadVisual() {
for (i in 0..4) adjust[i] = sp.getFloat("adj$i", adjust[i])
colorAdjust = sp.getBoolean("colorAdj", colorAdjust)
vibrance = sp.getFloat("vibrance", vibrance)
shadows = sp.getFloat("shadows", shadows)
highlights = sp.getFloat("highlights", 0f)
sharpness = sp.getFloat("sharp2", sharpness)
flipV = sp.getBoolean("flipV", flipV)
flipH = sp.getBoolean("flipH", flipH)
gyroInvert = sp.getBoolean("gyroInvert", gyroInvert)
 }

 /** 当前调节值正好等于哪个滤镜预设，没有则返回 -1 */
 fun matchedFilterIndex(): Int = if (!colorAdjust) 0 else COLOR_FILTERS.indexOfFirst { p ->
(0..3).all { i -> kotlin.math.abs(adjust[i] - p.values[i]) < 0.001f } &&
kotlin.math.abs(vibrance - p.values.getOrElse(4) { 0f }) < 0.001f &&
kotlin.math.abs(shadows - p.values.getOrElse(5) { 0f }) < 0.01f &&
kotlin.math.abs(highlights - p.values.getOrElse(6) { 0f }) < 0.001f
 }
}
