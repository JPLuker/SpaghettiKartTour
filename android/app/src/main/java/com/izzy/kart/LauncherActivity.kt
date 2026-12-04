package com.izzy.kart

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
 * again. Three steps, each named on screen: Checking ROM, Preparing, Ready.
 *
 * Nothing about the game is shipped in the APK: the ROM stays on the device and
 * the extraction runs here, on demand.
 */
class LauncherActivity : ComponentActivity() {

    private lateinit var root: LinearLayout
    private lateinit var heading: TextView
    private lateinit var status: TextView
    private lateinit var percent: TextView
    private lateinit var progress: SetupProgressBar
    private lateinit var steps: StepsView
    private lateinit var chooseButton: AngledButtonView
    private lateinit var retryButton: AngledButtonView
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
        if (::root.isInitialized) arrange()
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
            val stagingError = if (SetupJob.running) null else GameAssets.stageBundledAssets(this)
            runOnUiThread {
                if (stagingError != null) {
                    show(Step.FAILED, "Setup problem", stagingError)
                    chooseButton.visibility = View.GONE
                    retryButton.visibility = View.GONE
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
                    "This happens once, on this phone, and can take a few minutes. You can leave the app or lock " +
                        "the phone; it carries on.")
                if (state.percent >= 0) {
                    progress.isIndeterminate = false
                    progress.progress = state.percent
                    percent.text = "${state.percent}%"
                } else {
                    progress.isIndeterminate = true
                    percent.text = "Starting…"
                }
            }
            SetupJob.Phase.READY -> {
                show(Step.READY, "Ready", "Ready to race.")
                progress.isIndeterminate = false
                progress.progress = 100
                percent.text = "100%"
                if (!leaving) {
                    leaving = true
                    progress.postDelayed({ if (!isFinishing && !isDestroyed) startGame() }, 450)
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

    private val density get() = resources.displayMetrics.density
    private fun dp(value: Int) = (density * value).toInt()

    /** The wordmark over the website's gold wash and blue checkered band. */
    private inner class BrandHeader : View(this@LauncherActivity) {
        override fun onDraw(canvas: Canvas) {
            Brand.backdrop(canvas, width, height)
            val markW = minOf(width * 0.72f, dp(320).toFloat())
            val band = dp(16).toFloat()
            val markTop = ((height - band * 2.5f - Brand.wordmarkHeight(markW)) / 2f).coerceAtLeast(dp(12).toFloat())
            val used = Brand.wordmark(resources, canvas, width / 2f, markTop, markW)
            Brand.checkerBand(canvas, (markTop + used + band * 0.6f).coerceAtMost(height - band * 1.2f), band, width)
        }
    }

    /** The menus' deep blue, behind the panel. */
    private inner class MenuBackground : FrameLayout(this@LauncherActivity) {
        init { setWillNotDraw(false) }
        override fun onDraw(canvas: Canvas) = Brand.menuFallback(canvas, width, height)
    }

    /** A panel drawn like the menus' own (UiKit.panel). */
    private inner class Panel : LinearLayout(this@LauncherActivity) {
        init { setWillNotDraw(false) }
        override fun onDraw(canvas: Canvas) =
            UiKit.get(context).panel(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()))
    }

    /** Checking ROM · Preparing · Ready, the current one lit, the done ones ticked. */
    private inner class StepsView : View(this@LauncherActivity) {
        var current = -1
            set(value) { if (field != value) { field = value; invalidate() } }
        private val names = listOf("Checking ROM", "Preparing", "Ready")
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(30))
        override fun onDraw(canvas: Canvas) {
            val kit = UiKit.get(context)
            val cell = width / names.size.toFloat()
            names.forEachIndexed { i, name ->
                val color = when {
                    i == current -> Brand.GOLD
                    i < current -> Color.WHITE
                    else -> 0x80ffffff.toInt()
                }
                val label = if (i < current) "✓ $name" else name
                kit.label(canvas, label.uppercase(), cell * i + cell / 2, dp(20).toFloat(), dp(14).toFloat(), color,
                    kit.textBold, android.graphics.Paint.Align.CENTER, shadow = false)
            }
        }
    }

    private lateinit var header: BrandHeader
    private lateinit var holderCard: View
    private lateinit var panel: ScrollView

    private fun buildUi() {
        val kit = UiKit.get(this)
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = kit.text
        }
        header = BrandHeader()
        val card = Panel().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(22))
        }
        steps = StepsView()
        card.addView(steps, LinearLayout.LayoutParams(-1, -2))
        heading = label("", 32f, Color.WHITE).apply {
            typeface = kit.display
            setPadding(0, dp(8), 0, dp(6))
        }
        card.addView(heading)
        status = label("", 16f, Color.WHITE)
        card.addView(status)
        // Real progress, readable at a glance: a thick gold bar on a clear
        // track, and the percentage large beside the heading's colour.
        percent = label("", 30f, Brand.GOLD).apply {
            typeface = kit.display
            setPadding(0, dp(14), 0, dp(2))
        }
        card.addView(percent)
        progress = SetupProgressBar(this)
        card.addView(progress, LinearLayout.LayoutParams(-1, dp(18)).apply { topMargin = dp(6) })
        // One obvious way to pick the file; Retry only after a failed extraction.
        chooseButton = AngledButtonView(this, "CHOOSE ROM FILE", UiKit.Style.PRIMARY).apply {
            setOnClickListener { pickRom.launch(arrayOf("*/*")) }
        }
        retryButton = AngledButtonView(this, "RETRY", UiKit.Style.PRIMARY).apply {
            setOnClickListener { begin(null) }
        }
        card.addView(retryButton, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(18) })
        card.addView(chooseButton, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(12) })
        card.addView(label("Unofficial fan project built on SpaghettiKart. Not affiliated with Nintendo.", 12f,
            Color.WHITE).apply { setPadding(0, dp(16), 0, 0); alpha = 0.7f })

        val holder = MenuBackground().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        holder.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        holderCard = card
        panel = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Brand.NAVY)
            addView(holder)
        }
        root = LinearLayout(this).apply { setBackgroundColor(Brand.NAVY) }
        root.addView(header)
        root.addView(panel)
        arrange()

        setContentView(root)
        root.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            view.setPadding(insets.systemWindowInsetLeft, 0, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
    }

    /** Wordmark above the panel in portrait, beside it in landscape. */
    private fun arrange() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        root.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        // Portrait: a shorter header with the card right under it (it used to
        // float in the middle of the space left, far below the logo).
        header.layoutParams = if (landscape) LinearLayout.LayoutParams(0, -1, 1f)
        else LinearLayout.LayoutParams(-1, 0, 0.3f)
        if (::holderCard.isInitialized) {
            holderCard.layoutParams = FrameLayout.LayoutParams(-1, -2,
                if (landscape) Gravity.CENTER_VERTICAL else Gravity.TOP)
        }
        panel.layoutParams = if (landscape) LinearLayout.LayoutParams(0, -1, 1.1f)
        else LinearLayout.LayoutParams(-1, 0, 1f)
        header.invalidate()
    }

    private enum class Step { BUSY, CHOOSE, CHECKING, EXTRACTING, READY, FAILED, FAILED_ROM }

    /** One state at a time: the heading names it, and only its own controls show. */
    private fun show(step: Step, title: String, message: String) {
        heading.text = title
        status.text = message
        val working = step == Step.CHECKING || step == Step.EXTRACTING || step == Step.BUSY
        steps.visibility = if (step == Step.BUSY) View.INVISIBLE else View.VISIBLE
        steps.current = when (step) {
            Step.CHECKING -> 0
            Step.EXTRACTING -> 1
            Step.READY -> 2
            else -> -1
        }
        percent.visibility = if (step == Step.EXTRACTING || step == Step.READY) View.VISIBLE else View.GONE
        progress.visibility = if (working || step == Step.READY) View.VISIBLE else View.GONE
        if (step == Step.BUSY || step == Step.CHECKING) progress.isIndeterminate = true
        val choosing = step == Step.CHOOSE || step == Step.FAILED_ROM || step == Step.FAILED
        chooseButton.visibility = if (choosing) View.VISIBLE else View.GONE
        chooseButton.label = if (step == Step.FAILED) "CHOOSE ROM AGAIN" else "CHOOSE ROM FILE"
        chooseButton.style = if (step == Step.FAILED) UiKit.Style.GLASS else UiKit.Style.PRIMARY
        retryButton.visibility =
            if (step == Step.FAILED && GameAssets.romFile(this).isFile) View.VISIBLE else View.GONE
        if (working) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun startGame() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private val romInstructions: String
        get() = "Choose a compatible ROM dump from your own legally acquired copy of Mario Kart 64."

    private companion object {
        const val ASKED_NOTIFICATIONS = "askedSetupNotifications"
    }
}
