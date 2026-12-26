package com.yunduo.stretchbox.adb

import com.yunduo.stretchbox.i18n.messageForUi
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yunduo.stretchbox.util.AppLog
import kotlin.concurrent.thread

/** 通知栏里输入配对码后收到，完成配对并更新通知 */
class PairingReceiver : BroadcastReceiver() {
 override fun onReceive(context: Context, intent: Intent) {
  com.yunduo.stretchbox.i18n.AppLanguage.initialize(context)
  val code = RemoteInput.getResultsFromIntent(intent)
   ?.getCharSequence("code")?.toString()?.trim().orEmpty()
  if (code.isEmpty()) return
  val pending = goAsync()
  thread {
   try {
    val err = try {
     AdbClient.pair(context, code)
    } catch (t: Throwable) {
     AppLog.e("Adb", "配对异常", t)
     messageForUi("配对出错：%s", t.javaClass.simpleName)
    }
    AdbClient.postPairNotification(
     context,
     if (err == null) "配对成功" else "配对失败",
     err ?: "回到应用，在“设置 → 内置 ADB 配对与连接”里点“连接并启动服务”",
     withInput = err != null
    )
   } finally {
    pending.finish()
   }
  }
 }
}
