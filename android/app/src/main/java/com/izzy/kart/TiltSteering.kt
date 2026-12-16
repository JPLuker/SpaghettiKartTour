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
import kotlin.math.exp
import kotlin.math.sign

/** Screen-relative steering wheel roll. Sensor and filtering state stay in this adapter. */
internal class TiltWheel {
    private var rotation = -1
    private var gravityNeutral: Float? = null
    private var orientationNeutral: FloatArray? = null
    private var gravityReliable = false
    private var filtered = 0f

    fun reset() {
        rotation = -1
        gravityNeutral = null
        orientationNeutral = null
        gravityReliable = false
        filtered = 0f
    }

    private fun setRotation(displayRotation: Int) {
        if (displayRotation != rotation) {
            reset()
            rotation = displayRotation
        }
    }

    /** Gravity fallback for devices without a game rotation vector. */
    fun sample(x: Float, y: Float, displayRotation: Int, sensitivity: Float, seconds: Float = .02f): Int? {
        setRotation(displayRotation)
        val (horizontal, vertical) = when (displayRotation) {
            Surface.ROTATION_90 -> y to -x
            Surface.ROTATION_180 -> -x to -y
            Surface.ROTATION_270 -> -y to x
            else -> x to y
        }
        // A flat phone gives gravity almost no way to tell left from right.
        // Use hysteresis so small changes in grip don't repeatedly re-center the wheel.
        gravityReliable = horizontal.isFinite() && vertical.isFinite() &&
            hypot(horizontal, vertical) >= if (gravityReliable) 1.6f else 2.5f
        if (!gravityReliable) {
            filtered = 0f
            return null
        }
        val angle = Math.toDegrees(atan2(-horizontal.toDouble(), vertical.toDouble())).toFloat()
        val rest = gravityNeutral ?: angle.also { gravityNeutral = it }
        return steer(angle - rest, sensitivity, seconds)
    }

    /** Relative screen-axis twist works even when the phone is held nearly flat. */
    fun sampleRotation(q: FloatArray, displayRotation: Int, sensitivity: Float, seconds: Float = .02f): Int? {
        setRotation(displayRotation)
        if (q.size < 4 || (0..3).any { !q[it].isFinite() }) return null
        val rest = orientationNeutral ?: q.copyOf(4).also { orientationNeutral = it }
        // SensorManager returns w,x,y,z. Only the twist about the screen's normal
        // matters; forward/back pitch should not itself steer the kart.
        val w = rest[0] * q[0] + rest[1] * q[1] + rest[2] * q[2] + rest[3] * q[3]
        val z = rest[0] * q[3] - rest[3] * q[0] - rest[1] * q[2] + rest[2] * q[1]
        if (hypot(w, z) < .1f) return null
        val angle = 2f * Math.toDegrees(atan2(-z.toDouble(), w.toDouble())).toFloat()
        return steer(angle, sensitivity, seconds)
    }

    private fun steer(angle: Float, sensitivity: Float, seconds: Float): Int {
        val target = (((angle + 540f) % 360f) - 180f).coerceIn(-60f, 60f)
        val error = target - filtered
        // Quiet for small movements, faster for a deliberate turn or reversal.
        // Timestamp-based filtering gives similar response at different sensor rates.
        val tau = if (abs(error) >= 10f) .022f else .042f
        val blend = 1f - exp(-seconds.coerceIn(.004f, .08f) / tau)
        filtered += blend * error
        val deadZone = 3f
        val amount = (abs(filtered) - deadZone).coerceAtLeast(0f)
        val progress = (amount * sensitivity / (42f - deadZone)).coerceIn(0f, 1f)
        // The shared stick mapper already softens the response near center.
        return TourGesture.stick(sign(filtered) * progress)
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
    private var sensorTimestamp = 0L
    private val quaternion = FloatArray(4)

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
            sensorTimestamp = 0L
            wheel.reset()
            return
        }
        val source = manager ?: return
        // Prefer Android’s fused gyro and accelerometer. Gravity is the fallback,
        // followed by raw acceleration on older hardware.
        sensor = listOf(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_GRAVITY,
            Sensor.TYPE_ACCELEROMETER).firstNotNullOfOrNull { type ->
            source.getDefaultSensor(type)?.takeIf { source.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    @Suppress("DEPRECATION") // defaultDisplay also covers devices below API 30
    override fun onSensorChanged(event: SensorEvent) {
        if (!requested || event.sensor != sensor || event.values.size < 2) return
        val now = SystemClock.elapsedRealtime()
        val fresh = sampleTime == 0L || now - sampleTime >= 350L
        if (fresh) wheel.reset()
        val seconds = if (fresh || sensorTimestamp == 0L) .02f
            else (event.timestamp - sensorTimestamp) / 1_000_000_000f
        sensorTimestamp = event.timestamp
        sampleTime = now
        val rotation = activity.windowManager.defaultDisplay.rotation
        val next = if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            if (event.values.size < 3) return
            SensorManager.getQuaternionFromVector(quaternion, event.values)
            wheel.sampleRotation(quaternion, rotation, sensitivity(), seconds)
        } else wheel.sample(event.values[0], event.values[1], rotation, sensitivity(), seconds)
        if (value != next) {
            value = next
            changed()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
