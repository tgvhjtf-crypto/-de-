package com.yunduo.stretchbox.adb

import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import com.yunduo.stretchbox.service.AdbMain

/**
 * 服务进程（shell / root）→ 应用：把 Binder 通过本应用的 BinderProvider 定向回传。
 * Shizuku 模式不用它（Shizuku 自带 UserService 绑定）；内置 ADB（shell）和 Root 模式共用。
 * 不再向全局 ServiceManager 注册服务：避免第三方应用拿到特权 Binder，也避开 SELinux 拦截。
 */
object BinderSender {
 private const val TAG = "StretchSender"

 /** 守护线程轮询回传：仅当应用进程存活时才回传，应用退出后服务进程可安全回收 */
 fun sendLoop(pkg: String, binder: IBinder, root: Boolean) {
  Thread({
   var fails = 0
   while (true) {
    try {
     if (isAppRunning(pkg)) {
      if (sendBinder(pkg, binder, root)) {
       fails = 0
      } else {
       fails++
       if (fails % 10 == 1) Log.w(TAG, "回传 Binder 失败（第 $fails 次）")
      }
     }
    } catch (t: Throwable) {
     Log.w(TAG, "回传异常", t)
    }
    try { Thread.sleep(3000) } catch (_: InterruptedException) { return@Thread }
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

 private fun sendBinder(pkg: String, binder: IBinder, root: Boolean): Boolean {
  val authority = "$pkg.binder"
  val smGet = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
  val amBinder = smGet.invoke(null, "activity") as IBinder
  val iam = Class.forName("android.app.IActivityManager")
  val am = Class.forName("android.app.IActivityManager\$Stub")
   .getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)
  val token = Binder()
  val get = iam.methods.firstOrNull { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
   ?: return false
  val holder = get.invoke(am, authority, 0, token, if (root) "root" else "stretchbox") ?: return false
  try {
   val provider = holder.javaClass.getField("provider").get(holder) ?: return false
   return callProvider(provider, authority, binder, root)
  } finally {
   try {
    iam.methods.firstOrNull { it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2 }
     ?.invoke(am, authority, token)
   } catch (_: Throwable) {}
  }
 }

 /** IContentProvider.call 的签名随系统版本变化：31+ 用 AttributionSource，30 用 6 个参数 */
 private fun callProvider(provider: Any, authority: String, binder: IBinder, root: Boolean): Boolean {
  val extras = Bundle().apply {
   putBinder("binder", binder)
   putInt("version", AdbMain.ADB_SERVER_VERSION)
   putBoolean("root", root)
  }
  val ip = Class.forName("android.content.IContentProvider")
  for (m in ip.methods.filter { it.name == "call" }) {
   val p = m.parameterTypes
   try {
    if (p.size == 5 && p[0].name == "android.content.AttributionSource") {
     val b = Class.forName("android.content.AttributionSource\$Builder")
      .getConstructor(Int::class.javaPrimitiveType).newInstance(android.system.Os.getuid())
     b.javaClass.getMethod("setPackageName", String::class.java).invoke(b, "com.android.shell")
     val src = b.javaClass.getMethod("build").invoke(b)
     m.invoke(provider, src, authority, "sendBinder", null, extras)
     return true
    }
    if (p.size == 6 && p[0] == String::class.java) {
     m.invoke(provider, "com.android.shell", null, authority, "sendBinder", null, extras)
     return true
    }
   } catch (t: Throwable) {
    Log.w(TAG, "call(${p.size} 个参数) 失败：${t.cause ?: t}")
   }
  }
  return false
 }
}
