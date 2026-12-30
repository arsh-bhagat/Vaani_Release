package com.bithead.shelter.sensors

import android.content.Context
import android.os.SystemClock

/** Drop and snatch rules only. No model inference or audio capture. */
class MotionThreatDetector(
    context: Context,
    wakeUp: Boolean = false,
    private val canDetect: () -> Boolean,
    private val onThreatDetected: () -> Unit
) : AutoCloseable {
    private var started = false
    private var closed = false
    private var lastNotificationMs: Long? = null
    private val trigger = RuleBasedMotionTrigger()
    private val sampler = ImuSampler(context, { resetHistory() }, wakeUp) { frame ->
        val now = SystemClock.elapsedRealtime()
        val coolingDown = lastNotificationMs?.let { now - it < 5_000L } == true
        if (!started || !canDetect() || coolingDown) {
            resetHistory()
        } else if (trigger.add(frame, true, now, acceptDrop = true)) {
            notifyThreat()
        }
    }

    private fun resetHistory() = trigger.reset()

    private fun notifyThreat() {
        val now = SystemClock.elapsedRealtime()
        val last = lastNotificationMs
        if (!started || closed || !canDetect() || (last != null && now - last < 5_000L)) return
        lastNotificationMs = now
        resetHistory()
        onThreatDetected()
    }

    val unavailableReason: String get() = if (!sampler.isAvailable)
        "Motion detection requires an accelerometer and gyroscope" else "Motion sensors could not be started"
    val isAvailable: Boolean get() = sampler.isAvailable && !closed

    fun start(): Boolean {
        if (started) return true
        if (!isAvailable) return false
        resetHistory()
        started = sampler.start()
        return started
    }

    fun stop() {
        started = false
        sampler.stop()
        resetHistory()
    }

    override fun close() {
        if (closed) return
        stop()
        closed = true
    }
}
