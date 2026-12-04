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
        beginCourseArt()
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
            // The course art needs the game running: its clock stops, and the shade says so.
            artTickAt = 0L
            notifyArt(paused = true)
            return
        }
        state = TourState(tourState())
        runCourseArt()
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

    // ---- Setup's last step: course art for the title (CourseArt, SceneryPass) --

    private val prefs by lazy { getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE) }
    private val sceneryPass by lazy {
        SceneryPass(SceneryPass.DEFAULT_COURSES) { value ->
            val course = CourseNames.cupCourses.getOrNull(value) ?: return@SceneryPass true
            SceneStore.get(this).usable(course, CourseArt.portrait(this))
        }
    }

    private enum class Art { OFF, WAIT, RUNNING, READY, FAILED }
    private var art = Art.OFF
    /** Where course art starts on setup's bar: after extraction (85) or on its own (0). */
    private var artBase = 0
    /** Time that only runs while the game does (resumed and focused): a locked phone times nothing out. */
    private var artClock = 0L
    private var artTickAt = 0L
    private var artReadyAt = 0L
    private var artNotified = -1
    private var artNotifiedAt = 0L
    private var artPausedNotified = false

    /**
     * Decided before the game shows anything: if the title still needs course
     * art, setup's screen covers the game from the start (the title is never
     * seen first), the pass runs once the game's menus are up, and the screen
     * comes off back on the title, which waits for Play.
     */
    private fun beginCourseArt() {
        if (!CourseArt.needed(this)) return
        artBase = intent?.getIntExtra(EXTRA_ART_BASE, 0)?.coerceIn(0, 99) ?: 0
        art = Art.WAIT
        artClock = 0L
        artTickAt = 0L
        coverArt()
    }

    private fun artPercent() = when (art) {
        Art.READY -> 100
        Art.WAIT -> artBase
        else -> CourseArt.overallArt(artBase, sceneryPass.progress)
    }

    private fun artNote(note: String) {
        android.util.Log.i("SpaghettiKart", "Course art: $note")
        if (settings.raceDiagnostics) runCatching { raceNote("Course art: $note") }
    }

    /** Called on every active refresh. */
    private fun runCourseArt() {
        if (art == Art.OFF) return
        val real = android.os.SystemClock.uptimeMillis()
        if (artTickAt != 0L) artClock += (real - artTickAt).coerceIn(0L, 250L)
        artTickAt = real
        // Back from the background: the shade stops saying it waits at once.
        val wasPaused = artPausedNotified
        artPausedNotified = false
        when (art) {
            Art.WAIT -> if (state.screen in setOf(S.TITLE, S.MODE_MENU, S.DRIVER, S.COURSE_MENU)) {
                CourseArt.started(this)
                if (sceneryPass.start(artClock)) {
                    art = Art.RUNNING
                    artNote("preparing ${sceneryPass.total} course(s), try ${CourseArt.attempts(this)}")
                } else {
                    finishCourseArt(emptyList())
                }
            }
            Art.RUNNING -> when (val action = sceneryPass.step(state, artClock)) {
                is SceneryPass.Action.Start -> tourGoal(S.GOAL_SCENERY, action.value, false)
                SceneryPass.Action.Quit -> tourGoal(S.GOAL_QUIT, 0, false)
                is SceneryPass.Action.Press -> menuAction(action.button)
                is SceneryPass.Action.Finished -> finishCourseArt(action.failed)
                SceneryPass.Action.None -> {}
            }
            Art.READY -> if (artClock - artReadyAt > READY_SHOWN_MS) {
                art = Art.OFF
                CourseArt.clearNotification(this)
            }
            else -> {}
        }
        coverArt()
        notifyArt(paused = false, force = wasPaused)
    }

    private fun finishCourseArt(failed: List<Int>) {
        // Whatever was still queued for the menus is dropped: the title waits for Play.
        menuAction(0)
        CourseArt.finished(this, failed)
        if (failed.isEmpty()) {
            artNote("done, back on the title (screen ${state.screen})")
            art = Art.READY
            artReadyAt = artClock
        } else {
            artNote("${failed.size} course(s) got no picture: ${CourseArt.lastFailed(this)} (screen ${state.screen})")
            art = Art.FAILED
            CourseArt.clearNotification(this)
        }
    }

    private fun retryCourseArt() {
        artNote("retry")
        art = Art.WAIT
        coverArt()
    }

    private fun continueWithoutArt() {
        artNote("continued without the rest; the title keeps its brand fallback for them")
        CourseArt.givenUp(this)
        art = Art.OFF
        CourseArt.clearNotification(this)
        coverArt()
    }

    private fun coverArt() {
        val step = SetupScreenView.STEP_ART
        ui.setupCover(when (art) {
            Art.OFF -> null
            Art.WAIT, Art.RUNNING -> TourUi.ArtCover(step, "Preparing course art", artMessage(), artPercent())
            Art.READY -> TourUi.ArtCover(SetupScreenView.STEP_READY, "Ready", "Ready to race.", 100)
            Art.FAILED -> TourUi.ArtCover(step, "Course art incomplete",
                "Couldn't get pictures of ${CourseArt.lastFailed(this).ifEmpty { "some courses" }}. Retry, or " +
                    "continue: the title shows the pictures it has, and the brand background for the rest.",
                null, "RETRY" to ::retryCourseArt, "CONTINUE" to ::continueWithoutArt)
        })
    }

    private fun artMessage(): String {
        if (art != Art.RUNNING || sceneryPass.total == 0) return "Getting course pictures from your game for the title screen."
        val course = sceneryPass.current?.let { CourseNames.cupCourses.getOrNull(it) }?.let { CourseNames.display(it) }
        return "Getting course pictures from your game for the title screen.\n\n" +
            "Course ${minOf(sceneryPass.done + 1, sceneryPass.total)} of ${sceneryPass.total}" +
            (course?.let { "  ·  $it" } ?: "")
    }

    /** Setup's notification, kept in step with the screen; in the background it says it waits. */
    private fun notifyArt(paused: Boolean, force: Boolean = false) {
        if (art != Art.WAIT && art != Art.RUNNING) return
        val percent = artPercent()
        val now = android.os.SystemClock.uptimeMillis()
        if (paused) {
            if (artPausedNotified) return
            artPausedNotified = true
        } else if (!force && (percent == artNotified || now - artNotifiedAt < 500)) {
            return
        }
        artNotified = percent
        artNotifiedAt = now
        CourseArt.notify(this, percent, paused)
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
            // Under setup's screen nothing reaches the game.
            if (art != Art.OFF) return true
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

    companion object {
        /** Where course art starts on setup's bar (LauncherActivity: after extraction). */
        const val EXTRA_ART_BASE = "artBase"
        /** "Ready" stays up this long before the title shows. */
        private const val READY_SHOWN_MS = 700L
    }
}
