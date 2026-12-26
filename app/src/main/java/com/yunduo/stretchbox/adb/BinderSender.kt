package com.yunduo.stretchbox.adb

import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import com.yunduo.stretchbox.service.AdbMain
import com.yunduo.stretchbox.service.StretchService

/**
 * 服务进程（shell / root）→ 应用：把 Binder 通过本应用的 BinderProvider 定向回传。
 * 内置 ADB、Shizuku Shell 直连与 Root 共用。标准 Shizuku 绑定仍使用 UserService。
 * 不再向全局 ServiceManager 注册服务：避免第三方应用拿到特权 Binder，也避开 SELinux 拦截。
 */
object BinderSender {
 private const val TAG = "StretchSender"

 /** 只有已收到应用确认、仍在输出且对端存活时才省去进程查询和 Provider 回传。 */
 internal class Connection {
  private var client: IBinder? = null
  private var skipped = 0

  fun needsDelivery(attached: Boolean): Boolean {
   val current = client
   // 每分钟仍完整核对一次，兼容进程没死但已切换模式、丢失连接的情形。
   if (attached && current != null && skipped < 19 &&
       try { current.pingBinder() } catch (_: Exception) { false }) {
    skipped++
    return false
   }
   client = null
   skipped = 0
   return true
  }

  fun received(reply: Bundle?) {
   client = reply?.takeIf { it.getBoolean("ok") }?.getBinder("client")
  }
 }

 fun sendLoop(pkg: String, binder: StretchService, root: Boolean, user: Int = 0, attempt: String? = null) {
  Thread({
   val connection = Connection()
   val authority = "$pkg.binder"
   val extras = Bundle().apply {
    putBinder("binder", binder)
    putInt("version", AdbMain.ADB_SERVER_VERSION)
    putBoolean("root", root)
    if (attempt != null) putString("shellAttempt", attempt)
   }
   var fails = 0
   var delivered = false
   val started = android.os.SystemClock.elapsedRealtime()
   while (true) {
    try {
     // 新启动时应用正在等回传，部分 ROM 的 pidof 对 shell 不可见。
     val starting = !root && !delivered && android.os.SystemClock.elapsedRealtime() - started < 15_000L
     if (connection.needsDelivery(binder.hasOutput()) && (starting || isAppRunning(pkg))) {
      val reply = deliver(root, user, { sendExternal(authority, root, user, extras) }) {
       binder.shellResolver?.call(authority, "sendBinder", null, extras)
      }
      connection.received(reply)
      if (reply?.getBoolean("ok") == true) {
       if (!delivered && attempt != null) {
        val client = reply.getBinder("client")
        if (client == null) {
         binder.destroy()
         return@Thread
        }
        client.linkToDeath({ binder.destroy() }, 0)
       }
       delivered = true
       fails = 0
      } else {
       fails++
       if (attempt != null && reply != null) {
        binder.destroy()
        return@Thread
       }
       if (fails % 10 == 1) Log.w(TAG, "回传 Binder 失败（第 $fails 次）")
      }
     }
    } catch (t: Throwable) {
     fails++
     Log.w(TAG, "回传异常", t)
    }
    if (!root && !delivered && android.os.SystemClock.elapsedRealtime() - started >= 15_000L) {
     Log.w(TAG, "未收到工具箱确认，结束未连接的 Shell 服务")
     binder.destroy()
     return@Thread
    }
    try { Thread.sleep(if (!delivered && !root && fails < 4) 400L else 3000L) }
    catch (_: InterruptedException) { return@Thread }
   }
  }, "stretch-sender").apply { isDaemon = true }.start()
 }

 private fun isAppRunning(pkg: String): Boolean = try {
  val p = ProcessBuilder("pidof", pkg).redirectErrorStream(true).start()
  p.inputStream.readBytes()
  p.waitFor() == 0
 } catch (_: java.io.IOException) {
  true   // 没有 pidof 命令时，当作在运行
 }

 // 部分系统的外部 Provider 接口不可用。仅同用户、未收到回复时尝试标准 API。
 // 应用明确拒绝的请求不能再投递，其他用户也不能退回用户 0。
 internal fun deliver(root: Boolean, user: Int, external: () -> Bundle?, sameUser: () -> Bundle?): Bundle? {
  if (root || user != 0) return external()
  val response = try { external() } catch (e: Exception) {
   Log.w(TAG, "外部回传不可用，尝试 Shell ContentResolver：${e.cause ?: e}")
   null
  }
  return response ?: sameUser()
 }

 private fun sendExternal(authority: String, root: Boolean, user: Int, extras: Bundle): Bundle? {
  val smGet = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
  val amBinder = smGet.invoke(null, "activity") as IBinder
  val iam = Class.forName("android.app.IActivityManager")
  val am = Class.forName("android.app.IActivityManager\$Stub")
   .getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)
  val token = Binder()
  val get = iam.methods.firstOrNull { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
   ?: return null
  val holder = get.invoke(am, authority, user, token, if (root) "root" else "stretchbox") ?: return null
  try {
   val provider = holder.javaClass.getField("provider").get(holder) ?: return null
   return callProvider(provider, authority, extras)
  } finally {
   try {
    val release = iam.methods.firstOrNull {
     it.name == "removeContentProviderExternalAsUser" && it.parameterCount == 3
    }
    if (release != null) release.invoke(am, authority, token, user)
    else iam.methods.firstOrNull { it.name == "removeContentProviderExternal" && it.parameterCount == 2 }
     ?.invoke(am, authority, token)
   } catch (_: Throwable) {}
  }
 }

 /** IContentProvider.call 的签名随系统版本变化：31+ 用 AttributionSource，30 用 6 个参数 */
 private fun callProvider(provider: Any, authority: String, extras: Bundle): Bundle? {
  val ip = Class.forName("android.content.IContentProvider")
  for (m in ip.methods.filter { it.name == "call" }) {
   val p = m.parameterTypes
   try {
    if (p.size == 5 && p[0].name == "android.content.AttributionSource") {
     val b = Class.forName("android.content.AttributionSource\$Builder")
      .getConstructor(Int::class.javaPrimitiveType).newInstance(android.system.Os.getuid())
     b.javaClass.getMethod("setPackageName", String::class.java).invoke(b, "com.android.shell")
     val src = b.javaClass.getMethod("build").invoke(b)
     return m.invoke(provider, src, authority, "sendBinder", null, extras) as? Bundle
    }
    if (p.size == 6 && p[0] == String::class.java) {
     return m.invoke(provider, "com.android.shell", null, authority, "sendBinder", null, extras) as? Bundle
    }
   } catch (t: Throwable) {
    Log.w(TAG, "call(${p.size} 个参数) 失败：${t.cause ?: t}")
   }
  }
  return null
 }
}
