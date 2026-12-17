package com.yunduo.stretchbox.panel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 一条定长环形缓冲曲线。采样线程写、界面线程读。
 * [version] 是 Compose 状态：每写一个点加一，Canvas 里读它只重绘这张图，不引发重组。
 */
class Series(val capacity: Int = 150) {
    private val buf = FloatArray(capacity)
    private var head = 0
    var count = 0
        private set
    var last = Float.NaN
        private set
    var version by mutableIntStateOf(0)
        private set

    @Synchronized
    fun add(v: Float) {
        buf[head] = v
        head = (head + 1) % capacity
        if (count < capacity) count++
        last = v
        version++
    }

    @Synchronized
    fun copyTo(out: FloatArray): Int {
        val start = if (count < capacity) 0 else head
        for (i in 0 until count) out[i] = buf[(start + i) % capacity]
        return count
    }

    @Synchronized
    fun clear() {
        head = 0; count = 0; last = Float.NaN; version++
    }
}
