package com.izzy.kart

import android.graphics.BitmapFactory
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.SystemClock
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The pieces setup's background course art stands on, without game data
 * (CI has none): the off-screen surface the game draws to keeps taking
 * frames with the screen off, a frame read just before the swap holds what
 * was drawn (TourCapture.cpp reads the same way), and a read frame is stored
 * upright, in its own orientation (SceneStore.save). The game itself drawing
 * a course off screen needs a real ROM: see the Pixel checklist.
 */
@RunWith(AndroidJUnit4::class)
class OffscreenArtTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun shell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).close()
    }

    private class Produced(val frames: Int, val readOk: Boolean)

    /**
     * Draws [frames] frames into [target] like a game would (its own EGL
     * window surface, a 24-bit config with no alpha as SDL picks), reading
     * the back buffer before each swap. Gives up after [limitMs].
     */
    private fun produce(target: Surface, frames: Int, limitMs: Long): Produced {
        var done = 0
        var readOk = true
        val finished = CountDownLatch(1)
        Thread {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(display, version, 0, version, 1)
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            EGL14.eglChooseConfig(display, intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE),
                0, configs, 0, 1, count, 0)
            val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            val window = EGL14.eglCreateWindowSurface(display, configs[0], target, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(display, window, window, context)
            val pixel = ByteBuffer.allocateDirect(4)
            val until = SystemClock.uptimeMillis() + limitMs
            while (done < frames && SystemClock.uptimeMillis() < until) {
                val red = if (done % 2 == 0) 1f else 0f
                GLES20.glClearColor(red, 0.5f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                pixel.clear()
                GLES20.glReadPixels(1, 1, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixel)
                val r = pixel.get(0).toInt() and 0xff
                if ((red > 0f) != (r > 200)) readOk = false
                EGL14.eglSwapBuffers(display, window)
                done++
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, window)
            EGL14.eglDestroyContext(display, context)
            finished.countDown()
        }.start()
        finished.await(limitMs + 5000, TimeUnit.MILLISECONDS)
        return Produced(done, readOk)
    }

    @Test fun offscreenSurfaceKeepsTakingFramesWithTheScreenOff() {
        val offscreen = OffscreenSurface(270, 600)
        assertTrue("the off-screen surface must be made", offscreen.ok)
        try {
            shell("input keyevent KEYCODE_SLEEP")
            SystemClock.sleep(1500)
            val produced = produce(offscreen.surface!!, 180, 15_000)
            assertEquals("every frame must go through with the screen off", 180, produced.frames)
            assertTrue("a frame read before its swap must hold what was drawn", produced.readOk)
        } finally {
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
            offscreen.release()
        }
    }

    @Test fun aReadFrameIsStoredUprightInItsOwnOrientation() {
        val width = 300
        val height = 640
        // GL order: the first rows are the bottom of the picture (green), the rest the top (red).
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) for (x in 0 until width) {
            val i = (y * width + x) * 4
            val top = y >= height / 2
            rgba[i] = (if (top) 230 else 20).toByte()
            rgba[i + 1] = (if (top) 30 else 210).toByte()
            rgba[i + 2] = 40
            rgba[i + 3] = 0xff.toByte()
        }
        val store = SceneStore.get(context)
        val course = "Offscreen Test Course"
        val file = File(File(context.filesDir, SceneStore.DIR), "${store.key(course)}_p.webp")
        file.delete()
        val saved = CountDownLatch(1)
        var ok = false
        store.save(rgba, width, height, course) { ok = it; saved.countDown() }
        try {
            assertTrue(saved.await(10, TimeUnit.SECONDS))
            assertTrue("the frame must be kept", ok)
            assertTrue("a tall frame is the portrait picture", file.isFile)
            val bitmap = BitmapFactory.decodeFile(file.path)
            assertEquals(width, bitmap.width)
            assertEquals(height, bitmap.height)
            val top = bitmap.getPixel(width / 2, 20)
            val bottom = bitmap.getPixel(width / 2, height - 20)
            assertTrue("top must be red: ${Integer.toHexString(top)}", (top shr 16 and 0xff) > 180 && (top shr 8 and 0xff) < 90)
            assertTrue("bottom must be green: ${Integer.toHexString(bottom)}",
                (bottom shr 8 and 0xff) > 160 && (bottom shr 16 and 0xff) < 80)
        } finally {
            file.delete()
        }
    }
}
