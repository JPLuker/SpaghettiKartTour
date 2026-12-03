package com.izzy.kart

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

    private lateinit var status: TextView
    private lateinit var chooseButton: Button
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

    /**
     * Unpacks the bundled game files, then decides what still has to happen:
     * nothing (start the game), extract an already-imported ROM, or ask for one.
     *
     * The unpacking moves tens of megabytes out of the APK, so it cannot run on
     * the main thread.
     */
    private fun prepare() {
        setBusy(true, getString(R.string.launcher_preparing))

        thread(name = "mk64-prepare") {
            val stagingError = GameAssets.stageBundledAssets(this)

            runOnUiThread {
                when {
                    // Nothing else will work without the bundled files, so
                    // leave the button disabled rather than invite a retry.
                    stagingError != null -> {
                        setBusy(false, stagingError)
                        chooseButton.isEnabled = false
                    }
                    GameAssets.isExtracted(this) -> startGame()
                    GameAssets.romFile(this).isFile -> extractRom()
                    else -> setBusy(false, romInstructions)
                }
            }
        }
    }

    private fun buildUi() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (density * value).toInt()
        val yellow = Color.rgb(255, 213, 61)
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(15, 35, 48), Color.rgb(7, 14, 23)))
        }
        val center = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(18))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(24, 39, 51))
                setStroke(dp(1), Color.rgb(57, 77, 89))
            }
        }
        val brand = label("SPAGHETTI KART  /  TOUR", 13f, yellow).apply {
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = .12f
        }
        card.addView(brand)
        heading = label("Prepare your game", 31f, Color.WHITE).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(4))
        }
        card.addView(heading)
        status = label("", 16f, Color.rgb(215, 227, 230))
        card.addView(status)
        percent = label("", 19f, yellow).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(percent)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(yellow)
            indeterminateTintList = ColorStateList.valueOf(yellow)
        }
        card.addView(progress, LinearLayout.LayoutParams(-1, dp(10)))
        chooseButton = Button(this).apply {
            text = "Choose ROM"
            setTextColor(Color.BLACK)
            backgroundTintList = ColorStateList.valueOf(yellow)
            setOnClickListener { pickRom.launch(arrayOf("*/*")) }
        }
        val actions = LinearLayout(this).apply { gravity = Gravity.END }
        actions.addView(Button(this).apply {
            text = "Settings"
            setOnClickListener { TourSettings(this@LauncherActivity).show() }
        })
        actions.addView(chooseButton)
        card.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        center.addView(card, LinearLayout.LayoutParams(minOf(dp(560), resources.displayMetrics.widthPixels - dp(40)), -2))
        scroll.addView(center)
        scroll.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            val width = minOf(dp(560), r - l - dp(40))
            if (width > 0 && card.layoutParams.width != width) {
                card.layoutParams = card.layoutParams.apply { this.width = width }
            }
        }
        setContentView(scroll)
    }

    private fun importRom(uri: Uri) {
        setBusy(true, getString(R.string.launcher_verifying))

        thread(name = "mk64-rom-import") {
            val result = runCatching {
                val target = GameAssets.romFile(this)
                val partial = File(target.parentFile, "${GameAssets.ROM_NAME}.part")
                partial.delete()

                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "The document provider did not open the file." }
                    FileOutputStream(partial).use { output ->
                        input.copyTo(output, COPY_BUFFER_BYTES)
                        output.fd.sync()
                    }
                }

                val sha1 = GameAssets.sha1Of(partial)
                if (sha1 != GameAssets.ROM_SHA1) {
                    partial.delete()
                    error(
                        "That is not the supported Mario Kart 64 (USA) ROM.\n\n" +
                            "Expected SHA-1 ${GameAssets.ROM_SHA1}\nGot      $sha1"
                    )
                }

                if (target.exists() && !target.delete()) {
                    error("Could not replace the previous ROM.")
                }
                check(partial.renameTo(target)) { "Could not store the ROM in the app's files directory." }
            }

            runOnUiThread {
                result.fold(
                    onSuccess = { extractRom() },
                    onFailure = {
                        setBusy(false, "${it.message ?: it}\n\n$romInstructions")
                    }
                )
            }
        }
    }

    private fun extractRom() {
        setBusy(true, getString(R.string.launcher_extracting))

        heading.text = "Build game archive"
        progress.isIndeterminate = false
        percent.visibility = View.VISIBLE
        percent.text = "0%"
        progress.progress = 0
        thread(name = "mk64-extract") {
            val error = runCatching {
                GameAssets.generateGameArchive(this) { value ->
                    runOnUiThread {
                        if (progress.progress < value && percent.visibility == View.VISIBLE) {
                            progress.progress = value
                            percent.text = if (value == 99) "99%" else "$value% · recipes read"
                            if (value == 99) status.text = "Finishing the game archive…"
                        }
                    }
                }
            }.getOrElse { it.message ?: "Extraction failed." }

            runOnUiThread {
                if (error == null) {
                    progress.progress = 100
                    percent.text = "100%"
                    status.text = "Ready to race."
                    progress.postDelayed({ if (!isFinishing && !isDestroyed) startGame() }, 450)
                } else {
                    setBusy(false, "$error\n\n$romInstructions")
                }
            }
        }
    }

    private fun setBusy(busy: Boolean, message: String) {
        heading.text = if (busy) "Prepare your game" else "Import your ROM"
        percent.visibility = View.GONE
        progress.isIndeterminate = true
        status.text = message
        chooseButton.isEnabled = !busy
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        if (busy) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun startGame() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** Spelled out from the real path so debug builds don't point at the release one. */
    private val romInstructions: String
        get() = "Choose your Mario Kart 64 (USA) .z64 file. The game assets are extracted once, on this device."

    private companion object {
        const val COPY_BUFFER_BYTES = 1 shl 17
    }
}
