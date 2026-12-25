package com.example.engine

import java.util.ArrayDeque

class ActionRateLimiter(
    @Volatile var maxActionsPerSecond: Int = 180
) {
    private val timestamps = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = System.currentTimeMillis()
        evictOld(now)
        val cap = maxActionsPerSecond.coerceIn(1, 180)
        if (timestamps.size >= cap) {
            return false
        }
        timestamps.addLast(now)
        return true
    }

    @Synchronized
    fun currentCps(): Int {
        evictOld(System.currentTimeMillis())
        return timestamps.size
    }

    @Synchronized
    fun reset() {
        timestamps.clear()
    }

    private fun evictOld(nowMs: Long) {
        val cutoff = nowMs - 1000L
        while (timestamps.isNotEmpty() && timestamps.first() < cutoff) {
            timestamps.removeFirst()
        }
    }
}
