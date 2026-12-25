package com.yunduo.stretchbox.service

import android.os.Looper
import android.util.Log
import com.yunduo.stretchbox.adb.BinderSender
import kotlin.system.exitProcess

/**
* 内置无线 ADB 模式的服务入口：通过 `adb shell` 以 shell 身份运行
*   CLASSPATH=<apk> app_process /system/bin com.yunduo.stretchbox.service.AdbMain <包名>
* 它创建 [StretchService]，并和 Root 入口共用回传及断线重连逻辑。
*/
object AdbMain {
 /** 服务端代码版本；v5 增加触摸提交回执，v4 由客户端兼容 */
 const val ADB_SERVER_VERSION = 6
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
   BinderSender.sendLoop(pkg, StretchService(), root = false)
   Log.i(TAG, "adb service started, pid=${android.os.Process.myPid()}")
   Looper.loop()
  } catch (t: Throwable) {
   Log.e(TAG, "启动失败", t)
   exitProcess(1)
  }
 }
}
