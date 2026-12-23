package com.yunduo.stretchbox.service

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import com.yunduo.stretchbox.IStretchService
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

// VirtualDisplay 的 flag（部分是 hidden API，数值固定）
const val FLAG_PUBLIC = 1 shl 0
const val FLAG_OWN_CONTENT_ONLY = 1 shl 3
const val FLAG_SUPPORTS_TOUCH = 1 shl 6
const val FLAG_ROTATES_WITH_CONTENT = 1 shl 7
const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
const val FLAG_TRUSTED = 1 shl 10
const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
const val FLAG_OWN_FOCUS = 1 shl 14
 }

 private var initError: String? = null
 private var displayManager: DisplayManager? = null
 private var injector: InputInjector? = null
 @Volatile private var vd: VirtualDisplay? = null
 private var prevForceResizable: String? = null
 private var rotatesWithContent = false

 init {
// 构造函数在 Shizuku 的主线程执行，这里初始化 hidden API 相关对象
try {
 val ctx = FakeContext.create()
 val ctor = DisplayManager::class.java.getDeclaredConstructor(android.content.Context::class.java)
  .apply { isAccessible = true }
 displayManager = ctor.newInstance(ctx)
} catch (t: Throwable) {
 initError = "DisplayManager 初始化失败: $t"; Log.e(TAG, initError!!, t)
}
try {
 injector = InputInjector()
} catch (t: Throwable) {
 Log.e(TAG, "InputInjector 初始化失败", t)
}
 }

 private fun sh(vararg cmd: String): String = try {
val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
val out = p.inputStream.bufferedReader().readText()
p.waitFor()
out.trim()
 } catch (t: Throwable) { "ERR: $t" }

 /** 创建带刷新率的虚拟屏：不同 Android 版本隐藏 API 名字不同，逐个尝试，能设就设 */
 private fun createWithRefreshRate(
dm: DisplayManager, width: Int, height: Int, dpi: Int, refreshRate: Float, surface: Surface?, flags: Int
 ): VirtualDisplay? {
// 目标刷新率：用户指定优先，否则跟随真屏最高
val maxSupported = dm.getDisplay(0)?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f
val rate = if (refreshRate > 0f) refreshRate else maxSupported
return try {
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
vd?.let { // 已存在：复用，只换 Surface / 尺寸
 it.surface = surface
 it.resize(width, height, dpi)
 val hz0 = try { it.display.refreshRate } catch (_: Throwable) { -1f }
 Log.i(TAG, "复用已有虚拟屏 displayId=" + it.display.displayId + " 刷新率=" + hz0 + "Hz")
 return it.display.displayId
}
val dm = displayManager ?: throw IllegalStateException(initError ?: "DisplayManager 不可用")

var flags = FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or
  FLAG_DESTROY_CONTENT_ON_REMOVAL
if (Build.VERSION.SDK_INT >= 33) {
 flags = flags or FLAG_TRUSTED or FLAG_OWN_DISPLAY_GROUP or FLAG_ALWAYS_UNLOCKED or FLAG_OWN_FOCUS
}

if (rotatesWithContent) flags = flags or FLAG_ROTATES_WITH_CONTENT

val d = asShell {
 createWithRefreshRate(dm, width, height, dpi, refreshRate, surface, flags)
  ?: dm.createVirtualDisplay("StretchBox", width, height, dpi, surface, flags)
  ?: throw IllegalStateException("createVirtualDisplay 返回 null")
}
vd = d
// 提示 SurfaceFlinger 把虚拟屏放进高刷调度队列，减少合成掉帧
try {
 if (Build.VERSION.SDK_INT >= 31 && surface != null) {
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

 override fun configure(rotatesWithContent: Boolean) {
this.rotatesWithContent = rotatesWithContent
 }

 override fun setDisplayRotation(displayId: Int, rotation: Int): String =
sh("cmd", "window", "user-rotation", "-d", displayId.toString(), "lock", rotation.toString())

 /** 虚拟屏实际刷新率（Hz），读不到返回 0 */
 override fun displayRefreshRate(displayId: Int): Float = try {
  vd?.display?.refreshRate ?: 0f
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
vd?.surface = surface
 }

 @Synchronized
 override fun releaseDisplay() {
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
 val user = detectGameUser(pkg)
  if (user != "0") Log.i(TAG, "检测到游戏运行在 user=" + user + "（双开/分身），命令加 --user")
  if (forceStop) sh("am", "force-stop", "--user", user, pkg)
val resolved = sh(
 "cmd", "package", "resolve-activity", "--brief",
 "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", pkg
)
val component = resolved.lines().map { it.trim() }.lastOrNull { it.contains('/') && !it.contains(' ') }
 ?: return "找不到启动 Activity: $resolved"
    val args = mutableListOf("am", "start", "--user", user, "--display", displayId.toString(), "--activity-exclude-from-recents")
if (forceStop) args.add("--activity-clear-task")
args.addAll(listOf("-n", component))
 var out = sh(*args.toTypedArray())
  if (user != "0" && (out.contains("Error", true) || out.contains("Exception", true) || out.startsWith("ERR"))) {
   Log.w(TAG, "跨用户启动失败，回退 user=0: " + out)
   if (forceStop) sh("am", "force-stop", pkg)
   val args2 = mutableListOf("am", "start", "--display", displayId.toString(), "--activity-exclude-from-recents")
   if (forceStop) args2.add("--activity-clear-task")
   args2.addAll(listOf("-n", component))
   out = sh(*args2.toTypedArray())
  }
  return out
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

 /** 给应用执行少量系统命令（刷新率 / 插帧用）：只放行 settings 和 cmd display，且不允许拼接别的命令 */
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
