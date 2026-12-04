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
    /** Rocket start: the Rev button, during the countdown only (TourPad). */
    private var revHeld = false
    private var resumed = false
    private var state = TourState(IntArray(0))
    private val handler = Handler(Looper.getMainLooper())
    private val watcher = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 50) }
    }

    private external fun isTourRace(): Boolean
    private external fun menuAction(button: Int)
    private external fun latchDrift()
    private external fun setInputTrace(enabled: Boolean)
    private external fun setRaceDiagnostics(enabled: Boolean)
    private external fun raceLog(): String
    private external fun raceNote(note: String)
    private external fun hideHudFor(frames: Int)
    private external fun achievementFacts(): IntArray
    private external fun backgroundPause()
    private external fun updateTour(enabled: Boolean, steer: Int, drift: Boolean, item: Int, reverse: Boolean, rev: Boolean)
    private external fun tourState(): IntArray
    private external fun tourGoal(kind: Int, value: Int, confirm: Boolean)
    private external fun nativeChoosePause(option: Int)
    private external fun tourNames(kind: Int): Array<String>
    private external fun setDrivingGuide(enabled: Boolean)
    private external fun setHudSafeArea(top: Float, bottom: Float, left: Float, right: Float, rowY: Float)
    private external fun setItemBox(left: Float, top: Float, right: Float, bottom: Float)
    private external fun setMinimapSpot(left: Float, top: Float)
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
            revHeld = false
            ui.releaseHeld()
            send()
            return
        }
        state = TourState(tourState())
        runSceneryPass()
        // Touch is the only way to race on Android (TourPad drops controller input).
        // The first-run scenery runs are the app's own, under its cover: no controls.
        val touchRace = state.screen == S.RACE && isTourRace() && !state.scenery
        if (touchRace != driving) {
            gesture.reset()
            manualHeld = false
            reverseHeld = false
            revHeld = false
            ui.releaseHeld()
            ui.surface.clear()
        }
        driving = touchRace
        captureScene()
        checkAchievements()
        keepRaceLog()
        ui.update(state, driving)
        ui.coach(state, gesture.steer)
        send()
    }

    private fun send(item: Int = TourGesture.NONE) {
        if (item != TourGesture.NONE && driving) ui.itemGesture(item)
        // R (hop/drift) only comes from the Drift button or a swipe in the
        // drift area beside it (latched natively, see swipeDrift); never from steering.
        updateTour(driving, gesture.steer, settings.driftButton && manualHeld && !reverseHeld, item, driving && reverseHeld,
            driving && revHeld && !state.started)
    }

    // ---- Local Achievements --------------------------------------------------

    private val achievements by lazy { AchievementBook(PrefsAchievementStorage(this)) }
    private var achievementsCheckedAt = 0L

    /** About once a second outside races: committed results only (Achievements.kt). */
    private fun checkAchievements() {
        // Only once the game's own menus are up (its save is loaded by then), never mid-race.
        if (state.practice || state.screen !in setOf(S.TITLE, S.MODE_MENU, S.DRIVER, S.COURSE_MENU, S.RESULTS)) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - achievementsCheckedAt < 1000) return
        achievementsCheckedAt = now
        val facts = runCatching { achievementFacts() }.getOrNull() ?: return
        if (facts.size < AchievementFacts.SIZE) return
        ui.announce(achievements.update(AchievementFacts(facts)))
    }

    // ---- Course scenery for the menus (SceneStore) -----------------------------

    private var sceneTried = false
    /** Bumped whenever the starting grid is left; a capture from an older grid is discarded. */
    @Volatile private var sceneSerial = 0
    private var stagingSince = 0L

    /**
     * On the starting grid, once per race, keep a clean full-resolution view of
     * the course for the menus if this course hasn't one for this orientation:
     * the game drops its HUD and road guide for a few frames, and the game's
     * surface (never the app's overlay) is copied.
     */
    private fun captureScene() {
        val raceState = if (state.screen == S.RACE || state.screen == S.PAUSED) state.raceState else 0
        if (state.screen != S.RACE || raceState != S.RACE_STAGING || state.started) sceneSerial++
        if (raceState == 0 || raceState == S.RACE_SETUP) {
            sceneTried = false
            stagingSince = 0L
            return
        }
        if (sceneTried || state.screen != S.RACE || raceState != S.RACE_STAGING || state.started) return
        val now = android.os.SystemClock.uptimeMillis()
        if (stagingSince == 0L) stagingSince = now
        if (now - stagingSince < 400) return
        sceneTried = true
        val surface: android.view.SurfaceView = SDLActivity.mSurface ?: return
        val course = runCatching { tourNames(2).getOrNull(0) }.getOrNull() ?: return
        val portrait = surface.height > surface.width
        val store = SceneStore.get(this)
        if (store.has(course, portrait) && store.usable(course, portrait)) return
        val serial = sceneSerial
        hideHudFor(12)
        handler.postDelayed({
            if (serial == sceneSerial && state.screen == S.RACE && !state.started)
                store.capture(surface, course, portrait, stillWanted = { serial == sceneSerial }) {}
        }, 180)
    }

    // ---- First run: course pictures for the title (SceneryPass) ----------------

    private val prefs by lazy { getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE) }
    private val sceneryPass by lazy {
        SceneryPass(SceneryPass.DEFAULT_COURSES) { value ->
            val course = CourseNames.cupCourses.getOrNull(value) ?: return@SceneryPass true
            SceneStore.get(this).usable(course, resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_PORTRAIT)
        }
    }
    private var sceneryChecked = false
    private var sceneryBackToTitle = false

    /**
     * Once, the first time the title is reached: if the title has no course
     * pictures yet, visit a few courses for them under the app's cover, then
     * come back to the title. Skip ends it; either way it is never run again.
     */
    private fun runSceneryPass() {
        val now = android.os.SystemClock.uptimeMillis()
        if (!sceneryChecked && state.screen == S.TITLE) {
            sceneryChecked = true
            if (!prefs.getBoolean(SCENERY_PASS_DONE, false) && !sceneryPass.start(now)) {
                prefs.edit().putBoolean(SCENERY_PASS_DONE, true).apply()
            }
        }
        if (sceneryBackToTitle) {
            when (state.screen) {
                S.MODE_MENU -> { menuAction(S.B); sceneryBackToTitle = false }
                S.TITLE, S.RACE -> sceneryBackToTitle = false
            }
        }
        if (!sceneryPass.active) {
            ui.scenery(1f, null)
            return
        }
        when (val action = sceneryPass.step(state, now)) {
            is SceneryPass.Action.Start -> tourGoal(S.GOAL_SCENERY, action.value, false)
            SceneryPass.Action.Quit -> tourGoal(S.GOAL_QUIT, 0, false)
            SceneryPass.Action.Finished -> {
                prefs.edit().putBoolean(SCENERY_PASS_DONE, true).apply()
                sceneryBackToTitle = true
            }
            SceneryPass.Action.None -> {}
        }
        if (!sceneryPass.active) {
            ui.scenery(1f, null)
            return
        }
        val course = sceneryPass.current?.let { CourseNames.cupCourses.getOrNull(it) }?.let { CourseNames.display(it) }
        val detail = "Course ${minOf(sceneryPass.done + 1, sceneryPass.total)} of ${sceneryPass.total}" +
            (course?.let { "  ·  $it" } ?: "")
        ui.scenery(sceneryPass.progress, detail)
    }

    // ---- What the touch UI can ask of the game -------------------------------

    internal fun onSettingsChanged() {
        setDrivingGuide(settings.drivingGuide)
        gesture.sensitivity = settings.steeringSensitivity / 100f
        setInputTrace(settings.inputTrace)
        setRaceDiagnostics(settings.raceDiagnostics)
    }

    // ---- Race diagnostics (opt-in, RaceLog.kt) --------------------------------

    private var loggedScreen = -1

    /** Keeps the log on disk whenever the screen changes, so it survives the app closing. */
    private fun keepRaceLog() {
        if (state.screen == loggedScreen) return
        loggedScreen = state.screen
        if (settings.raceDiagnostics) RaceLog.save(this, runCatching { raceLog() }.getOrDefault(""))
    }

    internal fun shareRaceLog() {
        val live = if (::settings.isInitialized && settings.raceDiagnostics) runCatching { raceLog() }.getOrDefault("") else ""
        if (live.isNotBlank()) RaceLog.save(this, live)
        RaceLog.share(this, RaceLog.last(this))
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

        override fun openAchievements() {
            AchievementsScreen(this@MainActivity, achievements.unlocked).show()
        }

        override fun rev(held: Boolean) {
            revHeld = held && driving
            send()
        }

        override fun reverse(held: Boolean) {
            reverseHeld = held && driving
            send()
        }

        override fun useItem(direction: Int) {
            // Only the directions the held item really has (ItemGesture.resolve).
            // usableItem: also orbiting triple shells and a trailing bunch.
            if (driving) send(ItemGesture.resolve(direction, state.usableItem))
        }

        override fun itemBoxPlaced(left: Float, top: Float, right: Float, bottom: Float) =
            setItemBox(left, top, right, bottom)

        override fun minimapPlaced(left: Float, top: Float) = setMinimapSpot(left, top)

        override fun shareRaceLog() = this@MainActivity.shareRaceLog()

        override fun skipScenery() = sceneryPass.skip()

        override fun raceNote(note: String) {
            if (settings.raceDiagnostics) this@MainActivity.raceNote(note)
        }

        override val raceDiagnostics get() = settings.raceDiagnostics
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

    private companion object {
        /** The first-run scenery pass has run (or was skipped): never again. */
        const val SCENERY_PASS_DONE = "sceneryPass1"
    }
}
