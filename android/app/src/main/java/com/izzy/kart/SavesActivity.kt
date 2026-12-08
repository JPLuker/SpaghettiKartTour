package com.izzy.kart

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.concurrent.thread

/**
 * Save manager: back saves up, restore them, or clear one out.
 *
 * The running game rewrites its EEPROM whenever it saves, so anything restored
 * here is only safe once the process has been through a restart — hence the
 * warning and the restart button rather than a silent hand-off.
 */
class SavesActivity : ComponentActivity() {

    private lateinit var listContainer: LinearLayout
    private lateinit var emptyLabel: TextView
    private var dirty = false

    private val importSaves =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            runInBackground("Importing…") { uris.mapNotNull { SaveStore.import(this, it) } }
        }

    /** Set just before the picker opens, since the contract carries only a filename. */
    private var pendingExport: SaveStore.Save? = null

    private val exportSave =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val save = pendingExport
            pendingExport = null
            if (uri == null) return@registerForActivityResult

            runInBackground("Exporting…") {
                listOfNotNull(
                    if (save != null) SaveStore.export(this, save, uri) else SaveStore.exportAll(this, uri)
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TourSettings(this).orient()
        buildUi()
        refresh()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SettingsScreen.BACKGROUND)
        }

        root.addView(TextView(this).apply {
            text = "Saves"
            setTextColor(Color.WHITE)
            textSize = 32f
            typeface = UiKit.get(context).display
        })

        root.addView(TextView(this).apply {
            text = "Records, ghosts and Controller Pak data. The game rewrites these as you play, " +
                "so restart after importing or it will save over what you restored."
            setTextColor(SUBTLE)
            textSize = 17f
            setPadding(0, dp(4), 0, dp(8))
        })

        emptyLabel = TextView(this).apply {
            text = "Nothing saved yet.\n\nPlay a race, or import a backup."
            setTextColor(SUBTLE)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(24))
        }
        root.addView(emptyLabel)

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)
        val actions = FlowRow(this, dp(8), dp(6)).apply { setPadding(0, dp(12), 0, 0) }
        actions.addView(button("Import") { importSaves.launch(arrayOf("*/*")) })
        actions.addView(button("Back up all") {
            pendingExport = null
            exportSave.launch(SaveStore.BUNDLE_NAME)
        })
        actions.addView(button("Restart game") { restartGame() })
        actions.addView(button("Done") { finish() })
        root.addView(actions)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(SettingsScreen.BACKGROUND)
            isFillViewport = true
            addView(root)
        }
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            val pad = dp(16)
            view.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom)
            insets
        }
        setContentView(scroll)
    }

    private fun refresh() {
        val saves = SaveStore.list(this)
        listContainer.removeAllViews()
        emptyLabel.visibility = if (saves.isEmpty()) View.VISIBLE else View.GONE

        saves.forEachIndexed { index, save -> listContainer.addView(row(save, index)) }
    }

    private fun row(save: SaveStore.Save, index: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(if (index % 2 == 0) ROW_EVEN else Color.TRANSPARENT)
        }

        val actions = FlowRow(this, dp(6), dp(4))
        val label = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        label.addView(TextView(this).apply {
            text = save.label
            setTextColor(Color.WHITE)
            textSize = 19f
        })
        label.addView(TextView(this).apply {
            text = "${save.file.name} · ${save.file.length()} bytes"
            setTextColor(SUBTLE)
            textSize = 15f
        })
        row.addView(label, 0)
        row.addView(actions)

        actions.addView(button("Export") {
            pendingExport = save
            exportSave.launch(save.file.name)
        })
        actions.addView(button("Delete") { confirmDelete(save) })

        return row
    }

    private fun confirmDelete(save: SaveStore.Save) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${save.label}?")
            .setMessage("Records and ghosts in this file are gone for good. Exporting first keeps a copy.")
            .setPositiveButton("Delete") { _, _ ->
                val error = SaveStore.delete(save)
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                } else {
                    dirty = true
                }
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun runInBackground(message: String, work: () -> List<String>) {
        val progress = AlertDialog.Builder(this)
            .setMessage(message)
            .setCancelable(false)
            .show()

        thread(name = "saves-io") {
            val errors = runCatching(work).getOrElse { listOf(it.message ?: it.toString()) }

            runOnUiThread {
                progress.dismiss()
                if (errors.isEmpty()) {
                    dirty = true
                } else {
                    Toast.makeText(this, errors.joinToString("\n\n"), Toast.LENGTH_LONG).show()
                }
                refresh()
            }
        }
    }

    override fun finish() {
        if (dirty) {
            Toast.makeText(this, "Restart the game so it picks up the saves you changed.", Toast.LENGTH_LONG).show()
        }
        super.finish()
    }

    private fun restartGame() {
        val intent = Intent(this, LauncherActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 17f
        isAllCaps = false
        minWidth = dp(48)
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        typeface = UiKit.get(context).textBold
        setTextColor(Brand.NAVY)
        backgroundTintList = android.content.res.ColorStateList.valueOf(Brand.GOLD)
        setPadding(dp(10), dp(4), dp(10), dp(4))
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        val SUBTLE = SettingsScreen.HELP
        val ROW_EVEN = Color.argb(24, 255, 255, 255)
    }
}
