package com.yunduo.stretchbox.adb

import com.yunduo.stretchbox.i18n.messageForUi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.yunduo.stretchbox.service.ShellLaunch
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog

/**
* 内置无线 ADB：配对 → 连接本机 adbd → 以 shell 身份启动 StretchService（AdbMain），
* 服务通过 BinderProvider 把 Binder 回传给应用。之后和 Shizuku / Root 模式用法完全一样。
* 所有方法都会阻塞，请在子线程调用。
*/
object AdbClient {
 const val ACTION_PAIR = "com.yunduo.stretchbox.ADB_PAIR"
 private const val CHANNEL = "adb_pair"
 private const val NOTIF_ID = 7003

 /** 打开开发者选项，并弹出可以输入配对码的通知 */
 fun startPairing(ctx: Context): Boolean {
  val allowed = try { ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled() } catch (_: Throwable) { true }
  if (!allowed) return false
  postPairNotification(
   ctx, "无线调试配对",
   "在系统的“无线调试”里点“使用配对码配对设备”，然后在这里输入 6 位配对码",
   withInput = true
  )
  try {
   ctx.startActivity(
    Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
     .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
   )
  } catch (_: Throwable) {}
  return allowed
 }

 fun postPairNotification(ctx: Context, title: String, text: String, withInput: Boolean) {
  val nm = ctx.getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(
   NotificationChannel(CHANNEL, com.yunduo.stretchbox.i18n.AppLanguage.text("无线调试配对"), NotificationManager.IMPORTANCE_HIGH)
  )
  val b = Notification.Builder(ctx, CHANNEL)
   .setSmallIcon(android.R.drawable.ic_menu_info_details)
   .setContentTitle(com.yunduo.stretchbox.i18n.AppLanguage.text(title))
   .setContentText(com.yunduo.stretchbox.i18n.AppLanguage.text(text))
   .setOnlyAlertOnce(true)
   .setTimeoutAfter(5 * 60 * 1000L)
  if (withInput) {
   val flags = PendingIntent.FLAG_UPDATE_CURRENT or
    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
   val pi = PendingIntent.getBroadcast(
    ctx, 1,
    Intent(ctx, PairingReceiver::class.java).setAction(ACTION_PAIR),
    flags
   )
   val ri = RemoteInput.Builder("code").setLabel(com.yunduo.stretchbox.i18n.AppLanguage.text("配对码")).build()
   @Suppress("DEPRECATION")
   val action = Notification.Action.Builder(android.R.drawable.ic_menu_edit, com.yunduo.stretchbox.i18n.AppLanguage.text("输入配对码"), pi)
    .addRemoteInput(ri)
    .build()
   b.addAction(action).setOngoing(true)
  } else {
   b.setAutoCancel(true)
  }
  nm.notify(NOTIF_ID, b.build())
 }

 /** 用配对码配对；成功返回 null，失败返回原因 */
 private val busy = java.util.concurrent.atomic.AtomicBoolean(false)

 fun pair(ctx: Context, rawCode: String, address: String = ""): String? {
  if (!busy.compareAndSet(false, true)) return "正在配对，请稍等"
  return try { doPair(ctx, rawCode, address) } finally { busy.set(false) }
 }

 private fun doPair(ctx: Context, rawCode: String, address: String): String? {
  val code = rawCode.trim()
  if (!code.matches(Regex("[0-9]{6}"))) return "配对码应该是 6 位数字"
  val endpoint = if (address.isNotBlank()) AdbEndpoint.parse(address)
   ?: return "配对地址格式应为 IP:端口，例如 192.168.1.2:37001"
  else AdbMdns.discoverLocal(ctx, AdbMdns.TYPE_PAIRING, 10_000)
   ?: return "发现配对服务失败。保持系统配对窗口打开，或填写窗口中的 IP 和配对端口。"
  return try {
   val ok = StretchAdbManager.get(ctx).pair(endpoint.host, endpoint.port, code)
   if (ok) null else "配对失败，请检查配对码是否过期、地址是否来自配对窗口。"
  } catch (t: Throwable) {
   AppLog.w("Adb", "配对异常：${t.javaClass.simpleName}")
   messageForUi("配对出错：%s", t.javaClass.simpleName)
  }
 }


 /** 连接并启动服务；成功返回 null，失败返回原因 */
 fun connectAndStart(ctx: Context, address: String = ""): String? {
  if (!busy.compareAndSet(false, true)) return "正在连接中，请稍等"
  try {
   return doConnectAndStart(ctx, address)
  } finally {
   busy.set(false)
  }
 }

 private fun doConnectAndStart(ctx: Context, address: String): String? {
  if (ServiceClient.adbAlive()) return null
  val endpoint = if (address.isNotBlank()) AdbEndpoint.parse(address)
   ?: return "连接地址格式应为 IP:端口"
  else AdbMdns.discoverLocal(ctx, AdbMdns.TYPE_CONNECT, 8_000)
   ?: return "发现连接服务失败。请开启无线调试和 Wi-Fi，或填写无线调试主页面的 IP 与连接端口。"
  val mgr = StretchAdbManager.get(ctx)
  // 每次都针对本次选定的连接端口。启动命令结束后不再持有 ADB 连接。
  try {
   if (mgr.isConnected) mgr.disconnect()
   if (!mgr.connect(endpoint.host, endpoint.port) || !mgr.isConnected) {
    AppLog.w("Adb", "无线调试连接没有就绪")
    return "连接未建立，请核对无线调试主页的连接端口"
   }
   if (ServiceClient.adbAlive()) return null
   return launchService(ctx, mgr)
  } catch (t: Throwable) {
   AppLog.e("Adb", "连接 adbd 失败", t)
   return if (t.javaClass.simpleName.contains("Pairing")) "还没有配对，请先点“开始配对”"
   else messageForUi("连接失败：") + (t.message ?: t.javaClass.simpleName)
  } finally {
   runCatching { mgr.disconnect() }
  }
 }

 private fun launchService(ctx: Context, mgr: StretchAdbManager): String? {
  if (ServiceClient.selectedMode != 0) return "已取消连接"
  val cmd = ShellLaunch.adbCommand(ctx)
  val out = StringBuffer()
  try {
   val stream = mgr.openStream("shell:$cmd")
   val reader = Thread {
    try { out.append(stream.openInputStream().bufferedReader().readText()) } catch (_: Throwable) {}
   }
   reader.isDaemon = true
   reader.start()
   try { reader.join(3000) } finally { runCatching { stream.close() } }
  } catch (t: Throwable) {
   AppLog.e("Adb", "启动服务命令失败", t)
   return messageForUi("启动服务失败：") + (t.message ?: t.javaClass.simpleName)
  }
  if (ServiceClient.adbAlive()) return null
  val result = out.toString().trim()
  AppLog.i("Adb", "Shell 启动结果：" + result.take(160).ifBlank { "等待 Binder 确认" })
  when (result) {
   "WRONG_UID" -> return "当前 ADB 未使用 Shell 身份"
   "APK_UNREADABLE" -> return "Shell 无法读取工具箱安装包"
   "SERVICE_EXITED" -> return "Shell 服务启动后立即退出，请查看日志"
  }
  val end = SystemClock.elapsedRealtime() + 15_000
  while (SystemClock.elapsedRealtime() < end && ServiceClient.selectedMode == 0) {
   if (ServiceClient.adbAlive()) return null
   Thread.sleep(300)
  }
  if (ServiceClient.selectedMode != 0) return "已取消连接"
  if (ServiceClient.adbAlive()) return null
  return "ADB 已连接，虚拟屏服务回传超时，请查看日志"
 }
}
