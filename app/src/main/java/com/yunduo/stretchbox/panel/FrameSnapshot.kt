package com.yunduo.stretchbox.panel

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.yunduo.stretchbox.util.AppLog
import kotlin.math.roundToInt

/**
 * 给玻璃当「背后的游戏画面」：用 PixelCopy 从游戏输出 Surface 抓一张小图（默认宽 256px）。
 * 小图放大本身就是一层天然毛玻璃，再叠上液态玻璃的折射和高光。
 * 抓不到（禁截屏/直通/全黑）就保持 null，面板回退成半透明底，不影响使用。
 */
class FrameSnapshot(
    private val source: () -> SurfaceView?,
    private val maxWidth: Int = 256,
) {
    var bitmap by mutableStateOf<ImageBitmap?>(null)
        private set

    private var failures = 0
    @Volatile private var busy = false
    private val main = Handler(Looper.getMainLooper())
    private val worker = lazy { HandlerThread("frame-snapshot").apply { start() } }
    private val handler by lazy { Handler(worker.value.looper) }
    private var generation = 0
    private var released = false

    fun capture() {
        if (busy || released) return
        val request = generation
        val sv = source() ?: return
        if (sv.width <= 0 || sv.height <= 0 || !sv.holder.surface.isValid) return
        val w = maxWidth
        val h = (w * sv.height / sv.width.toFloat()).roundToInt().coerceAtLeast(16)
        val bmp = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (_: Throwable) { return }
        busy = true
        try {
            PixelCopy.request(sv, bmp, { result ->
                val image = if (result == PixelCopy.SUCCESS && !isMostlyBlack(bmp)) bmp.asImageBitmap() else null
                main.post {
                    if (generation == request) {
                        busy = false
                        // 单次抓帧失败时保留旧图，避免面板背景在深色底与游戏之间跳变。
                        if (image != null) {
                            bitmap = image
                            failures = 0
                        } else if (failures++ == 0) AppLog.w("Panel", "快照不可用 result=$result")
                    }
                }
            }, handler)
        } catch (t: Throwable) {
            busy = false
            if (failures++ == 0) AppLog.w("Panel", "快照异常：$t")
        }
    }

    fun clear() {
        generation++
        busy = false
        bitmap = null
    }

    fun release() {
        released = true
        clear()
        if (worker.isInitialized()) worker.value.quitSafely()
    }

    private fun isMostlyBlack(b: Bitmap): Boolean {
        var sum = 0L
        var n = 0
        val stepX = (b.width / 8).coerceAtLeast(1)
        val stepY = (b.height / 6).coerceAtLeast(1)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val c = b.getPixel(x, y)
                sum += ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
                n++
                x += stepX
            }
            y += stepY
        }
        return n > 0 && sum / (n * 3) < 3
    }
}
