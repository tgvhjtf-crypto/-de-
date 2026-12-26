package com.yunduo.stretchbox

import com.yunduo.stretchbox.i18n.messageForUi
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.AppDialog
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import com.yunduo.stretchbox.ui.appearance.AppearanceStore
import com.yunduo.stretchbox.ui.appearance.AppearanceStoreHolder
import com.yunduo.stretchbox.data.AppInfo
import com.yunduo.stretchbox.data.AppRepository
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.shizuku.ShellReminder
import com.yunduo.stretchbox.shizuku.ShizukuState
import com.yunduo.stretchbox.ui.MainScreen
import com.yunduo.stretchbox.ui.theme.StretchTheme
import com.yunduo.stretchbox.data.RatioControl
import com.yunduo.stretchbox.ui.AnnouncementDialog
import com.yunduo.stretchbox.ui.DownloadDialog
import com.yunduo.stretchbox.ui.HelpCenterDialog
import com.yunduo.stretchbox.ui.LicenseDialog
import com.yunduo.stretchbox.ui.SetupDialog
import com.yunduo.stretchbox.ui.SponsorDialog
import com.yunduo.stretchbox.util.AppLog
import com.yunduo.stretchbox.util.CrashReporter
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

/** 设置页：选游戏、调分辨率与画面，然后进入容器 */
class MainActivity : ComponentActivity() {

 private lateinit var settings: Settings
 private lateinit var device: DeviceInfo
 private val shizuku = ShizukuState()
 private val apps = mutableStateListOf<AppInfo>()
 private var crashReport by mutableStateOf<String?>(null)

 /** 通知和桌面快捷方式只能打开界面，启动操作仍需用户确认。 */
 private fun handleLaunchIntent(i: Intent?) {
  if (i?.action == ShellReminder.ACTION) {
   i.action = null
   if (settings.launchMode == 1 && !ServiceClient.readyFor(1) &&
       ServiceClient.phase != ServiceClient.Phase.SHELL) offerShell = true
   return
  }
  if (i == null || i.action != com.yunduo.stretchbox.module.ModuleStore.ACTION_RUN) return
  val id = i.getStringExtra(com.yunduo.stretchbox.module.ModuleStore.EXTRA_ID).orEmpty()
  i.action = null
  if (id.isNotEmpty()) {
   settings.runModuleFromShortcut = true
   settings.runModuleId = id
  }
 }

 override fun onNewIntent(intent: android.content.Intent) {
  super.onNewIntent(intent)
  setIntent(intent)
  handleLaunchIntent(intent)
 }
 private var offerShell by mutableStateOf(false)
 private var openShell by mutableStateOf(false)
 private val binderListener = Shizuku.OnBinderReceivedListener { runOnUiThread { refreshShizuku() } }
 private val deadListener = Shizuku.OnBinderDeadListener { runOnUiThread { ServiceClient.shizukuDied(); refreshShizuku() } }
 private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
runOnUiThread { refreshShizuku() }
 }

 override fun onCreate(savedInstanceState: Bundle?) {
super.onCreate(savedInstanceState)
AppLog.init(this)
CrashReporter.install(this)
crashReport = CrashReporter.consumeReport(this)
AppLog.i("App", "打开应用 ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}(API ${android.os.Build.VERSION.SDK_INT})")
crashReport?.let { AppLog.w("App", "上次异常：" + it.take(600)) }
// 白色主色：状态栏/导航栏图标固定为深色
enableEdgeToEdge(
 statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
 navigationBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
)

com.yunduo.stretchbox.i18n.AppLanguage.initialize(this)
settings = Settings(this)
ServiceClient.selectMode(settings.launchMode)
AppearanceStoreHolder.store = AppearanceStore(applicationContext)
device = DeviceInfo.read(this)
settings.syncOriginalSize(device)
if (savedInstanceState == null) handleLaunchIntent(intent)
if (settings.changelogSeen != device.appVersion && com.yunduo.stretchbox.data.Changelog.read(this).isNotBlank()) {
 settings.showChangelog = true
}
if (settings.widthText.isEmpty() || settings.heightText.isEmpty()) {
 settings.applyRatio(16.0 / 9, device.screenLong, device.screenShort, device.densityDpi)
}
loadApps()
RatioControl.restoreIfStale(this)
if (android.os.Build.VERSION.SDK_INT >= 33 &&
 checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
 requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 100)   // 通知栏性能监控需要

}

// 注意：游戏内控制面板不再在这里请求悬浮窗权限或启动服务。
// 面板由 StretchActivity 在进游戏时按需创建：有悬浮窗权限用系统悬浮窗(B)，没有则退回容器内层(A)。
// 需要在「设置 → 外观」里手动打开「系统悬浮窗承载」时才会请求悬浮窗权限。

Shizuku.addBinderReceivedListenerSticky(binderListener)
Shizuku.addBinderDeadListener(deadListener)
Shizuku.addRequestPermissionResultListener(permListener)
ServiceClient.onConnectionChanged = { runOnUiThread {
 shizuku.syncBound()
 if (shizuku.serviceBound || shizuku.phase == ServiceClient.Phase.SHELL) offerShell = false
 else if (settings.launchMode == 1 && ShellReminder.takeInAppPrompt()) offerShell = true
 continuePendingLaunch()
} }

setContent {
 val dark = when (settings.themeMode) {
  1 -> false
  2 -> true
  else -> androidx.compose.foundation.isSystemInDarkTheme()
 }
 // 状态栏 / 导航栏图标颜色跟随深浅色
 // 打开应用就显示公告（旋转屏幕不会重复弹）
 val showAnn = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(settings.annAgreed != com.yunduo.stretchbox.data.Announcement.VERSION) }
 // 第一次打开：自动弹出自检向导
 androidx.compose.runtime.LaunchedEffect(Unit) {
  if (!settings.setupDone) settings.showSetup = true
 }
 androidx.compose.runtime.DisposableEffect(dark) {
  val transparent = android.graphics.Color.TRANSPARENT
  if (dark) {
   enableEdgeToEdge(
    statusBarStyle = androidx.activity.SystemBarStyle.dark(transparent),
    navigationBarStyle = androidx.activity.SystemBarStyle.dark(transparent),
   )
  } else {
   enableEdgeToEdge(
    statusBarStyle = androidx.activity.SystemBarStyle.light(transparent, transparent),
    navigationBarStyle = androidx.activity.SystemBarStyle.light(transparent, transparent),
   )
  }
  onDispose { }
 }
 StretchTheme(monet = settings.monet, hue = settings.accentHue, sat = settings.accentSat, dark = dark, amoled = settings.amoled) {
  // 启动时先进“选择启动方式”页，选好再进主界面（顶栏“切换”可回来）
  val landing = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(!settings.modeChosen) }
  if (landing.value) {
   com.yunduo.stretchbox.ui.LaunchModeScreen(
    settings = settings,
    onChoose = { mode -> chooseMode(mode); landing.value = false },
   )
  } else {
   MainScreen(
    settings = settings,
    shizuku = shizuku,
    device = device,
    apps = apps,
    onStatusClick = ::onStatusClick,
    onRefresh = ::refreshShizukuManual,
    onStart = ::start,
    onCopy = ::copyToClipboard,
    onSwitchMode = { clearPendingLaunch(); landing.value = true },
    onAdbConnected = { chooseMode(0) },
   )
  }
  // 已触发强制更新的设备始终复查，关闭自动检查只影响普通提醒。
  val autoChecked = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
  androidx.compose.runtime.LaunchedEffect(showAnn.value) {
   if (!showAnn.value && !autoChecked.value) {
    autoChecked.value = true
    if (!settings.shouldCheckOnLaunch()) return@LaunchedEffect
    val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
     com.yunduo.stretchbox.util.UpdateChecker.check(this@MainActivity, device.appVersion)
    }
    if (res.ok) {
     if (res.hasNew) {
      settings.updateAvailable = res.latest
      settings.showUpdate = true
     } else {
      settings.updateAvailable = ""
      settings.updateSkips = 0
      settings.lastSkippedVersion = ""
      settings.save()
     }
    }
   }
  }
  if (showAnn.value || settings.showAnnouncement) {
   AnnouncementDialog(
    mustWait = settings.annAgreed != com.yunduo.stretchbox.data.Announcement.VERSION,
    onAgree = {
     settings.annAgreed = com.yunduo.stretchbox.data.Announcement.VERSION
     settings.save()
     showAnn.value = false
     settings.showAnnouncement = false
    },
    onExit = { this@MainActivity.finish() },
    onDownload = { settings.showDownload = true },
    onHelp = { settings.helpIndex = 0; settings.showHelp = true },
   )
  }
  if (offerShell && settings.launchMode == 1 && !shizuku.serviceBound &&
      shizuku.status == ServiceClient.Status.READY && shizuku.phase != ServiceClient.Phase.SHELL) {
   val shellAvailable = shizuku.mode == "Shell (2000)"
   AppDialog(
    onDismissRequest = { offerShell = false },
    title = { Text("虚拟屏服务未连接") },
    text = { Text(if (shellAvailable) "可用已授权的 Shizuku 直接启动 Shell 服务。若服务端不支持，请选内置 ADB。"
      else "Shizuku 绑定失败。可重试，或用内置 ADB 通过已授权的无线调试直接启动 Shell 服务。连接成功后才会切换启动方式。") },
    confirmButton = {
     androidx.compose.foundation.layout.Row {
      TextButton(onClick = { offerShell = false; openShell = true }) { Text("内置 ADB") }
      if (shellAvailable) TextButton(onClick = {
       offerShell = false
       if (!ServiceClient.startShell(this@MainActivity)) refreshShizukuManual()
      }) { Text("Shell 直连") }
     }
    },
    dismissButton = { TextButton(onClick = { offerShell = false; refreshShizukuManual() }) { Text("重试") } },
   )
  }
  if (openShell) {
   com.yunduo.stretchbox.ui.AdbConnectionDialog(
    onDismiss = { openShell = false },
    onEnter = { openShell = false; chooseMode(0); landing.value = false },
   )
  }
  if (settings.showUpdate) {
   com.yunduo.stretchbox.ui.UpdateDialog(
    settings = settings,
    currentVersion = device.appVersion,
    onDismiss = { settings.showUpdate = false },
   )
  }
  if (settings.showHelp) {
   HelpCenterDialog(
    initial = settings.helpIndex,
    onDismiss = { settings.showHelp = false },
    onDownload = { settings.showDownload = true },
   )
  }
  if (settings.showDownload) {
   DownloadDialog(settings = settings, onDismiss = { settings.showDownload = false })
  }
  if (settings.showLicenses) {
   LicenseDialog(onDismiss = { settings.showLicenses = false })
  }
  if (settings.showSponsor) {
   SponsorDialog(onDismiss = { settings.showSponsor = false })
  }
    if (settings.runModuleId.isNotEmpty() && !showAnn.value) {
     com.yunduo.stretchbox.ui.ModuleRunDialog(
      moduleId = settings.runModuleId,
      fromShortcut = settings.runModuleFromShortcut,
      onClose = {
       val fromShortcut = settings.runModuleFromShortcut
       settings.runModuleId = ""
       settings.runModuleFromShortcut = false
       if (fromShortcut) this@MainActivity.finish()
      },
     )
    }
  if (settings.showChangelog && !showAnn.value) {
   com.yunduo.stretchbox.ui.ChangelogDialog(
    version = device.appVersion,
    text = com.yunduo.stretchbox.data.Changelog.read(this@MainActivity),
    onDismiss = {
     settings.changelogSeen = device.appVersion
     settings.showChangelog = false
     settings.save()
    },
   )
  }
  if (settings.showSetup && !showAnn.value) {
   SetupDialog(
    settings = settings,
    shizuku = shizuku,
    onRecheck = { refreshShizuku() },
    onDismiss = { settings.showSetup = false },
   )
  }
  if (settings.showLogDialog) {
   val logText by androidx.compose.runtime.produceState("") {
    AppLog.revision.collect {
     value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppLog.readTail(60000) }
    }
   }
   val annotatedLog = androidx.compose.runtime.remember(logText) {
       androidx.compose.ui.text.buildAnnotatedString {
           logText.split("\n").forEach { line ->
               if (line.contains(" E/") || line.contains("Exception") || line.contains("error", ignoreCase = true) || line.contains("失败")) {
                   withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color.Red)) {
                       append(line + "\n")
                   }
               } else {
                   append(line + "\n")
               }
           }
       }
   }
   val sc = rememberScrollState(Int.MAX_VALUE)
   androidx.compose.runtime.LaunchedEffect(sc) {
    var previous = 0
    androidx.compose.runtime.snapshotFlow { sc.maxValue }.collect { bottom ->
     if (bottom != Int.MAX_VALUE) {
      if (sc.value >= previous - 32) sc.scrollTo(bottom)
      previous = bottom
     }
    }
   }
   AppDialog(
    onDismissRequest = { settings.showLogDialog = false },
    title = { Text("日志") },
    text = {
     Text(
      text = if (logText.isBlank()) androidx.compose.ui.text.AnnotatedString(com.yunduo.stretchbox.i18n.AppLanguage.text("（暂无日志）")) else annotatedLog,
      fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
      fontSize = 11.sp,
      modifier = Modifier.verticalScroll(sc),
     )
    },
    confirmButton = {
     androidx.compose.foundation.layout.Row {
      TextButton(onClick = {
       getSystemService(android.content.ClipboardManager::class.java)
        .setPrimaryClip(android.content.ClipData.newPlainText("log", logText))
       toast("已复制日志")
      }) { Text("复制") }
      TextButton(onClick = {
       AppLog.clear()
       settings.showLogDialog = false
       toast("日志已清空")
      }) { Text("清空") }
      TextButton(onClick = { settings.showLogDialog = false }) { Text("关闭") }
     }
    },
   )
  }
  if (settings.showRootDisclaimer) {
   AppDialog(
    onDismissRequest = { settings.showRootDisclaimer = false },
    title = { Text("Root 启动免责声明") },
    text = {
     Text(
      "Root 是系统最高权限，属于敏感权限，使用前请务必阅读：\n\n" +
      "1. 通过 Root 启动本软件，可能被部分游戏或平台的反作弊、风控系统检测，导致账号被警告、限制或封禁。\n\n" +
      "2. 因使用本软件（包括 Root 启动）而产生的账号封禁、数据丢失、设备异常等一切后果，由用户自行承担，本软件及开发者概不负责。\n\n" +
      "3. 只有点击“同意并授权”后，本软件才会向 Root 管理器（Magisk / KernelSU 等）申请授权；不同意则不会申请任何 Root 权限。\n\n" +
      "4. Root 直改比例会临时修改系统显示大小，游戏退出后自动恢复；异常时可在“画面”页点“立即恢复系统比例”，或执行 wm size reset。本软件不能保证任何游戏不会检测到显示比例被修改，是否使用请自行判断。\n\n" +
      "不想承担风险，请选择“不同意”，改用 Shizuku 方式启动。",
      modifier = Modifier.verticalScroll(rememberScrollState()),
     )
    },
    confirmButton = { TextButton(onClick = { agreeRoot() }) { Text("同意并授权") } },
    dismissButton = { TextButton(onClick = { settings.showRootDisclaimer = false }) { Text("不同意") } },
   )
  }
  crashReport?.let { report ->
   AppDialog(
    onDismissRequest = { crashReport = null },
    title = { Text("上次运行异常退出") },
    text = { Text(report, modifier = Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = { TextButton(onClick = { crashReport = null }) { Text("确定") } },
   )
  }
 }
}
 }

 override fun onResume() {
super.onResume()
settings.reloadPanel()
settings.reloadVisual()
refreshShizuku()
continuePendingLaunch()
// 每次回到应用都检查一次：Root 直改比例后游戏已退出、但比例没被恢复，就自动 wm size reset
RatioControl.restoreIfStale(this)
 }

 override fun onPause() {
settings.save()
super.onPause()
 }

 override fun onDestroy() {
super.onDestroy()
clearPendingLaunch()
ServiceClient.onConnectionChanged = null
Shizuku.removeBinderReceivedListener(binderListener)
Shizuku.removeBinderDeadListener(deadListener)
Shizuku.removeRequestPermissionResultListener(permListener)
 }

 // ---------------- 数据 ----------------

 private fun loadApps() {
thread {
 val list = AppRepository.loadLaunchable(this)
 runOnUiThread {
  apps.clear()
  apps.addAll(list)
 }
}
 }

 private fun refreshShizuku() = shizuku.refresh(this, settings.launchMode == 2 && !settings.rootDirect)

 /** 用户手动点刷新 / 状态卡：马上重新探测 Root，不受 20 秒冷却限制 */
 private fun refreshShizukuManual() {
  ServiceClient.resetRootProbe()
  shizuku.refresh(this, settings.launchMode == 2 && !settings.rootDirect)
 }

 /** 用户点了“同意并授权”：记住同意，并明确启动 Root 服务，不再被 Shizuku 状态抢占 */
 private fun agreeRoot() {
settings.rootAgreed = true
AppLog.i("Root", "用户同意 Root 免责声明")
settings.showRootDisclaimer = false
settings.save()
ServiceClient.rootAllowed = true
if (settings.launchMode == 2 && !settings.rootDirect) {
 ServiceClient.startRootService(this)
} else if (settings.launchMode != 2) {
 refreshShizuku()
}
 }

 /** 启动方式选择页点了某一项：记下模式，并做该模式需要的准备（说明只在首次开启时弹） */
 private fun chooseMode(mode: Int) {
clearPendingLaunch()
offerShell = false
ServiceClient.selectMode(mode)
settings.launchMode = mode
settings.modeChosen = true
settings.lspMode = (mode == 3)
when (mode) {
 1 -> try {
  if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
   ServiceClient.requestPermission()
  }
 } catch (_: Throwable) {
 }
 2 -> if (!settings.rootAgreed) settings.showRootDisclaimer = true else {
  ServiceClient.rootAllowed = true
  if (!settings.rootDirect) ServiceClient.startRootService(this)
 }
 3 -> if (!settings.lspIntroSeen) {
  settings.lspIntroSeen = true
  settings.helpIndex = 5
  settings.showHelp = true
 }
}
settings.save()
refreshShizuku()
 }

 private fun onStatusClick() {
if (settings.launchMode == 1 && ServiceClient.phase in listOf(ServiceClient.Phase.FAILED, ServiceClient.Phase.RETRYING) &&
    ServiceClient.status() == ServiceClient.Status.READY) { offerShell = true; return }
if (settings.lspMode) { settings.helpIndex = 5; settings.showHelp = true; return }
if (settings.launchMode == 0 && !ServiceClient.adbAlive()) { openShell = true; return }
when (ServiceClient.status()) {
 ServiceClient.Status.NO_PERMISSION -> ServiceClient.requestPermission()
 ServiceClient.Status.ROOT_READY -> {
  if (settings.rootDirect || ServiceClient.service != null || ServiceClient.rootStarting) { refreshShizukuManual(); return }
  ServiceClient.startRootService(this)
  AppLog.i("Launch", "root 服务未连接，开始启动 root 服务（失败原因见 RootSvc 日志）")
toast("正在通过 root 启动服务…")
 }
 ServiceClient.Status.SHIZUKU_NOT_RUNNING ->
  if (settings.launchMode == 2 && !settings.rootAgreed) settings.showRootDisclaimer = true else refreshShizukuManual()
 else -> refreshShizukuManual()
}
 }

 private fun copyToClipboard(text: String) {
val cm = getSystemService(ClipboardManager::class.java)
cm.setPrimaryClip(ClipData.newPlainText("text", text))
toast(messageForUi("已复制：%s", text))
 }

 private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

 // ---------------- 启动 ----------------

 /** LSP 启动：不经过 Shizuku / Root / ADB 服务，直接启动游戏，由 LSPosed 里的模块改画面 */
 private fun startLsp() {
val pkg = settings.pkg
if (pkg == null || apps.none { it.pkg == pkg }) {
 toast("请先选择游戏")
 return
}
settings.save()
if (!com.yunduo.stretchbox.lsp.LspStatus.isActive()) {
 toast("未检测到 LSPosed 模块已激活：游戏仍会启动，但比例修改可能不生效。请检查模块启用状态和作用域")
}
com.yunduo.stretchbox.lsp.LspLauncher.launch(this, settings, pkg) { toast(it) }
 }

 private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
 private var pendingGame: String? = null
 private var pendingMode = -1
 private val connectionTimeout = object : Runnable {
  override fun run() {
   if (pendingGame == null) return
   if (ServiceClient.readyFor(pendingMode)) {
    continuePendingLaunch()
    return
   }
   val root = pendingMode == 2
   clearPendingLaunch()
   AppLog.w("Launch", "服务等待超时，已取消本次进入")
   if (root) toast("Root 连接超时，请检查授权后重试") else offerShell = true
  }
 }

 private fun clearPendingLaunch() {
  mainHandler.removeCallbacks(connectionTimeout)
  pendingGame = null
  pendingMode = -1
 }

 private fun continuePendingLaunch() {
  val pkg = pendingGame ?: return
  val mode = pendingMode
  if (settings.pkg != pkg || settings.launchMode != mode || isFinishing || isDestroyed ||
      (mode == 2 && (!settings.rootAgreed || settings.rootDirect))) {
   clearPendingLaunch()
   return
  }
  if (!ServiceClient.readyFor(mode)) {
   if (mode == 2 && !ServiceClient.rootStarting) clearPendingLaunch()
   if (mode == 1 && ServiceClient.phase == ServiceClient.Phase.FAILED) {
    clearPendingLaunch()
    offerShell = true
   }
   return
  }
  if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
  clearPendingLaunch()
  AppLog.i("Launch", "服务已就绪，继续进入游戏")
  start()
 }

 override fun onPostResume() {
  super.onPostResume()
  continuePendingLaunch()
 }

 private fun start() {
ServiceClient.selectMode(settings.launchMode)
if (pendingGame != null && pendingGame == settings.pkg && pendingMode == settings.launchMode &&
    (pendingMode != 2 || !settings.rootDirect)) {
 continuePendingLaunch()
 return
}
clearPendingLaunch()
if (settings.lspMode || settings.launchMode == 3) {
 if (settings.originalRatio) {
  toast("原比例滤镜需要虚拟屏，请切换到 Shizuku、内置 ADB 或 Root 虚拟屏")
  return
 }
 startLsp()
 return
}
val status = ServiceClient.status()
AppLog.i("Launch", "点击进入：启动方式=${settings.launchMode} 服务状态=$status rootAgreed=${settings.rootAgreed}")
// 内置 ADB 模式必须使用自己的 ADB Binder，不能因为 Shizuku 恰好可用就误判成功。
if (settings.launchMode == 0 && !ServiceClient.adbAlive()) {
 openShell = true
 return
}
if (settings.launchMode == 2 && !settings.rootAgreed) {
 settings.showRootDisclaimer = true
 return
}
if (settings.launchMode != 2 && status != ServiceClient.Status.READY && status != ServiceClient.Status.ROOT_READY) {
 if (status == ServiceClient.Status.NO_PERMISSION) ServiceClient.requestPermission()
 else toast("请先连接并授权 Shizuku，或使用 root")
 return
}
val pkg0 = settings.pkg
if (pkg0 == null || apps.none { it.pkg == pkg0 }) {
 toast("请先选择游戏")
 return
}
// Root 模式严格走 Root：默认优先使用直改比例；关闭后才启动 Root 虚拟屏服务。
if (settings.launchMode == 2) {
 ServiceClient.rootAllowed = true
 if (settings.rootDirect) {
  settings.save()
  RatioControl.launchDirect(this, settings, pkg0)
  return
 }
 if (!ServiceClient.readyFor(2)) {
  pendingGame = pkg0
  pendingMode = 2
  mainHandler.postDelayed(connectionTimeout, 22000)
  ServiceClient.startRootService(this)
  AppLog.i("Launch", "等待 Root 服务就绪")
  toast("正在通过 Root 启动服务…")
  continuePendingLaunch()
  return
 }
}
if (settings.launchMode == 1 && !ServiceClient.readyFor(1)) {
 if (ServiceClient.phase == ServiceClient.Phase.FAILED) {
  offerShell = true
  return
 }
 pendingGame = pkg0
 pendingMode = 1
 mainHandler.postDelayed(connectionTimeout, ServiceClient.BIND_DEADLINE)
 ServiceClient.bind(this)
 toast("正在连接 Shizuku…")
 continuePendingLaunch()
 return
}
val pkg: String = pkg0
if (settings.originalRatio) settings.syncOriginalSize(DeviceInfo.read(this))
val w = settings.widthText.toIntOrNull()
val h = settings.heightText.toIntOrNull()
val dpi = settings.dpiText.toIntOrNull()
if (w == null || h == null || dpi == null || w < 200 || h < 200 || dpi < 72) {
 toast("请填写有效的宽、高、DPI")
 return
}

settings.save()
AppLog.i("Launch", "进入容器 pkg=$pkg 分辨率=${w}x$h dpi=$dpi 帧率=${settings.refreshHz} 陀螺仪修复=${settings.gyroFix} 先结束进程=${settings.forceStop}")
try { startActivity(Intent(this, StretchActivity::class.java).apply {
 putExtra(StretchActivity.EXTRA_PKG, pkg)
 putExtra(StretchActivity.EXTRA_W, w)
 putExtra(StretchActivity.EXTRA_H, h)
 putExtra(StretchActivity.EXTRA_DPI, dpi)
 putExtra(StretchActivity.EXTRA_HZ, settings.refreshHz)
 putExtra(StretchActivity.EXTRA_GYRO_FIX, settings.gyroFix)
 putExtra(StretchActivity.EXTRA_FORCE_STOP, settings.forceStop)
}) } catch (t: Throwable) {
 AppLog.e("Launch", "打开容器失败", t)
 toast(messageForUi("打开容器失败：") + (t.message ?: t.javaClass.simpleName))
}
 }
}
