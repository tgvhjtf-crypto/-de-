package com.yunduo.stretchbox.render

import kotlin.math.roundToInt

/** Intervals between new GL images only. The GL thread is the sole writer. */
internal class FrameHealth {
    private val buckets = IntArray(15_001) // 0.1 ms bins up to the existing 1.5 s idle cutoff
    private var count = 0
    private var stalls = 0
    private var interruptions = 0
    private var longest = 0

    fun interval(ns: Long) {
        if (ns <= 0) return
        if (ns > 1_500_000_000L) { interruptions++; return }
        val bin = ((ns + 50_000L) / 100_000L).toInt().coerceAtLeast(1)
        buckets[bin]++
        count++
        if (ns >= 50_000_000L) stalls++
        if (bin > longest) longest = bin
    }

    data class Report(val low1: Int?, val stalls: Int, val longestMs: Float, val interruptions: Int)
    fun report(): Report {
        val n = (count + 99) / 100
        var left = n
        var ticks = 0L
        for (i in longest downTo 1) {
            val hits = minOf(left, buckets[i])
            ticks += hits.toLong() * i
            left -= hits
            if (left == 0) break
        }
        val low = if (count >= 100 && ticks > 0) (10_000.0 * n / ticks).roundToInt() else null
        return Report(low, stalls, longest / 10f, interruptions)
    }
}

/** Once per second. Only pause the expensive neighbor-sampling pass, never rewrite a profile. */
internal class AdaptiveDetail {
    private var slow = 0
    private var cool = 0
    @Volatile var reduced = false
        private set
    fun sample(thermal: Int, fps: Int, target: Int): Boolean {
        val old = reduced
        if (thermal >= 3 || (thermal >= 2 && fps > 0 && fps < target * .8f)) {
            slow++
            cool = 0
            if (slow >= 4) reduced = true
        } else {
            slow = 0
            cool = if (thermal <= 1 && fps > 0) cool + 1 else 0
            if (cool >= 15) reduced = false
        }
        return old != reduced
    }
}
