package com.yunduo.stretchbox.data

import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/** 不切换物理分辨率。自动档、手动档和窗口提示必须选择同一组模式。 */
internal object DisplayPolicy {
    fun available(display: Display?): List<Display.Mode> {
        val current = display?.mode ?: return emptyList()
        return display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }.ifEmpty { listOf(current) }
    }

    fun targetHz(request: Int, rates: List<Int>): Int {
        val valid = rates.filter { it > 0 }.distinct().sorted()
        if (valid.isEmpty()) return 60
        if (request <= 0) return valid.last()
        return valid.minBy { abs(it - request) }
    }

    fun select(display: Display?, request: Int): Display.Mode? {
        val modes = available(display)
        val target = targetHz(request, modes.map { it.refreshRate.roundToInt() })
        return modes.minByOrNull { abs(it.refreshRate - target) }
    }

    // 竖屏自然方向的手机在横屏时报告 1/3，横屏自然方向的平板报告 0/2。
    // 虚拟屏始终以竖屏创建，方向随系统的实际显示方向改变。
    fun landscapeRotation(physical: Int, inverted: Boolean): Int {
        val normal = if (physical == 2 || physical == 3) 3 else 1
        return if (inverted) 4 - normal else normal
    }
}
