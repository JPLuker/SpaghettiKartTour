package com.izzy.kart

import android.view.Surface
import org.junit.Assert.*
import org.junit.Test

class TiltWheelTest {
    private fun sample(wheel: TiltWheel, x: Float, y: Float, rotation: Int, sensitivity: Float = 1f): Int? {
        var result: Int? = null
        repeat(20) { result = wheel.sample(x, y, rotation, sensitivity) }
        return result
    }

    @Test fun rotationMapsClockwiseToRightInAllOrientations() {
        val cases = listOf(
            Triple(Surface.ROTATION_0, 0f to 9f, -4f to 8f),
            Triple(Surface.ROTATION_90, -9f to 0f, -8f to -4f),
            Triple(Surface.ROTATION_180, 0f to -9f, 4f to -8f),
            Triple(Surface.ROTATION_270, 9f to 0f, 8f to 4f),
        )
        for ((rotation, upright, clockwise) in cases) {
            val wheel = TiltWheel()
            assertEquals(0, sample(wheel, upright.first, upright.second, rotation))
            assertTrue((sample(wheel, clockwise.first, clockwise.second, rotation) ?: 0) > 35)
        }
    }

    @Test fun deadZoneAndResetKeepNeutralSteeringStill() {
        val wheel = TiltWheel()
        assertEquals(0, sample(wheel, 0f, 9f, Surface.ROTATION_0))
        assertEquals(0, sample(wheel, 0.3f, 9f, Surface.ROTATION_0))
        assertTrue((sample(wheel, 5f, 7f, Surface.ROTATION_0) ?: 0) < -50)
        wheel.reset()
        assertEquals(0, sample(wheel, 5f, 7f, Surface.ROTATION_0))
        assertEquals(0, sample(wheel, -9f, 0f, Surface.ROTATION_90))
    }

    @Test fun flatOrInvalidSignalsFallBackToTouchAndRecenterOnRecovery() {
        val wheel = TiltWheel()
        assertEquals(0, sample(wheel, 0f, 9f, Surface.ROTATION_0))
        assertNull(sample(wheel, 0.2f, 0.1f, Surface.ROTATION_0))
        assertNull(sample(wheel, Float.NaN, 9f, Surface.ROTATION_0))
        assertEquals(0, sample(wheel, -2f, 9f, Surface.ROTATION_0))
        assertTrue((sample(wheel, -7f, 6f, Surface.ROTATION_0, 2f) ?: 0) > 50)
    }
}
