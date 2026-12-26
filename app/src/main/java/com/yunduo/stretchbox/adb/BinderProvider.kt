package com.yunduo.stretchbox.adb

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog

/**
* 接收 shell 进程（AdbMain）回传的 Binder。
* shell 进程不能向 ServiceManager 注册服务，所以像 Shizuku 一样通过 ContentProvider.call 交给应用。
* 只接受 shell(2000) 或 root(0) 的调用。
*/
class BinderProvider : ContentProvider() {
 // 无业务接口，仅供已接受的服务确认本应用进程是否还在。
 private val lifetime = Binder()

 override fun onCreate(): Boolean = true

 override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
  if (method != "sendBinder") return null
  val uid = Binder.getCallingUid()
  if (uid != 2000 && uid != 0) {
   AppLog.w("Adb", "拒绝来自 uid=$uid 的 Binder")
   return null
  }
  val binder = extras?.getBinder("binder") ?: return null
  val version = extras.getInt("version", -1)
  val root = uid == 0
  if (extras.getBoolean("root", false) != root) return null
  val ok = ServiceClient.onServiceBinder(binder, version, root, extras.getString("shellAttempt"))
  return Bundle().apply {
   putBoolean("ok", ok)
   if (ok) putBinder("client", lifetime)
  }
 }

 override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
 override fun getType(uri: Uri): String? = null
 override fun insert(uri: Uri, values: ContentValues?): Uri? = null
 override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
 override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}
