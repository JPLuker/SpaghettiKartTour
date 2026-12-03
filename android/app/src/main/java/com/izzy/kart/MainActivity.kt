package com.izzy.kart

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.libsdl.app.SDLActivity

class MainActivity : SDLActivity() {
    private lateinit var settings: TourSettings
    private lateinit var surface: GestureSurface
    private lateinit var drift: Button
    private lateinit var back: Button
    private lateinit var start: Button
    private var driving = false
    private var manualHeld = false
    private var resumed = false
    private val gesture = TourGesture()
    private val handler = Handler(Looper.getMainLooper())
    private val watcher = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 60) }
    }
    private external fun isTourRace(): Boolean
    private external fun isMenuOpen(): Boolean
    private external fun menuAction(button: Int)
    private external fun updateTour(enabled: Boolean, steer: Int, drift: Boolean, item: Int)
    override fun getLibraries() = arrayOf("SDL2", "Spaghettify")
    override fun setOrientationBis(w: Int, h: Int, resizable: Boolean, hint: String?) = settings.orient()

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = TourSettings(this)
        super.onCreate(savedInstanceState)
        settings.orient()
        val overlay = FrameLayout(this)
        surface = GestureSurface(this, gesture, { driving }, ::send, ::menuAction)
        overlay.addView(surface, FrameLayout.LayoutParams(-1, -1))
        fun action(label: String, gravity: Int, onTap: () -> Unit): Button {
            return Button(this).apply {
                text = label
                isAllCaps = false
                isFocusable = false
                alpha = .84f
                setOnClickListener { onTap() }
                overlay.addView(this, FrameLayout.LayoutParams(-2, -2, gravity))
            }
        }
        action("Settings", Gravity.TOP or Gravity.END) {
            settings.show {
                onNativeKeyDown(KeyEvent.KEYCODE_ESCAPE)
                handler.postDelayed({ onNativeKeyUp(KeyEvent.KEYCODE_ESCAPE) }, 120)
            }
        }
        start = action("Start", Gravity.TOP or Gravity.START) { menuAction(0x1000) }
        back = action("Back", Gravity.BOTTOM or Gravity.START) { menuAction(0x4000) }
        drift = action("Drift", Gravity.BOTTOM or Gravity.END) {}
        drift.setOnTouchListener { view, e ->
            manualHeld = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
            view.isPressed = manualHeld
            send()
            true
        }
        findViewById<ViewGroup>(android.R.id.content).addView(overlay)
        mLayout.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val height = if (mLayout.height > mLayout.width) mLayout.width * 3 / 4 else -1
            val params = mSurface.layoutParams as RelativeLayout.LayoutParams
            if (params.height != height) {
                params.width = -1
                params.height = height
                params.addRule(RelativeLayout.CENTER_IN_PARENT)
                mSurface.layoutParams = params
            }
        }
    }

    private fun refresh() {
        if (!::surface.isInitialized) return
        val active = resumed && hasWindowFocus()
        val port = active && isMenuOpen()
        val race = active && !port && isTourRace()
        val touchRace = race && settings.touchRacing
        if (touchRace != driving || !active) {
            gesture.reset()
            manualHeld = false
            surface.clear()
        }
        driving = touchRace
        surface.visibility = if (active && !port && (touchRace || (!race && settings.touchMenus))) View.VISIBLE else View.GONE
        drift.visibility = if (touchRace && settings.manual) View.VISIBLE else View.GONE
        back.visibility = if (active && !race && !port && settings.touchMenus) View.VISIBLE else View.GONE
        start.visibility = if (active && !port && (touchRace || (!race && settings.touchMenus))) View.VISIBLE else View.GONE
        val label = if (race) "Pause" else "Start"
        if (start.text != label) start.text = label
        send()
    }

    private fun send(item: Int = TourGesture.NONE) {
        updateTour(driving, gesture.steer, if (settings.manual) manualHeld else gesture.assistedDrift, item)
    }

    override fun onResume() { super.onResume(); resumed = true; handler.post(watcher) }
    override fun onPause() {
        resumed = false
        handler.removeCallbacks(watcher)
        menuAction(0)
        refresh()
        super.onPause()
    }
    override fun onWindowFocusChanged(focus: Boolean) { super.onWindowFocusChanged(focus); refresh() }
}
