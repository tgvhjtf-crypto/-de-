package com.yunduo.stretchbox.floating

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/**
 * 三击音量键唤出/隐藏悬浮面板
 *
 * 原理：监听音量变化事件，在 800ms 内连续 3 次触发即切换面板。
 * 注：此方案基于音量变化回调，兼容所有 Android 版本，无需 Root。
 */
class VolumeKeyTrigger(
    private val context: Context,
    private val onTripleTap: () -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    // 上次音量值
    private var lastVolume = -1

    // 连击计数
    private var tapCount = 0

    // 上次触发时间
    private var lastTapTime = 0L

    // 连击窗口（毫秒）
    private val tapWindow = 800L

    // 监听轮询间隔
    private val pollInterval = 100L

    private var running = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            checkVolume()
            handler.postDelayed(this, pollInterval)
        }
    }

    fun start() {
        if (running) return
        running = true
        lastVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        handler.post(pollRunnable)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(pollRunnable)
    }

    fun destroy() {
        stop()
    }

    private fun checkVolume() {
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (cur == lastVolume) return
        lastVolume = cur

        val now = System.currentTimeMillis()
        if (now - lastTapTime > tapWindow) {
            // 超时，重新计数
            tapCount = 1
        } else {
            tapCount++
        }
        lastTapTime = now

        if (tapCount >= 3) {
            tapCount = 0
            // 三击触发！
            handler.post { onTripleTap() }
        }
    }
}