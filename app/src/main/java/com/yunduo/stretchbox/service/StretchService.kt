package com.yunduo.stretchbox.service

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import com.yunduo.stretchbox.IStretchService
import com.yunduo.stretchbox.data.DisplayPolicy
import kotlin.system.exitProcess

/**
* Shizuku UserService：运行在 shell uid 的独立进程中。
* 职责：1) 创建虚拟屏  2) 把游戏启动到虚拟屏  3) 向虚拟屏注入触摸/按键
*/
class StretchService : IStretchService.Stub() {

 private companion object {
const val TAG = "StretchService"
/** 只放行“am force-stop 包名”，包名只允许字母数字下划线点 */
val FORCE_STOP_RE = Regex("^am force-stop (?:--user [0-9]+ )?[A-Za-z0-9_.]+\$")
 /** LSP 双开支持：放行 pidof / cat \/proc\/<pid>\/status / am start --user ... -n 组件 */
 val EXEC_RE = Regex("^am (?:force-stop (?:--user [0-9]+ )?[A-Za-z0-9_.]+|start --user [0-9]+ --activity-exclude-from-recents(?: --activity-clear-task)? -n [A-Za-z0-9_./\$]+)|pidof [A-Za-z0-9_.]+|cat /proc/[0-9]+/status\$")
/** 模块脚本只允许在本应用的 modules 目录里；第 1 组 = 模块 id */
val MODULE_SCRIPT_RE = Regex("^/storage/emulated/\\d+/Android/data/com\\.yunduo\\.stretchbox/files/modules/([A-Za-z0-9._-]+)/[A-Za-z0-9._/-]+\\.sh\$")

 }

 @Volatile private var intro: IntroSpeed? = null
 private var mediaContext: android.content.Context? = null
 // 仅在获得真实 Shell 包的 Context 后提供给同一进程的回传线程。
 internal var shellResolver: android.content.ContentResolver? = null
  private set
 private var initError: String? = null
 private var displayManager: DisplayManager? = null
 private var injector: InputInjector? = null
 @Volatile private var vd: VirtualDisplay? = null
 private var prevForceResizable: String? = null
 private var rotatesWithContent = false
 private var createdRate = 0f
 private var createdRotating = false

 init {
// 构造函数在 Shizuku 的主线程执行，这里初始化 hidden API 相关对象
try {
 val ctx = FakeContext.create()
 mediaContext = ctx
 // The UserService and the paired ADB service already run as shell. Prefer
 // its real package Context and Android's public system-service lookup.
 val shellManager = if (android.os.Process.myUid() == 2000) {
  try {
   val shell = ctx.createPackageContext("com.android.shell", 0)
   if (shell.applicationInfo.uid == android.os.Process.myUid()) {
    mediaContext = shell
    shellResolver = shell.contentResolver
    shell.getSystemService(DisplayManager::class.java)
   } else null
  } catch (e: Exception) {
   Log.w(TAG, "Shell 显示服务暂不可用，使用兼容初始化", e)
   null
  }
 } else null
 displayManager = shellManager ?: DisplayManager::class.java
  .getDeclaredConstructor(android.content.Context::class.java)
  .apply { isAccessible = true }.newInstance(ctx)
} catch (t: Throwable) {
 initError = "DisplayManager 初始化失败: $t"; Log.e(TAG, initError!!, t)
}
try {
 injector = InputInjector()
} catch (t: Throwable) {
 Log.e(TAG, "InputInjector 初始化失败", t)
}
 }

 private fun sh(vararg cmd: String): String {
  return try {
   val process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
   val lines = StringBuffer()
   val reader = kotlin.concurrent.thread(isDaemon = true) {
    try {
     process.inputStream.bufferedReader().useLines { output ->
      output.forEach { if (lines.length < 16384) lines.append(it).append('\n') }
     }
    } catch (_: java.io.IOException) { /* The timeout closes the pipe. */ }
   }
   val finished = process.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)
   if (!finished) process.destroyForcibly()
   reader.join(400)
   val out = lines.toString().trim()
   when {
    !finished -> "ERR: ${cmd.first()} timeout"
    (cmd.first() == "am" || cmd.first() == "cmd" || cmd.first() == "sh") && process.exitValue() != 0 -> "ERR: $out"
    else -> out
   }
  } catch (e: Exception) { "ERR: $e" }
 }

 /** 创建带刷新率的虚拟屏：不同 Android 版本隐藏 API 名字不同，逐个尝试，能设就设 */
 private fun createWithRefreshRate(
dm: DisplayManager, width: Int, height: Int, dpi: Int, refreshRate: Float, surface: Surface?, flags: Int
 ): VirtualDisplay? {
// 目标刷新率：用户指定优先，否则跟随真屏最高
return try {
 val rate = if (refreshRate > 0f) refreshRate
  else dm.getDisplay(0)?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f
 if (Build.VERSION.SDK_INT >= 34) {
  val config = VirtualDisplayConfig.Builder("StretchBox", width, height, dpi)
   .setFlags(flags)
   .setSurface(surface)
   .setRequestedRefreshRate(rate)
   .build()
  return dm.createVirtualDisplay(config)
 }
 val bCls = Class.forName("android.hardware.display.VirtualDisplayConfig\$Builder")
 val i = Int::class.javaPrimitiveType
 val b = bCls.getConstructor(String::class.java, i, i, i).newInstance("StretchBox", width, height, dpi)
 bCls.getMethod("setFlags", i).invoke(b, flags)
 bCls.getMethod("setSurface", Surface::class.java).invoke(b, surface)

 // 逐个尝试不同版本的隐藏方法，成功一个即可
 var rateSet = ""
 if (rate > 0f) {
  for (name in arrayOf("setRequestedRefreshRate", "setRefreshRate")) {
   try {
    bCls.getMethod(name, Float::class.javaPrimitiveType).invoke(b, rate)
    rateSet = "$name(${rate}Hz)"
    break
   } catch (_: Throwable) {
   }
  }
  if (rateSet.isEmpty()) {
   try {
    val mi = Int::class.javaPrimitiveType
    bCls.getMethod("setDisplayModeSpecs", mi, mi, mi, mi, mi, mi)
     .invoke(b, rate.toInt(), rate.toInt(), rate.toInt(), rate.toInt(), 0, 0)
    rateSet = "setDisplayModeSpecs(${rate.toInt()}Hz)"
   } catch (_: Throwable) {
   }
  }
 }
 val cfg = bCls.getMethod("build").invoke(b)
 val cfgCls = Class.forName("android.hardware.display.VirtualDisplayConfig")
 val m = DisplayManager::class.java.declaredMethods
  .filter { it.name == "createVirtualDisplay" && it.parameterTypes.any { p -> p == cfgCls } }
  .minByOrNull { it.parameterCount } ?: return null
 m.isAccessible = true
 val args = m.parameterTypes.map { if (it == cfgCls) cfg else null }.toTypedArray()
 val d = m.invoke(dm, *args) as? VirtualDisplay
 if (d != null) {
  val actual = try { d.display.refreshRate } catch (_: Throwable) { -1f }
  Log.i(TAG, "虚拟屏创建成功 刷新率设置=$rateSet 目标=${rate}Hz 实际=${actual}Hz")
 }
 d
} catch (t: Throwable) {
 Log.e(TAG, "高刷新率创建失败，回退普通创建", t); null
}
 }

 // ---------------- 虚拟屏 ----------------

 /**
 * DisplayManager 创建虚拟屏时会检查“包名必须属于调用者 uid”。
 * root(uid 0) 没有对应的包，所以无论传什么包名都会被拒绝；shell(uid 2000) 属于 com.android.shell，可以通过。
 * 因此当服务以 root 运行时，在一个临时线程里先降成 shell 再创建（线程用完即弃）。
 */
 private fun <T> asShell(body: () -> T): T {
  if (android.os.Process.myUid() != 0) return body()
  var result: Result<T>? = null
  val t = Thread {
   result = try {
    android.system.Os.setgid(2000)
    android.system.Os.setuid(2000)
    Result.success(body())
   } catch (e: Throwable) {
    Result.failure(e)
   }
  }
  t.start()
  t.join()
  return result!!.getOrThrow()
 }

 @Synchronized
 override fun createDisplay(width: Int, height: Int, dpi: Int, refreshRate: Float, surface: Surface?): Int {
require(width > 0 && height > 0 && dpi > 0 && surface?.isValid == true) { "无效的虚拟屏尺寸或输出" }
val dm = displayManager ?: throw IllegalStateException(initError ?: "DisplayManager 不可用")
// resize 只能修改几何尺寸。新会话更改刷新率或旋转属性时必须重新创建。
// 暂停后重连使用 setSurface，不会触发这里的重建。
vd?.let { previous ->
 if (previous.display.isValid && createdRate == refreshRate && createdRotating == rotatesWithContent) {
  previous.resize(width, height, dpi)
  previous.surface = surface
  return previous.display.displayId
 }
 releaseDisplay()
}
val d = asShell {
 DisplayOptions.create(Build.VERSION.SDK_INT, rotatesWithContent, { reason ->
  Log.w(TAG, "设备不支持独立显示组 ($reason)，改用标准显示参数")
 }) { flags ->
  createWithRefreshRate(dm, width, height, dpi, refreshRate, surface, flags)
   ?: dm.createVirtualDisplay("StretchBox", width, height, dpi, surface, flags)
 }
}
vd = d
createdRate = refreshRate
createdRotating = rotatesWithContent
// 提示 SurfaceFlinger 把虚拟屏放进高刷调度队列，减少合成掉帧
try {
 if (Build.VERSION.SDK_INT >= 31) {
  val hz = if (refreshRate > 0f) refreshRate else (dm.getDisplay(0)?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f)
  surface.setFrameRate(hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ALWAYS)
 }
} catch (_: Throwable) {}

// 让不可缩放(resizeableActivity=false)的游戏也能铺满虚拟屏
prevForceResizable = sh("settings", "get", "global", "force_resizable_activities")
sh("settings", "put", "global", "force_resizable_activities", "1")
return d.display.displayId
 }

 override fun readFile(path: String): String = try {
java.io.FileInputStream(path).bufferedReader().use { it.readText() }.take(8192)
 } catch (t: Throwable) { "" }

 override fun applyRatio(size: String, pkg: String): String {
if (!Regex("^\\d{3,5}x\\d{3,5}$").matches(size)) return "ERR: 非法尺寸 $size"
if (!Regex("^[A-Za-z0-9_.]+$").matches(pkg)) return "ERR: 非法包名 $pkg"
val out = sh("wm", "size", size)
// 看守：先等游戏进程出现（最多 60 秒），再等它退出，然后自动恢复系统显示大小，避免比例被留在改过的状态
val script = "i=0; while ! pidof $pkg >/dev/null 2>&1 && [ \$i -lt 60 ]; do sleep 1; i=\$((i+1)); done; " +
 "while pidof $pkg >/dev/null 2>&1; do sleep 2; done; wm size reset"
try { ProcessBuilder("sh", "-c", "nohup sh -c '$script' >/dev/null 2>&1 &").start() } catch (_: Throwable) {}
return out.ifBlank { "OK" }
 }

 override fun restoreRatio(): String = sh("wm", "size", "reset").ifBlank { "OK" }

 @Synchronized
 override fun configure(rotatesWithContent: Boolean) {
this.rotatesWithContent = rotatesWithContent
 }

 @Synchronized
 override fun setDisplayRotation(displayId: Int, rotation: Int): String {
  require(displayId > 0 && vd?.display?.displayId == displayId && rotation in 0..3)
  return sh("cmd", "window", "user-rotation", "-d", displayId.toString(), "lock", rotation.toString())
 }

 /** 虚拟屏实际刷新率（Hz），读不到返回 0 */
 override fun displayRefreshRate(displayId: Int): Float = try {
  vd?.display?.takeIf { it.displayId == displayId }?.refreshRate ?: 0f
 } catch (_: Throwable) { 0f }

 @Synchronized
 override fun resizeDisplay(width: Int, height: Int, dpi: Int) {
vd?.resize(width, height, dpi)
 }

 /** 仅后台回传线程查询，和换面串行，不阻塞触摸提交。 */
 @Synchronized
 internal fun hasOutput(): Boolean = vd?.surface != null

 @Synchronized
 override fun setSurface(surface: Surface?) {
if (surface == null) intro?.close()
vd?.surface = surface
 }

 @Synchronized
 override fun releaseDisplay() {
intro?.close()
intro = null
vd?.release()
vd = null
prevForceResizable?.let {
 if (it == "null" || it.isEmpty()) sh("settings", "delete", "global", "force_resizable_activities")
 else sh("settings", "put", "global", "force_resizable_activities", it)
}
prevForceResizable = null
 }

 // ---------------- 启动游戏 ----------------

/** 检测游戏运行在哪个 Android 用户下（双开/分身为 999 等），默认 0 */
 private fun detectGameUser(pkg: String): String {
  return try {
   val pids = sh("pidof", pkg).trim().split(" ").filter { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
   for (pid in pids) {
    val status = sh("cat", "/proc/" + pid + "/status")
    val uidLine = status.lineSequence().firstOrNull { it.startsWith("Uid:") } ?: continue
    val uid = uidLine.trim().substring(4).trim().takeWhile { ch -> ch.isDigit() }.toLongOrNull() ?: continue
    val user = (uid / 100000).toInt()
    if (user != 0) return user.toString()
   }
   "0"
  } catch (_: Throwable) { "0" }
 }

 override fun launch(pkg: String, displayId: Int, forceStop: Boolean): String {
  require(displayId > 0 && vd?.display?.displayId == displayId) { "虚拟屏已失效" }
  require(Regex("^[A-Za-z0-9_.]+$").matches(pkg))
  fun start(user: String): String {
   val resolved = sh("cmd", "package", "resolve-activity", "--brief", "--user", user,
    "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", pkg)
   val component = resolved.lineSequence().map(String::trim)
    .lastOrNull { it.startsWith("$pkg/") && !it.contains(' ') }
    ?: return "找不到启动 Activity: $resolved"
   if (forceStop) {
    val stopped = sh("am", "force-stop", "--user", user, pkg)
    if (DisplayPolicy.launchFailed(stopped)) return stopped
   }
   val args = mutableListOf("am", "start", "--user", user, "--display", displayId.toString(),
    "--activity-exclude-from-recents")
   if (forceStop) args.add("--activity-clear-task")
   val intent = listOf("-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", component)
   // Avoid inheriting desktop/freeform bounds on tablets. Retry only an unsupported option.
   val out = sh(*(args + listOf("--windowingMode", "1") + intent).toTypedArray())
   return if (DisplayPolicy.unsupportedFullscreen(out)) sh(*(args + intent).toTypedArray()) else out
  }
  intro?.close()
  intro = null
  val user = detectGameUser(pkg)
  val out = start(user)
  if (user != "0" && DisplayPolicy.launchFailed(out) && !out.contains("timeout", true)) return start("0")
  if (forceStop && user == "0" && !DisplayPolicy.launchFailed(out) && Build.VERSION.SDK_INT >= 31) {
   intro = IntroSpeed(pkg, android.os.SystemClock.elapsedRealtime())
  }
  return out
 }

 override fun tryIntroSpeed(displayId: Int): Int {
  if (Build.VERSION.SDK_INT < 31 || vd?.display?.displayId != displayId || vd?.surface == null)
   return IntroSpeed.UNSUPPORTED
  val target = intro ?: return IntroSpeed.UNSUPPORTED
  return try {
   val manager = mediaContext?.getSystemService(android.media.session.MediaSessionManager::class.java)
    ?: return IntroSpeed.UNSUPPORTED
   target.request(manager)
  } catch (_: SecurityException) { IntroSpeed.DENIED }
  catch (e: Exception) {
   Log.w(TAG, "系统媒体会话不可用", e)
   IntroSpeed.UNSUPPORTED
  }
 }

 // ---------------- 输入 ----------------

 override fun injectTouch(displayId: Int, event: MotionEvent) {
  submitTouch(displayId, event)
 }

 override fun submitTouch(displayId: Int, event: MotionEvent): Boolean {
  try {
   // 不让旧容器排队的触摸流向已释放或其他显示器。
   if (vd?.display?.displayId != displayId) return false
   return injector?.touch(displayId, event) == true
  } catch (e: Exception) {
   return false
  } finally {
   // 跨进程服务拥有反序列化得到的副本，包括拒绝和异常路径。
   event.recycle()
  }
 }

 override fun injectKey(displayId: Int, keyCode: Int) {
try { injector?.key(displayId, keyCode) } catch (t: Throwable) { Log.e(TAG, "injectKey", t) }
 }
 /** 运行模块脚本（仿 KernelSU 的模块）：只放行本应用 modules 目录里的 .sh，用 sh 运行，输出合并后返回 */
 override fun runScript(path: String, timeoutSec: Int, sha256: String): String {
  if (path.contains("..")) return "ERR: 路径不合法"
  val m = MODULE_SCRIPT_RE.matchEntire(path) ?: return "ERR: 脚本必须位于本应用的模块目录内"
  val f = java.io.File(path)
  if (!f.isFile) return "ERR: 找不到脚本"
          // 防篡改：与应用侧记录的 SHA-256 比对，拒绝执行提交后被改动的脚本
          if (sha256.isNotEmpty()) {
           val d = java.security.MessageDigest.getInstance("SHA-256")
           f.inputStream().use { ins ->
            val buf = ByteArray(65536)
            while (true) {
             val n2 = ins.read(buf)
             if (n2 < 0) break
             d.update(buf, 0, n2)
            }
           }
           val actual = d.digest().joinToString("") { "%02x".format(it) }
           if (!actual.equals(sha256, ignoreCase = true)) return "ERR: 脚本校验失败（执行前被改动），已拒绝运行"
          }
  val modDir = java.io.File(path.substring(0, path.indexOf("/modules/") + 9) + m.groupValues[1])
  return try {
   val pb = ProcessBuilder("/system/bin/sh", path).directory(modDir).redirectErrorStream(true)
   val env = pb.environment()
   env["MODDIR"] = modDir.path
   env["MODID"] = m.groupValues[1]
   env["PATH"] = "/system/bin:/system/xbin:/vendor/bin:/product/bin:" + (env["PATH"] ?: "")
   val p = pb.start()
   try { p.outputStream.close() } catch (_: Throwable) {}
   val sb = StringBuilder()
   val reader = Thread {
    try {
     p.inputStream.bufferedReader().use { r ->
      val buf = CharArray(4096)
      while (true) {
       val n = r.read(buf)
       if (n < 0) break
       if (sb.length < 65536) synchronized(sb) { sb.append(buf, 0, n) }
      }
     }
    } catch (_: Throwable) {}
   }
   reader.start()
   val secs = timeoutSec.coerceIn(1, 600)
   val finished = p.waitFor(secs.toLong(), java.util.concurrent.TimeUnit.SECONDS)
   if (!finished) p.destroyForcibly()
   reader.join(1500)
   val text = synchronized(sb) { sb.toString() }
   if (finished) text + "\n[退出码 " + p.exitValue() + "]" else text + "\n[超时 " + secs + " 秒，已终止]"
  } catch (t: Throwable) {
   "ERR: " + (t.message ?: t.javaClass.simpleName)
  }
 }

 /** 给应用执行少量系统命令（刷新率设置）：只放行 settings 和 cmd display，且不允许拼接别的命令 */
   override fun exec(cmd: String): String {
  val ok = FORCE_STOP_RE.matches(cmd) || EXEC_RE.matches(cmd) || (cmd.startsWith("settings ") || cmd.startsWith("cmd display ")) &&
   cmd.none { it == ';' || it == '&' || it == '|' || it == '`' || it == '$' || it == '\n' || it == '>' || it == '<' }
  if (!ok) return "ERR: 命令不被允许"
  return sh("sh", "-c", "$cmd 2>&1")
   }


 override fun destroy() {
releaseDisplay()
exitProcess(0)
 }
}
