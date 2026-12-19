package com.yunduo.stretchbox.panel

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.yunduo.stretchbox.data.Settings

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
    private var window: PanelWindow,
) {
    var chooseBackgroundHook: (() -> Unit)? = null

    fun chooseBackground() {
        chooseBackgroundHook?.invoke()
    }

    var visible by mutableStateOf(false)
        private set
    var tab by mutableIntStateOf(0)

    private lateinit var root: FrameLayout
    private lateinit var handle: ComposeView
    private lateinit var view: ComposeView
    private var width = 0
    private var height = 0
    private var x by mutableIntStateOf(0)
    private var y by mutableIntStateOf(0)

    fun backgroundSize() = androidx.compose.ui.unit.IntSize(root.width, root.height)
    fun backgroundOffset(inset: Int) = androidx.compose.ui.unit.IntOffset(-x - inset, -y - inset)

    fun bind(view: ComposeView, root: FrameLayout) {
        this.view = view
        this.root = root
        view.setContent { PanelBox(this) }
        val density = root.resources.displayMetrics.density
        handle = ComposeView(ctx).apply {
            setContent {
                Box(
                    Modifier.fillMaxSize().semantics { contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("打开云朵面板") }
                        .clickable { show() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(6.dp, 42.dp).background(Color(0xB4102439), RoundedCornerShape(50)))
                    Box(Modifier.size(3.dp, 32.dp).background(Color(0xDD8EF5EC), RoundedCornerShape(50)))
                }
            }
        }
        root.addView(handle, FrameLayout.LayoutParams(
            (26 * density).roundToInt(), (60 * density).roundToInt(), Gravity.END or Gravity.CENTER_VERTICAL,
        ))
        updateHandle()
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldL, oldT, oldR, oldB ->
            if (visible && (right - left != oldR - oldL || bottom - top != oldB - oldT)) resize()
        }
    }

    fun updateHandle() {
        handle.visibility = if (!visible && settings.panelEnabled && settings.panelHandle) View.VISIBLE else View.GONE
    }

    fun toggle() {
        if (visible) hide() else show()
    }

    fun show() {
        if (visible || !settings.panelEnabled || root.width == 0 || root.height == 0) return
        syncTilt()
        resize()
        try {
            window.attach(view, width, height)
        } catch (error: RuntimeException) {
            if (window !is OverlayPanelWindow) throw error
            // 权限可能在启动后被撤销。
            window = ContainerPanelWindow(root)
            window.setPosition(x, y)
            window.attach(view, width, height)
        }
        visible = true
        updateHandle()
        hub.detailed = settings.panelDetails
        hub.start()
    }

    fun resize() {
        if (root.width <= 0 || root.height <= 0) return
        val density = root.resources.displayMetrics.density
        val scale = settings.panelScale.coerceIn(0.7f, 1.25f)
        val w = (minOf(640f * density, root.width * 0.80f) * scale).roundToInt()
        val h = (minOf(438f * density, root.height * 0.88f) * scale).roundToInt()
        width = w.coerceIn(minOf(root.width, (324 * density).roundToInt()), root.width)
        height = h.coerceIn(minOf(root.height, (240 * density).roundToInt()), root.height)
        x = ((root.width - width) * settings.panelX.coerceIn(0f, 1f)).roundToInt()
        y = ((root.height - height) * settings.panelY.coerceIn(0f, 1f)).roundToInt()
        if (window.isAttached) window.resize(width, height)
        window.setPosition(x, y)
    }

    fun hide() {
        if (!visible) return
        visible = false
        window.detach()
        hub.stop()
        tilt.stop()
        snap.clear()
        updateHandle()
    }

    fun moveBy(dxPx: Float, dyPx: Float) {
        x = (x + dxPx.roundToInt()).coerceIn(0, (root.width - width).coerceAtLeast(0))
        y = (y + dyPx.roundToInt()).coerceIn(0, (root.height - height).coerceAtLeast(0))
        window.setPosition(x, y)
    }

    fun commitDrag() {
        if (root.width > width) settings.panelX = x.toFloat() / (root.width - width)
        if (root.height > height) settings.panelY = y.toFloat() / (root.height - height)
        settings.savePanel()
    }

    fun syncTilt() {
        tilt.damping = settings.panelDamping
        tilt.strength = settings.panelTiltStrength
        tilt.invertX = settings.panelTiltInvX
        tilt.invertY = settings.panelTiltInvY
        tilt.autoCenter = settings.panelAutoCenter
    }

    fun release() {
        hide()
        snap.release()
    }
}
