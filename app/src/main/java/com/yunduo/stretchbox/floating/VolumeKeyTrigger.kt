package com.yunduo.stretchbox.floating

import android.content.Context
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper

/**
 * 实时拦截音量键的三击操作
 * 使用 MediaSession 可以完美截获音量键操作，即使用户音量已经最大/最小
 */
class VolumeKeyTrigger(
    private val context: Context,
    private val onTripleTap: () -> Unit
) {
    private var mediaSession: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private var tapCount = 0
    private var lastTapTime = 0L
    private val tapWindow = 1200L // 放宽三击时间窗口到1.2秒

    fun start() {
        if (mediaSession != null) return
        try {
            mediaSession = MediaSession(context, "StretchBoxVolumeTrigger").apply {
                val playbackState = PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                    .build()
                setPlaybackState(playbackState)
                setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                    override fun onAdjustVolume(direction: Int) {
                        handleTap()
                    }
                })
                isActive = true
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun handleTap() {
        val now = System.currentTimeMillis()
        if (now - lastTapTime > tapWindow) {
            tapCount = 1
        } else {
            tapCount++
        }
        lastTapTime = now

        if (tapCount >= 3) {
            tapCount = 0
            handler.post { onTripleTap() }
        }
    }

    fun stop() {
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (e: Exception) {}
        mediaSession = null
    }

    fun destroy() {
        stop()
    }
}
