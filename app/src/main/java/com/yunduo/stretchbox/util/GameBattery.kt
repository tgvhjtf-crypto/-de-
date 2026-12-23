package com.yunduo.stretchbox.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** 容器可见时共用系统电池广播。主线程管理订阅，各采样线程只读同一份快照。 */
class GameBattery : BroadcastReceiver() {
    data class Reading(val temperature: Float, val volts: Double)

    private val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private val empty = Reading(0f, 0.0)
    private var registered = false
    @Volatile private var latest = empty
    @Volatile private var fallback: Context? = null

    private fun read(intent: Intent?): Reading {
        if (intent == null) return empty
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val mv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        return Reading(temp, if (mv > 100) mv / 1000.0 else mv.toDouble())
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (registered && intent.action == Intent.ACTION_BATTERY_CHANGED) latest = read(intent)
    }

    fun start(context: Context) {
        if (registered) return
        try {
            // 只接收受系统保护的 ACTION_BATTERY_CHANGED，返回值包含当前读数。
            latest = read(context.registerReceiver(this, filter))
            registered = true
            fallback = null
        } catch (e: RuntimeException) {
            // 少数系统限制动态注册，沿用原来的后台查询，避免丢失温度提醒。
            fallback = context.applicationContext
            AppLog.w("Stats", "电池广播注册失败，改用后台查询：${e.javaClass.simpleName}")
        }
    }

    fun current(): Reading {
        val context = fallback ?: return latest
        return read(context.registerReceiver(null, filter))
    }

    fun stop(context: Context) {
        fallback = null
        latest = empty
        if (!registered) return
        registered = false
        context.unregisterReceiver(this)
    }
}
