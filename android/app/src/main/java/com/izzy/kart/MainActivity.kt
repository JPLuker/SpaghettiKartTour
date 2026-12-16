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
    private val tiltInput = lazy { TiltSteering(this, { gesture.sensitivity }, { if (driving) send() }) }
    private val tilt by tiltInput
    private var tutorialControls: Int? = null
    private val activeControls get() = tutorialControls ?: settings.driftStyle
    private val tiltControls get() = activeControls == TourSettings.DRIFT_TILT
    private val steering: Int get() = if (tiltControls && tiltInput.isInitialized()) tilt.steer ?: gesture.steer
        else gesture.steer
    private var driving = false
    private var manualHeld = false
    private var pedalHeld = false
    private var reverseRequested = false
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
    private external fun updateTour(enabled: Boolean, steer: Int, drift: Boolean, item: Int, pedal: Boolean, rev: Boolean, wantsReverse: Boolean)
    private external fun tourState(): IntArray
    private external fun tourGoal(kind: Int, value: Int, confirm: Boolean)
    private external fun nativeChoosePause(option: Int)
    private external fun releaseTutorialStart()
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
        if (mBrokenLibraries) return
        settings.orient()
        ui = TourUi(this, host)
        ui.attach(GestureSurface(this, gesture, { driving }, ::send, ::menuAction))
        findViewById<ViewGroup>(android.R.id.content).addView(ui.root, FrameLayout.LayoutParams(-1, -1))
        // Opened with no game to run (a stale task, data cleared): setup decides.
        if (!GameAssets.isExtracted(this) && !SetupJob.busy) {
            startActivity(android.content.Intent(this, LauncherActivity::class.java))
            finish()
            return
        }
        // Setup is one flow (LauncherActivity): the game screen opens only once it is
        // done. Opened while it still runs (recents, a stale task): back to setup's screen.
        if (SetupJob.running) {
            backToSetup()
            return
        }
        // Cover the SDL surface before its first draw on a fresh install.
        // The title replaces the cover once the native screen is ready.
        if (prompts.tutorialPending()) ui.update(state, driving = false, holdStartup = true)
        // The game always fills the display. On a portrait screen the race
        // camera widens its view, and libultraship lays the 2D overlay (HUD,
        // titles, stock screens) out by the screen's width instead (see
        // android/patches), so nothing needs a letterboxed surface.
        // Tester builds with a saved token: a quiet look for a newer verified build.
        startUpdateCheck()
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
            if (tiltInput.isInitialized()) tilt.drive(false)
            manualHeld = false
            pedalHeld = false
            reverseRequested = false
            revHeld = false
            ui.releaseHeld()
            send()
            return
        }
        state = TourState(tourState())
        if (tutorialControls != null && (!state.practice ||
                (state.screen == S.RACE && state.raceState == S.RACE_SETUP))) {
            tutorialControls = null
            onSettingsChanged()
        }
        // Android races use the app controls (TourPad drops external controller input).
        val touchRace = state.screen == S.RACE && isTourRace()
        if (touchRace != driving) {
            gesture.reset()
            manualHeld = false
            pedalHeld = false
            reverseRequested = false
            revHeld = false
            ui.releaseHeld()
            ui.surface.clear()
        }
        driving = touchRace
        if (driving && tiltControls) tilt.drive(true)
        else if (tiltInput.isInitialized()) tilt.drive(false)
        checkAchievements()
        keepRaceLog()
        val now = android.os.SystemClock.uptimeMillis()
        if (state.practiceLoading || state.practice || now >= firstPracticeUntil) firstPracticeUntil = 0L
        val installed = installedVersionNotice
        val holdOnboarding = prompts.holdOnboardingCover(state.screen, installed?.code ?: 0L,
            installed?.updatedInstall == true, alphaNotice.pending())
        ui.update(state, driving, holdStartup = holdOnboarding || firstPracticeUntil != 0L)
        ui.coach(state, steering)
        send()
        showPrompts()
    }

    // ---- After setup: first-start onboarding and tester updates (StartupPrompts) ----

    private val prompts by lazy { StartupPrompts(PrefsPromptStore(getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE))) }
    /** A verified newer tester build the startup check found, waiting for a calm moment. */
    @Volatile private var updateOffer: TesterUpdates.Check.Available? = null
    private val alphaNotice by lazy { AlphaNotice(this) }
    private var promptUp = false
    private val installedVersionNotice by lazy { VersionNotice.installed(this) }
    private var socialDialog: android.app.Dialog? = null
    private var versionNotesDialog: android.app.Dialog? = null
    private var raceOnboarding: android.app.Dialog? = null
    private var promptScreen = -1
    private var promptScreenSince = 0L
    private var firstPracticeUntil = 0L

    /**
     * The quiet startup check, off the UI thread: only in a tester build with a
     * saved token, at most every StartupPrompts.CHECK_INTERVAL_MS. Nothing is
     * shown unless it finds a verified newer build; then it waits for a calm
     * moment (showPrompts). Settings > Check for updates is unchanged.
     */
    private fun startUpdateCheck() {
        val config = TesterUpdates.buildConfig()
        if (config.feedUrl.isBlank() || config.publicKeyHex.isBlank()) return
        val app = applicationContext
        kotlin.concurrent.thread(name = "tester-startup-check", isDaemon = true) {
            val hasToken = runCatching { TesterToken.read(app) != null }.getOrDefault(false)
            val now = System.currentTimeMillis()
            if (!prompts.checkDue(now, configured = true, hasToken = hasToken)) return@thread
            prompts.checked(now)
            val installed = runCatching { TesterInstall.installed(app) }.getOrNull() ?: return@thread
            val result = runCatching {
                TesterUpdates.check(config, installed, GitHubAccess.Transport({ TesterToken.read(app) }))
            }.getOrElse { TesterUpdates.Check.Offline(it.javaClass.simpleName) }
            // The kind of result only: never the feed's or the token's details.
            android.util.Log.i("SpaghettiKart", "Tester update: startup check: ${result.javaClass.simpleName}")
            prompts.offerFor(result, installed.versionCode)?.let { offer -> handler.post { updateOffer = offer } }
        }
    }

    /** Every on-screen refresh: brings up a due prompt once the screen has settled. */
    private fun showPrompts() {
        val now = android.os.SystemClock.uptimeMillis()
        if (state.screen != promptScreen) {
            promptScreen = state.screen
            promptScreenSince = now
        }
        // Calm: setup over, in front (no Settings, Achievements or
        // update dialog has the focus), no race, and the screen still for a moment.
        val calm = !promptUp && !SetupJob.busy && !state.busy && !driving && !state.practice && !state.practiceLoading &&
            resumed && hasWindowFocus() && now - promptScreenSince >= PROMPT_SETTLE_MS
        val moment = StartupPrompts.Moment(state.screen, calm)
        if (calm && prompts.afterTitleStart(state.screen) && alphaNotice.pending()) {
            promptUp = true
            alphaNotice.dialog(this) { promptUp = false }.show()
            return
        }
        if (prompts.tutorialDue(moment)) {
            showRaceOnboarding()
            return
        }
        val installed = installedVersionNotice
        if (installed != null && prompts.versionNotesDue(moment, installed.code, installed.updatedInstall)) {
            promptUp = true
            versionNotesDialog = installed.dialog(this) {
                versionNotesDialog = null
                promptUp = false
            }
            versionNotesDialog?.show()
            prompts.versionNotesShown(installed.code)
            return
        }
        val offer = updateOffer
        if (offer != null && prompts.updateDue(moment)) {
            updateOffer = null
            prompts.offered(offer.manifest.versionCode)
            TesterUpdateDialog(this).offer(offer)
        }
    }

    /** The first Game Select after setup; existing installs that saw the old offer stay untouched. */
    private fun showRaceOnboarding() {
        if (!NativeSettings.available()) return
        val prefs = getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE)
        val initial = TutorialOffer.Choice(
            NativeSettings.get(TutorialOffer.RULES_KEY, NativeSettings.INT, 0f).toInt(),
            NativeSettings.get(TutorialOffer.LEVEL_KEY, NativeSettings.INT, 1f).toInt(),
            prefs.getInt(TutorialOffer.CONTROL_KEY, TutorialOffer.DEFAULT_CONTROLS),
        )
        promptUp = true
        raceOnboarding = TutorialOffer.dialog(this, initial, selected = { choice, startTutorial ->
            choice.settings().forEach { (key, value) ->
                NativeSettings.set(key, NativeSettings.INT, value.toFloat())
            }
            prefs.edit().putInt(TutorialOffer.CONTROL_KEY, choice.controls).apply()
            onSettingsChanged()
            finishFirstRunPrompts()
            if (startTutorial) {
                // Keep covering Game Select until the native practice loading cover takes over.
                firstPracticeUntil = android.os.SystemClock.uptimeMillis() + FIRST_PRACTICE_HANDOFF_MS
                tourGoal(S.GOAL_PRACTICE, 0, false)
            }
        }, declined = { finishFirstRunPrompts() }, closed = {
            raceOnboarding = null
            promptUp = false
        })
        raceOnboarding?.show()
    }

    private fun finishFirstRunPrompts() {
        // First-run players already get guided setup; don't stack another
        // onboarding on top if their app was updated part way through setup.
        installedVersionNotice?.let { prompts.versionNotesShown(it.code) }
        prompts.tutorialOffered()
    }

    private fun send(item: Int = TourGesture.NONE) {
        if (item != TourGesture.NONE && driving) ui.itemGesture(item)
        // R only comes from the current layout's drift gesture or button,
        // never from ordinary touch steering or a tilt alone.
        val drift = if (gesture.tourDrift || gesture.tourSteering) gesture.drifting && !pedalHeld
            else (tiltControls || settings.driftButton) && manualHeld && !pedalHeld
        updateTour(driving, steering, drift, item, driving && pedalHeld,
            driving && revHeld && !state.started, driving && reverseRequested)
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

    private fun backToSetup() {
        startActivity(android.content.Intent(this, LauncherActivity::class.java))
        finish()
    }

    // ---- What the touch UI can ask of the game -------------------------------

    internal fun canPreviewTrophy(): Boolean =
        BuildConfig.TESTER_FEED_URL.isNotBlank() && state.screen == S.TITLE && !state.busy

    internal fun previewTrophy() {
        if (canPreviewTrophy()) tourGoal(S.GOAL_PREVIEW_PODIUM, 0, false)
    }

    internal fun onSettingsChanged() {
        setDrivingGuide(settings.drivingGuide)
        gesture.sensitivity = settings.steeringSensitivity / 100f
        if (gesture.tourDrift != (activeControls == TourSettings.DRIFT_TOUR) || gesture.tourSteering != (activeControls == TourSettings.DRIFT_TOUR_STEERING)) {
            // A switch of drift style drops every held touch, so nothing carries over.
            gesture.reset()
            if (::ui.isInitialized) ui.releaseHeld()
            manualHeld = false
            gesture.tourDrift = (activeControls == TourSettings.DRIFT_TOUR)
            gesture.tourSteering = (activeControls == TourSettings.DRIFT_TOUR_STEERING)
        }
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
            if (kind == S.GOAL_PRESS) {
                prompts.onMenuPress(state.screen, value)
                menuAction(value)
            } else tourGoal(kind, value, confirm)
        }

        override fun choosePause(option: Int) = nativeChoosePause(option)

        override fun names(kind: Int): Array<String> = tourNames(kind)

        override fun openSettings() = settings.show()
        override fun openSocial() {
            if (state.screen != S.TITLE || promptUp || socialDialog?.isShowing == true) return
            socialDialog = SocialPopup(this@MainActivity).dialog().apply {
                setOnDismissListener { socialDialog = null }
                show()
            }
        }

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
            if (driving && settings.driftSwipe && activeControls == TourSettings.DRIFT_CLASSIC) latchDrift()
        }

        override fun steerChanged() = send()

        override fun openAchievements() {
            AchievementsScreen(this@MainActivity, achievements.unlocked).show()
        }

        override fun rev(held: Boolean) {
            revHeld = held && driving
            send()
        }

        override fun pedal(held: Boolean, wantsReverse: Boolean) {
            pedalHeld = held && driving
            reverseRequested = pedalHeld && wantsReverse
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

        override val tutorialControlChoice get() = tutorialControls
        override fun chooseTutorialControls(style: Int) {
            if (!state.practice || state.screen != S.RACE || state.lights != 1 || tutorialControls != null) return
            tutorialControls = style
            gesture.reset()
            ui.releaseHeld()
            manualHeld = false
            revHeld = false
            onSettingsChanged()
            if (tiltInput.isInitialized()) tilt.drive(driving && tiltControls)
            send()
            releaseTutorialStart()
        }

        override val raceDiagnostics get() = settings.raceDiagnostics
        override val driftButton get() = settings.driftButton
        override val driftSwipe get() = settings.driftSwipe
        override val tourDrift get() = (activeControls == TourSettings.DRIFT_TOUR)
        override val tourSteering get() = (activeControls == TourSettings.DRIFT_TOUR_STEERING)
        override val tiltSelected get() = tiltControls
        override val tiltActive get() = tiltControls && tiltInput.isInitialized() && tilt.steer != null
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
            val installed = installedVersionNotice
            if (firstPracticeUntil != 0L || prompts.holdOnboardingCover(state.screen, installed?.code ?: 0L,
                    installed?.updatedInstall == true, alphaNotice.pending())) return true
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                when (state.screen) {
                    S.RACE -> if (ui.tutorialPickerShowing) tourGoal(S.GOAL_QUIT, 0, false) else menuAction(S.START)
                    S.PAUSED -> nativeChoosePause(0)
                    S.MODE_MENU, S.RESULTS, S.PODIUM -> ui.back()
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
        if (!::ui.isInitialized) return
        resumed = true
        SetupJob.hostVisible = !isFinishing
        if (SetupJob.hostVisible && !SetupJob.busy && GameAssets.isExtracted(this)) {
            SetupService.clearNotification(this)
        }
        onSettingsChanged()
        handler.removeCallbacks(watcher)
        handler.post(watcher)
    }

    override fun onPause() {
        resumed = false
        SetupJob.hostVisible = false
        if (!::ui.isInitialized) return super.onPause()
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

    override fun onDestroy() {
        if (tiltInput.isInitialized()) tilt.drive(false)
        socialDialog?.dismiss()
        socialDialog = null
        versionNotesDialog?.dismiss()
        versionNotesDialog = null
        raceOnboarding?.dismiss()
        raceOnboarding = null
        SetupJob.hostVisible = false
        handler.removeCallbacks(watcher)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (focus && ::settings.isInitialized) setDrivingGuide(settings.drivingGuide)
        refresh()
    }

    companion object {
        /** A screen is still this long before a prompt may come up on it. */
        const val PROMPT_SETTLE_MS = 700L
        private const val FIRST_PRACTICE_HANDOFF_MS = 5_000L
    }
}
