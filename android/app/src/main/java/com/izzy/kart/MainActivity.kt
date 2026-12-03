package com.izzy.kart

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import org.libsdl.app.SDLActivity
import com.izzy.kart.TourState.Companion as S

class MainActivity : SDLActivity() {
    private lateinit var settings: TourSettings
    private lateinit var ui: TourUi
    private val gesture = TourGesture()
    private var driving = false
    private var manualHeld = false
    private var reverseHeld = false
    private var resumed = false
    private var state = TourState(IntArray(0))
    private val handler = Handler(Looper.getMainLooper())
    private val watcher = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 50) }
    }

    private external fun isTourRace(): Boolean
    private external fun menuAction(button: Int)
    private external fun latchDrift()
    private external fun backgroundPause()
    private external fun updateTour(enabled: Boolean, steer: Int, drift: Boolean, item: Int, reverse: Boolean)
    private external fun tourState(): IntArray
    private external fun tourGoal(kind: Int, value: Int, confirm: Boolean)
    private external fun nativeChoosePause(option: Int)
    private external fun tourNames(kind: Int): Array<String>
    private external fun setDrivingGuide(enabled: Boolean)
    private external fun setHudSafeArea(top: Float, bottom: Float, left: Float, right: Float, rowY: Float)
    override fun getLibraries() = arrayOf("SDL2", "Spaghettify")
    override fun setOrientationBis(w: Int, h: Int, resizable: Boolean, hint: String?) = settings.orient()

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = TourSettings(this)
        super.onCreate(savedInstanceState)
        settings.orient()
        ui = TourUi(this, host)
        ui.attach(GestureSurface(this, gesture, { driving }, ::send, ::menuAction))
        findViewById<ViewGroup>(android.R.id.content).addView(ui.root, FrameLayout.LayoutParams(-1, -1))
        // The game always fills the display. On a portrait screen the race
        // camera widens its view, and libultraship lays the 2D overlay (HUD,
        // titles, stock screens) out by the screen's width instead (see
        // android/patches), so nothing needs a letterboxed surface.
    }

    private fun refresh() {
        if (!::ui.isInitialized) return
        val active = resumed && hasWindowFocus()
        if (!active) {
            // Losing focus (screenshot capture, the recents screen, a system
            // dialog, rotation) only drops touch input. The overlay keeps
            // showing the last menu, so the stock menu underneath never shows.
            if (driving) gesture.reset()
            driving = false
            manualHeld = false
            reverseHeld = false
            ui.releaseHeld()
            send()
            return
        }
        state = TourState(tourState())
        // Touch is the only way to race on Android (TourPad drops controller input).
        val touchRace = state.screen == S.RACE && isTourRace()
        if (touchRace != driving) {
            gesture.reset()
            manualHeld = false
            reverseHeld = false
            ui.releaseHeld()
            ui.surface.clear()
        }
        driving = touchRace
        ui.update(state, driving)
        ui.coach(state, gesture.steer)
        send()
    }

    private fun send(item: Int = TourGesture.NONE) {
        if (item != TourGesture.NONE && driving) ui.itemGesture(item)
        // R (hop/drift) only comes from the Drift button or a swipe in the
        // drift area beside it (latched natively, see swipeDrift); never from steering.
        updateTour(driving, gesture.steer, settings.driftButton && manualHeld && !reverseHeld, item, driving && reverseHeld)
    }

    // ---- What the touch UI can ask of the game -------------------------------

    /** Practice Drive, from Settings › Controls. Only from the title or menus, not mid-race. */
    internal fun startPractice(): Boolean {
        if (state.screen != S.TITLE && state.screen != S.MODE_MENU) {
            android.widget.Toast.makeText(this, "Practice Drive starts from the title or Game Select.",
                android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        tourGoal(S.GOAL_PRACTICE, 0, false)
        return true
    }

    internal fun onSettingsChanged() {
        setDrivingGuide(settings.drivingGuide)
        gesture.sensitivity = settings.steeringSensitivity / 100f
    }

    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {
            if (kind == S.GOAL_PRESS) menuAction(value) else tourGoal(kind, value, confirm)
        }

        override fun choosePause(option: Int) = nativeChoosePause(option)

        override fun names(kind: Int): Array<String> = tourNames(kind)

        override fun openSettings() = settings.show()

        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {
            if (width <= 0 || height <= 0) return
            setHudSafeArea(top / height.toFloat(), bottom / height.toFloat(), left / width.toFloat(),
                right / width.toFloat(), rowY)
        }

        override fun manualDrift(held: Boolean) {
            manualHeld = held
            send()
        }

        override fun swipeDrift() {
            if (driving && settings.driftSwipe) latchDrift()
        }

        override fun reverse(held: Boolean) {
            reverseHeld = held && driving
            send()
        }

        override val driftButton get() = settings.driftButton
        override val driftSwipe get() = settings.driftSwipe
    }

    // ---- Back --------------------------------------------------------------

    /**
     * Android is touch-only. Gamepad and joystick input is swallowed here as
     * well as discarded natively, so a connected controller can't steer, pedal,
     * drift, use items or drive the menus. Back from the system navigation (or
     * a controller's own Back key) keeps its normal meaning; on our screens it
     * acts as that screen's back action instead of leaving the game.
     */
    private fun fromController(source: Int) =
        source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                when (state.screen) {
                    S.RACE -> menuAction(S.START)
                    S.PAUSED -> nativeChoosePause(0)
                    S.RESULTS -> ui.back()
                    else -> menuAction(S.B)
                }
            }
            return true
        }
        if (fromController(event.source)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (fromController(event.source)) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        onSettingsChanged()
        handler.post(watcher)
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(watcher)
        menuAction(0)
        refresh()
        // Switching apps or locking the phone mid-race pauses the race; coming
        // back shows the pause menu and waits for Resume. A screenshot or a
        // brief focus change (notification shade) doesn't pause: those don't
        // reach onPause.
        backgroundPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (focus && ::settings.isInitialized) setDrivingGuide(settings.drivingGuide)
        refresh()
    }
}
