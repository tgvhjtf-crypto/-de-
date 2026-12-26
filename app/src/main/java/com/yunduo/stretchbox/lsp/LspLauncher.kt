package com.yunduo.stretchbox.lsp

import com.yunduo.stretchbox.i18n.messageForUi
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog
import com.yunduo.stretchbox.util.RootShell
import kotlin.concurrent.thread

/** LSP 启动：直接启动游戏（主屏），画面由 LSPosed 里的模块改。不经过虚拟屏。 */
object LspLauncher {
 private val main = Handler(Looper.getMainLooper())
 private val NAME_RE = Regex("^[A-Za-z0-9_.]+$")

 /** 检测游戏运行在哪个 Android 用户下（双开/分身为 999 等），默认 0 */
/** 检测游戏运行在哪个 Android 用户下（双开/分身为 999 等），默认 0 */
 private fun detectGameUser(pkg: String): String {
  return try {
   if (ServiceClient.service == null && !ServiceClient.rootAllowed) return "0"
   val pidOut = ServiceClient.service?.exec("pidof " + pkg)?.takeIf { !it.startsWith("ERR") }
    ?: if (ServiceClient.rootAllowed) RootShell.run("pidof " + pkg, 1500).second else return "0"
   val pids = pidOut.trim().split(" ").filter { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
   for (pid in pids) {
    val status = ServiceClient.service?.exec("cat /proc/" + pid + "/status")?.takeIf { !it.startsWith("ERR") }
     ?: if (ServiceClient.rootAllowed) RootShell.run("cat /proc/" + pid + "/status", 1500).second else continue
    val uidLine = status.lineSequence().firstOrNull { it.startsWith("Uid:") } ?: continue
    val uid = uidLine.trim().substring(4).trim().takeWhile { ch -> ch.isDigit() }.toLongOrNull() ?: continue
    val user = (uid / 100000).toInt()
    if (user != 0) return user.toString()
   }
   "0"
  } catch (_: Throwable) { "0" }
 }

 fun launch(ctx: Context, s: Settings, pkg: String, toast: (String) -> Unit) {
  if (!NAME_RE.matches(pkg)) {
   toast("游戏包名不合法")
   return
  }
  val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
  if (intent == null) {
   toast("找不到这款游戏的启动入口")
   return
  }
  intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
  val force = s.forceStop
  AppLog.i("LSP", "LSP 启动 pkg=$pkg 比例=${s.ratioValue()} 先结束进程=$force 模块已激活=${LspStatus.isActive()} 配置可共享=${LspConfig.shared}")
  thread {
   val user = detectGameUser(pkg)
   if (user != "0") AppLog.i("LSP", "检测到游戏运行在 user=$user（双开/分身），使用 --user $user")
   val stopped = if (force) forceStop(pkg, user) else false
   if (stopped) Thread.sleep(500)
   val launched = user != "0" && startAsUser(intent, user, force)
   main.post {
    try {
     if (!launched) ctx.startActivity(intent)
     AppLog.i("LSP", "启动请求已发送，游戏进程内的画面状态见 LSPosed 模块日志")
     if (!stopped) toast("已启动。游戏如果原来就在后台运行，请先手动结束它再启动，否则模块不会生效")
    } catch (t: Throwable) {
     AppLog.e("LSP", "启动游戏失败", t)
     toast(messageForUi("启动失败：") + (t.message ?: t.javaClass.simpleName))
    }
   }
  }
 }

 /** 用 am start --user 启动到指定用户（双开/分身）；返回 false 表示失败，调用方回退到 startActivity */
 private fun startAsUser(intent: Intent, user: String, force: Boolean): Boolean {
  val comp = intent.component?.flattenToString() ?: return false
  val clear = if (force) " --activity-clear-task" else ""
  val cmd = "am start --user $user --activity-exclude-from-recents$clear -n $comp"
  ServiceClient.service?.let { svc ->
   try {
    val r = svc.exec(cmd)
    AppLog.i("LSP", "am start（服务 user=$user）→ " + r.ifBlank { "OK" })
    if (!r.startsWith("ERR")) return true
   } catch (t: Throwable) {
    AppLog.w("LSP", "服务启动失败：$t")
   }
  }
  if (ServiceClient.rootAllowed) {
   val (c, o) = RootShell.run(cmd)
   AppLog.i("LSP", "am start（su user=$user）exit=$c " + o.ifBlank { "OK" })
   return c == 0
  }
  return false
 }

 /** 优先用已连接的 Shizuku / 内置 ADB 服务，其次是已同意免责声明的 Root；都没有返回 false */
 private fun forceStop(pkg: String, user: String): Boolean {
  ServiceClient.service?.let { svc ->
   try {
    val r = svc.exec("am force-stop --user $user $pkg")
    AppLog.i("LSP", "结束游戏（服务 user=$user）→ " + r.ifBlank { "OK" })
    if (!r.startsWith("ERR")) return true
   } catch (t: Throwable) {
    AppLog.w("LSP", "服务结束游戏失败：$t")
   }
  }
  if (ServiceClient.rootAllowed) {
   val (c, o) = RootShell.run("am force-stop --user $user $pkg")
   AppLog.i("LSP", "结束游戏（su user=$user）exit=$c " + o.ifBlank { "OK" })
   return c == 0
  }
  return false
 }
}
