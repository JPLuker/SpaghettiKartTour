package com.izzy.kart

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.concurrent.thread

/**
 * Setup, in the look of the game's own menus: unpack the bundled game files,
 * take a ROM from the player, and get the game ready from it.
 *
 * The work itself is [SetupJob], run by [SetupService] in the foreground: it
 * carries on with this screen closed, the app in the background or the phone
 * locked, and reopening this screen shows where it is instead of starting it
 * again. The steps are named on screen (SetupScreenView): Checking ROM,
 * Preparing, Course art, Ready. Course art is made by the game itself, so
 * once extraction is really under way MainActivity takes over the same
 * screen (it has to exist before the app may be in the background, because
 * Android doesn't let a background app open a screen): it shows the rest of
 * extraction, then starts the game off screen for the art (CourseArt).
 *
 * Nothing about the game is shipped in the APK: the ROM stays on the device and
 * the extraction runs here, on demand.
 */
class LauncherActivity : ComponentActivity() {

    private lateinit var screen: SetupScreenView
    private var stopObserving: (() -> Unit)? = null
    private var staged = false
    private var leaving = false

    private val pickRom =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) begin(uri)
        }

    /** Asked once, on the way into setup. Either answer is fine: the screen shows progress too. */
    private val notifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> pendingStart?.invoke() }
    private var pendingStart: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TourSettings(this).orient()
        buildUi()
        prepare()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::screen.isInitialized) screen.arrange()
    }

    override fun onResume() {
        super.onResume()
        // Coming back (from the notification, recents, a locked phone): show
        // the job as it is now; never start another.
        if (staged && stopObserving == null) attach()
    }

    override fun onPause() {
        stopObserving?.invoke()
        stopObserving = null
        super.onPause()
    }

    /**
     * Unpacks the bundled game files, then decides what still has to happen:
     * nothing (start the game), follow a job already running, carry on with an
     * already-imported ROM, or ask for one. The unpacking moves tens of
     * megabytes out of the APK, so it cannot run on the main thread.
     */
    private fun prepare() {
        show(Step.BUSY, "Getting ready", getString(R.string.launcher_preparing))
        thread(name = "mk64-prepare") {
            // A running job owns the files; don't touch them under it.
            val stagingError = if (SetupJob.busy) null else GameAssets.stageBundledAssets(this)
            // Course art (framed stills for the menus) follows extraction on the
            // same bar when the menus still need it. Already extracted (an
            // upgrade): the game does only the art, on a bar of its own from 0.
            CourseArt.follows = (SetupJob.running || !GameAssets.isExtracted(this)) && CourseArt.needed(this)
            runOnUiThread {
                if (stagingError != null) {
                    show(Step.FAILED, "Setup problem", stagingError)
                    screen.button(screen.primary, null)
                    screen.button(screen.secondary, null)
                    return@runOnUiThread
                }
                staged = true
                when {
                    SetupJob.running -> attach()
                    GameAssets.isExtracted(this) -> startGame()
                    SetupJob.state.phase == SetupJob.Phase.FAILED -> attach()
                    // Imported before (the app was closed mid-extraction): carry on.
                    GameAssets.romFile(this).isFile -> begin(null)
                    else -> show(Step.CHOOSE, "Choose ROM", romInstructions)
                }
            }
        }
    }

    /** Follows the job: every change of it redraws this screen. */
    private fun attach() {
        stopObserving?.invoke()
        stopObserving = SetupJob.observe { state -> render(state) }
    }

    private fun render(state: SetupJob.State) {
        when (state.phase) {
            SetupJob.Phase.IDLE -> if (!GameAssets.isExtracted(this)) show(Step.CHOOSE, "Choose ROM", romInstructions)
            SetupJob.Phase.CHECKING -> show(Step.CHECKING, "Checking ROM", "Making sure it's a supported Mario Kart 64 dump…")
            SetupJob.Phase.EXTRACTING -> {
                show(Step.EXTRACTING, "Preparing your game",
                    if (CourseArt.follows && CourseArt.handoff) EXTRACTING_WITH_ART else EXTRACTING_ONLY)
                screen.setProgress(CourseArt.overall(state.percent))
                // With course art to follow, the game screen carries on from here as
                // soon as the ROM is plainly extracting (not one that fails at once).
                if (CourseArt.follows && CourseArt.handoff && state.percent >= HANDOFF_PERCENT && !leaving) {
                    leaving = true
                    startGame()
                }
            }
            SetupJob.Phase.ART -> if (!leaving) {
                leaving = true
                startGame()
            }
            SetupJob.Phase.READY -> {
                if (CourseArt.follows) {
                    // The game opens on this same screen and carries on from here.
                    show(Step.ART, "Preparing course art", ART_MESSAGE)
                    screen.setProgress(CourseArt.ART_START)
                } else {
                    show(Step.READY, "Ready", "Ready to race.")
                    screen.setProgress(100)
                }
                if (!leaving) {
                    leaving = true
                    screen.postDelayed({ if (!isFinishing && !isDestroyed) startGame() },
                        if (CourseArt.follows) 150L else 450L)
                }
            }
            SetupJob.Phase.FAILED -> if (state.romRefused) {
                show(Step.FAILED_ROM, "Choose ROM", "${state.message ?: "That file can't be used."}\n\n$romInstructions")
            } else {
                show(Step.FAILED, "Setup stopped",
                    "${state.message ?: "Extraction failed."}\n\nRetry carries on with the ROM you chose, or choose it again.")
            }
        }
    }

    /** Starts the job (checking [rom] first, if given), after asking once about notifications. */
    private fun begin(rom: Uri?) {
        SetupJob.clearFailure()
        val go = {
            pendingStart = null
            runCatching { SetupService.start(this, rom) }
                .onFailure { show(Step.FAILED, "Setup stopped", "Setup couldn't start: ${it.message}. Tap Retry.") }
            attach()
        }
        val prefs = getSharedPreferences("com.izzy.kart.prefs", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean(ASKED_NOTIFICATIONS, false) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply()
            pendingStart = go
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            go()
        }
    }

    private fun buildUi() {
        screen = SetupScreenView(this)
        setContentView(screen)
    }

    private enum class Step { BUSY, CHOOSE, CHECKING, EXTRACTING, ART, READY, FAILED, FAILED_ROM }

    /** One state at a time: the heading names it, and only its own controls show. */
    private fun show(step: Step, title: String, message: String) {
        screen.heading.text = title
        screen.status.text = message
        val working = step == Step.CHECKING || step == Step.EXTRACTING || step == Step.BUSY || step == Step.ART
        screen.steps.visibility = if (step == Step.BUSY) View.INVISIBLE else View.VISIBLE
        screen.steps.current = when (step) {
            Step.CHECKING -> SetupScreenView.STEP_CHECKING
            Step.EXTRACTING -> SetupScreenView.STEP_PREPARING
            Step.ART -> SetupScreenView.STEP_ART
            Step.READY -> SetupScreenView.STEP_READY
            else -> -1
        }
        if (step == Step.BUSY || step == Step.CHECKING) screen.setProgress(-1, "")
        if (!working && step != Step.READY) screen.setProgress(null)
        val choosing = step == Step.CHOOSE || step == Step.FAILED_ROM || step == Step.FAILED
        val pick = { pickRom.launch(arrayOf("*/*")) }
        if (step == Step.FAILED && GameAssets.romFile(this).isFile) {
            // One obvious way on: Retry with the ROM chosen, or choose it again.
            screen.button(screen.primary, "RETRY", UiKit.Style.PRIMARY) { begin(null) }
            screen.button(screen.secondary, "CHOOSE ROM AGAIN", UiKit.Style.GLASS, pick)
        } else if (choosing) {
            screen.button(screen.primary, if (step == Step.FAILED) "CHOOSE ROM AGAIN" else "CHOOSE ROM FILE",
                UiKit.Style.PRIMARY, pick)
            screen.button(screen.secondary, null)
        } else {
            screen.button(screen.primary, null)
            screen.button(screen.secondary, null)
        }
        if (working) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun startGame() {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ART_BASE, if (CourseArt.follows) CourseArt.ART_START else 0))
        finish()
    }

    private val romInstructions: String
        get() = "Choose a compatible ROM dump from your own legally acquired copy of Mario Kart 64."

    internal companion object {
        const val ASKED_NOTIFICATIONS = "askedSetupNotifications"
        /** Extraction's own progress before the game screen takes setup over. */
        const val HANDOFF_PERCENT = 2
        const val EXTRACTING_ONLY = "This happens once, on this phone, and can take a few minutes. You can leave " +
            "the app or lock the phone; it carries on."
        /**
         * Until the game screen takes over (a few seconds in), leaving the app
         * stops course art from starting by itself: extraction still finishes,
         * and the art is made when the player comes back (SetupService).
         */
        const val EXTRACTING_WITH_ART = "This happens once, on this phone, and can take a few minutes. Stay a " +
            "moment until the next screen: after that you can leave the app or lock the phone and it all carries " +
            "on. If you leave sooner, the game files still finish, and the course pictures are made when you " +
            "come back."
        const val ART_MESSAGE = "Getting course pictures from your game for the title screen."
    }
}
