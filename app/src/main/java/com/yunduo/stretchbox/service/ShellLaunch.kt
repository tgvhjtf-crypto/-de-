package com.yunduo.stretchbox.service

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** 仅启动本应用的虚拟屏服务，使用安装本应用的 Android 用户接收回传。 */
internal object ShellLaunch {
    fun userId(context: Context) = context.applicationInfo.uid / 100_000

    fun adbCommand(context: Context): String {
        val apk = context.applicationInfo.sourceDir
        require(!apk.contains('\'') && !apk.contains('\n'))
        return """
            if [ "$(id -u)" != 2000 ]; then echo WRONG_UID; exit 1; fi
            if [ ! -r '$apk' ]; then echo APK_UNREADABLE; exit 1; fi
            export CLASSPATH='$apk'
            nohup /system/bin/app_process /system/bin --nice-name=stretchbox_adb ${AdbMain::class.java.name} ${context.packageName} ${userId(context)} </dev/null >/dev/null 2>&1 &
            pid=$!
            sleep 0.2
            if kill -0 "${'$'}pid" 2>/dev/null; then echo SERVICE_STARTED; else echo SERVICE_EXITED; fi
        """.trimIndent()
    }

    fun startAuthorized(context: Context, attempt: String): Process {
        check(Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
        check(Shizuku.getUid() == 2000) { "Shizuku 必须以 Shell 身份运行" }
        // 仅兼容提供旧版进程接口的服务端。参数独立传递，不接受外部命令。
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        ).apply { isAccessible = true }
        val args = arrayOf(
            "/system/bin/env", "CLASSPATH=${context.applicationInfo.sourceDir}",
            "/system/bin/app_process", "/system/bin", "--nice-name=stretchbox_shell",
            AdbMain::class.java.name, context.packageName, userId(context).toString(), attempt,
        )
        return method.invoke(null, args, null, null) as Process
    }
}
