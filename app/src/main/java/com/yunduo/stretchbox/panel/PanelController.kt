package com.yunduo.stretchbox.panel

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.yunduo.stretchbox.data.Settings

/** 面板的窗口大小（dp）：面板本体 + 四周留白（给陀螺仪旋转留空间）。 */
object PanelDims {
    const val WIDTH_DP = 340f
    const val HEIGHT_DP = 470f
    const val PAD_DP = 28f
}

/**
 * 面板状态：显示/隐藏、当前标签页，以及拖动/定位与设置同步。
 * 容器 Activity 持有它，三击音量键时调用 [toggle]。
 */
class PanelController(
    private val ctx: Context,
    val settings: Settings,
    val hub: MetricsHub,
    val tilt: GyroTilt,
    val snap: FrameSnapshot,
    val directMode: Boolean,
    private val window: PanelWindow,
) {
    var chooseBackgroundHook: (() -> Unit)? = null

    fun chooseBackground() {
        chooseBackgroundHook?.invoke()
    }

    var visible by mutableStateOf(false)
        private set
    var tab by mutableIntStateOf(0)

    private val density = ctx.resources.displayMetrics.density
    private val screenW = ctx.resources.displayMetrics.widthPixels
    private val screenH = ctx.resources.displayMetrics.heightPixels

    private var wPx = 0
    private var hPx = 0
    private var curX = 0
    private var curY = 0
    private var view: ComposeView? = null

    /** Activity 创建好 ComposeView 后调用一次，绑定内容。 */
    fun bind(view: ComposeView) {
        this.view = view
        view.setContent { PanelBox(this) }
    }

    fun toggle() {
        if (visible) hide() else show()
    }

    fun show() {
        if (visible) return
        if (!settings.panelEnabled) return
        val v = view ?: return
        syncTilt()
        if (settings.liquidGlass) snap.capture()

        wPx = (((PanelDims.WIDTH_DP + PanelDims.PAD_DP * 2) * settings.panelScale) * density).toInt().coerceAtLeast(120)
        hPx = (((PanelDims.HEIGHT_DP + PanelDims.PAD_DP * 2) * settings.panelScale) * density).toInt().coerceAtLeast(160)
        curX = ((screenW - wPx) * settings.panelX).toInt()
        curY = ((screenH - hPx) * settings.panelY).toInt()
        window.setPosition(curX, curY)
        if (!window.isAttached) window.attach(v, wPx, hPx)
        visible = true
    }

    fun hide() {
        visible = false
        window.detach()
    }

    /** 拖动中：把指针位移（像素）加到窗口位置。 */
    fun moveBy(dxPx: Float, dyPx: Float) {
        curX = (curX + dxPx.toInt()).coerceIn(-wPx / 2, screenW - wPx / 2)
        curY = (curY + dyPx.toInt()).coerceIn(-hPx / 2, screenH - hPx / 2)
        window.setPosition(curX, curY)
    }

    /** 拖动结束：把位置按比例保存。 */
    fun commitDrag() {
        settings.panelX = (curX.toFloat() / (screenW - wPx).coerceAtLeast(1)).coerceIn(0f, 1f)
        settings.panelY = (curY.toFloat() / (screenH - hPx).coerceAtLeast(1)).coerceIn(0f, 1f)
        settings.savePanel()
    }

    fun syncTilt() {
        tilt.strength = settings.panelTiltStrength
        tilt.invertX = settings.panelTiltInvX
        tilt.invertY = settings.panelTiltInvY
        tilt.autoCenter = settings.panelAutoCenter
    }

    fun release() {
        tilt.stop()
        hub.stop()
        snap.release()
        window.detach()
    }
}
