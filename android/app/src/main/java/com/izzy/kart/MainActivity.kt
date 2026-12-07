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
    private external fun setArtMute(muted: Boolean)
    private external fun requestFrame(hideFrames: Int, afterSwaps: Int)
    private external fun takeFrame(size: IntArray): ByteArray?
    private external fun frameCount(): Int
    override fun getLibraries() = arrayOf("SDL2", "Spaghettify")
    override fun setOrientationBis(w: Int, h: Int, resizable: Boolean, hint: String?) = settings.orient()

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = TourSettings(this)
        super.onCreate(savedInstanceState)
        if (mBrokenLibraries) return
        SetupJob.hostAlive = true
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
        // Framed course stills for the menus come from setup's capture pass
        // (CourseArt, SceneryPass): once, under the setup screen, never from a race.
        beginCourseArt()
        if (SetupJob.running && !SDLActivity.isDetached()) {
            // Taken over mid-extraction, but the game can't draw off screen on
            // this phone: setup's own screen finishes extraction instead.
            CourseArt.handoff = false
            backToSetup()
            return
        }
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
        // Setup's course art: the game draws off screen and carries on in the
        // background or with the phone locked, so this keeps going too.
        val offscreen = SDLActivity.isDetached()
        if (offscreen && !gameStarted()) {
            hostSetup()
            return
        }
        if (!active && !offscreen) {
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
        runCourseArt()
        if (offscreen) {
            // Under setup's screen: nothing to touch, nothing to drive.
            driving = false
            manualHeld = false
            reverseHeld = false
            revHeld = false
            captureScene()
            ui.update(state, false)
            send()
            keepDetached(active)
            return
        }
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
        showPrompts()
    }

    // ---- After setup: the tutorial offer and tester updates (StartupPrompts) ----

    private val prompts by lazy { StartupPrompts(PrefsPromptStore(getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE))) }
    /** A verified newer tester build the startup check found, waiting for a calm moment. */
    @Volatile private var updateOffer: TesterUpdates.Check.Available? = null
    private var promptUp = false
    private var promptScreen = -1
    private var promptScreenSince = 0L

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
        // Calm: setup and course art over, in front (no Settings, Achievements or
        // update dialog has the focus), no race, and the screen still for a moment.
        val calm = !promptUp && art == Art.OFF && !SetupJob.busy && !driving && !state.scenery && !state.practice &&
            resumed && hasWindowFocus() && now - promptScreenSince >= PROMPT_SETTLE_MS
        val moment = StartupPrompts.Moment(state.screen, calm)
        if (prompts.tutorialDue(moment)) {
            offerTutorial()
            return
        }
        val offer = updateOffer
        if (offer != null && prompts.updateDue(moment)) {
            updateOffer = null
            prompts.offered(offer.manifest.versionCode)
            TesterUpdateDialog(this).offer(offer)
        }
    }

    /** Once per install, on Game Select after setup: Practice Drive is the tutorial. */
    private fun offerTutorial() {
        prompts.tutorialOffered()
        promptUp = true
        val dialog = android.app.AlertDialog.Builder(this, R.style.TourDialog)
            .setTitle("New to Kart Tour?")
            .setMessage("A short guided drive shows you steering, drifting and items. Nothing counts, and you can " +
                "stop any time.\n\nIt's always in Game Select as Practice Drive.")
            .setPositiveButton("START TUTORIAL") { _, _ -> tourGoal(S.GOAL_PRACTICE, 0, false) }
            .setNegativeButton("NOT NOW", null)
            .create()
        dialog.setOnDismissListener { promptUp = false }
        dialog.show()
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
     * Capture only during setup's off-screen scenic pass. Ordinary races never
     * add arbitrary grid or gameplay frames to the menu rotation.
     */
    private fun captureScene() {
        val raceState = if (state.screen == S.RACE || state.screen == S.PAUSED) state.raceState else 0
        if (state.screen != S.RACE || raceState != S.RACE_STAGING || state.started) sceneSerial++
        val now = android.os.SystemClock.uptimeMillis()
        pendingScene?.let { pending ->
            val size = IntArray(2)
            val frame = runCatching { takeFrame(size) }.getOrNull()
            when {
                frame != null -> {
                    pendingScene = null
                    if (pending.serial == sceneSerial) SceneStore.get(this).save(frame, size[0], size[1], pending.course)
                }
                now - pending.askedAt > 1500 -> pendingScene = null // the grid was left first: next race
            }
        }
        if (raceState == 0 || raceState == S.RACE_SETUP) {
            sceneTried = false
            stagingSince = 0L
            return
        }
        if (sceneTried || !state.scenery || state.screen != S.RACE || raceState != S.RACE_STAGING || state.started) return
        if (stagingSince == 0L) stagingSince = now
        if (now - stagingSince < 400) return
        sceneTried = true
        val course = runCatching { tourNames(2).getOrNull(0) }.getOrNull() ?: return
        val store = SceneStore.get(this)
        if (store.has(course, gamePortrait()) && store.usable(course, gamePortrait())) return
        pendingScene = PendingScene(course, sceneSerial, now)
        requestFrame(12, 4)
    }

    private class PendingScene(val course: String, val serial: Int, val askedAt: Long)
    private var pendingScene: PendingScene? = null

    /** The shape the game draws at: the off-screen surface's, or the screen's. */
    private fun gamePortrait(): Boolean {
        offscreen?.let { return it.height > it.width }
        val surface = SDLActivity.mSurface
        return if (surface != null && surface.width > 0) surface.height > surface.width else CourseArt.portrait(this)
    }

    // ---- Off screen: where the game draws during setup's course art ------------

    /** The game's off-screen surface while detached (SDLActivity.prepareDetached). */
    private var offscreen: OffscreenSurface? = null
    private var attachAskedAt = 0L
    private var attachFrames = -1
    private var attachStillSince = 0L

    private fun gameStarted() = SDLActivity.mSDLThread != null

    /**
     * The game is set to draw off screen before it starts, whenever setup's
     * course art is still to do: then it runs whatever the activity does. The
     * size is the screen's own pixels, always landscape: every still is framed
     * by the showcase camera for the menus' wide picture cards, so it is shot
     * wide whichever way the phone is held (a tall frame would need cropping to
     * a narrow band). Moving onto the screen afterwards is an ordinary size
     * change, as when the phone is turned.
     */
    private fun prepareOffscreen(): Boolean {
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealMetrics(metrics)
        val long = maxOf(metrics.widthPixels, metrics.heightPixels)
        val short = minOf(metrics.widthPixels, metrics.heightPixels)
        if (long <= 0) return false
        val surface = OffscreenSurface(long, short)
        val target = surface.surface
        if (target == null) {
            surface.release()
            artNote("no off-screen surface; course art needs the app open")
            return false
        }
        offscreen = surface
        SDLActivity.prepareDetached(target)
        return true
    }

    /** Starts the game off screen once setup's files are there. */
    private fun startOffscreenGame() {
        val surface = offscreen ?: return
        if (gameStarted() || SetupJob.running || !GameAssets.isExtracted(this)) return
        artNote("game starting off screen at ${surface.width}x${surface.height}")
        SDLActivity.startDetached(surface.width, surface.height)
    }

    /**
     * While setup still extracts (LauncherActivity handed over early so the
     * art can follow in the background): its progress, on the same screen.
     */
    private fun hostSetup() {
        val job = SetupJob.state
        when (job.phase) {
            SetupJob.Phase.FAILED -> ui.setupCover(TourUi.ArtCover(SetupScreenView.STEP_PREPARING, "Setup stopped",
                job.message ?: "Extraction failed.", null, "CONTINUE" to ::backToSetup))
            SetupJob.Phase.CHECKING, SetupJob.Phase.EXTRACTING, SetupJob.Phase.IDLE ->
                ui.setupCover(TourUi.ArtCover(SetupScreenView.STEP_PREPARING, "Preparing your game",
                    "This happens once, on this phone, and can take a few minutes. You can leave the app or lock " +
                        "the phone; it carries on, course art included.",
                    CourseArt.overall(job.percent).takeIf { it >= 0 }))
            else -> {
                coverArt()
                startOffscreenGame()
            }
        }
    }

    private fun backToSetup() {
        startActivity(android.content.Intent(this, LauncherActivity::class.java))
        finish()
    }

    /**
     * Detached, every refresh: the game runs while the art needs it (and while
     * the player may still retry it); otherwise it waits, and once the art is
     * over and the app is in front, it moves onto the screen.
     */
    private fun keepDetached(active: Boolean) {
        val working = art == Art.WAIT || art == Art.RUNNING || (art == Art.FAILED && active)
        if (working) {
            attachAskedAt = 0L
            SDLActivity.setDetachedPaused(false)
            return
        }
        if (!active || art != Art.OFF) {
            attachAskedAt = 0L
            SDLActivity.setDetachedPaused(true)
            return
        }
        // Over and in front: let the game stop, wait until it has (no frame
        // for a moment), then hand it the screen's own surface.
        val now = android.os.SystemClock.uptimeMillis()
        val frames = runCatching { frameCount() }.getOrDefault(0)
        if (attachAskedAt == 0L) {
            attachAskedAt = now
            attachFrames = frames
            attachStillSince = now
            SDLActivity.setDetachedPaused(true)
            return
        }
        if (frames != attachFrames) {
            attachFrames = frames
            attachStillSince = now
        }
        if (now - attachStillSince < ATTACH_STILL_MS && now - attachAskedAt < ATTACH_LIMIT_MS) return
        attachAskedAt = 0L
        artNote("game moved onto the screen")
        SDLActivity.attach()
        val done = offscreen
        offscreen = null
        handler.postDelayed({ done?.release() }, 500)
    }

    // ---- Setup's last step: course art for the title (CourseArt, SceneryPass) --

    private val prefs by lazy { getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE) }
    private val sceneryPass by lazy {
        SceneryPass(SceneryPass.DEFAULT_COURSES) { value ->
            val course = CourseNames.cupCourses.getOrNull(value) ?: return@SceneryPass true
            SceneStore.get(this).usable(course, gamePortrait())
        }
    }

    private enum class Art { OFF, WAIT, RUNNING, READY, FAILED }
    private var art = Art.OFF
    /** Where course art starts on setup's bar: after extraction (85) or on its own (0). */
    private var artBase = 0
    /** The art's own clock (it runs whether or not the app is in front). */
    private var artClock = 0L
    private var artTickAt = 0L
    private var artReadyAt = 0L
    /** Course art right after extraction (first setup), rather than on its own after an update. */
    private var artWithSetup = false
    /** "Skip for now" was tapped: the pass is walking the game back to the title. */
    private var artSkipping = false

    /**
     * Decided before the game shows anything: if the title still needs course
     * art, setup's screen covers the game from the start (the title is never
     * seen first), the pass runs once the game's menus are up, and the screen
     * comes off back on the title, which waits for Play.
     */
    private fun beginCourseArt() {
        if (!CourseArt.needed(this) && !SetupJob.running) return
        artBase = if (SetupJob.running) CourseArt.ART_START
            else intent?.getIntExtra(EXTRA_ART_BASE, 0)?.coerceIn(0, 99) ?: 0
        artWithSetup = SetupJob.running || artBase > 0
        artSkipping = false
        art = Art.WAIT
        artClock = 0L
        artTickAt = 0L
        if (prepareOffscreen()) {
            artNote("off screen: carries on in the background and with the phone locked")
        }
        // Course art on its own (setup already done): setup's job keeps the
        // app going in the background, with the one notification.
        if (!SetupJob.busy) SetupService.startArt(this)
        setArtMute(true)
        if (SDLActivity.isDetached()) {
            if (SetupJob.running) hostSetup() else startOffscreenGame()
        }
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
        when (art) {
            Art.WAIT -> if (state.screen in setOf(S.TITLE, S.MODE_MENU, S.DRIVER, S.COURSE_MENU)) {
                CourseArt.started(this)
                if (sceneryPass.start(artClock)) {
                    art = Art.RUNNING
                    artNote("preparing ${sceneryPass.total} course(s), try ${CourseArt.attempts(this)}")
                } else {
                    finishCourseArt(emptyList())
                }
            } else if (ArtPolicy.waitedTooLong(artClock)) {
                // The game's menus never came up for it: counted as a try, and on to the game.
                artNote("the menus didn't come up in time (screen ${state.screen}); going on without course art")
                CourseArt.started(this)
                finishCourseArt(CourseArt.missing(this))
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
            }
            else -> {}
        }
        coverArt()
        if (art == Art.WAIT || art == Art.RUNNING) SetupJob.artProgress(artPercent())
    }

    private fun finishCourseArt(failed: List<Int>) {
        // Whatever was still queued for the menus is dropped: the title waits for Play.
        menuAction(0)
        CourseArt.finished(this, failed)
        setArtMute(false)
        if (failed.isEmpty()) {
            artNote("done, back on the title (screen ${state.screen})")
            art = Art.READY
            artReadyAt = artClock
            SetupJob.artDone(null)
        } else if (!ArtPolicy.askAfterFailure(artWithSetup)) {
            // An update: straight on to the menus (cup cards for the courses with
            // no still), nothing to tap, nothing left in the shade. A later start
            // tries the missing ones again while CourseArt allows.
            artNote("${failed.size} course(s) got no picture: ${CourseArt.lastFailed(this)}; on to the menus" +
                (if (artSkipping) " (skipped)" else ""))
            art = Art.OFF
            artSkipping = false
            SetupJob.artDone(null)
            CourseArt.clearNotification(this)
        } else {
            artNote("${failed.size} course(s) got no picture: ${CourseArt.lastFailed(this)} (screen ${state.screen})")
            art = Art.FAILED
            SetupJob.artDone("Couldn't get pictures of ${CourseArt.lastFailed(this).ifEmpty { "some courses" }}. " +
                "Open the game to retry or continue.")
        }
    }

    /** "Skip for now" (an update's stills only): back to the title, then the menus. */
    private fun skipCourseArt() {
        when (art) {
            Art.WAIT -> {
                artNote("skipped before the first course")
                artSkipping = true
                CourseArt.started(this)
                finishCourseArt(CourseArt.missing(this))
            }
            Art.RUNNING -> if (!artSkipping) {
                artNote("skipped; going back to the title")
                artSkipping = true
                sceneryPass.abandon(artClock)
            }
            else -> {}
        }
        coverArt()
    }

    private fun retryCourseArt() {
        artNote("retry")
        artSkipping = false
        art = Art.WAIT
        setArtMute(true)
        SetupService.startArt(this)
        coverArt()
    }

    private fun continueWithoutArt() {
        artNote("continued without the rest; the title keeps its brand fallback for them")
        CourseArt.givenUp(this)
        art = Art.OFF
        setArtMute(false)
        CourseArt.clearNotification(this)
        coverArt()
    }

    private fun coverArt() {
        val step = SetupScreenView.STEP_ART
        ui.setupCover(when (art) {
            Art.OFF -> null
            Art.WAIT, Art.RUNNING -> TourUi.ArtCover(step, "Preparing course art", artMessage(), artPercent(),
                secondary = if (ArtPolicy.skippable(artWithSetup) && !artSkipping) "SKIP FOR NOW" to ::skipCourseArt else null)
            Art.READY -> TourUi.ArtCover(SetupScreenView.STEP_READY, "Ready", "Ready to race.", 100)
            Art.FAILED -> TourUi.ArtCover(step, "Course art incomplete",
                "Couldn't get pictures of ${CourseArt.lastFailed(this).ifEmpty { "some courses" }}. Retry, or " +
                    "continue: the menus show the pictures they have, and the cup card for the rest.",
                null, "RETRY" to ::retryCourseArt, "CONTINUE" to ::continueWithoutArt)
        })
    }

    private fun artMessage(): String {
        if (artSkipping) return "Skipped for now. Going back to the menu…"
        val lead = "Getting course pictures from your game for the menus." +
            if (SDLActivity.isDetached()) " You can leave the app or lock the phone; it carries on." else ""
        if (art != Art.RUNNING || sceneryPass.total == 0) return lead
        val course = sceneryPass.current?.let { CourseNames.cupCourses.getOrNull(it) }?.let { CourseNames.display(it) }
        return "$lead\n\n" +
            "Course ${minOf(sceneryPass.done + 1, sceneryPass.total)} of ${sceneryPass.total}" +
            (course?.let { "  ·  $it" } ?: "")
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
        if (SDLActivity.isDetached()) {
            // Setup's course art carries on in the background (the watcher keeps
            // running); its own runs are never paused like a race.
            super.onPause()
            return
        }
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
        SetupJob.hostAlive = false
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
        /** Where course art starts on setup's bar (LauncherActivity: after extraction). */
        const val EXTRA_ART_BASE = "artBase"
        /** A screen is still this long before a prompt may come up on it. */
        const val PROMPT_SETTLE_MS = 700L
        /** "Ready" stays up this long before the title shows. */
        private const val READY_SHOWN_MS = 700L
        /** No new frame for this long: the game has stopped and may change surfaces. */
        private const val ATTACH_STILL_MS = 300L
        private const val ATTACH_LIMIT_MS = 4000L
    }
}
