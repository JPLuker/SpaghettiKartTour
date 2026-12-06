package com.izzy.kart

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface

/**
 * Where the game draws while setup prepares course art (SDLActivity's
 * "detached" mode): a Surface that belongs to the app, not to a window, so it
 * stays valid with the app in the background or the phone locked.
 *
 * The pictures themselves are read inside the game before each swap
 * (TourCapture.cpp), so nothing here looks at the frames. This only takes
 * each finished frame off the queue (SurfaceTexture.updateTexImage on a
 * thread of its own with a tiny GL context), whatever pixel format SDL chose,
 * so the game never waits for a free buffer.
 */
internal class OffscreenSurface(val width: Int, val height: Int) {
    private val thread = HandlerThread("tour-offscreen").apply { start() }
    private val handler = Handler(thread.looper)
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var texture: SurfaceTexture? = null
    @Volatile var surface: Surface? = null
        private set
    @Volatile private var released = false

    init {
        val ready = java.util.concurrent.CountDownLatch(1)
        handler.post {
            runCatching { setUp() }.onFailure { android.util.Log.e("SpaghettiKart", "Off-screen surface: ${it.message}") }
            ready.countDown()
        }
        ready.await(2, java.util.concurrent.TimeUnit.SECONDS)
    }

    val ok get() = surface != null

    private fun setUp() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) { "eglChooseConfig" }
        context = EGL14.eglCreateContext(display, configs[0],
            EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        pbuffer = EGL14.eglCreatePbufferSurface(display, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context)) { "eglMakeCurrent" }
        val names = IntArray(1)
        GLES20.glGenTextures(1, names, 0)
        val st = SurfaceTexture(names[0])
        st.setDefaultBufferSize(width, height)
        st.setOnFrameAvailableListener({ drain() }, handler)
        texture = st
        surface = Surface(st)
    }

    private fun drain() {
        if (released) return
        runCatching { texture?.updateTexImage() }
    }

    /** After the game has let go of it (SDLActivity.attach). */
    fun release() {
        if (released) return
        released = true
        handler.post {
            runCatching {
                surface?.release()
                texture?.release()
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (pbuffer != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, pbuffer)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            }
            surface = null
            texture = null
            thread.quitSafely()
        }
    }
}
