package com.yunduo.stretchbox.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.yunduo.stretchbox.IStretchService
import com.yunduo.stretchbox.service.AdbMain
import com.yunduo.stretchbox.service.RootMain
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

 /** 用户手动刷新 / 刚同意 Root 时调用：下一次检测马上重新探测 */
 fun resetRootProbe() { rootProbeAt = 0L }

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
 private const val SERVICE_VERSION = 11

 /** 升级时已运行的 v4 服务没有事务 16。仅该连接沿用旧接口，重连新版后自动切换。 */
 private class LegacyTouch(private val remote: IStretchService) : IStretchService by remote {
  override fun submitTouch(displayId: Int, event: android.view.MotionEvent): Boolean {
   remote.injectTouch(displayId, event)
   return true
  }
 }
 private var args: Shizuku.UserServiceArgs? = null
 private var tagSeq = 0

 private val conn = object : ServiceConnection {
  override fun onServiceConnected(name: ComponentName, binder: IBinder) {
   if (requestedMode != 1) return
   binding = false
   val alive = binder.pingBinder()
   AppLog.i("Svc", "onServiceConnected ping=$alive")
   if (!alive) return
   val s = IStretchService.Stub.asInterface(binder)
   adbMode = false
   rootMode = false
   connected(s)
   onConnectionChanged?.invoke()
  }

  override fun onServiceDisconnected(name: ComponentName) {
   if (requestedMode != 1) return
   AppLog.w("Svc", "服务连接断开")
   service = null
   onConnectionChanged?.invoke()
  }

  override fun onBindingDied(name: ComponentName) {
   if (requestedMode != 1) return
   AppLog.w("Svc", "服务绑定已失效")
   binding = false
   service = null
   onConnectionChanged?.invoke()
  }

  override fun onNullBinding(name: ComponentName) {
   if (requestedMode != 1) return
   AppLog.w("Svc", "服务返回了空 Binder")
   binding = false
   onConnectionChanged?.invoke()
  }
 }

 @Volatile private var requestedMode = -1
 val rootStarting get() = requestedMode == 2 && binding && rootMode && service == null

 /** 切换后忽略旧进程定期送来的 Binder。LSP 只借用已有服务结束旧游戏。 */
 fun selectMode(mode: Int) {
  if (requestedMode == mode) return
  requestedMode = mode
  if (mode == 3 && service != null) return
  if ((mode == 0 && adbMode) || (mode == 2 && rootMode) ||
      (mode == 1 && !rootMode && !adbMode)) return
  if (mode != 1) {
   try { args?.let { Shizuku.unbindUserService(it, conn, true) } }
   catch (e: Exception) { AppLog.w("Svc", "解绑失败：$e") }
   args = null
  }
  service = null
  rootMode = false
  adbMode = false
  binding = false
  synchronized(waiters) { waiters.clear() }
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
  synchronized(this) {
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
   rootAvailable = ok
   rootProbeAt = if (ok) 0L else now
   return ok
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
 2000 -> "ADB"
 else -> "uid $uid"
}
 } catch (_: Throwable) {
null
 }

 fun requestPermission() {
try { Shizuku.requestPermission(REQ_CODE) } catch (_: Throwable) {}
 }

 fun bind(ctx: Context) {
 if (requestedMode != 1) return
 if (service != null) {
  return
 }
 if (binding) {
  return
 }
 val st = status()
 if (st != Status.READY) {
  AppLog.w("Svc", "bind：状态=$st，不是 READY，跳过")
  return
 }
 binding = true
 val a = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, StretchService::class.java.name))
  .daemon(false)               // App 退出时 shell 进程一并退出，虚拟屏随之回收
  .processNameSuffix("stretch")
  .version(SERVICE_VERSION)
  .tag("p${android.os.Process.myPid()}-$tagSeq")   // 每次进程 / 重绑都换 tag，避开 Shizuku 残留的旧记录
 args = a
 AppLog.i("Svc", "bindUserService 开始（服务版本 $SERVICE_VERSION，Shizuku v${serverVersion()}，${runMode()}，${diag()}）")
 try {
  Shizuku.bindUserService(a, conn)
 } catch (t: Throwable) {
  binding = false
  AppLog.e("Svc", "bindUserService 抛出异常", t)
 }
}

/** Shizuku 服务端的基本信息，写进日志方便定位“服务连不上” */
fun diag(): String = try {
 "uid=${Shizuku.getUid()} 版本=${Shizuku.getVersion()} binder存活=${Shizuku.pingBinder()} selinux=${Shizuku.getSELinuxContext()}"
} catch (t: Throwable) {
 "读取失败：$t"
}

/** 重新绑定：先解绑旧连接，再绑一次 */
fun rebind(ctx: Context) {
 AppLog.w("Svc", "重新绑定服务")
 tagSeq++
 try {
  args?.let { Shizuku.unbindUserService(it, conn, true) }
 } catch (t: Throwable) {
  AppLog.w("Svc", "解绑时出错：$t")
 }
 service = null
 binding = false
 bind(ctx)
}

 /**
 * root 模式：用 su + app_process 以 root uid 拉起 [RootMain]，
 * 服务 Binder 通过本应用的 BinderProvider 定向回传（不再注册全局 ServiceManager，
* 避免第三方应用拿到 root Binder，也避开 SELinux 对自定义系统服务的拦截）。
 */
 fun startRootService(ctx: Context) {
if (requestedMode != 2) return
if (!rootAllowed) {
 AppLog.w("RootSvc", "拒绝启动：用户尚未同意 Root 免责声明")
 return
}
if (rootMode && service != null) return
if (binding) return
// 用户明确切换到 Root 时，先释放旧的 Shizuku / 内置 ADB 服务，避免旧 Binder 抢占。
if (service != null && !rootMode) {
 val old = service
 try {
  if (adbMode) old?.destroy()
  else args?.let { Shizuku.unbindUserService(it, conn, true) }
 } catch (t: Throwable) {
  AppLog.w("RootSvc", "切换 Root 时释放旧服务失败：$t")
 }
 service = null
 adbMode = false
 binding = false
}
rootMode = true
binding = true
thread {
 val log = com.yunduo.stretchbox.util.AppLog
 fun fail(reason: String) {
  if (!rootStarting) return
  rootMode = false
  binding = false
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
          val cmd = "CLASSPATH=$apk app_process / ${RootMain::class.java.name} $pkg"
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
          while (rootStarting && android.os.SystemClock.elapsedRealtime() < deadline) {
           if (!p.isAlive) {
            val out = output.toString()
            log.e("RootSvc", "root 进程已退出 exit=${p.exitValue()} 输出=$out")
            fail("root 进程启动后立即退出")
            return@thread
           }
           Thread.sleep(200)
          }
          if (requestedMode != 2) {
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
          // onServiceBinder 是唯一的成功通知入口。
          binding = false
 } catch (t: Throwable) {
  log.e("RootSvc", "root 服务启动异常", t)
  fail("启动异常 ${t.javaClass.simpleName}")
 }
}
 }

   /** 内置无线 ADB：shell 进程通过 BinderProvider 回传了服务 */
   @Volatile var adbMode = false
    private set

   fun adbAlive(): Boolean = adbMode && (service?.asBinder()?.pingBinder() == true)

   /** BinderProvider 收到 shell 进程回传的 Binder；返回 true 表示已接受（或本来就连着同一个） */
   fun onServiceBinder(binder: IBinder, version: Int, root: Boolean): Boolean {
    if (root && (!rootAllowed || requestedMode != 2)) return false
    if (!root && requestedMode != 0) return false
    if (!binder.pingBinder()) return false
    if (version != AdbMain.ADB_SERVER_VERSION && version != 4) {
     AppLog.w("Adb", "shell 服务版本不一致（$version），已让它退出，请重新“连接并启动服务”")
     try { IStretchService.Stub.asInterface(binder).destroy() } catch (_: Throwable) {}
     return false
    }
    val cur = service
    if (cur != null && cur.asBinder().isBinderAlive) return cur.asBinder() == binder
    val tag = if (root) "RootSvc" else "Adb"
    val source = if (root) "Root" else "内置 ADB"
    val remote = IStretchService.Stub.asInterface(binder)
    val s = if (version == 4) {
     AppLog.i(tag, "旧服务沿用单向触摸，重启服务后启用触摸提交确认")
     LegacyTouch(remote)
    } else remote
    try {
     binder.linkToDeath(IBinder.DeathRecipient {
      if (service?.asBinder() == binder) {
       service = null
       adbMode = false
       rootMode = false
       binding = false
       AppLog.w(tag, "$source 服务已断开")
       onConnectionChanged?.invoke()
      }
     }, 0)
    } catch (_: Throwable) {}
    adbMode = !root
    rootMode = root
    connected(s)
    binding = false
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

 fun whenReady(cb: (IStretchService) -> Unit) {
  val current = synchronized(waiters) {
   service ?: run { waiters.add(cb); return }
  }
  cb(current)
 }
}
