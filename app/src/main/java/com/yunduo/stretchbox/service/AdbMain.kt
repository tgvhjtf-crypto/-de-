package com.yunduo.stretchbox.service

import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.util.Log
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
* 内置无线 ADB 模式的服务入口：通过 `adb shell` 以 shell 身份运行
*   CLASSPATH=<apk> app_process /system/bin com.yunduo.stretchbox.service.AdbMain <包名>
* 它创建 [StretchService]，并每 3 秒（仅当应用在运行时）把 Binder 通过应用的 BinderProvider 回传。
*/
object AdbMain {
 /** 服务端代码版本；应用发现不一致会让旧服务退出，要求重新连接 */
 const val ADB_SERVER_VERSION = 4
 private const val TAG = "StretchAdb"

 @JvmStatic
 fun main(args: Array<String>) {
  val pkg = args.firstOrNull()
  if (pkg == null) {
   Log.e(TAG, "缺少包名参数")
   exitProcess(1)
  }
  try {
   Looper.prepareMainLooper()
   val service = StretchService()
   val binder: IBinder = service
   thread(name = "stretch-sender", isDaemon = true) { sendLoop(pkg, binder) }
   Log.i(TAG, "adb service started, pid=${android.os.Process.myPid()}")
   Looper.loop()
  } catch (t: Throwable) {
   Log.e(TAG, "启动失败", t)
   exitProcess(1)
  }
 }

 private fun sendLoop(pkg: String, binder: IBinder) {
  var fails = 0
  while (true) {
   try {
    if (isAppRunning(pkg)) {
     if (sendBinder(pkg, binder)) {
      fails = 0
     } else {
      fails++
      if (fails % 10 == 1) Log.w(TAG, "回传 Binder 失败（第 $fails 次）")
     }
    }
   } catch (t: Throwable) {
    Log.e(TAG, "回传异常", t)
   }
   try { Thread.sleep(3000) } catch (_: InterruptedException) { return }
  }
 }

 private fun isAppRunning(pkg: String): Boolean = try {
  val p = ProcessBuilder("pidof", pkg).redirectErrorStream(true).start()
  p.inputStream.readBytes()
  p.waitFor() == 0
 } catch (_: java.io.IOException) {
  true   // 没有 pidof 命令时，当作在运行
 }

 private fun sendBinder(pkg: String, binder: IBinder): Boolean {
  val authority = "$pkg.binder"
  val smGet = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
  val amBinder = smGet.invoke(null, "activity") as IBinder
  val iam = Class.forName("android.app.IActivityManager")
  val am = Class.forName("android.app.IActivityManager\$Stub")
   .getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)
  val token = Binder()
  val get = iam.methods.firstOrNull { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
   ?: return false
  val holder = get.invoke(am, authority, 0, token, "stretchbox") ?: return false
  try {
   val provider = holder.javaClass.getField("provider").get(holder) ?: return false
   return callProvider(provider, authority, binder)
  } finally {
   try {
    iam.methods.firstOrNull { it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2 }
     ?.invoke(am, authority, token)
   } catch (_: Throwable) {}
  }
 }

 /** IContentProvider.call 的签名随系统版本变化：31+ 用 AttributionSource，30 用 6 个参数 */
 private fun callProvider(provider: Any, authority: String, binder: IBinder): Boolean {
  val extras = Bundle().apply {
   putBinder("binder", binder)
   putInt("version", ADB_SERVER_VERSION)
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
