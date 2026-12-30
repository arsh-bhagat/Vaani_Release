package com.bithead.shelter.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/** Main-thread lifecycle and callbacks. No microphone or storage access. */
class ImuSampler(context: Context, onGap: () -> Unit, private val wakeUp: Boolean = false, onFrame: (ImuFrame) -> Unit) : SensorEventListener {
    private val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val acceleration = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, wakeUp)
    private val rotation = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE, wakeUp)
    private val resampler = ImuResampler(onGap, onFrame)
    private var started = false
    val isAvailable: Boolean get() = acceleration != null && rotation != null

    fun start(): Boolean {
        if (started) return true
        if (!isAvailable) return false
        resampler.reset()
        val latency = if (wakeUp) 250_000 else 0
        val a = manager.registerListener(this, acceleration, 20_000, latency)
        val g = manager.registerListener(this, rotation, 20_000, latency)
        started = a && g
        if (!started) manager.unregisterListener(this)
        return started
    }

    fun stop() { manager.unregisterListener(this); started = false; resampler.reset() }
    override fun onSensorChanged(event: SensorEvent) {
        if (started) resampler.add(event.sensor.type == Sensor.TYPE_ACCELEROMETER, event.timestamp, event.values)
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
