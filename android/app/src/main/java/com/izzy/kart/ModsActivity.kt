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
 * Mod manager: import, export, enable, delete and reorder what is in the mods
 * folder.
 *
 * Mods are read once when the game starts, so anything changed here takes
 * effect on the next launch — hence the restart button rather than pretending
 * it applied live.
 */
class ModsActivity : ComponentActivity() {

    private lateinit var listContainer: LinearLayout
    private lateinit var emptyLabel: TextView
    private var mods: MutableList<ModStore.Mod> = mutableListOf()
    private var dirty = false

    private val importArchives =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            runInBackground("Importing…") {
                uris.mapNotNull { ModStore.importArchive(this, it) }
            }
        }

    private val importFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@registerForActivityResult
            runInBackground("Importing folder…") {
                listOfNotNull(ModStore.importFolder(this, uri))
            }
        }

    /** Set just before the export picker opens, since the contract carries only a filename. */
    private var pendingExport: ModStore.Mod? = null

    private val exportMod =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val mod = pendingExport ?: return@registerForActivityResult
            pendingExport = null
            if (uri == null) return@registerForActivityResult
            runInBackground("Exporting…") { listOfNotNull(ModStore.export(this, mod, uri)) }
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
            text = "Mods"
            setTextColor(Color.WHITE)
            textSize = 32f
            typeface = UiKit.get(context).display
        })

        root.addView(TextView(this).apply {
            text = "Loaded top to bottom. A mod lower in the list overrides the ones above it."
            setTextColor(SUBTLE)
            textSize = 17f
            setPadding(0, dp(4), 0, dp(8))
        })

        emptyLabel = TextView(this).apply {
            text = "No mods yet. Import an .o2r, a .zip, or a mod folder."
            setTextColor(SUBTLE)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(24))
        }
        root.addView(emptyLabel)

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)
        val actions = FlowRow(this, dp(8), dp(6)).apply { setPadding(0, dp(12), 0, 0) }
        actions.addView(button("Import mod") { importArchives.launch(arrayOf("*/*")) })
        actions.addView(button("Import folder") { importFolder.launch(null) })
        actions.addView(button("Saves") { startActivity(Intent(this, SavesActivity::class.java)) })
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
        mods = ModStore.list(this).toMutableList()
        listContainer.removeAllViews()
        emptyLabel.visibility = if (mods.isEmpty()) View.VISIBLE else View.GONE

        mods.forEachIndexed { index, mod -> listContainer.addView(row(mod, index)) }
    }

    private fun row(mod: ModStore.Mod, index: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(if (index % 2 == 0) ROW_EVEN else ROW_ODD)
        }

        val actions = FlowRow(this, dp(6), dp(4))
        actions.addView(button("▲") { move(index, index - 1) }.apply { isEnabled = index > 0 })
        actions.addView(button("▼") { move(index, index + 1) }.apply { isEnabled = index < mods.size - 1 })

        val label = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        label.addView(TextView(this).apply {
            text = mod.name
            setTextColor(if (mod.enabled) Color.WHITE else SUBTLE)
            textSize = 19f
        })
        label.addView(TextView(this).apply {
            text = if (mod.enabled) mod.kind else "${mod.kind} · disabled"
            setTextColor(SUBTLE)
            textSize = 15f
        })
        row.addView(label, 0)
        row.addView(actions)

        actions.addView(button(if (mod.enabled) "Disable" else "Enable") {
            apply(ModStore.setEnabled(mod, !mod.enabled))
        })
        actions.addView(button("Export") {
            pendingExport = mod
            exportMod.launch(ModStore.exportName(mod))
        })
        actions.addView(button("Delete") { confirmDelete(mod) })

        return row
    }

    private fun move(from: Int, to: Int) {
        if (to !in mods.indices) return
        mods.add(to, mods.removeAt(from))
        apply(ModStore.applyOrder(mods))
    }

    private fun confirmDelete(mod: ModStore.Mod) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${mod.name}?")
            .setMessage("This removes it from the device. Exporting first keeps a copy.")
            .setPositiveButton("Delete") { _, _ -> apply(ModStore.delete(mod)) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Applies the result of a store operation: report the error, or refresh. */
    private fun apply(error: String?) {
        if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        } else {
            dirty = true
        }
        refresh()
    }

    /**
     * Imports and exports move real data around, so they run off the main
     * thread behind a blocking progress dialog.
     */
    private fun runInBackground(message: String, work: () -> List<String>) {
        val progress = AlertDialog.Builder(this)
            .setMessage(message)
            .setCancelable(false)
            .show()

        thread(name = "mods-io") {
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
            Toast.makeText(this, "Mod changes apply the next time the game starts.", Toast.LENGTH_LONG).show()
        }
        super.finish()
    }

    /**
     * Mods are read once during engine start-up, so the process has to go.
     * Relaunching through the launcher picks the new set up on the way back in.
     */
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
        val ROW_ODD = Color.TRANSPARENT
    }
}
