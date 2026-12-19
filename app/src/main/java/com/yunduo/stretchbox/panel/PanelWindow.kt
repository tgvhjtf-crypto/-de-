package com.yunduo.stretchbox.panel

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/** 面板的两种承载方式共用的窗口接口：B（系统悬浮窗）与 A（容器内悬浮层）。 */
interface PanelWindow {
    val isAttached: Boolean
    fun attach(view: View, widthPx: Int, heightPx: Int)
    fun setPosition(x: Int, y: Int)
    fun resize(width: Int, height: Int)
    fun detach()
}

/** B（默认）：TYPE_APPLICATION_OVERLAY 系统悬浮窗，可盖在游戏和其他 App 上。 */
class OverlayPanelWindow(private val ctx: Context) : PanelWindow {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    private var x = 0
    private var y = 0

    override val isAttached: Boolean get() = view != null

    override fun attach(view: View, widthPx: Int, heightPx: Int) {
        val lp = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = this@OverlayPanelWindow.x
            this.y = this@OverlayPanelWindow.y
        }
        wm.addView(view, lp)
        this.view = view
    }

    override fun setPosition(nx: Int, ny: Int) {
        x = nx; y = ny
        val v = view ?: return
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return
        lp.x = nx; lp.y = ny
        try { wm.updateViewLayout(v, lp) } catch (_: Throwable) {}
    }

    override fun resize(width: Int, height: Int) {
        val v = view ?: return
        val lp = v.layoutParams as WindowManager.LayoutParams
        lp.width = width
        lp.height = height
        wm.updateViewLayout(v, lp)
    }

    override fun detach() {
        view?.let { try { wm.removeViewImmediate(it) } catch (_: Throwable) {} }
        view = null
    }
}

/** A（辅助）：直接放进游戏容器的根 FrameLayout，不需要悬浮窗权限。 */
class ContainerPanelWindow(private val root: FrameLayout) : PanelWindow {
    private var view: View? = null
    private var x = 0
    private var y = 0

    override val isAttached: Boolean get() = view != null

    override fun attach(view: View, widthPx: Int, heightPx: Int) {
        val lp = FrameLayout.LayoutParams(widthPx, heightPx, Gravity.TOP or Gravity.START)
        view.translationX = x.toFloat()
        view.translationY = y.toFloat()
        root.addView(view, lp)
        this.view = view
    }

    override fun setPosition(nx: Int, ny: Int) {
        x = nx; y = ny
        val v = view ?: return
        v.translationX = x.toFloat()
        v.translationY = y.toFloat()
    }

    override fun resize(width: Int, height: Int) {
        val v = view ?: return
        v.layoutParams = FrameLayout.LayoutParams(width, height, Gravity.TOP or Gravity.START)
    }

    override fun detach() {
        view?.let { root.removeView(it) }
        view = null
    }
}
