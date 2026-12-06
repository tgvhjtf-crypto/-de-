package com.yunduo.stretchbox.service

import android.os.IBinder
import android.os.Looper
import android.util.Log
import kotlin.system.exitProcess

/**
 * root 启动入口：通过 `su -c "app_process ... RootMain <包名>"` 以 root uid 运行。
 *
 * 与 Shizuku 模式的区别：不依赖 Shizuku 服务，直接实例化 [StretchService]，
 * 并把 Binder 通过本应用的 BinderProvider 定向回传（不再注册全局 ServiceManager，
 * 避免第三方应用拿到 root Binder，也避开 SELinux 对自定义系统服务的拦截）。
 *
 * 使用方式（在 App 侧由 ServiceClient.startRootService() 构造）：
 *   su -c "CLASSPATH=/data/app/.../base.apk app_process / com.yunduo.stretchbox.service.RootMain <包名>"
 */
object RootMain {
 /** 旧版曾把服务注册到 ServiceManager 用的名字；现在仅保留兼容引用 */
 const val SERVICE_NAME = "stretchbox"
 private const val TAG = "StretchRoot"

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
   com.yunduo.stretchbox.adb.BinderSender.sendLoop(pkg, binder, true)
   Log.i(TAG, "root service started, pid=${android.os.Process.myPid()}")
   Looper.loop()
  } catch (t: Throwable) {
   Log.e(TAG, "root 启动失败", t)
   exitProcess(1)
  }
 }
}
