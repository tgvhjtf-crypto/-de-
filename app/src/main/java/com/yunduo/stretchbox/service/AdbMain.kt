package com.yunduo.stretchbox.service

import android.os.Looper
import android.util.Log
import com.yunduo.stretchbox.adb.BinderSender
import kotlin.system.exitProcess

/**
* 内置 ADB 与已授权的 Shizuku Shell 直连共用入口。参数依次为包名、Android 用户和可选的直连请求标识。
* 它创建 [StretchService]，并和 Root 入口共用回传及断线重连逻辑。
*/
object AdbMain {
 /** v5 增加触摸回执，v6 增加可选的片头倍速。 */
 const val ADB_SERVER_VERSION = 6
 private const val TAG = "StretchAdb"

 @JvmStatic
 fun main(args: Array<String>) {
  val pkg = args.firstOrNull()
  val user = args.getOrNull(1)?.toIntOrNull() ?: 0
  val attempt = args.getOrNull(2)
  if (pkg != "com.yunduo.stretchbox" || user < 0 || android.os.Process.myUid() != 2000) {
   Log.e(TAG, "启动参数或 Shell 身份无效")
   exitProcess(1)
  }
  try {
   Looper.prepareMainLooper()
   BinderSender.sendLoop(pkg, StretchService(), root = false, user = user, attempt = attempt)
   Log.i(TAG, "adb service started, pid=${android.os.Process.myPid()}")
   Looper.loop()
  } catch (t: Throwable) {
   Log.e(TAG, "启动失败", t)
   exitProcess(1)
  }
 }
}
