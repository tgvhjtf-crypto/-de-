package com.yunduo.stretchbox.data

import android.content.Context
import android.content.Intent

data class AppInfo(val pkg: String, val label: String)

object AppRepository {
 /** 列出所有带启动图标的应用（不含自己），按名称排序 */
 fun loadLaunchable(context: Context): List<AppInfo> {
val pm = context.packageManager
val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
return pm.queryIntentActivities(intent, 0)
 .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
 .filter { it.pkg != context.packageName }
 .distinctBy { it.pkg }
 .sortedBy { it.label.lowercase() }
 }
}
