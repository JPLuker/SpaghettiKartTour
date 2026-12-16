package com.izzy.kart

import android.app.Activity
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Screen-relative steering wheel roll. No sensor state escapes this input adapter. */
internal class TiltWheel {
    private var rotation = -1
    private var neutral: Float? = null
    private var filtered = 0f

    fun reset() {
        rotation = -1
        neutral = null
        filtered = 0f
    }

    fun sample(x: Float, y: Float, displayRotation: Int, sensitivity: Float): Int? {
        if (displayRotation != rotation) {
            reset()
            rotation = displayRotation
        }
        val (horizontal, vertical) = when (displayRotation) {
            Surface.ROTATION_90 -> y to -x
            Surface.ROTATION_180 -> -x to -y
            Surface.ROTATION_270 -> -y to x
            else -> x to y
        }
        // When the screen is nearly flat, gravity does not provide a reliable roll.
        if (!horizontal.isFinite() || !vertical.isFinite() || hypot(horizontal, vertical) < 2f) {
            neutral = null
            filtered = 0f
            return null
        }
        val angle = Math.toDegrees(atan2(-horizontal.toDouble(), vertical.toDouble())).toFloat()
        val rest = neutral ?: angle.also { neutral = it }
        val delta = ((angle - rest + 540f) % 360f) - 180f
        filtered += 0.32f * (delta.coerceIn(-90f, 90f) - filtered)
        val deadZone = 3f
        val amount = (abs(filtered) - deadZone).coerceAtLeast(0f)
        return TourGesture.stick(Math.signum(filtered) * amount * sensitivity / (36f - deadZone))
    }
}

internal class TiltSteering(
    private val activity: Activity,
    private val sensitivity: () -> Float,
    private val changed: () -> Unit,
) : SensorEventListener {
    private val manager = activity.getSystemService(SensorManager::class.java)
    private val wheel = TiltWheel()
    private var sensor: Sensor? = null
    private var requested = false
    private var value: Int? = null
    private var sampleTime = 0L

    val steer: Int?
        get() = value.takeIf { SystemClock.elapsedRealtime() - sampleTime < 350L }

    fun drive(on: Boolean) {
        if (on == requested) return
        requested = on
        if (!on) {
            manager?.unregisterListener(this)
            sensor = null
            value = null
            sampleTime = 0L
            wheel.reset()
            return
        }
        val source = manager ?: return
        // Gravity is steadier than raw acceleration. Some devices expose only the latter.
        sensor = listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER).firstNotNullOfOrNull { type ->
            source.getDefaultSensor(type)?.takeIf { source.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    @Suppress("DEPRECATION") // defaultDisplay also covers devices below API 30
    override fun onSensorChanged(event: SensorEvent) {
        if (!requested || event.sensor != sensor || event.values.size < 2) return
        val now = SystemClock.elapsedRealtime()
        if (now - sampleTime >= 350L) wheel.reset()
        sampleTime = now
        val next = wheel.sample(event.values[0], event.values[1], activity.windowManager.defaultDisplay.rotation,
            sensitivity())
        if (value != next) {
            value = next
            changed()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
