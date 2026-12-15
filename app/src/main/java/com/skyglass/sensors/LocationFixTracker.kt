package com.skyglass.sensors

/** Keep the last accepted fix across provider changes and pause/resume. Times are since boot. */
internal class LocationFixTracker {
    private var latestNanos: Long? = null

    fun accept(elapsedNanos: Long): Boolean {
        if (elapsedNanos <= (latestNanos ?: Long.MIN_VALUE)) return false
        latestNanos = elapsedNanos
        return true
    }

    fun isStale(nowNanos: Long): Boolean {
        val latest = latestNanos ?: return false
        return nowNanos - latest >= 3_600_000_000_000L // one hour
    }
}
