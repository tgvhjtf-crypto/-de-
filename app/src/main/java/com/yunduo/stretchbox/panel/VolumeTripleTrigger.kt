package com.yunduo.stretchbox.panel

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent

/**
 * 三击音量键唤出面板。前两下照常调音量，第三下触发并把音量还原到按下之前。
 * 返回 true 表示已处理。
 */
class VolumeTripleTrigger(
    context: Context,
    private val onTriple: () -> Unit,
) {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private var count = 0
    private var lastAt = 0L
    private var baseVolume = 0

    fun onKey(ev: KeyEvent): Boolean {
        val code = ev.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (ev.action == KeyEvent.ACTION_UP) return true
        val dir = if (code == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER

        if (ev.repeatCount > 0) {
            audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
            count = 0
            return true
        }

        val now = ev.eventTime
        if (count > 0 && now - lastAt > GAP_MS) count = 0
        if (count == 0) baseVolume = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        count++
        lastAt = now

        if (count >= 3) {
            count = 0
            try { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, baseVolume, 0) } catch (_: Throwable) {}
            onTriple()
        } else {
            audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        }
        return true
    }

    private companion object {
        const val GAP_MS = 500L
    }
}
