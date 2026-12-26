package com.yunduo.stretchbox.service

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import kotlin.concurrent.thread

/** Opt-in, once per cold launch. No capture, notification access or game clock changes. */
internal class IntroSpeed(private val pkg: String, private val started: Long) {
    companion object {
        const val PENDING = 0
        const val REQUESTED = 1
        const val UNSUPPORTED = -1
        const val DENIED = -2

        fun eligible(game: String, owner: String, elapsed: Long, playing: Boolean,
                     adjustable: Boolean, speed: Float, position: Long, duration: Long): Boolean =
            game.isNotBlank() && game == owner && elapsed in 0L..8000L &&
                playing && adjustable && speed == 1f && duration in 500L..24000L &&
                position in 0L..2500L && position < duration
    }

    @Volatile private var done = false
    @Volatile private var active: MediaController? = null

    @Synchronized fun request(manager: MediaSessionManager): Int {
        val elapsed = SystemClock.elapsedRealtime() - started
        if (done || elapsed !in 0L..8000L) return UNSUPPORTED
        val controller = manager.getActiveSessions(null).singleOrNull { it.packageName == pkg }
            ?: return PENDING
        val state = controller.playbackState ?: return PENDING
        val meta = controller.metadata ?: return PENDING
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION)
        if (!eligible(pkg, controller.packageName, elapsed, state.state == PlaybackState.STATE_PLAYING,
                state.actions and PlaybackState.ACTION_SET_PLAYBACK_SPEED != 0L,
                state.playbackSpeed, state.position, duration)) return PENDING

        val clip = meta.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
        val deadline = SystemClock.elapsedRealtime() + (duration - state.position) / 3 + 200
        done = true
        controller.transportControls.setPlaybackSpeed(3f)
        active = controller
        thread(name = "intro-restore", isDaemon = true) {
            try {
                while (active === controller && SystemClock.elapsedRealtime() < deadline) {
                    Thread.sleep(150)
                    val now = controller.playbackState ?: break
                    if (now.state != PlaybackState.STATE_PLAYING || (now.playbackSpeed != 1f && now.playbackSpeed != 3f)) break
                    val current = controller.metadata ?: break
                    if (current.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) != clip ||
                        current.getLong(MediaMetadata.METADATA_KEY_DURATION) != duration) break
                }
            } catch (e: Exception) {
                Log.w("IntroSpeed", "片头会话已结束", e)
            } finally { close() }
        }
        return REQUESTED
    }

    @Synchronized fun close() {
        done = true
        val c = active ?: return
        active = null
        try {
            // Respect manual changes. Never send a command to another session.
            if (c.playbackState?.playbackSpeed == 3f) c.transportControls.setPlaybackSpeed(1f)
        } catch (e: Exception) { Log.w("IntroSpeed", "片头会话已关闭", e) }
    }
}
