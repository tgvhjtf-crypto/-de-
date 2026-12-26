package com.yunduo.stretchbox.util

import android.app.ActivityManager
import android.content.Context

/** 仅用于可重建的界面资源。游戏分辨率、帧率、后台进程策略都不在这里改动。 */
internal object GameMemory {
    fun constrained(context: Context): Boolean {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return needsTrim(manager.isLowRamDevice, info.lowMemory, info.totalMem, info.availMem, info.threshold)
    }

    internal fun needsTrim(lowRam: Boolean, lowMemory: Boolean, total: Long, available: Long, threshold: Long): Boolean {
        // Android 上报可用物理总量通常小于标称内存，优先使用系统低内存信号。
        val smallDevice = total in 1L..(10L shl 30)
        return lowRam || lowMemory || smallDevice || (threshold > 0 && available < 2L * threshold)
    }
}
