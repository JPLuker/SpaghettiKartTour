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

    @Test fun flatOrInvalidGravityFallsBackWithoutForgettingNeutral() {
        val wheel = TiltWheel()
        assertEquals(0, sample(wheel, 0f, 9f, Surface.ROTATION_0))
        assertNull(sample(wheel, 0.2f, 0.1f, Surface.ROTATION_0))
        assertNull(sample(wheel, Float.NaN, 9f, Surface.ROTATION_0))
        assertTrue((sample(wheel, -2f, 9f, Surface.ROTATION_0) ?: 0) > 10)
        assertTrue((sample(wheel, -7f, 6f, Surface.ROTATION_0, 2f) ?: 0) > 50)
    }
    private fun roll(wheel: TiltWheel, degrees: Float, seconds: Float = .02f, rotation: Int = Surface.ROTATION_0): Int {
        val half = Math.toRadians(degrees.toDouble()) / 2
        return wheel.sampleRotation(floatArrayOf(kotlin.math.cos(half).toFloat(), 0f, 0f,
            -kotlin.math.sin(half).toFloat()), rotation, 1f, seconds)!!
    }

    @Test fun fusedSensorCatchesAWheelTurnWithoutGravityAndIgnoresPitch() {
        val wheel = TiltWheel()
        assertEquals(0, roll(wheel, 0f))
        val half = Math.toRadians(30.0) / 2
        assertEquals(0, wheel.sampleRotation(floatArrayOf(kotlin.math.cos(half).toFloat(),
            kotlin.math.sin(half).toFloat(), 0f, 0f), Surface.ROTATION_0, 1f))
        assertTrue(roll(wheel, 35f) > 22)
        assertTrue(roll(wheel, -35f, .045f) < -30)
        assertEquals(0, roll(wheel, 30f, rotation = Surface.ROTATION_90))
    }

    @Test fun gradualSteeringAroundNeutralButFastFullTurns() {
        val wheel = TiltWheel()
        assertEquals(0, roll(wheel, 0f))
        repeat(20) { assertTrue(kotlin.math.abs(roll(wheel, if (it % 2 == 0) 2.5f else -2.5f)) <= 1) }
        repeat(18) { roll(wheel, 6f) }
        assertTrue(effective(roll(wheel, 6f)) in 3..6)
        assertTrue(roll(wheel, 45f, .04f) > 55)
        repeat(5) { roll(wheel, 45f) }
        assertEquals(53, effective(roll(wheel, 45f)))
    }


    // The horizontal, zero-Y case of MK64's func_80038534.
    private fun effective(raw: Int): Int =
        ((kotlin.math.abs(raw) - 12).coerceIn(0, 53)) * if (raw < 0) -1 else 1

    @Test fun firstSmallTurnReachesTheGameInsteadOfDisappearingInTheStickDeadZone() {
        for (direction in listOf(-1, 1)) {
            val wheel = TiltWheel()
            assertEquals(0, roll(wheel, 0f))
            assertEquals(0, roll(wheel, direction * 1.4f))
            val initial = effective(roll(wheel, direction * 3.2f, .02f))
            assertTrue("Small intentional turn is gentle but non-zero: $initial", initial * direction in 1..3)
            val next = effective(roll(wheel, direction * 5f))
            assertTrue(next * direction in 1..6)
            assertEquals(0, roll(wheel, 0f))
        }
    }

}
