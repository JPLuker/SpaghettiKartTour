package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GestureSurfaceTest {
    @Test fun rightSideDragSteersWithoutDrawingAnyMarker() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val gesture = TourGesture()
            var racing = true
            var button = 0
            var steering = 0
            val surface = GestureSurface(instrumentation.targetContext, gesture, { racing },
                { steering = gesture.steer }, { button = it })
            surface.layout(0, 0, 1000, 600)
            fun touch(action: Int, x: Float, y: Float) {
                val event = MotionEvent.obtain(0, 10, action, x, y, 0)
                try { assertTrue(surface.dispatchTouchEvent(event)) } finally { event.recycle() }
            }
            // The old floating drag dot is gone: the surface paints nothing at all.
            fun anythingDrawn(): Boolean {
                val bitmap = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888)
                surface.draw(Canvas(bitmap))
                val pixels = IntArray(600000)
                bitmap.getPixels(pixels, 0, 1000, 0, 0, 1000, 600)
                bitmap.recycle()
                return pixels.any { it != 0 }
            }
            touch(MotionEvent.ACTION_DOWN, 740f, 320f)
            touch(MotionEvent.ACTION_MOVE, 600f, 320f)
            assertTrue(steering < 0)
            assertFalse(anythingDrawn())
            touch(MotionEvent.ACTION_MOVE, 900f, 320f)
            assertTrue(steering > 0)
            touch(MotionEvent.ACTION_UP, 900f, 320f)
            assertEquals(0, steering)
            assertFalse(anythingDrawn())
            racing = false
            touch(MotionEvent.ACTION_DOWN, 300f, 120f)
            touch(MotionEvent.ACTION_UP, 300f, 350f)
            assertEquals(0x0400, button)
            touch(MotionEvent.ACTION_DOWN, 600f, 200f)
            touch(MotionEvent.ACTION_UP, 600f, 200f)
            assertEquals(0x8000, button)
        }
    }
}
