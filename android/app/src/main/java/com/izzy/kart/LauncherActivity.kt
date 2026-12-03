package com.izzy.kart

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

/**
 * First-run flow: unpack the bundled game files, take a ROM from the user, and
 * turn it into mk64.o2r before handing off to the game.
 *
 * Nothing about the game is shipped in the APK — the ROM stays on the device
 * and the extraction runs here, on demand.
 */
class LauncherActivity : ComponentActivity() {

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var chooseButton: Button
    private lateinit var retryButton: Button
    private lateinit var percent: TextView
    private lateinit var heading: TextView
    private lateinit var progress: ProgressBar

    private val pickRom =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importRom(uri)
        }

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

    /**
     * Unpacks the bundled game files, then decides what still has to happen:
     * nothing (start the game), extract an already-imported ROM, or ask for one.
     *
     * The unpacking moves tens of megabytes out of the APK, so it cannot run on
     * the main thread.
     */
    private fun prepare() {
        show(Step.BUSY, "Getting ready", getString(R.string.launcher_preparing))

        thread(name = "mk64-prepare") {
            val stagingError = GameAssets.stageBundledAssets(this)

            runOnUiThread {
                when {
                    // Nothing else will work without the bundled files, so
                    // leave the button disabled rather than invite a retry.
                    stagingError != null -> {
                        show(Step.FAILED, "Setup problem", stagingError)
                        chooseButton.isEnabled = false
                        retryButton.visibility = View.GONE
                    }
                    GameAssets.isExtracted(this) -> startGame()
                    GameAssets.romFile(this).isFile -> extractRom()
                    else -> show(Step.CHOOSE, "Choose ROM", romInstructions)
                }
            }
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
            // Wordmark height is about 0.42 of its width; centre it above the band.
            val markTop = (height - band * 2.5f - markW * 0.42f) / 2f
            val used = Brand.wordmark(canvas, width / 2f, markTop.coerceAtLeast(dp(12).toFloat()), markW)
            Brand.checkerBand(canvas, (markTop + used + band * 0.6f).coerceAtMost(height - band * 1.2f), band, width)
        }
    }

    private lateinit var header: BrandHeader
    private lateinit var panel: ScrollView

    private fun buildUi() {
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
        }
        fun button(value: String, fill: Int, ink: Int, edge: Int) = Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 16f
            typeface = UiKit.get(this@LauncherActivity).textBold
            setTextColor(ink)
            minHeight = dp(48)
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(fill)
                setStroke(dp(2), edge)
            }
            setPadding(dp(18), 0, dp(18), 0)
        }
        header = BrandHeader()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(22))
            setBackgroundColor(PAPER)
        }
        heading = label("", 28f, Brand.NAVY).apply {
            typeface = UiKit.get(this@LauncherActivity).display
            textSize = 32f
            setPadding(0, 0, 0, dp(6))
        }
        card.addView(heading)
        status = label("", 16f, Brand.INK).apply { typeface = UiKit.get(this@LauncherActivity).text }
        card.addView(status)
        percent = label("", 20f, Brand.BLUE).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        }
        card.addView(percent)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Brand.RED)
            indeterminateTintList = ColorStateList.valueOf(Brand.RED)
            progressBackgroundTintList = ColorStateList.valueOf(Brand.GOLD)
        }
        card.addView(progress, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(8) })
        chooseButton = button("Choose ROM", Brand.RED, Color.WHITE, Brand.RED_DARK).apply {
            setOnClickListener { pickRom.launch(arrayOf("*/*")) }
        }
        retryButton = button("Try again", Color.WHITE, Brand.NAVY, Brand.NAVY).apply {
            setOnClickListener { extractRom() }
        }
        val actions = LinearLayout(this).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        fun gap() = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) }
        actions.addView(retryButton, LinearLayout.LayoutParams(-2, -2))
        actions.addView(chooseButton, gap())
        card.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        card.addView(label("Unofficial fan project built on SpaghettiKart. Not affiliated with Nintendo.", 12f,
            Brand.INK).apply { setPadding(0, dp(16), 0, 0); alpha = 0.75f })

        panel = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(PAPER)
            addView(card)
        }
        root = LinearLayout(this).apply { setBackgroundColor(PAPER) }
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

    /** Wordmark above the card in portrait, beside it in landscape. */
    private fun arrange() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        root.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        header.layoutParams = if (landscape) LinearLayout.LayoutParams(0, -1, 1f)
        else LinearLayout.LayoutParams(-1, 0, 0.5f)
        panel.layoutParams = if (landscape) LinearLayout.LayoutParams(0, -1, 1f)
        else LinearLayout.LayoutParams(-1, 0, 1f)
        header.invalidate()
    }

    private enum class Step { BUSY, CHOOSE, WORKING, FAILED }

    /** One state at a time: the heading names it, and only its own controls show. */
    private fun show(step: Step, title: String, message: String) {
        heading.text = title
        status.text = message
        percent.visibility = if (step == Step.WORKING) View.VISIBLE else View.GONE
        progress.visibility = if (step == Step.BUSY || step == Step.WORKING) View.VISIBLE else View.GONE
        progress.isIndeterminate = step == Step.BUSY
        chooseButton.isEnabled = step == Step.CHOOSE || step == Step.FAILED
        chooseButton.visibility = if (step == Step.CHOOSE || step == Step.FAILED) View.VISIBLE else View.GONE
        retryButton.visibility =
            if (step == Step.FAILED && GameAssets.romFile(this).isFile) View.VISIBLE else View.GONE
        if (step == Step.BUSY || step == Step.WORKING) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun importRom(uri: Uri) {
        show(Step.BUSY, "Checking your ROM", "Making sure it's a supported Mario Kart 64 dump…")

        thread(name = "mk64-rom-import") {
            val result = runCatching {
                val target = GameAssets.romFile(this)
                val partial = File(target.parentFile, "${GameAssets.ROM_NAME}.part")
                partial.delete()

                // Read the pick (never more than any N64 ROM could be), check
                // it, and store the canonical .z64 bytes. The picked file is
                // left exactly as it was.
                val bytes = contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "The file couldn't be opened." }
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(chunk)
                        if (read < 0) break
                        buffer.write(chunk, 0, read)
                        if (buffer.size() > RomImport.MAX_BYTES) error("That file is too big to be an N64 ROM.")
                    }
                    buffer.toByteArray()
                }
                val canonical = when (val checked = RomImport.check(bytes)) {
                    is RomImport.Result.Rejected -> error(checked.message)
                    is RomImport.Result.Ok -> checked.bytes
                }
                FileOutputStream(partial).use { output ->
                    output.write(canonical)
                    output.fd.sync()
                }
                if (target.exists() && !target.delete()) {
                    partial.delete()
                    error("Couldn't replace the previous ROM.")
                }
                check(partial.renameTo(target)) { "Couldn't store the ROM in the app's files." }
            }

            runOnUiThread {
                result.fold(
                    onSuccess = { extractRom() },
                    onFailure = {
                        show(Step.FAILED, "Choose ROM", "${it.message ?: it}\n\n$romInstructions")
                        // A bad pick leaves any earlier, verified ROM in place.
                    }
                )
            }
        }
    }

    private fun extractRom() {
        show(Step.WORKING, "Getting the game ready", "This happens once, on this phone, and can take a few minutes.")
        // No number until the extractor reports one: the bar fills from real progress.
        progress.isIndeterminate = true
        percent.text = "Starting…"
        var shown = -1
        thread(name = "mk64-extract") {
            val error = runCatching {
                GameAssets.generateGameArchive(this) { value ->
                    runOnUiThread {
                        if (value > shown && percent.visibility == View.VISIBLE) {
                            shown = value
                            progress.isIndeterminate = false
                            progress.progress = value
                            percent.text = "$value%"
                            if (value >= 99) status.text = "Almost ready…"
                        }
                    }
                }
            }.getOrElse { it.message ?: "Extraction failed." }

            runOnUiThread {
                if (error == null) {
                    progress.isIndeterminate = false
                    progress.progress = 100
                    percent.text = "100%"
                    status.text = "Ready to race."
                    progress.postDelayed({ if (!isFinishing && !isDestroyed) startGame() }, 450)
                } else {
                    show(Step.FAILED, "Couldn't get the game ready", "$error\n\nTry again, or choose your ROM again.")
                }
            }
        }
    }

    private fun startGame() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** Spelled out from the real path so debug builds don't point at the release one. */
    private val romInstructions: String
        get() = "Choose a compatible ROM dump from your own legally acquired copy of Mario Kart 64."

    private companion object {
        const val COPY_BUFFER_BYTES = 1 shl 17
        val PAPER = Color.rgb(0xff, 0xfe, 0xfa)
    }
}
