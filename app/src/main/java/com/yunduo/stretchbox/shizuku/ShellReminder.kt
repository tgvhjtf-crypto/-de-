package com.yunduo.stretchbox.shizuku

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.yunduo.stretchbox.MainActivity
import com.yunduo.stretchbox.i18n.AppLanguage
import com.yunduo.stretchbox.util.AppLog

/** 每次失联只提醒一次。通知只打开选择框，不能从外部 Intent 直接启动服务。 */
internal object ShellReminder {
    const val ACTION = "com.yunduo.stretchbox.SHOW_SHELL_OPTIONS"
    const val ID = 7004
    private const val CHANNEL = "virtual_display_connection"
    private var offered = false
    private var inApp = false
    private var manager: NotificationManager? = null

    @Synchronized fun show(app: Context, direct: Boolean) {
        if (offered) return
        offered = true
        inApp = true
        try {
            val notifications = app.getSystemService(NotificationManager::class.java)
            if (!notifications.areNotificationsEnabled()) return
            notifications.createNotificationChannel(NotificationChannel(
                CHANNEL, AppLanguage.text("虚拟屏连接提醒"), NotificationManager.IMPORTANCE_DEFAULT
            ))
            if (notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
            val intent = Intent(app, MainActivity::class.java).setAction(ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(app, ID, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val message = AppLanguage.text(if (direct)
                "Shizuku 已授权，点此尝试用 Shell 直接启动虚拟屏服务。"
            else "Shizuku 已授权，点此重试或用内置 ADB 启动 Shell 服务。")
            val notice = Notification.Builder(app, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(AppLanguage.text("虚拟屏服务未绑定"))
                .setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(10 * 60_000L)
                .build()
            notifications.notify(ID, notice)
            manager = notifications
            inApp = false
        } catch (e: RuntimeException) {
            AppLog.w("Svc", "无法发送虚拟屏通知，改用应用内提示：${e.javaClass.simpleName}")
        }
    }

    @Synchronized fun takeInAppPrompt(): Boolean = inApp.also { inApp = false }

    @Synchronized fun clear() {
        runCatching { manager?.cancel(ID) }
        manager = null
        offered = false
        inApp = false
    }
}
