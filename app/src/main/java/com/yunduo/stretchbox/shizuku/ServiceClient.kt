package com.yunduo.stretchbox.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.yunduo.stretchbox.IStretchService
import com.yunduo.stretchbox.service.AdbMain
import com.yunduo.stretchbox.service.RootMain
import com.yunduo.stretchbox.service.ShellLaunch
import com.yunduo.stretchbox.service.StretchService
import com.yunduo.stretchbox.util.AppLog
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

/** App 进程侧：管理 Shizuku 授权 & UserService 的绑定 */
object ServiceClient {

 enum class Status { SHIZUKU_NOT_RUNNING, NO_PERMISSION, READY, ROOT_READY }

 /** 是否检测到可用的 root（su 存在且能拿到 root shell） */
 @Volatile private var rootAvailable = false

 /** 上次 root 探测失败的时间；20 秒内不再重复弹 Root 授权 */
 @Volatile private var rootProbeAt = 0L
 private val rootProbeLock = Any()
 @Volatile private var rootAttempt = 0L

 /** 用户手动刷新 / 刚同意 Root 时调用：下一次检测马上重新探测 */
 fun resetRootProbe() { rootProbeAt = 0L; rootAvailable = false }

/** 用户已同意 Root 免责声明；为 false 时本应用不会调用 su，也不会触发 Root 授权弹窗 */
@Volatile var rootAllowed = false

/** 撤销同意：之后不再使用 root */
fun revokeRoot() {
 rootAllowed = false
 rootAvailable = false
 rootProbeAt = 0L
}

 private const val REQ_CODE = 1001

 @Volatile var service: IStretchService? = null
private set
 @Volatile private var binding = false
 private val waiters = mutableListOf<(IStretchService) -> Unit>()

 /** 服务连上 / 断开时通知界面（可能不在主线程） */
 @Volatile var onConnectionChanged: (() -> Unit)? = null

 /** AIDL 有变动时要加 1，否则 Shizuku 可能继续复用旧的服务进程（旧进程里没有新接口） */
 private const val SERVICE_VERSION = 13

 /** 升级时已运行的 v4 服务没有事务 16。仅该连接沿用旧接口，重连新版后自动切换。 */
 private class LegacyTouch(private val remote: IStretchService) : IStretchService by remote {
  override fun submitTouch(displayId: Int, event: android.view.MotionEvent): Boolean {
   remote.injectTouch(displayId, event)
   return true
  }
 }
 private var args: Shizuku.UserServiceArgs? = null
 private var tagSeq = 0
 internal const val BIND_DEADLINE = 18_000L
 enum class Phase { IDLE, BINDING, RETRYING, SHELL, CONNECTED, FAILED }
 @Volatile var phase = Phase.IDLE
  private set
 private fun publishPhase(value: Phase) {
  phase = value
  if (value == Phase.CONNECTED || value == Phase.SHELL || value == Phase.IDLE) ShellReminder.clear()
  onConnectionChanged?.invoke()
 }

 // 只在常规绑定已用尽重试、或已绑定的服务意外断开时提醒。Shell 自身失败不循环提示。
 private fun bindingFailed(app: Context) {
  if (requestedMode != 1 || readyFor(1) || shellAttempt != null) return
  if (status() != Status.READY) {
   publishPhase(Phase.IDLE)
   return
  }
  ShellReminder.show(app, direct = runMode() == "Shell (2000)")
  publishPhase(Phase.FAILED)
 }

 // 每次绑定独立回调。超时重试后旧连接的断开通知不能再清除新服务。
 private var conn: ShizukuConnection? = null
 private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
 private class ShizukuConnection(private val app: Context) : ServiceConnection {
  var earlyFailure: ((String) -> Unit)? = null
  override fun onServiceConnected(name: ComponentName, binder: IBinder) {
   main.post {
    if (requestedMode != 1 || conn !== this) return@post
    if (!binder.isBinderAlive) {
     handleDisconnect("回传的服务已失效")
     return@post
    }
    earlyFailure = null
    binding = false
    adbMode = false
    rootMode = false
    connected(IStretchService.Stub.asInterface(binder))
    AppLog.i("Svc", "Shizuku 虚拟屏服务已连接，运行身份=${runMode()}")
    publishPhase(Phase.CONNECTED)
   }
  }

  private fun handleDisconnect(reason: String) {
   if (conn !== this || requestedMode != 1) return
   if (binding) earlyFailure?.let { it(reason); return }
   binding = false
   service = null
   AppLog.w("Svc", reason)
   bindingFailed(app)
  }

  private fun disconnected(reason: String) {
   main.post { handleDisconnect(reason) }
  }

  override fun onServiceDisconnected(name: ComponentName) = disconnected("Shizuku 服务断开")
  override fun onBindingDied(name: ComponentName) = disconnected("Shizuku 绑定失效")
  override fun onNullBinding(name: ComponentName) = disconnected("Shizuku 返回空服务")
 }

 private fun unbindShizuku() {
  val old = conn ?: return
  conn = null
  val previous = args
  args = null
  binding = false
  try { if (previous != null) Shizuku.unbindUserService(previous, old, true) }
  catch (e: Exception) { AppLog.w("Svc", "解绑失败：$e") }
 }

 @Synchronized fun shizukuDied() {
  ShellReminder.clear()
  if (conn == null && shellAttempt == null) return
  stopShell()
  conn = null
  args = null
  binding = false
  service = null
  AppLog.w("Svc", "Shizuku 主服务断开")
  publishPhase(Phase.IDLE)
 }

 @Volatile private var requestedMode = -1
 val rootStarting get() = requestedMode == 2 && binding && rootMode && service == null

 internal val selectedMode get() = requestedMode

 fun readyFor(mode: Int): Boolean {
  val current = service ?: return false
  if (requestedMode != mode || !current.asBinder().isBinderAlive) return false
  return when (mode) {
   0 -> adbMode && !rootMode
   1 -> !adbMode && !rootMode
   2 -> rootAllowed && rootMode
   else -> false
  }
 }

 /** 切换时先清除未完成请求，防止旧模式的延迟回调启动另一款游戏。 */
 @Synchronized fun selectMode(mode: Int) {
  if (requestedMode == mode) return
  ShellReminder.clear()
  if (shellAttempt != null) {
   stopShell()
   service = null
   binding = false
  }
  rootAttempt++
  phase = Phase.IDLE
  requestedMode = mode
  synchronized(waiters) { waiters.clear() }
  if (mode == 3 && service?.asBinder()?.isBinderAlive == true) return
  if (readyFor(mode)) return
  unbindShizuku()
  service = null
  rootMode = false
  adbMode = false
  binding = false
 }

 fun status(): Status = try {
  when {
   requestedMode == 2 -> if (rootAllowed && (rootMode || checkRoot())) Status.ROOT_READY else Status.SHIZUKU_NOT_RUNNING
   requestedMode == 0 -> if (adbAlive()) Status.READY else Status.SHIZUKU_NOT_RUNNING
   requestedMode == 3 || !Shizuku.pingBinder() -> Status.SHIZUKU_NOT_RUNNING
   Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Status.NO_PERMISSION
   else -> Status.READY
  }
 } catch (_: Throwable) { Status.SHIZUKU_NOT_RUNNING }

 /** 检测 su 是否可用（Magisk / 老式 root 通用）。主线程上只读缓存，不会卡界面；真正的探测在后台刷新里做 */
 fun checkRoot(): Boolean {
  if (!rootAllowed) return false
  if (rootAvailable) return true
  if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return false
  // su 授权可能持续数秒，不能占用模式切换和 Binder 回调的锁。
  synchronized(rootProbeLock) {
   if (!rootAllowed || requestedMode != 2) return false
   if (rootAvailable) return true
   val now = android.os.SystemClock.elapsedRealtime()
   if (rootProbeAt != 0L && now - rootProbeAt < 20_000L) return false
   var ok = false
   try {
    val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
    val out = StringBuilder()
    val reader = Thread {
     try { out.append(p.inputStream.bufferedReader().readText()) } catch (_: Throwable) {}
    }
    reader.start()
    val finished = p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)
    if (!finished) {
     p.destroy()
     AppLog.w("Root", "su 20 秒没有响应（可能没点授权），已放弃这次检测")
    } else {
     reader.join(1000)
     ok = out.contains("uid=0")
    }
   } catch (_: Throwable) {
    ok = false
   }
   rootAvailable = ok && rootAllowed
   rootProbeAt = if (rootAvailable) 0L else now
   return rootAvailable
  }
 }

 /** 是否正在用 root 模式（而非 Shizuku） */
 @Volatile var rootMode = false
  private set

 /** Shizuku 服务端版本号，取不到返回 -1 */
 fun serverVersion(): Int = try { Shizuku.getVersion() } catch (_: Throwable) { -1 }

 /** Shizuku 运行身份：Root / ADB，取不到返回 null */
 fun runMode(): String? = try {
when (val uid = Shizuku.getUid()) {
 0 -> "Root"
 2000 -> "Shell (2000)"
 else -> "uid $uid"
}
 } catch (_: Throwable) {
null
 }

 fun requestPermission() {
try { Shizuku.requestPermission(REQ_CODE) } catch (_: Throwable) {}
 }

 fun bind(ctx: Context) {
  if (requestedMode != 1 || readyFor(1) || binding) return
  bindAttempt(ctx.applicationContext, retry = false)
 }

 @Volatile private var shellAttempt: String? = null
 private var shellProcess: Process? = null
 val usingShell get() = shellAttempt != null && readyFor(1)

 private fun stopShell() {
  shellAttempt = null
  val active = service
  val process = shellProcess ?: return
  shellProcess = null
  thread(name = "shell-close", isDaemon = true) {
   runCatching { active?.destroy() }
   runCatching { process.destroy() }
  }
 }

 @Synchronized private fun shellFailed(attempt: String, reason: String) {
  if (shellAttempt != attempt || requestedMode != 1 || readyFor(1)) return
  stopShell()
  binding = false
  service = null
  AppLog.w("Svc", "Shell 直连失败：$reason")
  publishPhase(Phase.FAILED)
 }

 /** 用户主动选择的兼容通道。保留 Shizuku 模式，仅接受本次请求的 Shell 回传。 */
 @Synchronized internal fun startShell(
  ctx: Context,
  launch: (Context, String) -> Process = ShellLaunch::startAuthorized,
 ): Boolean {
  if (requestedMode != 1 || readyFor(1) || shellAttempt != null || status() != Status.READY) return false
  if (runCatching { Shizuku.getUid() }.getOrNull() != 2000) return false
  unbindShizuku()
  val app = ctx.applicationContext
  val attempt = java.util.UUID.randomUUID().toString()
  shellAttempt = attempt
  binding = true
  publishPhase(Phase.SHELL)
  main.postDelayed({ shellFailed(attempt, "12 秒内未收到绑定确认") }, 12_000L)
  thread(name = "shizuku-shell", isDaemon = true) {
   try {
    if (shellAttempt != attempt) return@thread
    val process = launch(app, attempt)
    val accepted = synchronized(ServiceClient) {
     if (shellAttempt == attempt) shellProcess = process
     shellAttempt == attempt
    }
    if (!accepted) {
     process.destroy()
     return@thread
    }
    val code = process.waitFor()
    main.post { shellFailed(attempt, "进程退出，状态码 $code") }
   } catch (e: Exception) {
    val cause = (e.cause ?: e).javaClass.simpleName
    main.post { shellFailed(attempt, "服务端无法启动进程（$cause）") }
   }
  }
  return true
 }

 // The first attempt uses the SDK's component key. A retry must not reuse its
 // cached connection. Both attempts run under the identity granted by Shizuku.
 private fun bindAttempt(app: Context, retry: Boolean) {
  if (requestedMode != 1 || readyFor(1)) return
  service = null
  unbindShizuku()
  val st = status()
  if (st != Status.READY) {
   AppLog.w("Svc", "Shizuku 授权或主服务不可用：$st")
   publishPhase(Phase.IDLE)
   return
  }
  val options = Shizuku.UserServiceArgs(ComponentName(app.packageName, StretchService::class.java.name))
   .daemon(false).processNameSuffix("stretch").version(SERVICE_VERSION)
  if (retry) options.tag("stretch-${android.os.Process.myPid()}-${++tagSeq}")
  val connection = ShizukuConnection(app)
  binding = true
  args = options
  conn = connection
  publishPhase(if (retry) Phase.RETRYING else Phase.BINDING)
  AppLog.i("Svc", "Shizuku 绑定 ${if (retry) 2 else 1}/2，${diag()}")
  fun failed(reason: String) {
   if (requestedMode != 1 || conn !== connection || service != null || !binding) return
   AppLog.w("Svc", "Shizuku 已授权，虚拟屏服务绑定失败：$reason")
   unbindShizuku()
   if (!retry && status() == Status.READY) bindAttempt(app, retry = true)
   else bindingFailed(app)
  }
  connection.earlyFailure = ::failed
  try {
   Shizuku.bindUserService(options, connection)
   main.postDelayed({ failed("超时") }, if (retry) 9_000L else 7_000L)
  } catch (e: Exception) {
   failed(e.javaClass.simpleName)
  }
 }

/** Shizuku 服务端的基本信息，写进日志方便定位“服务连不上” */
fun diag(): String = try {
 "uid=${Shizuku.getUid()} 版本=${Shizuku.getVersion()} binder存活=${Shizuku.pingBinder()} selinux=${Shizuku.getSELinuxContext()}"
} catch (t: Throwable) {
 "读取失败：$t"
}

 /**
 * root 模式：用 su + app_process 以 root uid 拉起 [RootMain]，
 * 服务 Binder 通过本应用的 BinderProvider 定向回传（不再注册全局 ServiceManager，
* 避免第三方应用拿到 root Binder，也避开 SELinux 对自定义系统服务的拦截）。
 */
 @Synchronized fun startRootService(ctx: Context) {
  if (requestedMode != 2 || binding || readyFor(2)) return
  if (!rootAllowed) {
   AppLog.w("RootSvc", "拒绝启动：用户尚未同意 Root 免责声明")
   return
  }
  // selectMode 已清理其他通道，这里只替换失效的服务。
  service = null
  rootMode = true
  binding = true
  val attempt = ++rootAttempt
  thread(name = "root-service") {
   val log = com.yunduo.stretchbox.util.AppLog
   fun fail(reason: String) {
    synchronized(ServiceClient) {
     if (attempt != rootAttempt || !rootStarting) return
     rootAvailable = false
     rootMode = false
     binding = false
    }
    onConnectionChanged?.invoke()
    android.os.Handler(android.os.Looper.getMainLooper()).post {
     com.yunduo.stretchbox.i18n.LocalizedToast.makeText(
      ctx.applicationContext,
      "Root 服务启动失败：$reason。可在“画面”页开启“Root 直改比例”，它不依赖这个服务",
      android.widget.Toast.LENGTH_LONG,
     ).show()
    }
   }
   try {
    val apk = ctx.applicationInfo.sourceDir      // base.apk 路径
    val pkg = ctx.packageName
    val cmd = "CLASSPATH='$apk' app_process /system/bin ${RootMain::class.java.name} $pkg"
    log.i("RootSvc", "启动 root 服务：su -c \"$cmd\"")
    val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
    // 进程成功后需要常驻，不能在超时分支等待 stdout EOF。
    val output = StringBuffer()
    thread(name = "root-output", isDaemon = true) {
     try {
      p.inputStream.bufferedReader().use { reader ->
       val buf = CharArray(512)
       while (true) {
        val n = reader.read(buf)
        if (n < 0) break
        if (output.length < 800) output.append(buf, 0, minOf(n, 800 - output.length))
       }
      }
     } catch (_: java.io.IOException) {}
    }
    // root 进程会通过本应用的 BinderProvider 定向回传 Binder（不再注册全局 ServiceManager，
    // 避免第三方应用拿到 root Binder，也避开 SELinux 对自定义系统服务的拦截）
    val deadline = android.os.SystemClock.elapsedRealtime() + 20000
    while (attempt == rootAttempt && rootStarting && android.os.SystemClock.elapsedRealtime() < deadline) {
     if (!p.isAlive) {
      val out = output.toString()
      log.e("RootSvc", "root 进程已退出 exit=${p.exitValue()} 输出=$out")
      fail("root 进程启动后立即退出")
      return@thread
     }
     Thread.sleep(200)
    }
    if (attempt != rootAttempt || requestedMode != 2) {
     if (service == null) p.destroy()
     return@thread
    }
    if (service == null || !rootMode) {
     val out = output.toString()
     log.e("RootSvc", "root 服务回传超时（进程存活=${p.isAlive}）输出=$out")
     try { p.destroy() } catch (_: Throwable) {}
     fail("root 服务连接超时，多半是系统 SELinux 拦截")
     return@thread
    }
   } catch (t: Throwable) {
    log.e("RootSvc", "root 服务启动异常", t)
    fail("启动异常 ${t.javaClass.simpleName}")
   }
  }
 }

   /** 内置无线 ADB：shell 进程通过 BinderProvider 回传了服务 */
   @Volatile var adbMode = false
    private set

   fun adbAlive(): Boolean = readyFor(0)

   /** BinderProvider 收到 shell 进程回传的 Binder；返回 true 表示已接受（或本来就连着同一个） */
   @Synchronized fun onServiceBinder(binder: IBinder, version: Int, root: Boolean, attempt: String? = null): Boolean {
    val direct = attempt != null
    when {
     direct -> if (root || requestedMode != 1 || attempt != shellAttempt ||
       version != AdbMain.ADB_SERVER_VERSION || status() != Status.READY) return false
     root -> if (!rootAllowed || requestedMode != 2) return false
     requestedMode != 0 -> return false
    }
    if (!binder.pingBinder()) return false
    if (version !in 4..AdbMain.ADB_SERVER_VERSION) {
     AppLog.w("Adb", "shell 服务版本不一致（$version），已让它退出，请重新“连接并启动服务”")
     try { IStretchService.Stub.asInterface(binder).destroy() } catch (_: Throwable) {}
     return false
    }
    val cur = service
    if (cur != null && cur.asBinder().isBinderAlive) return cur.asBinder() == binder
    val tag = if (direct) "Svc" else if (root) "RootSvc" else "Adb"
    val source = if (direct) "Shizuku Shell 直连" else if (root) "Root" else "内置 ADB"
    val remote = IStretchService.Stub.asInterface(binder)
    val s = if (version == 4) {
     AppLog.i(tag, "旧服务沿用单向触摸，重启服务后启用触摸提交确认")
     LegacyTouch(remote)
    } else remote
    try {
     binder.linkToDeath(IBinder.DeathRecipient {
      synchronized(ServiceClient) {
       if (service?.asBinder() !== binder) return@synchronized
       if (direct) {
        stopShell()
        phase = Phase.FAILED
       }
       service = null
       adbMode = false
       rootMode = false
       binding = false
       AppLog.w(tag, "$source 服务已断开")
       onConnectionChanged?.invoke()
      }
     }, 0)
    } catch (e: Exception) {
     AppLog.w(tag, "虚拟屏服务回传时已断开：$e")
     return false
    }
    if (!binder.isBinderAlive) return false
    adbMode = !root && !direct
    rootMode = root
    binding = false
    if (direct) phase = Phase.CONNECTED
    connected(s)
    AppLog.i(tag, "$source 服务已连接")
    onConnectionChanged?.invoke()
    return true
   }

 // 发布和注册必须共用锁，否则 Surface 可能恰好错过连接通知并一直黑屏。
 private fun connected(s: IStretchService) {
  val callbacks = synchronized(waiters) {
   service = s
   waiters.toList().also { waiters.clear() }
  }
  callbacks.forEach { it(s) }
 }

 fun cancelWait(cb: (IStretchService) -> Unit) {
  synchronized(waiters) { waiters.remove(cb) }
 }

 fun whenReady(cb: (IStretchService) -> Unit) {
  val current = synchronized(waiters) {
   service ?: run { waiters.add(cb); return }
  }
  cb(current)
 }
}
